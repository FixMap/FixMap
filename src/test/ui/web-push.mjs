import assert from 'node:assert/strict';
import { createECDH, randomBytes } from 'node:crypto';
import { createRequire } from 'node:module';
import { resolve } from 'node:path';

assert(process.env.FIXMAP_URL && process.env.FIXMAP_ALLOW_WRITES === '1'
  && process.env.FIXMAP_ADMIN_SESSION && process.env.FIXMAP_STUDENT_SESSION,
'Use a disposable push-enabled backend and provide admin and student JSESSIONID values.');
const root = process.env.FIXMAP_URL.replace(/\/$/, '');
const endpoint = root + '/api/push/subscription';
const require = createRequire(resolve(process.env.FIXMAP_BROWSER_TOOLS || '.', 'package.json'));
const browser = await require('puppeteer-core').launch({
  executablePath: process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe', headless: true,
});
const browserKey = createECDH('prime256v1');
browserKey.generateKeys();
const subscription = {
  endpoint: 'https://fcm.googleapis.com/fcm/send/fixmap-disposable-ui-test',
  keys: { p256dh: browserKey.getPublicKey().toString('base64url'), auth: randomBytes(16).toString('base64url') },
};

try {
  const unauthorized = await fetch(endpoint, {
    method: 'PUT', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ ...subscription, enabled: true })
  });
  assert.equal(unauthorized.status, 401);

  const page = await browser.newPage();
  await page.setViewport({ width: 320, height: 720 });
  await page.evaluateOnNewDocument(value => {
    // Real Service Worker and backend. Stub only the subscription supplied by the browser's push provider.
    const fake = { ...value, toJSON: () => value, unsubscribe: async () => true };
    PushManager.prototype.getSubscription = async () => null;
    PushManager.prototype.subscribe = async () => fake;
  }, subscription);

  const setSession = value => page.setCookie({ name: 'JSESSIONID', value, url: root + '/' });
  const state = async enabled => {
    await page.waitForFunction(value => {
      const button = document.querySelector('header #push-toggle');
      return button && !button.disabled && button.getAttribute('aria-pressed') === String(value);
    }, {}, enabled);
    const bounds = await page.$eval('#push-toggle', button => {
      const box = button.getBoundingClientRect();
      return { left: box.left, right: box.right, width: innerWidth, header: button.closest('header').getBoundingClientRect().width };
    });
    assert(bounds.left >= 0 && bounds.right <= bounds.width, JSON.stringify(bounds));
  };
  const toggle = async enabled => {
    const response = page.waitForResponse(r => r.url() === endpoint && r.request().method() === 'PUT');
    await page.click('#push-toggle');
    assert.equal((await response).status(), 204);
    await state(enabled);
  };
  const visit = path => page.goto(root + path, { waitUntil: 'networkidle0' });

  await setSession(process.env.FIXMAP_ADMIN_SESSION);
  await visit('/admin?report=1');
  await state(false);
  await page.waitForSelector('#drawer[open] .detail-title', { visible: true });
  await page.click('#drawer .close');
  await toggle(true);
  await visit('/'); await state(true);
  await page.waitForSelector('#admin-link', { visible: true });
  await toggle(false);
  await visit('/admin'); await state(false);

  await setSession(process.env.FIXMAP_STUDENT_SESSION);
  await visit('/?report=4');
  await state(false);
  await page.waitForSelector('#selection-panel .report-content', { visible: true });
  assert.equal(await page.$eval('.building-map', node => node.dataset.floorId), '6');
  assert(await page.$eval('#admin-link', node => node.hidden));
  assert.equal((await fetch(root + '/api/admin/reports/1', {
    headers: { Cookie: 'JSESSIONID=' + process.env.FIXMAP_STUDENT_SESSION }
  })).status, 403);

  const rejected = await page.evaluate(async value => {
    const response = await fetch(value, {
      method: 'PUT', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ endpoint: 'https://127.0.0.1/private', keys: {}, enabled: true }),
    });
    return response.status;
  }, endpoint);
  assert.equal(rejected, 400);
  await toggle(true);
  await page.reload({ waitUntil: 'networkidle0' }); await state(true);
  await visit('/?level=2&building=main');
  await page.waitForSelector('.building-map .place');
  await page.focus('.building-map');
  await page.keyboard.press('Enter');
  await page.click('.category-chip span');
  await page.type('[name="title"]', '헤더 알림 구독 테스트');
  await page.type('[name="content"]', '임시 서버에서 확인합니다.');
  const registered = page.waitForResponse(r => r.url() === root + '/api/reports' && r.request().method() === 'POST');
  await page.click('#form-submit');
  const created = await registered;
  assert.equal(created.status(), 201);
  assert.equal(Object.hasOwn(await created.json(), 'reporterId'), false);
  await state(true);
  assert(await page.evaluate(() => navigator.serviceWorker.getRegistrations().then(items => items.some(item => item.active))));
  assert(await page.cookies(root + '/').then(cookies => cookies.some(item => item.name === 'FIXMAP_PUSH_DEVICE' && item.httpOnly)));
  assert.equal(await page.evaluate(url => fetch(url, { method: 'POST' }).then(r => r.status), root + '/logout'), 200);
  assert(await page.cookies(root + '/').then(cookies => !cookies.some(item => item.name === 'FIXMAP_PUSH_DEVICE')));
  await setSession(process.env.FIXMAP_ADMIN_SESSION);
  await visit('/'); await state(false);

  console.log('PASS: shared header bell, admin and student authorization, persistent toggle, narrow layout, deep links, worker and logout cleanup.');
} finally {
  await browser.close();
}
