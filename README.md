<p align="center">
  <img src="docs/media/breathe.png" width="100%" alt="Breathe · 先呼吸，再决定。适用于 Android 10 及以上版本">
</p>

<p align="center"><strong>点开常刷的应用时，给自己一次重新选择的机会。</strong></p>

<p align="center">
  <a href="https://github.com/Ni-Guvara/Breathe/releases/latest/download/Breathe.apk"><img src="docs/media/download.png" width="138" alt="下载 Breathe 最新版 Android APK"></a>
  <a href="https://github.com/Ni-Guvara/Breathe/releases/download/v0.2.13/Breathe-K90-39s.mp4"><img src="docs/media/watch.png" width="170" alt="下载 39 秒真机演示视频 MP4"></a>
</p>

<p align="center">
  <a href="https://github.com/Ni-Guvara/Breathe/releases/latest">版本说明与校验值</a> · Android 10+ · 简体中文 · 无需账号
</p>

## 本来只想回条消息

点开微信，回完消息，手指已经滑到了视频号。等你再看时间，半小时过去了。

Breathe 是一款 Android 专注工具。它把提醒放在回消息和刷视频之间。你可以照常用微信，只在进入视频号时停一下。也可以给微博设一个去处，点开它时，先问自己要不要换到微信读书。

**想继续？** 跟着波形吸气 6 秒、呼气 6 秒，再选好这次想用多久。时间到了，再决定一次。

<p align="center">
  <a href="https://github.com/Ni-Guvara/Breathe/releases/download/v0.2.13/Breathe-K90-39s.mp4"><img src="docs/media/breathe-demo.gif" width="32%" alt="39 秒真机录屏，依次演示从微博跳到微信读书、呼吸暂停、限时使用和给自己留言"></a>
  <img src="docs/media/pause.png" width="32%" alt="Breathe 呼吸引导预览，波形和倒计时提示呼吸节奏">
  <img src="docs/media/duration.png" width="32%" alt="时长选择器，可直接选 1、3、5 分钟，或每次调节 30 秒">
</p>

<p align="center"><sub>左为 REDMI K90 早期版本实录，中、右为 0.2.13 公开版的呼吸预览和时长选择。</sub></p>

[下载高清原片 · 39 秒 · 无声 MP4](https://github.com/Ni-Guvara/Breathe/releases/download/v0.2.13/Breathe-K90-39s.mp4)

`00:06` 换个应用　`00:14` 呼吸暂停　`00:26` 限时使用　`00:32` 给自己留言

## 从一个应用开始

1. **安装并试一试。** 用 Android 手机[下载 Breathe.apk](https://github.com/Ni-Guvara/Breathe/releases/latest/download/Breathe.apk)，打开安装包。想先看效果，可以点「稍后设置」，进入「拦截 → 预览暂停页」。预览不会打开其他应用，也不计入统计。
2. **开启保护。** 在首次引导页点开启，或从「设置」顶部的保护状态卡进入。在系统无障碍设置中找到 **breathe 拦截**，阅读系统提示并亲自开启主开关。回到 Breathe，确认显示「服务已连接」或「正在保护」。
3. **选一个入口。** 进入「拦截 → 管理应用」，勾选一个应用，点「添加 1 个应用」。回到桌面，重新打开它，看看这一次你想怎么选。

<p align="center">
  <img src="docs/media/guide.png" width="32%" alt="首次启动的保护权限引导，展示设备上的无障碍开启路径">
  <img src="docs/media/home.png" width="32%" alt="未添加应用时的概览，可选择应用或预览暂停页">
  <img src="docs/media/quiet.png" width="32%" alt="免打扰时段编辑器，提供开始和结束时间与五种重复方式">
</p>

<p align="center"><sub>保护权限 · 首次使用 · 免打扰时段　｜　0.2.13 公开版，Android 14 模拟器实截</sub></p>

## 把提醒调成适合自己的样子

| 想做的事 | 在 Breathe 里怎么设置 |
| --- | --- |
| 仅暂停视频号 | 「管理应用」里搜微信，选「仅视频号」。聊天和普通页面照常使用。在视频号暂停页点「返回桌面」，Breathe 会尝试先退出视频号，再回桌面。 |
| 换个应用 | 在「拦截」里编辑微博，选「换个应用」，把目标设为微信读书。下次可点第一项去读书、返回桌面，或继续原来的暂停流程。 |
| 给自己留言 | 编辑对应应用，选「给自己留言」，写下“刚才拿起手机，是想做什么？”并保存。留言会出现在暂停之前。 |
| 暂停方式 | 「拦截 → 暂停方式」可选呼吸引导、等待 10 秒或写下理由。保存后对已选和新添加的应用统一生效。 |
| 限时使用 | 暂停结束后选 1 到 5 分钟，每次可调 30 秒。普通应用切到后台时计时继续，到期后再回来会提醒。 |
| 免打扰时段 | 「设置 → 免打扰时段」支持仅一次、每天、周一至周五、法定工作日或法定节假日。可跨夜或全天生效，适用于全部已选应用。 |
| 回看统计 | 「统计」可查看近 7、30 或 365 天的暂停次数、主动放弃、继续进入和使用时长。「预计节省」是估算值。 |

## 权限与隐私

Breathe 的无障碍服务具有访问窗口信息的能力。当前版本使用应用包名、窗口焦点、窗口编号和页面类名来判断何时暂停，不提取聊天正文或键盘输入。退出视频号时会尝试执行系统返回和回桌面操作。

- 公开版没有声明联网权限。配置、预设留言和使用记录保存在手机本地，临时填写的使用理由不写入统计。
- 使用情况访问和悬浮窗是可选权限。统计报告需由你主动分享，分享前可预览汇总，内容不含应用名和填写的理由。
- 随时可以在「管理应用」中解除某个应用的保护，或在系统无障碍设置中关闭服务。

<details>
<summary><strong>安装、升级与常见问题</strong></summary>

**安装时提示来源受限，怎么办？**

请先确认文件来自[本项目的 GitHub Releases](https://github.com/Ni-Guvara/Breathe/releases)，可用随包提供的 SHA-256 核对文件。仅在信任来源并理解权限用途后，按系统提示完成安装。不同品牌的权限入口可能不同。

**测试版可以直接换成公开版吗？**

从 0.2.13 起，公开版使用独立的发布签名。按 [Android 签名规则](https://developer.android.com/studio/publish/app-signing)，它无法覆盖使用旧测试签名的同包名版本。卸载会清除本地规则和记录。需要保留数据的测试用户请继续使用原签名更新，不要为安装公开版直接卸载。

**开启了开关，为什么没有提醒？**

回到 Breathe 检查保护状态、所选应用和免打扰时段。若显示「服务未连接」，可在系统设置中关闭再重新开启「breathe 拦截」。仍不稳定时，查看保护权限页的「后台运行与可选权限」。

**视频号或节假日规则有什么限制？**

仅视频号依赖微信页面标识，微信更新或不同入口可能影响识别。法定工作日和节假日采用中国大陆调休安排，内置数据覆盖 2024–2027 年。超出范围时这两种规则暂不生效，周一至周五仍按星期计算。

</details>

<details>
<summary><strong>从源码构建</strong></summary>

使用 JDK 17、Android SDK 34 和项目自带的 Gradle Wrapper。将 Android SDK 路径配置在本地环境或 `local.properties` 中。

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Windows PowerShell 使用 `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug`。调试安装包位于 `app/build/outputs/apk/debug/app-debug.apk`。调试签名与公开版不同，建议用独立模拟器开发。

应用以 Kotlin 和 Jetpack Compose 实现。可从[页面导航](app/src/main/java/app/opal/navigation/OpalNavHost.kt)、[干预策略](app/src/main/java/app/opal/core/policy/Policy.kt)和[无障碍服务](app/src/main/java/app/opal/core/service/OpalAccessibilityService.kt)开始阅读。

</details>

---

[下载最新版](https://github.com/Ni-Guvara/Breathe/releases/latest/download/Breathe.apk)　·　[查看发行记录](https://github.com/Ni-Guvara/Breathe/releases)　·　[反馈问题](https://github.com/Ni-Guvara/Breathe/issues)

反馈时请附手机型号、Android 版本、Breathe 版本和复现步骤。涉及视频号时请一并注明微信版本。公开提交前请遮住个人内容。
