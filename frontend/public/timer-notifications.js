// Part of the service worker (see importScripts in vite.config.ts): tapping a timer's notification opens its recipe.
self.addEventListener("notificationclick", (event) => {
  const url = event.notification.data?.url;
  if (!url) return;
  event.notification.close();
  event.waitUntil(
    (async () => {
      const [open] = await self.clients.matchAll({ type: "window", includeUncontrolled: true });
      // Lekker is already open: just bring it back, where the timer bar shows what finished.
      if (open) return open.focus();
      return self.clients.openWindow(url);
    })(),
  );
});
