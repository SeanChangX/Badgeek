# Badgeek

[English](README.md) · [繁體中文](README.zh-TW.md) · **简体中文**

*Badgeek，吧唧客：badge（吧唧）+ geek（极客）。*

把你自己的照片、GIF 和短视频放到 **E-Badge** 蓝牙吧唧上。
Badgeek 离线就能使用，不需要账号，也不会连到吧唧厂商的云端。

<p>
  <img src="docs/images/home.png" width="240" alt="已连接吧唧的首页">
  <img src="docs/images/editor.png" width="240" alt="使用圆形屏幕外框的编辑器">
  <img src="docs/images/dark-zh-tw.png" width="240" alt="繁体中文深色主题">
</p>

## 功能

- **照片、拍照、GIF 与视频。** 拖动、双指缩放，把画面框进 360 × 360 的圆形屏幕；动画的预览就是吧唧上的播放效果。
- **GIF 与视频的剪辑和变速。** 跟 Google 相册一样的视频条加选取框：拖两端剪辑、拖中间移动，长视频拖视频条滚动；0.5× 到 2× 播放，不超过吧唧的 9 秒上限。
- **一次多张照片。** 最多选 20 张，单独调整、排序，逐张发送或做成**轮播**（2 到 9 张，每张 1 到 5 秒）。
- **文字跑马灯。** 输入文字，选样式（向左、向上、闪烁、静止）、字体（内置五种，也能添加自己的 .ttf / .otf）、任意颜色、字号与速度（每轮 1 到 10 秒）。
- **滤镜与贴纸。** 七种色彩滤镜；表情贴纸可以拖动、双指缩放和旋转。
- 以 90° 为单位**旋转**照片。
- **发送时掌握状况。** 发送前就知道文件大小和大约时间；随时可以停止发送，吧唧会保留原本的画面。
- **最近发送。** 发过的内容都留着，可以再发一次、多选分享或删除，也能导出、导入备份文件。
- **多个吧唧。** 记住每个连过的吧唧，可以自己取名；名字只存在 App 里，因为吧唧本身没有可以显示的名称。
- **用起来顺手。** 浅色、深色主题，九种主题色、任意 hex 色号或壁纸配色，四种 App 图标；英文、繁体中文、简体中文。
- **手机、平板、折叠屏。** 布局会配合屏幕大小与大字体调整。
- **演示模式。** 没有吧唧也能把每个功能玩一遍。
- **诊断记录。** 看得懂的英文记录，出问题时可以直接分享。

## 安装

1. 用 Android 手机（Android 13 及以上）打开[最新版本](https://github.com/SeanChangX/Badgeek/releases/latest)。
2. 下载 `badgeek_<版本>_android_universal.apk` 并打开。如果 Android 询问，允许从浏览器安装 App。
3. 打开 Badgeek，开启吧唧，点“连接吧唧”。

Release 也附有 `SHA256SUMS`，可以用来校验下载的文件（`sha256sum -c SHA256SUMS`）。

## 从源代码构建

需要 JDK 21 和 Android SDK（platform 37.2）。

```bash
./gradlew :protocol:test :app:testDebugUnitTest   # 测试
./gradlew :app:assembleRelease                    # 输出在 app/build/outputs/apk/release/
```

**正式版构建**会从仓库根目录的 `keystore.properties`（已被 git 忽略）读取签名配置，或读取
`BADGEEK_KEYSTORE`、`BADGEEK_KEYSTORE_PASSWORD`、`BADGEEK_KEY_ALIAS` 和 `BADGEEK_KEY_PASSWORD`；
两者都没有时，release 版会用 debug 密钥签名。

```properties
storeFile=../signing/badgeek-release.jks
storePassword=…
keyAlias=badgeek
keyPassword=…
```

推送 `v*` 标签会触发 release 工作流，需要把同样的值设为 repository secrets
（密钥库以 Base64 存为 `BADGEEK_KEYSTORE_BASE64`）。

### 项目结构

| 路径 | 内容 |
|---|---|
| `protocol/` | 纯 Kotlin：数据包、消息、`.bin` 格式和模拟吧唧。不依赖 Android，可直接用于 Kotlin Multiplatform。 |
| `app/` | Android App：Jetpack Compose 界面、蓝牙 LE 连接、媒体处理。 |
| `docs/protocol.md` | 吧唧通信协议（英文），附证据和待确认事项。 |

## 当前状态

协议来自分析原厂 App，并以社区在实机上验证过的
[stu43005 规格](https://github.com/stu43005/e-badge-web-uploader)修正。Badgeek 已在 Samsung Galaxy S25+
（Android 17）上用真的吧唧测试过：照片、动画、轮播、文字跑马灯、停止发送与多个吧唧。
遇到问题时，打开「**设置 → 诊断记录**」分享记录，并[反馈问题](https://github.com/SeanChangX/Badgeek/issues)。

## 声明

Badgeek 是独立项目，与吧唧厂商没有任何关系，也未获其背书。各产品名称属于其所有者。

## 许可证

[MIT](LICENSE)
