/// <reference lib="webworker" />
import { cleanupOutdatedCaches, createHandlerBoundToURL, precacheAndRoute } from 'workbox-precaching';
import { NavigationRoute, registerRoute } from 'workbox-routing';

declare const self: ServiceWorkerGlobalScope & { __WB_MANIFEST: Array<{ url: string; revision: string | null }> };

// Solo i file dell'interfaccia (JS, CSS, icone): l'app si apre anche offline.
// Le risposte dell'API, con i dati personali, non vengono mai salvate nella cache.
precacheAndRoute(self.__WB_MANIFEST);
cleanupOutdatedCaches();
registerRoute(new NavigationRoute(createHandlerBoundToURL('index.html'), { denylist: [/^\/api\//] }));

// Nuova versione: subito attiva, senza aspettare che si chiudano tutte le schede.
self.addEventListener('install', () => void self.skipWaiting());
self.addEventListener('activate', event => event.waitUntil(self.clients.claim()));

type PushPayload = { title?: string; body?: string; url?: string; tag?: string };

self.addEventListener('push', event => {
  let data: PushPayload = {};
  try {
    data = event.data?.json() ?? {};
  } catch {
    data = { body: event.data?.text() };
  }
  event.waitUntil(
    self.registration.showNotification(data.title ?? 'FormaAI', {
      body: data.body ?? '',
      icon: '/pwa-192x192.png',
      badge: '/pwa-64x64.png',
      tag: data.tag,
      data: { url: data.url ?? '/' },
    }),
  );
});

// Tocco sulla notifica: apre (o porta in primo piano) l'app nella sezione giusta.
self.addEventListener('notificationclick', event => {
  event.notification.close();
  const path = (event.notification.data as { url?: string } | undefined)?.url ?? '/';
  const url = new URL(path, self.location.origin).href;
  event.waitUntil(
    (async () => {
      const windows = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
      const existing = windows.find(w => new URL(w.url).origin === self.location.origin);
      if (existing) {
        await existing.navigate(url).catch(() => undefined);
        return existing.focus();
      }
      return self.clients.openWindow(url);
    })(),
  );
});
