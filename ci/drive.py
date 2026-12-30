import subprocess,re,time,os,sys
P="com.almaateeq.mukabbira"; O="shots"; os.makedirs(O,exist_ok=True)
def sh(c,t=60):
    try: r=subprocess.run(["adb","shell",c],capture_output=True,timeout=t)
    except subprocess.TimeoutExpired: print("TIMEOUT",c); return ""
    return r.stdout.decode("utf8","ignore")+r.stderr.decode("utf8","ignore")
n=[0]
def shot(name):
    n[0]+=1; open(f"{O}/{n[0]:02d}-{name}.png","wb").write(subprocess.run(["adb","exec-out","screencap","-p"],capture_output=True).stdout)
def dump():
    for _ in range(4):
        sh("rm -f /sdcard/u.xml"); sh("uiautomator dump /sdcard/u.xml",90)
        x=sh("cat /sdcard/u.xml")
        if "<node" in x: return x
        time.sleep(1)
    return ""
def nodes():
    r=[]
    for m in re.finditer(r"<node [^>]*>",dump()):
        g=lambda k:(re.search(k+r'="([^"]*)"',m[0]) or [0,""])[1]
        b=list(map(int,re.findall(r"\d+",g("bounds")))); r.append((g("text"),g("content-desc"),b))
    return r
def tap(*texts,scroll=True):
    for k in range(4 if scroll else 1):
        for t,d,b in nodes():
            if (t in texts or d in texts) and b[3]>b[1]:
                sh(f"input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}"); time.sleep(2); print("tapped",t or d); return True
        if scroll: sh("input swipe 500 1500 500 700 300"); time.sleep(1)
    print("NOT FOUND",texts, [x[0] for x in nodes() if x[0]][:40]); return False
def texts(tag): print(tag,[x[0] or x[1] for x in nodes() if x[0] or x[1]])
def inst(f): print("install",f,subprocess.run(["adb","install","-r",f],capture_output=True,text=True).stdout.strip())
def go(): sh(f"am start -n {P}/.MainActivity"); time.sleep(6)
def up():
    for _ in range(3): sh("input swipe 900 700 900 1700 200"); time.sleep(.6)
    time.sleep(1)
def crash():
    l=subprocess.run(["adb","logcat","-d","-b","crash"],capture_output=True,text=True,errors="ignore").stdout
    print("CRASH LOG:",l[-3000:] or "none"); return P in l
sh("settings put global window_animation_scale 1"); subprocess.run(["adb","logcat","-c"])
old,new,dbg=sys.argv[1:4]
print("SDK",sh("getprop ro.build.version.sdk").strip())
sh("cmd uimode night yes")
inst(old); go(); shot("old16"); inst(new)
print(re.findall(r"versionName=\S+|versionCode=\d+",sh(f"dumpsys package {P}")))
go(); shot("night-ar-top"); texts("AR")
sh("input swipe 500 1700 500 300 300"); time.sleep(2); shot("night-ar-bottom")
sh("cmd uimode night no"); time.sleep(4); shot("auto-day-ar-bottom")
sh(f"am force-stop {P}"); go(); shot("auto-day-ar-top")
tap("English",scroll=False); shot("day-en-top"); texts("EN")
sh("input swipe 500 1700 500 300 300"); time.sleep(2); shot("day-en-bottom"); texts("EN2")
tap("Contact us"); shot("contact"); print("focus",sh("dumpsys window | grep mCurrentFocus")); go()
tap("Privacy policy"); time.sleep(5); shot("privacy"); print("focus",sh("dumpsys window | grep mCurrentFocus")); sh("am force-stop com.android.chrome"); go()
sh(f"appops set {P} SYSTEM_ALERT_WINDOW allow"); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS")
sh(f"am force-stop {P}"); go()
for mode in ("Touch","Floating"):
    up()
    tap(mode)
    if not tap("Start the magnifier"): shot("nostart")
    shot("perm-"+mode); texts("PERM")
    tap("Start now","Start","Share screen","Start recording",scroll=False); time.sleep(4)
    shot("running-"+mode)
    print("service",sh(f"dumpsys activity services {P} | grep -E 'ServiceRecord|isForeground'"))
    if mode=="Touch":
        w,h=map(int,re.findall(r"(\d+)x(\d+)",sh("wm size"))[-1]); de=int(re.findall(r"\d+",sh("wm density"))[-1])/160
        x=int(w*.12+34*de); y=int(h*.62+34*de)
        p=subprocess.Popen(["adb","shell",f"input swipe {x} {y} {w//2} {h//2} 5000"]); time.sleep(3); shot("lens-drag"); p.wait()
    # open the bubble
    x=int(w-84*de+36*de); y=int(h*.38+36*de); sh(f"input tap {x} {y}"); time.sleep(2); shot("bubble-"+mode); sh(f"input tap {x} {y}"); time.sleep(1)
    go(); up()
    tap("Light: Auto","Light: Day","Light: Night",scroll=False); tap("العربية","English",scroll=False); time.sleep(1); sh("input keyevent HOME"); time.sleep(2); shot("switched-while-running-"+mode)
    print("service after switch",sh(f"dumpsys activity services {P} | grep -c ServiceRecord"))
    print("notif",re.findall(r"android.t\w+=String \([^)]*\)",sh(f"dumpsys notification --noredact | grep -A60 'pkg={P}'"))[:4])
    go()
    if "العربية" not in [x[0] for x in nodes()]:
        up(); tap("English",scroll=False)
    print("before stop",sh(f"dumpsys activity services {P} | grep MagnifierService | head -1"))
    tap("Stop the magnifier"); time.sleep(3); shot("stopped-"+mode)
    print("service stopped",sh(f"dumpsys activity services {P} | grep -c ServiceRecord")); sh("input keyevent BACK"); go()
bad=crash()
# debug build: EEA consent
sh(f"pm uninstall {P}"); subprocess.run(["adb","uninstall",P]); inst(dbg); go(); time.sleep(12); shot("eea-first"); texts("EEA")
print(subprocess.run("adb logcat -d | grep -iE 'UserMessagingPlatform|consent' | tail -20",shell=True,capture_output=True,text=True,errors='ignore').stdout)
crash()
sys.exit(1 if bad else 0)
