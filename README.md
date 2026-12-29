# molidx · 茉莉花

**划词即懂 · 桌宠陪聊 · 浮窗查词解题**

一个 Android 上的桌面小茉莉：任意 App 里选中文字或框选截图，点一下浮窗就能查词、解题、陪你聊天。所有交互都在浮窗里完成，不打断你正在用的 App。

![molidx 茉莉花](app/src/main/res/drawable-nodpi/ic_jasmine_mascot.png)

## 功能

- **划词即懂**：在微信、QQ、浏览器、阅读器等 App 中选中文字，点击茉莉花浮窗即可解释；也支持选区工具条「复制」兜底。
- **框选截图查词/解题**：双击茉莉花或小茉莉进入截图框选，支持拖动选区、边角缩放、自动磁吸文字边框；截图只在本机做中文离线 OCR，再由你点选候选词后才发起请求。
- **查词**：仅从选区正文中提取候选，优先专业术语、高频/热门词、完整分词；过滤评论区的「时间/地区/回复/昵称/等级牌」等界面噪声。
- **解题**：先给答案，过程可折叠；数学公式 LaTeX 渲染；支持视觉模型直接看图解题。
- **桌宠形态**：单击花形进入小茉莉，可拖动、互动、陪聊、发送表情；双击小茉莉直接截屏，长按退出；隐身形态锁定（单击/双击不响应，长按退出）。
- **多模型服务商**：内置 DeepSeek、OpenAI 兼容、OpenAI Responses、Anthropic、Gemini 兼容等协议；每家服务商独立保存 Base URL / API Key / 模型 / 视觉模型，可获取模型列表或手动填写。
- **对话历史**：弹出面板右上角可新建对话、查看/切换/删除历史对话。
- **卡片库与复习**：解释结果可收藏进卡片库，按 SM-2 间隔复习。
- **外观**：夜间模式、浮窗与弹窗透明度调节（25%~100%）。

## 权限说明

| 权限 | 用途 |
| --- | --- |
| 悬浮窗 (`SYSTEM_ALERT_WINDOW`) | 显示茉莉花及对话/结果浮窗 |
| 无障碍服务 | 读取任意 App 中你**主动选中**的文字；Android 11+ 优先用无障碍截图，避免反复弹录屏授权 |
| 前台服务 / 通知 | 保持浮窗与截屏服务运行 |
| 录屏 (`MediaProjection`) | 系统不支持无障碍截图时的备用截屏方式，每次截屏由系统弹窗授权 |
| 网络 | 仅把你主动查询的词句/截图发送给你配置的模型服务商 |

## 隐私

- API Key 使用 `EncryptedSharedPreferences` 保存在本机，不上传。
- 离线中文 OCR 在本地完成；查词候选在本地提取，**不会把整张截图或整段选区文本**发给模型，只发送你点选的词或解题时的选区图片/文本。
- 应用不含任何自建服务器、统计或广告；数据只存在本机。
- 请自行遵守所选模型服务商的使用条款与当地法律法规。

## 技术栈

- Kotlin 2.0.20 / Android Gradle Plugin 8.7.2 / Gradle 8.9
- Jetpack Compose (BOM 2024.10.00) + Material 3
- ML Kit 中文离线 OCR (`text-recognition-chinese:16.0.1`)
- Coroutines、Gson、Security Crypto
- minSdk 26 / targetSdk 35

## 本地构建

环境：JDK 17、Android SDK（platform 35、build-tools 35）、Gradle 8.9。

```bash
# 首次需要 local.properties（或设置 ANDROID_HOME 环境变量）
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

./gradlew assembleDebug        # 调试包
./gradlew assembleRelease      # 瘦身版（当前默认使用 debug 签名，仅便于侧载）
./gradlew testDebugUnitTest    # 单元测试
```

产物：`app/build/outputs/apk/debug/app-debug.apk` 与 `app/build/outputs/apk/release/app-release.apk`。

> 注意：仓库默认的 `release` 构建复用 debug 签名，方便直接安装体验；正式发布请使用自己的 release keystore，且**不要把 keystore 或 `local.properties` 提交进仓库**（已在 `.gitignore` 中忽略）。

## 项目结构

```
app/src/main/java/com/molidx/
├── MainActivity.kt / MainApp.kt        # 入口、应用容器、事件总线和后台协调
├── ExplainCoordinator.kt               # 划词/截图 → OCR → 查词/解题调度
├── a11y/                               # 无障碍取词与截图
├── capture/                            # 框选遮罩、OCR、词提取、截屏服务
├── overlay/                            # 茉莉花悬浮窗、桌宠、手势、对话/结果面板
├── ui/                                 # 主界面（解释/人格/对话/卡片库/复习/设置）
├── data/                               # 设置、卡片、聊天记录、人格存储
└── shared/                             # 模型服务商配置、网络客户端、数学公式渲染、SM-2 等
```

## 状态

- 当前版本：**1.6.5**（versionCode 24）
- 单元测试：18 项通过（`SharedCoreTest` 11 + `WordRankerTest` 7）

## 许可证

本项目采用 [GNU General Public License v3.0](LICENSE)（GPL-3.0），Copyright 2026 symphony-dio。

你可以自由使用、修改和分发本软件；如果你分发修改后的版本，需要同样以 GPL-3.0 开源，并提供对应源码。
