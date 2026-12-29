// Offline support: always tries the network first, so updates show up right away; uses the saved copy when offline.
const CACHE = "solar-inspection-201";
const FILES = ["./", "index.html", "style.css?v=201", "site.css?v=201", "theme.js?v=201", "storm.js?v=201", "templates.js?v=201", "vault.js?v=201", "app.js?v=201", "history.js?v=201", "conditions.js?v=201", "camera.js?v=201", "complete.js?v=201", "security.js?v=201", "drawings.js?v=201", "titleblock.js?v=201", "logo.js?v=201", "swipe.js?v=201", "tour.js?v=201", "spot.js?v=201", "share.js?v=201", "table.js?v=201", "device.js?v=201", "vendor/pdf.js", "vendor/pdf.worker.js", "vendor/pdf-lib.js", "vendor/jbig2_nowasm_fallback.js", "vendor/openjpeg_nowasm_fallback.js", "logo.svg?v=201", "wordmark.svg?v=201", "inno.jpg",
  "manifest.webmanifest", "fonts/Roboto.ttf", "fonts/MaterialIcons-Regular.ttf"];
// The logo reader is 7 MB and rarely changes, so it has its own cache that updates leave alone. Change the name when vendor/ocr changes.
const READER = "n-spec-reader-1", READER_FILES = ["tesseract.js", "worker.js", "core.js", "eng.traineddata.gz"].map(f => "vendor/ocr/" + f);
// The photo checker is 40 MB: saved the first time it is used or fetched (spot.js). Change the name when vendor/vision changes.
const EYES = "n-spec-eyes-2";
const saveReader = async () => { const c = await caches.open(READER); for (const f of READER_FILES) if (!await c.match(f)) await c.add(f); };
self.addEventListener("install", e => { self.skipWaiting(); e.waitUntil(caches.open(CACHE).then(c => c.addAll(FILES)).then(() => saveReader().catch(() => {}))); });
self.addEventListener("activate", e => e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => (k.startsWith("solar-inspection-") && k !== CACHE) || (k.startsWith("n-spec-eyes-") && k !== EYES)).map(k => caches.delete(k)))).then(() => clients.claim())));
self.addEventListener("fetch", e => { if (e.request.url.endsWith(".apk")) return;   // the Android app: a plain download
  if (e.request.method !== "GET" || new URL(e.request.url).origin !== location.origin) return;
  if (e.request.url.includes("/vendor/ocr/")) { e.respondWith(caches.open(READER).then(c => c.match(e.request)).then(r => r || fetch(e.request))); return; }
  if (e.request.url.includes("/vendor/vision/")) { e.respondWith(caches.open(EYES).then(async c => { const hit = await c.match(e.request.url); if (hit) return hit; const r = await fetch(e.request); if (r.ok) e.waitUntil(c.put(e.request.url, r.clone()).catch(() => {})); return r; })); return; }
  e.respondWith(fetch(e.request).catch(async () => (await caches.match(e.request)) || (e.request.mode === "navigate" ? caches.match("index.html") : Response.error())));
});
