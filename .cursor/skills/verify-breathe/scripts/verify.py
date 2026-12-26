#!/usr/bin/env python3
"""Breathe 设备验收。只有本次创建的临时模拟器可接收安装、点击、截屏命令。"""
import argparse
import base64
import zipfile
from datetime import datetime
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import socket
import subprocess
import sys
import tempfile
import time
import uuid
import xml.etree.ElementTree as ET

ROOT = Path.cwd().resolve()
APP = "app.opal.onesec"
MAIN = APP + "/app.opal.MainActivity"
PREVIEW = APP + "/app.opal.feature.intervention.PreviewActivity"
APK = ROOT / "app/build/outputs/apk/local/app-local.apk"
JAVA_SRC = ROOT / "app/src/main/java/app/opal"
SDK = Path(os.environ.get("ANDROID_SDK_ROOT") or os.environ.get("ANDROID_HOME")
           or Path.home() / "AppData/Local/Android/Sdk")
ADB = SDK / "platform-tools/adb.exe"
EMU = SDK / "emulator/emulator.exe"
IMAGE = "system-images/android-34/google_apis/x86_64/"
AAPT = SDK / "build-tools/34.0.0/aapt.exe"
sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def require(ok, why):
    if not ok:
        raise RuntimeError(why)


def command(*argv, timeout=30, binary=False):
    r = subprocess.run([str(x) for x in argv], capture_output=True, timeout=timeout)
    if r.returncode:
        raise RuntimeError(f"{Path(argv[0]).name} exit {r.returncode}: "
                           + r.stderr.decode("utf-8", errors="replace")[-260:])
    return r.stdout if binary else r.stdout.decode("utf-8", errors="replace").strip()


class Proof:
    def __init__(self, scenario):
        self.start = time.monotonic()
        self.key = datetime.now().strftime("%Y%m%d-%H%M%S-") + uuid.uuid4().hex[:8]
        self.out = ROOT / "validation/verify" / self.key
        self.out.mkdir(parents=True, exist_ok=False)
        self.event("begin", scenario=scenario, evidence=str(self.out))

    def event(self, action, **facts):
        row = dict(sec=round(time.monotonic()-self.start, 2), action=action, **facts)
        text = json.dumps(row, ensure_ascii=False)
        with (self.out / "events.jsonl").open("a", encoding="utf-8") as f:
            print(text, file=f)
        print(text, flush=True)


def foreground(serial):
    # The device emits one component only. Never collect a full activity dump.
    query = ("dumpsys activity activities | grep -E 'topResumedActivity=|mResumedActivity:' "
             "| grep -oE '[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+' | head -n 1")
    return command(ADB, "-s", serial, "shell", query, timeout=10)


def doctor(serial=None):
    require((JAVA_SRC / "MainActivity.kt").is_file(), "从 Breathe 工程根目录运行")
    for path in (ADB, EMU, SDK / IMAGE / "system.img", AAPT, APK):
        require(path.is_file(), "缺少 " + str(path))
    gradle = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
    manifest = command(AAPT, "dump", "badging", APK)
    for field, expected in (("name", APP), ("versionCode", re.search(r'versionCode\s*=\s*(\d+)', gradle)[1]),
                            ("versionName", re.search(r'versionName\s*=\s*"([^"]+)', gradle)[1])):
        require(f"{field}='{expected}'" in manifest.splitlines()[0], "包名或版本不符，请重建 APK")
    require("launchable-activity: name='app.opal.MainActivity'" in manifest, "入口不符")
    digest = hashlib.sha256(APK.read_bytes()).hexdigest()
    facts = dict(package=APP, version=expected, sha256=digest)
    if serial:
        def read(*args):
            return command(ADB, "-s", serial, "shell", *args)
        require(read("getprop","sys.boot_completed") == "1", "设备尚未启动完成")
        path = read("pm", "path", APP).splitlines()[0].removeprefix("package:")
        require(re.fullmatch(r"/data/app/[\w~+./=-]+/base\.apk", path), "请核对安装包位置")
        require(read("sha256sum", path).split()[0] == digest, "设备安装包与本次本地包不同")
        require(foreground(serial) == MAIN, "Breathe 主界面未在前台")
        facts.update(foreground=MAIN, installed_match=True)
    return facts


def free_port():
    connected = command(ADB, "devices")
    for port in range(5580, 5682, 2):
        if f"emulator-{port}" in connected:
            continue
        try:
            with socket.socket() as a, socket.socket() as b:
                a.bind(("127.0.0.1",port))
                b.bind(("127.0.0.1",port+1))
                return port
        except OSError:
            continue
    raise RuntimeError("没有空闲模拟器端口")



def make_probe(work):
    # A self-targeted, permission-free instrumentation helper, signed for one run.
    tools = AAPT.parent
    jar = SDK / "platforms/android-34/android.jar"
    jdk = Path(os.environ.get("JAVA_HOME") or Path.home()/".jdks/corretto-17.0.11") / "bin"
    manifest, apk = work/"AndroidManifest.xml", work/"probe.apk"
    manifest.write_text(
        '<manifest xmlns:android="http://schemas.android.com/apk/res/android" '
        'package="dev.breathe.check"><uses-sdk android:minSdkVersion="29" '
        'android:targetSdkVersion="34"/><application android:testOnly="true"/>'
        '<instrumentation android:name=".WindowProbe" '
        'android:targetPackage="dev.breathe.check"/></manifest>',encoding="utf-8")
    command(jdk/"javac.exe","-encoding","UTF-8","--release","8","-classpath",jar,
            "-d",work,Path(__file__).with_name("WindowProbe.java"))
    command(jdk/"java.exe","-cp",tools/"lib/d8.jar","com.android.tools.r8.D8",
            "--min-api","29","--lib",jar,"--output",work,work/"dev/breathe/check/WindowProbe.class")
    command(AAPT,"package","-M",manifest,"-I",jar,"-F",apk)
    with zipfile.ZipFile(apk,"a") as package:
        package.write(work/"classes.dex","classes.dex")
    secret = uuid.uuid4().hex
    command(jdk/"keytool.exe","-genkeypair","-keystore",work/"temp.p12",
            "-keyalg","RSA","-storepass",secret,"-alias","probe","-validity","1",
            "-dname","CN=Breathe Local Test","-noprompt")
    command(jdk/"java.exe","-jar",tools/"lib/apksigner.jar","sign","--ks",
            work/"temp.p12","--ks-pass","pass:"+secret,apk)
    return apk


class Device:
    def __init__(self, log):
        self.log = log
        self.port = free_port()
        self.serial = f"emulator-{self.port}"
        self.name = "BreatheCheck_" + log.key.replace("-", "_")
        self.proc = None
        self.seq = 0
        self.driver = "uiautomator"

    def adb(self, *args, **kwargs):
        require(self.proc is not None and self.proc.poll() is None, "临时模拟器已退出")
        return command(ADB, "-s", self.serial, *args, **kwargs)

    def owned(self):
        return self.adb("emu","avd","name",timeout=6).splitlines()[0] == self.name

    def boot(self, temp, console, probe):
        # Android reads only this run's .ini and image overlays. No existing AVD is touched.
        avd = temp / (self.name + ".avd")
        avd.mkdir()
        (temp / f"{self.name}.ini").write_text(
            f"avd.ini.encoding=UTF-8\npath={avd}\ntarget=android-34\n", encoding="utf-8")
        (avd / "config.ini").write_text(
            f"AvdId={self.name}\navd.ini.encoding=UTF-8\nimage.sysdir.1={IMAGE}\n"
            "abi.type=x86_64\nhw.cpu.arch=x86_64\nhw.cpu.ncore=4\nhw.ramSize=3072\n"
            "hw.lcd.density=260\nhw.lcd.width=720\nhw.lcd.height=1520\nhw.keyboard=yes\n"
            "tag.id=google_apis\ntag.display=Google APIs\ndisk.dataPartition.size=3072M\n"
            "hw.gpu.enabled=yes\nhw.gpu.mode=auto\nfastboot.forceColdBoot=yes\n",
            encoding="utf-8")
        env = dict(os.environ, ANDROID_AVD_HOME=str(temp), ANDROID_SDK_ROOT=str(SDK))
        self.proc = subprocess.Popen([str(EMU), "-avd", self.name, "-port", str(self.port),
                                      "-no-snapshot","-no-window","-no-boot-anim","-no-audio",
                                      "-gpu","auto","-camera-back","none",
                                      "-camera-front","none"], env=env, stdout=console,
                                     stderr=subprocess.STDOUT,
                                     creationflags=getattr(subprocess,"CREATE_NO_WINDOW",0))
        self.log.event("boot", avd=self.name, serial=self.serial, pid=self.proc.pid)
        until = time.monotonic()+210
        while time.monotonic() < until:
            require(self.proc.poll() is None, "启动失败，查看 emulator.log")
            try:
                if self.adb("shell","getprop","sys.boot_completed",timeout=5) == "1":
                    break
            except (RuntimeError, subprocess.TimeoutExpired):
                pass
            time.sleep(2)
        else:
            raise RuntimeError("模拟器启动超时，查看 emulator.log")
        require(self.owned(), "临时设备标识不符")
        self.adb("shell","svc","power","stayon","true")
        self.adb("shell","wm","dismiss-keyguard")
        require(not self.adb("shell","pm","list","packages",APP), "新设备已有 Breathe，停止")
        require('Success' in self.adb('install','-t',probe,timeout=60), '安装测试工具失败')
        result = self.adb("install",APK,timeout=80)
        require("Success" in result, result)
        self.launch()
        self.log.event("doctor", **doctor(self.serial))
        self.tap("稍后设置", key="first-launch")
        self.see("先呼吸，再决定。", "home")

    def launch(self):
        require(self.owned(), "设备标识变化")
        outcome = self.adb("shell","am","start","-W","-n", MAIN,timeout=45)
        require("Status: ok" in outcome, outcome)
        self.log.event("launch", component=MAIN)

    def close(self):
        if not self.proc or self.proc.poll() is not None:
            return
        try:
            if self.owned():
                self.adb("emu","kill",timeout=10)
        except (RuntimeError, subprocess.TimeoutExpired, IndexError):
            pass
        try:
            self.proc.wait(timeout=18)
        except subprocess.TimeoutExpired:
            if self.proc.poll() is None:
                command("taskkill.exe","/PID",str(self.proc.pid),"/T","/F")
                self.proc.wait(timeout=10)

    def safe(self):
        require(self.owned() and foreground(self.serial) in (MAIN,PREVIEW),
                "当前窗口不是本次创建的 Breathe 界面")

    def tree(self):
        self.safe()
        if self.driver == "uiautomator":
            x = self.adb("exec-out","uiautomator","dump","/dev/tty",timeout=35)
            if "<hierarchy" in x and "</hierarchy>" in x:
                return ET.fromstring(x[x.index("<hierarchy"):x.index("</hierarchy>")+12])
            self.log.event("probe-fallback", detail=x[:120])
            self.driver = "instrumentation"
        x = self.adb("shell","am","instrument","-w","-r","dev.breathe.check/.WindowProbe")
        row = re.search(r"INSTRUMENTATION_RESULT: tree=([a-zA-Z0-9+/=]+)",x)
        if not row:
            self.log.event("probe-not-ready", detail=x[:160])
            self.safe()
            (self.log.out/"probe-pending.png").write_bytes(self.adb("exec-out","screencap","-p",binary=True))
            self.driver = "uiautomator"
            return None
        return ET.fromstring(base64.b64decode(row[1]))

    def record(self, key, tree):
        self.safe()
        self.seq += 1
        base = f"{self.seq:02}-{key}"
        ET.ElementTree(tree).write(self.log.out / (base+".xml"), encoding="utf-8")
        snap = self.adb("exec-out","screencap","-p",binary=True)
        require(snap.startswith(b"\x89PNG"),"截图失败")
        (self.log.out / (base+".png")).write_bytes(snap)
        self.log.event("capture", view=base)

    def see(self, label, key=None, *, desc=False, wait=58, checked=None):
        deadline = time.monotonic()+wait
        attr = "content-desc" if desc else "text"
        while True:
            tree = self.tree()
            if tree is not None:
                matches = [n for n in tree.iter("node") if n.get("package")==APP and n.get("visible","true")=="true"
                           and n.get(attr)==label and n.get("enabled")=="true"
                           and (checked is None or n.get("checked")==str(checked).lower())]
                if len(matches)==1:
                    if key:
                        self.record(key, tree)
                    self.log.event("visible", label=label, checked=checked)
                    return matches[0]
            if time.monotonic() >= deadline:
                if tree is not None:
                    self.record("unmet", tree)
                raise RuntimeError("未找到唯一可见控件 "+label)
            time.sleep(.4)

    def tap(self, label, **kw):
        node = self.see(label, **kw)
        x,y,r,b = map(int, re.findall(r"-?\d+",node.get("bounds")))
        require(r>x and b>y, "控件不可见")
        self.safe()
        self.log.event("tap", label=label, bounds=node.get("bounds"))
        self.adb("shell","input","tap",str((x+r)//2),str((y+b)//2))
        time.sleep(.55)

    def quiet(self):
        self.tap("设置")
        self.tap("免打扰时段", key="settings")
        self.see("仅一次", "quiet-editor")
        self.tap("全天",desc=True,checked=False)
        self.tap("每天")
        self.tap("保存时段", key="draft")
        self.see("生效中", "active")
        self.see("每天 全天",desc=True,checked=True)
        self.log.event("cold-restart")
        self.safe()
        self.adb("shell","am","force-stop",APP)
        self.launch()
        self.tap("稍后设置")
        self.tap("设置")
        self.see("已启用 1 个时段","persisted")
        self.tap("免打扰时段")
        self.tap("每天 全天",desc=True,checked=True,key="reopened")
        self.see("每天 全天","disabled",desc=True,checked=False)
        self.tap("完成")
        self.see("暂无生效时段","inactive")
        self.tap("免打扰时段")
        self.tap("每天")
        self.tap("删除时段")
        self.tap("删除",key="confirm")
        self.see("还没有时段","removed")
        self.tap("完成")
        self.see("指定时间内直接打开应用","settings-clean")

    def preview(self):
        self.tap("统计")
        self.see("这段时间还没有记录","before-preview")
        for tab in ("概览","拦截","设置"):
            self.tap(tab)
            self.tap("预览暂停页", key=tab+"-open")
            self.see("预览 · 不计入记录",tab+"-preview")
            require(foreground(self.serial)==PREVIEW, "非预览窗口")
            if tab == "设置":
                self.see("准备好了", "ready", wait=42)
                self.tap("选择使用时长")
                self.tap("1 分钟", key="duration")
                self.tap("增加 30 秒")
                self.tap("打开 1 分 30 秒",key="adjusted")
                self.see("1 分 30 秒 · 未打开应用","confirmed")
            self.tap("返回设置" if tab=="设置" else "返回上一页")
            self.see("预览暂停页",tab+"-returned")
            require(foreground(self.serial)==MAIN,"退出后未回到应用")
        self.tap("统计")
        self.see("这段时间还没有记录","after-preview")


def run(log, mode):
    log.event("preflight", **doctor())
    dev = Device(log)
    parent = Path(tempfile.gettempdir()).resolve()
    temp = Path(tempfile.mkdtemp(prefix=dev.name+"_",dir=parent)).resolve()
    try:
        with (log.out/"emulator.log").open("wb") as console:
            dev.boot(temp, console, make_probe(temp))
            if mode in ("all","quiet"):
                dev.quiet()
                log.event("passed", feature="quiet")
            if mode in ("all","preview"):
                dev.preview()
                log.event("passed", feature="preview")
    finally:
        dev.close()
        require(temp.parent==parent and temp.name.startswith(dev.name+"_")
                and temp.resolve()==temp, "临时目录检查失败，保留并核对 "+str(temp))
        shutil.rmtree(temp)
        log.event("cleanup", avd_removed=not temp.exists(),
                  stopped=dev.proc is None or dev.proc.poll() is not None)
    require(any(log.out.glob("*.png")) and any(log.out.glob("*.xml")), "未能保留验收证据")
    log.event("PASS", screenshots=len(list(log.out.glob("*.png"))))


def watch(log, args):
    def classify(comp):
        pkg, _, name = comp.partition("/")
        if name.startswith("."):
            name = pkg+name
        if not name:
            return "未识别"
        if pkg == APP:
            return {"app.opal.feature.intervention.InterventionActivity":"拦截",
                    "app.opal.feature.intervention.PreviewActivity":"预览"}.get(name,"Breathe")
        if pkg == "com.tencent.mm":
            if name in ("com.tencent.mm.plugin.finder.ui.FinderHomeAffinityUI",
                        "com.tencent.mm.plugin.finder.ui.FinderHomeUI"):
                return "Finder"
            return "微信普通" if name=="com.tencent.mm.ui.LauncherUI" else "其他"
        if pkg==home:
            return "桌面"
        if pkg and pkg==args.source:
            return "A"
        if pkg and pkg==args.target:
            return "B"
        return "其他"
    require(command(ADB,"-s",args.serial,"shell","getprop","sys.boot_completed")=="1",
            "等待 Android 完成启动再观察")
    resolved = command(ADB,"-s",args.serial,"shell","cmd","package","resolve-activity",
                       "--brief","-a","android.intent.action.MAIN","-c","android.intent.category.HOME")
    home = resolved.splitlines()[-1].split("/")[0] if "/" in resolved else None
    last = None
    deadline = time.monotonic()+args.seconds
    samples = 0
    while time.monotonic() < deadline:
        state = classify(foreground(args.serial))
        if state!=last:
            log.event("foreground", state=state)
            last = state
        samples += 1
        time.sleep(.25)
    log.event("observation-ended", samples=samples, last=last)


def main():
    p=argparse.ArgumentParser(description=__doc__)
    sub=p.add_subparsers(required=True,dest="action")
    sub.add_parser("doctor").add_argument("--serial")
    sub.add_parser("run").add_argument("scenario",nargs="?",choices=["all","quiet","preview"],default="all")
    w=sub.add_parser("watch")
    w.add_argument("--serial",required=True)
    w.add_argument("--source")
    w.add_argument("--target")
    w.add_argument("--seconds",type=int,default=90)
    args=p.parse_args()
    require((JAVA_SRC / "MainActivity.kt").is_file(), "从 Breathe 工程根目录运行")
    if args.action=="doctor":
        print(json.dumps(doctor(args.serial),ensure_ascii=False))
        return
    if args.action=="watch":
        require(1<=args.seconds<=600,"观察时间限 1 到 600 秒")
        require(not args.source or args.source!=args.target,"来源和目标相同")
    log=Proof(getattr(args,"scenario",args.action))
    try:
        if args.action=="run":
            run(log,args.scenario)
        else:
            watch(log,args)
    except BaseException as e:
        log.event("FAIL",reason=str(e))
        raise


if __name__=="__main__":
    main()
