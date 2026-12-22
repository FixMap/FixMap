self.addEventListener('install', event => event.waitUntil(self.skipWaiting()));

self.addEventListener('push', event => {
  let data;
  try { data = event.data?.json(); }
  catch { return; }
  if (!data || typeof data.title !== 'string' || typeof data.body !== 'string') return;
  const path = /^(admin(?:\?report=\d+)?|\?report=\d+)$/.test(data.path) ? data.path : '';
  event.waitUntil(self.registration.showNotification(data.title, {
    body: data.body,
    tag: data.tag,
    data: { path }
  }));
});

self.addEventListener('notificationclick', event => {
  event.notification.close();
  const root = new URL('../../', self.registration.scope);
  const destination = new URL(event.notification.data.path, root);
  event.waitUntil((async () => {
    const pages = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
    const existing = pages.find(page => page.url === destination.href);
    if (existing) await existing.focus();
    else await self.clients.openWindow(destination.href);
  })());
});
