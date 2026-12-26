---
name: verify-breathe
description: 验收 Breathe Android 的 Jetpack Compose 界面、免打扰、应用规则、呼吸预览、跳转、计时和微信仅视频号。用于开发后回归、重现拦截问题、核对 APK 与收集用户操作证据。支持 Windows 一次性模拟器和真机只读观察。
---

# Breathe Android 验收

先读 [功能地图](features/README.md)，按改动选择相应条目。全部命令在 Breathe 项目根目录用 PowerShell 运行。不要把预览、模拟器或前台采样结论外推到未覆盖的真机场景。

## Launch

使用项目的 Gradle 8.7、JDK 17、Python 3.10+ 标准库、Android SDK Platform 34、Build Tools 34.0.0、platform-tools、emulator 和 API 34 Google APIs x86_64 镜像。需要可用的虚拟化加速。当前电脑默认 Java 是 8，在当前终端临时切换即可。若未缓存依赖，先按工程配置准备好再离线复跑。

```powershell
$env:JAVA_HOME = "$HOME\.jdks\corretto-17.0.11"
$env:ANDROID_SDK_ROOT = "$HOME\AppData\Local\Android\Sdk"
$v = '.\.cursor\skills\verify-breathe\scripts\verify.py'
.\gradlew.bat --offline --no-daemon :app:testDebugUnitTest :app:assembleLocal --console=plain
if ($LASTEXITCODE) { throw '构建或单测失败' }
python -B $v doctor
if ($LASTEXITCODE) { throw '请先修复环境或安装包' }
python -B $v run
```

`run` 在空闲端口创建独立临时设备，等待 Android 完成启动，在空数据环境安装 `app/build/outputs/apk/local/app-local.apk`。入口是 `app.opal.onesec/app.opal.MainActivity`。只有设备名称匹配、安装包与构建相同、主界面在前台、能找到「稍后设置」并进入「先呼吸，再决定。」才算准备就绪。无需账号、预置规则或开启系统权限。这个流程不接受外部设备号。

## Doctor

`python -B $v doctor` 只读核对工具、镜像和本地包的应用 ID、版本及启动入口，打印 SHA-256。重建后再跑，版本号相同不能证明代码相同。设备异常时，先确认本次日志的模拟器编号或获准观察的设备号，主界面打开后运行 `python -B $v doctor --serial $serial`，额外比对设备启动状态、已安装 APK 摘要和前台组件。若系统限制读取，保留错误，禁止绕过校验或重装私人设备来凑结果。

若重建同版本后出现「设备安装包与本次本地包不同」，先保留严格比对失败的结果。获准后只比对产品 APK，用 Android Build Tools 的 `apksigner verify --print-certs` 验证两份签名与证书，再逐项比对归档路径和解压后内容。不同提交重建时，`META-INF/version-control-info.textproto` 可能只改变 Git 修订号。仅当签名、条目集合及其余所有内容均一致，且已确认差异仅为该修订号时，才可单列为「现有安装实测，程序及资源一致，整包摘要不同」。不要声称已实测新安装包。其他差异需查明来源，不能用版本号相同替代核对。

## Drive

- `python -B $v run quiet` 覆盖引导、时段增删、状态切换和重启持久化。`python -B $v run preview` 从三个入口验证预览、时长和空统计。`run` 顺序执行这两条，其他功能按地图另行核对。控件按 Android UI Automation 的可见文字、描述和开关状态定位，只在当前页面找到唯一匹配后点击其实际中心。
- 真机只在用户同意该轮操作后观察。用 `& "$env:ANDROID_SDK_ROOT\platform-tools\adb.exe" devices -l` 核对设备，`$serial = Read-Host '本次授权设备编号'`。同一设备仅由一人操作。跨应用时用 `$pkgA = Read-Host '受保护应用包名'`、`$pkgB = Read-Host '目标应用包名'` 指定不同的测试应用。
- `python -B $v watch --serial $serial --seconds 130` 只读采样前台变化。需要区分 A、B 时追加 `--source $pkgA --target $pkgB`。确认设备已启动、解锁，手动记录点击时刻和屏幕结果。由用户本人处理权限和敏感页面，不抓取真机界面树、聊天、截图或完整系统日志。缺微信、缺权限或未获准操作时明确记为未验证。

## Evidence

每次 `run` 或 `watch` 的首行指向独立的 `validation/verify/时间戳-随机标识/`。保存 `events.jsonl` 的动作、耗时、前后状态和结果，模拟器另存配对 PNG 与 XML。用第二个用户入口或重启复查写入。报告应用版本、入口、观察值、失败步骤和未覆盖部分。真机采样只保留前台分类变化，观察结束不自动判通过。把用户确认与同轮时间线一起核对，尤其是闪屏、音频、内容及瞬时跳转。不要把日志或私人证据提交到 Git。

## Cleanup

自动流程在成功和异常时都关闭本次专属模拟器，清理自己创建的临时目录。检查 `cleanup` 事件的两项结果和保留的截图、XML，单有退出码不足以判通过。若运行被强制中断，先对照事件中的设备号和唯一 AVD 名，只有两者仍匹配才可对该设备单独执行 `adb -s $serial emu kill`。不要关闭共享 ADB、按进程名结束程序或清空已有应用数据。真机观察到时自行停止，只恢复本轮约定修改的测试规则。

## Helpers

[verify.py](scripts/verify.py) 提供上面列出的三个子命令，`python -B $v --help` 查看参数。`run` 用 JDK 17 与本机 Android 构建工具自动编译 [WindowProbe.java](scripts/WindowProbe.java)。它在模拟器独立测试包内读取 Breathe 窗口的可见控件，不改产品 APK，不要求动画停止，不读取业务数据。签名和安装随临时设备销毁。失败时先查看该轮最后事件及模拟器启动日志，修复后用新的空白设备复跑。
