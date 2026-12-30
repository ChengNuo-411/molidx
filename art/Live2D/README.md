# 露铃 / Dew · Cubism 5.3.04

- `Dew.cmo3`：可编辑模型，1536 × 1536，23 个网格，5 个变形器。
- `Dew.can3`：可编辑时间轴，Dew Hello（招呼）、Dew Idle（循环待机），均为 30 fps。与模型放在同一目录；若换机后提示重新关联模型，请选本目录的 Dew.cmo3。
- `Dew-Cubism.psd`：23 层原稿。L / R 按观看者左右，三组表情差分默认隐藏。
- `Dew.gif`：先招呼再待机。直接采集两条原生时间轴的姿态和五组物理解算结果，编辑器离屏渲染 90 帧，合成时加浅色背景及地面阴影。
- `Runtime/Dew.model3.json`：标准运行包入口。请保留整个 Runtime 目录；不要只复制 MOC3。目标版本为 SDK 5.0，贴图 2048 × 2048，Idle 循环、Hello 单次。模型清单已指定 EyeBlink 和 LipSync 参数组。

## 参数与动作

- 九点头部：ParamAngleX / ParamAngleY；歪头：ParamAngleZ；身体重心：ParamBodyAngleZ；呼吸：ParamBreath。
- 左右眨眼：ParamEyeLOpen / ParamEyeROpen（1 开）；瞳孔：ParamEyeBallX / ParamEyeBallY；嘴型：ParamMouthOpenY / ParamMouthForm；害羞：ParamCheek；揉眼：ParamRub。
- 双发束、刘海、叶芽和铃铛：ParamHairSide / ParamHairBack / ParamHairFront / ParamSprout / ParamBell。物理驱动输入为 ParamAngleX、ParamAngleZ、ParamBodyAngleZ。
- 表情 Joy / Wink / Shy / Sleepy。表情覆盖对应参数；结束时使用淡出恢复。

## 与 Android 版本的区别

这里的原生模型可在支持目标版本的 Cubism 环境打开。默认 APK 使用对应网格与曲线采样，不附带专有 Core；轻量版变形与原生多轴叠加可能有细微差异。调整模型或图集后要同步更新 Android 的网格和曲线采样，不能只换贴图。
