"use strict";
// The Android app: the same pages, packed in an APK (android/ in the project). APK is its bridge, or undefined in a browser. It does what a page inside an app can't: save files, print, use the camera, and run the photo checker with the phone's own processor code.
const APK_URL = "https://github.com/N-Spec1-0/n-spec-android/releases/latest/download/n-spec.apk", SITE = "https://n-spec1-0.github.io/", newer = (a, b) => { const x = a.split(".").map(Number), y = b.split(".").map(Number); for (let i = 0; i < 3; i++) if (x[i] !== y[i]) return x[i] > y[i]; return false; };
async function saveInApp(name, blob) {
  const go = r => { if (r) throw new Error(r); }; try { go(APK.begin(name, blob.type.split(";")[0])); for (let at = 0; at < blob.size; at += 786432) go(APK.chunk(b64(await blob.slice(at, at + 786432).arrayBuffer()))); go(APK.end()); toast("Saved in Downloads, N-Spec folder"); } catch (e) { logError(e); toast("The file couldn't be saved"); }
}
let nativeEyes = !!APK, sawId = 0; const seeing = new Map();
function nativeSaw(id, data, bad) { const w = seeing.get(id); if (!w) return; seeing.delete(id); if (bad) w.no(new Error(bad)); else w.ok(new Float32Array(unb64(data).buffer)); }
async function seeNative(rgba) {   // null: not available, so the page's own engine does it
  if (!nativeEyes) return null; const n = rgba.length / 4, rgb = new Uint8Array(n * 3); for (let i = 0; i < n; i++) { rgb[i * 3] = rgba[i * 4]; rgb[i * 3 + 1] = rgba[i * 4 + 1]; rgb[i * 3 + 2] = rgba[i * 4 + 2]; }
  try { return await new Promise((ok, no) => { const id = ++sawId; seeing.set(id, { ok, no }); setTimeout(() => { if (seeing.delete(id)) no(new Error("took too long")); }, 60000); APK.look(id, b64(rgb)); }); } catch (e) { nativeEyes = false; logError("Fast photo checker: " + e.message); return null; }
}
function appBack() {   // Android's back button. false: nothing left to go back to
  const top = [...document.querySelectorAll(".sheet-bg, .dialog-bg, .mk")].pop(); if (top) { if (top.matches(".gate")) return false; const b = top.matches(".mk") ? top.querySelector("[data-m=cancel]") : top.matches(".sheet-bg") ? top.querySelector('[data-v=""]') : top.querySelector(".actions .text"); if (b) b.click(); return true; }
  if (document.activeElement && /INPUT|TEXTAREA/.test(document.activeElement.tagName)) document.activeElement.blur(); if ((parts()[0] || "home") === "home") return false; const b = document.querySelector('#topbar [aria-label="Back"]'); if (b) b.click(); else if (parts()[0] === "markup") history.back(); else go("home"); return true;
}
let update = "";
async function checkUpdate() { if (!APK || !navigator.onLine) return; try { const v = (await (await fetch(SITE + "version.txt", { cache: "no-store", credentials: "omit" })).text()).trim(); if (/^\d+\.\d+\.\d+$/.test(v) && newer(v, APP.ver) && v !== update) { update = v; toast(`N-Spec ${v} is out. Get it under More.`); if (parts()[0] === "more") route(true); } } catch { /* no signal: asks again next time */ } }
const devicePanel = () => APK ? `<div class="panel"><div>${update ? `Version ${esc(update)} is out. Install it over this one; your inspections stay.` : "This is the newest version N-Spec knows of. It looks for a new one when it opens with a connection."}</div>${update ? `<div class="btns" style="margin-top:8px">${btn("Get the update", "getUpdate", "", "charged", "download")}</div>` : ""}</div>`
  : `<div class="panel"><div>The app works with no signal from the first time it opens, checks photos faster, and isn't erased when you clear your browser.</div><div class="btns" style="margin-top:8px"><a class="btn charged" id="apkLink" href="${APK_URL}">${ic("android", "s20")}Download for Android</a></div><div class="muted f13" style="margin-top:8px">Android 10 or newer. Your phone asks you to allow installs from the browser. To move your inspections, tap Save backup here, then Restore backup in the app.</div></div>`;
Object.assign(ACTIONS, { getUpdate: () => APK.getUpdate() });
if (APK) { const c = APK.crash(); if (c) ready.then(() => logError("The app closed: " + c)); ready.then(() => setTimeout(checkUpdate, 4000)); document.addEventListener("visibilitychange", () => { if (!document.hidden) checkUpdate(); }); }
