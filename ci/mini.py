import sys; src=open("ci/drive.py").read().split("sh(\"settings put global")[0]; exec(src)
inst(sys.argv[2]); sh("cmd uimode night yes"); time.sleep(6); go(); shot("night")
sh("cmd uimode night no"); time.sleep(4); shot("sys-day-4s"); time.sleep(10); shot("sys-day-14s")
sh("cmd uimode night yes"); time.sleep(14); shot("sys-night-14s"); up()
for k in ("auto","day","night"):
    tap("الإضاءة: تلقائي","الإضاءة: نهار","الإضاءة: ليل",scroll=False); time.sleep(4); shot("tap-after-"+k)
texts("END"); print(sh(f"dumpsys window | grep -iE 'mAppearance|apr='")[:800])
subprocess.run(["adb","logcat","-d","-b","crash"]); crash()
