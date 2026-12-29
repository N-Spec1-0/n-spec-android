# Not run automatically since 2026-12-29 (Robert: test on the phone instead). Needs an emulator and the debug build.
# Drives the real app on an emulator. The test build differs only in allowing this and in carrying the emulator's processor type.
import base64, json, subprocess, time, urllib.request, websocket, re
run = lambda *a: subprocess.run(["adb", *a], capture_output=True, text=True)
def sh(*a):
    r = run(*a)
    if r.returncode: raise SystemExit(f"adb {a} failed: {r.stdout} {r.stderr}")
    return r.stdout
APP = "com.rr.nspec"; ws = None; n = 0; fails = []
def say(name, ok, extra=""):
    print("PASS" if ok else "FAIL", name, extra); fails.extend([] if ok else [name])
def start():
    global ws
    sh("shell", "am", "start", "-W", "-n", APP + "/.MainActivity")
    for i in range(30):
        time.sleep(2)
        try:
            pid = sh("shell", "pidof", APP).strip(); sh("forward", "tcp:9222", f"localabstract:webview_devtools_remote_{pid}")
            page = [p for p in json.load(urllib.request.urlopen("http://127.0.0.1:9222/json", timeout=5)) if "appassets" in p["url"]][0]
            ws = websocket.create_connection(page["webSocketDebuggerUrl"], timeout=120, suppress_origin=True)
            if js("return typeof ready==='object'&&!!(await ready,document.querySelector('.tiles'))"): return
        except (SystemExit, OSError, IndexError, websocket.WebSocketException): pass
    raise SystemExit("the app didn't open")
def js(code, wait=True):
    global n; n += 1
    ws.send(json.dumps({"id": n, "method": "Runtime.evaluate", "params": {"expression": f"(async()=>{{{code}}})()", "awaitPromise": wait, "returnByValue": True, "userGesture": True}}))
    while True:
        r = json.loads(ws.recv())
        if r.get("id") == n:
            if "exceptionDetails" in r["result"]: raise SystemExit("PAGE ERROR " + json.dumps(r["result"])[:900])
            return r["result"]["result"].get("value")
def top(): return "\n".join(l for l in sh("shell", "dumpsys", "activity", "activities").splitlines() if "ResumedActivity" in l)
def until(f, s=20):
    for i in range(s * 2):
        if f(): return True
        time.sleep(.5)
    return False
def shot(name): open(name + ".png", "wb").write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
def tap(pattern):
    sh("shell", "uiautomator", "dump", "/sdcard/ui.xml"); x = sh("shell", "cat", "/sdcard/ui.xml")
    for m in re.finditer(r"<node [^>]*>", x):
        if re.search(pattern, m[0], re.I):
            a = list(map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', m[0]).groups())); sh("shell", "input", "tap", str((a[0] + a[2]) // 2), str((a[1] + a[3]) // 2)); return True
    return False
def clear():   # a slow emulator puts "isn't responding" boxes about its own launcher on top, which catch taps and keys. One about N-Spec is a failure.
    for i in range(6):
        w = sh("shell", "dumpsys", "window", "windows"); box = re.findall(r"Application Not Responding: (\S+?)[}\s]", w)
        if not box: return
        if APP in " ".join(box): say("N-Spec stays responsive", False)
        print("      closing a box about", box[0]); tap(r'text="(Close app|Wait)"'); time.sleep(2)
    raise SystemExit("a system box won't close")
try:
    ver = open("../VERSION").read().strip()
    sh("install", "-r", "n-spec-debug.apk"); sh("logcat", "-c"); sh("shell", "svc", "wifi", "disable"); sh("shell", "svc", "data", "disable"); time.sleep(3); sh("shell", "settings", "put", "global", "hide_error_dialogs", "1"); clear(); start(); clear()   # a slow emulator throws up "isn't responding" boxes about its own apps, which catch the taps
    say("opens with no signal, right version", js("return APP.ver") == ver, js("return navigator.userAgent.match(/Chrome.[0-9]+/)[0]"))
    js("prefs.tips={seen:[],off:true};prefs.settings.inspector='Tester';await savePrefs()")
    rust = base64.b64encode(open("rust.jpg", "rb").read()).decode()
    r = js("window.__f=new File([Uint8Array.from(atob('" + rust + "'),x=>x.charCodeAt(0))],'r.jpg',{type:'image/jpeg'});let t=Date.now();const a=await look(__f),first=Date.now()-t;t=Date.now();const b=await look(__f),next=Date.now()-t;const used=nativeEyes;nativeEyes=false;closeEyes('test');t=Date.now();const c=await look(__f),web=Date.now()-t;nativeEyes=used;closeEyes('test');return {used,first,next,web,a:a.list[0],c:c.list[0],err:errors[0]}")
    print("     ", json.dumps(r)); say("the fast photo checker works with no signal and finds rust", r["used"] is True and r["a"]["c"] == "rust" and r["a"]["p"] > .5); say("it agrees with the web version", r["c"]["c"] == "rust" and abs(r["a"]["p"] - r["c"]["p"]) < .05 and abs(r["a"]["at"]["x"] - r["c"]["at"]["x"]) < .1)
    js("const r=blankInspection();r.kind='Emulator check';r.site='Test site';r.checks=[[uid(),'Opens']];ALL.push(r);await save(r);setActive(r);const f=newFinding({text:'Rusty'});r.findings.push(f);await addPhotos(r,f,[__f]);await checkPhotos(r,f,[...f.photos]);go('finding/'+r.id+'/'+f.id)"); time.sleep(2); clear(); shot("finding")
    say("an added photo is circled and labeled", js("const p=await getPhoto(ALL[0].findings[0].photos[0]);return !!(p.marks&&p.marks[0].text==='Rust or corrosion')"))
    js("await ACTIONS.backup()"); time.sleep(2); f = sh("shell", "ls", "/sdcard/Download/N-Spec").split(); sh("pull", "/sdcard/Download/N-Spec/" + f[0], "backup.json"); b = json.load(open("backup.json", encoding="utf-8")); say("a backup lands in Downloads, complete", b["app"] == "solar-inspection" and len(b["photos"]) == 1 and b["inspections"][0]["site"] == "Test site", str(f))
    js("go('new')"); time.sleep(1); clear(); sh("shell", "input", "keyevent", "4"); say("the back button goes back", until(lambda: js("return location.hash") != "#new")); js("go('home')"); time.sleep(1); js("ACTIONS.menu()", False); time.sleep(1); sh("shell", "input", "keyevent", "4"); say("and closes a menu", until(lambda: js("return !document.querySelector('.sheet')"))); say("without leaving the app", APP in top())
    js("ACTIONS.report(ALL[0].id)", False); say("a report opens Android's print and PDF screen", until(lambda: "print" in top().lower()), top()[-90:]); time.sleep(5); shot("print"); sh("shell", "input", "keyevent", "4"); until(lambda: APP in top()); clear()
    # camera
    js("window.__shot=null;chooseFile('image/*',false,true).then(f=>{__shot=f})", False); say("Camera opens the phone's camera app", until(lambda: "camera" in top().lower()), top()[-90:])
    time.sleep(4); clear()
    for i in range(4):
        if "ermission" in top() and tap(r'text="(While using the app|Allow)'): time.sleep(2)
        elif tap(r'text="(NEXT|OK|Got it|Turn on|No thanks|Skip)"'): time.sleep(2)
    sh("shell", "input", "keyevent", "27"); time.sleep(5); shot("camera"); [time.sleep(3) for i in range(3) if APP not in top() and tap(r'(content-desc="Done"|resource-id="[^"]*(done_button|btn_done|shutter_button)")')]
    if APP not in top(): sh("shell", "input", "keyevent", "4"); time.sleep(2)
    back = until(lambda: APP in top(), 15); got = back and js("const f=__shot&&__shot[0];if(!f)return null;const b=await createImageBitmap(await shrink(f));return [f.size,b.width,b.height]"); say("the camera's picture comes back into N-Spec", bool(got) and got[0] > 5000, str(got))
    say("and is not left in the gallery", "photo.jpg" not in run("shell", "ls", "-R", "/sdcard/DCIM", "/sdcard/Pictures").stdout)
    sh("shell", "svc", "wifi", "enable"); sh("shell", "svc", "data", "enable"); time.sleep(10)
    say("weather and sharing servers can be reached", until(lambda: js("try{return (await fetch('https://api.weather.gov/points/39.74,-104.99')).ok&&(await fetch('https://api.github.com/zen')).status>0}catch(e){return false}"), 40)); say("anything else is blocked", js("try{await fetch('https://example.com');return false}catch(e){return true}"))
    sh("shell", "pm", "grant", APP, "android.permission.ACCESS_COARSE_LOCATION"); sh("shell", "pm", "grant", APP, "android.permission.ACCESS_FINE_LOCATION"); sh("emu", "geo", "fix", "-104.99", "39.74"); js("window.__at=null;locate().then(p=>{__at=p},e=>{__at={bad:e.message}})", False); ok = until(lambda: (sh("emu", "geo", "fix", "-104.99", "39.74"), js("return !!__at"))[1], 45); say("location works", ok and abs(js("return __at.lat||0") - 39.74) < .1, str(js("return __at")))
    js("go('home')"); time.sleep(1); js("await checkUpdate()"); say("the real update check runs and finds nothing newer", js("return update===''&&(await (await fetch(SITE+'version.txt')).text()).length>4"))
    js("window.__f0=fetch;window.fetch=(u,o)=>String(u).endsWith('version.txt')?Promise.resolve(new Response('99.1.0')):__f0(u,o);await checkUpdate()"); say("a new version shows a notice on the start screen", until(lambda: js("return /99.1.0 is out/.test((document.querySelector('#newVersion')||{}).textContent)"))); time.sleep(1); shot("update")
    js("document.querySelector('#newVersion [data-act=getUpdate]').click()"); say("its button opens the download in the browser", until(lambda: APP not in top()), top()[-90:]); sh("shell", "am", "start", "-W", "-n", APP + "/.MainActivity"); until(lambda: APP in top()); clear(); js("window.fetch=__f0;update='';await route(true)")
    say("nothing logged as an error", not js("return errors.length"), str(js("return JSON.stringify(errors.slice(0,3))")))
    ws.close(); sh("shell", "am", "force-stop", APP); start(); say("inspections and photos are still there after a restart", js("return ALL.length===1&&!!(await getPhoto(ALL[0].findings[0].photos[0]))")); shot("home"); ws.close()
    # the real download, over the test build: same key, so it must install as an update
    sh("install", "-r", "n-spec-release.apk"); sh("logcat", "-c"); sh("shell", "am", "start", "-W", "-n", APP + "/.MainActivity"); time.sleep(12); shot("release"); log = sh("logcat", "-d"); say("the release build installs as an update and runs", APP in top() and "FATAL EXCEPTION" not in log)
finally:
    shot("last"); open("logcat.txt", "w").write(sh("logcat", "-d"))
if fails: raise SystemExit("FAILED: " + "; ".join(fails))
print("CHECK PASSED")
