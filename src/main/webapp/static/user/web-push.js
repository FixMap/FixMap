const context = document.body.dataset.context;
const button = document.querySelector('#push-toggle');
const message = document.querySelector('#push-message');
let dismissTimer;

function announce(text) {
  clearTimeout(dismissTimer);
  message.textContent = text;
  dismissTimer = setTimeout(() => { message.textContent = ''; }, 5000);
}

function display(enabled) {
  button.setAttribute('aria-pressed', String(enabled));
  button.title = enabled ? '웹 알림 끄기' : '웹 알림 켜기';
}

async function config() {
  const response = await fetch(context + '/api/push/config', { cache: 'no-store' });
  if (!response.ok) throw new Error('웹 알림 설정을 확인하지 못했습니다.');
  return response.json();
}

async function readyWorker() {
  const registration = await navigator.serviceWorker.register(context + '/static/push/worker.js');
  if (!registration.active) {
    const worker = registration.installing || registration.waiting;
    if (!worker) throw new Error('알림을 준비하지 못했습니다.');
    await new Promise((resolve, reject) => {
      const timeout = setTimeout(() => done(new Error('알림을 준비하지 못했습니다.')), 8000);
      const check = () => {
        if (worker.state === 'activated') done();
        if (worker.state === 'redundant') done(new Error('알림을 준비하지 못했습니다.'));
      };
      function done(error) {
        clearTimeout(timeout);
        worker.removeEventListener('statechange', check);
        if (error) reject(error);
        else resolve();
      }
      worker.addEventListener('statechange', check);
      check();
    });
  }
  return registration;
}

async function start() {
  if (!isSecureContext || !('serviceWorker' in navigator) || !('PushManager' in window)) {
    button.title = '이 브라우저에서는 웹 알림을 사용할 수 없습니다.';
    return;
  }
  const { publicKey, enabled: saved } = await config();
  if (!publicKey) {
    button.title = '서버에서 웹 알림을 설정한 뒤 사용할 수 있습니다.';
    return;
  }
  const registration = await readyWorker();
  let subscription = await registration.pushManager.getSubscription();
  let enabled = saved;
  display(enabled);
  button.disabled = false;

  button.addEventListener('click', async () => {
    button.disabled = true;
    try {
      const next = !enabled;
      if (next && !subscription) {
        subscription = await registration.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: publicKey });
      }
      const preference = next ? { ...subscription.toJSON(), enabled: true } : { enabled: false };
      const response = await fetch(context + '/api/push/subscription', {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(preference),
      });
      if (!response.ok) {
        const error = await response.json().catch(() => null);
        throw new Error(error?.message || '알림 설정을 저장하지 못했습니다.');
      }
      enabled = next;
      if (!enabled && subscription) {
        await subscription.unsubscribe().catch(() => false);
        subscription = await registration.pushManager.getSubscription().catch(() => null);
      }
      display(enabled);
      announce(enabled ? '이 브라우저의 웹 알림을 켰습니다.' : '이 브라우저의 웹 알림을 껐습니다.');
    } catch (error) {
      announce(error.name === 'NotAllowedError'
        ? '브라우저 설정에서 FixMap의 알림을 허용해 주세요.'
        : error.message);
    } finally {
      button.disabled = false;
    }
  });
  document.addEventListener('visibilitychange', async () => {
    if (document.hidden || button.disabled) return;
    button.disabled = true;
    try {
      const current = await config();
      subscription = await registration.pushManager.getSubscription();
      enabled = current.enabled;
      display(enabled);
    } catch { /* Keep the last confirmed state. */ }
    finally { button.disabled = false; }
  });
}

if (button) start().catch(error => { button.title = error.message; });
