# RokidLightmeter 迭代交接文档

面向接手下一轮迭代的开发者或 AI 助手。读完本文即可继续开发，更多细节见仓库中的 `README.md`。

## 1. 项目概况

- **应用**：RokidLightmeter，运行在 Rokid Glasses（一代，YodaOS-Sprite，Android 12）上的离线反射式测光表，用眼镜相机的曝光数据算出 EV100，并给出快门或光圈建议。也可安装在安卓手机上使用，但部分手势不可用。
- **显示**：单绿色，480×640，官方标称对角视场角 30°。界面全部是黑色底上的白色镂空线条，没有相机画面。
- **仓库**：https://github.com/NNYTKHJ/Lightmeter-for-Rokidglasses（公开）。上一个发行版 `v1.8.1`；本轮迭代完成后版本为 1.9（`versionCode` 10），尚未发布。
- **包名**：`com.example.rokidev`，不要更改，否则会被系统当成另一个应用。
- **技术**：原生 Android，Kotlin，标准 Camera2 和系统 View，无 AndroidX 界面库，`minSdk 23`，`targetSdk 36`，`compileSdk 36.1`。

## 2. 迭代历史

| 版本 | 主要内容 |
|---|---|
| 1.6 | 连续测光、中央淡预览、三种模式（实时/组合/目标）、锁定读数 |
| 1.7 | 改为按一下测一次；去掉预览，全部镂空；菜单改为 测光 / ISO / 快门 / 光圈 / 曝光补偿 / 校准；加入快门优先和光圈优先；读数合并为一行 `光照值 \| 快门或光圈`；描边调细 |
| 1.8 | 按官方文档重新定义触摸板操作（见第 5 节）；去掉镜腿键和长按校准；滑动改为按两键序列识别；默认光圈优先；内容区用满屏幕宽度 |
| 1.8.1 | 新图标（左半光圈叶片、右半虹膜）；应用改名为 RokidLightmeter |
| 1.9 | 三种测光方式：点测、平均、平均（无框线），单击芯片循环切换；点测时显示视差标尺，平均时显示 4:3 虚线参考框；芯片行改为 7 个，「曝光补偿」改名「补偿」；按键广播改为高优先级注册，拦截长按唤起 AI 助手 |

## 3. 代码结构

源码在 `app/src/main/java/com/example/rokidev/`：

| 文件 | 职责 |
|---|---|
| `MainActivity.kt` | 界面构建、输入分发、状态管理、设置保存。约 850 行，是主要逻辑所在 |
| `MeterCamera.kt` | Camera2 单次测光：打开相机、等待曝光收敛、采样、关闭。测光区域在 `buildRequest()` 中用 `CONTROL_AE_REGIONS` 设置，大小来自 `MeteringArea` |
| `MeteringArea.kt` | 测光区域的纯逻辑：点测为画面中央 1/10，平均和平均（无框线）为中央 1/3，矩形居中计算 |
| `MeterSampler.kt` | 采样逻辑：丢弃首个收敛帧，取 5 个样本的中位数 |
| `HudInput.kt` | 纯逻辑的状态机：芯片顺序、测光方式循环、优先模式、调节、校准向导 |
| `ParallaxScale.kt` | 视差标尺的纯几何：标定常量、刻度位置公式、按屏幕等比缩放的布局计算 |
| `MeteringOverlayView.kt` | 自定义 View，用 Canvas 画视差标尺和参考虚线框，文字为镂空样式 |
| `ExposureMath.kt` | EV100、推荐快门、推荐光圈、1/3 档标准值表 |
| `GlassKeyMap.kt` | 触摸板信号表、广播接收优先级和滑动序列识别 `SwipeDetector` |
| `GlassOrientation.kt` | 眼镜上竖屏、手机上横屏的判断 |
| `HudTypeScale.kt` | 各行高度、字号占屏幕的比例，芯片数量 |
| `MonochromeHudTheme.kt` | 颜色、描边宽度、上下留白 |
| `OutlineTextView.kt` | 镂空文字的绘制方式 |

测试：

- `app/src/test/`：JVM 单元测试 58 项。
- `app/src/androidTest/java/com/example/rokidev/MeterUiTest.kt`：模拟器界面测试 15 项，加上模板自带的 1 项。

## 4. 构建与测试

开发环境是 Windows，PowerShell 命令如下：

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
.\gradlew.bat :app:connectedDebugAndroidTest
```

- **不要创建 `local.properties`**：Windows 盘符路径会触发 lint 的 `PropertyEscape` 错误，SDK 路径用环境变量 `ANDROID_HOME` 提供。
- **基线**：单测 58 项通过；`lintDebug` 和 `lintRelease` 均 0 错误、3 条警告（`OldTargetApi`、`GradleDependency`、`DiscouragedApi`）。改动后不应低于这个基线。
- **不要在构建运行时修改源码**：lint 分析到一半写入的文件会报「Unexpected failure during lint analysis」，这不是代码问题，重新构建即可。
- **模拟器**：AVD 名 `RokidGlasses`，Android 12，480×640，240 dpi。首次使用前执行 `adb shell settings put secure immersive_mode_confirmations confirmed`，否则系统的沉浸模式确认框会抢走焦点。无窗口启动：`emulator -avd RokidGlasses -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect`。
- **调试版布局**：调试版通过 `app/src/debug/res/values/bools.xml` 的 `force_glass` 强制使用眼镜布局，所以在模拟器上看到的就是眼镜上的样子。发布版按设备判断：型号信息含 `rokid`，或屏幕实际分辨率为 480×640。
- **截图**：用 `adb shell screencap -p /sdcard/x.png` 再 `adb pull`。不要用 PowerShell 的重定向直接保存，会损坏图片。
- **模拟器上点击芯片**：`adb shell input tap x y`，芯片行 y 约 547，7 个芯片中心 x 分别约为 38、103、170、237、304、371、438（480 宽）。
- **发布签名**：密钥保存在仓库之外，路径由 `app/build.gradle.kts` 中的默认位置或环境变量 `ROKIDEV_KEYSTORE_PROPERTIES` 指定。在另一台电脑上构建发布版需要这份密钥文件，否则产出的安装包没有签名。密钥丢失后将无法发布可覆盖安装的更新。
- **发布流程**：确认 `versionCode` 和 `versionName`，执行 `:app:assembleRelease`，提交并推送，打标签，再用 `gh release create` 上传安装包。README 中有下载和签名说明。
- **网络**：这台电脑访问 GitHub 需要走本机代理 `127.0.0.1:7890`。git 默认没有配置代理，克隆或推送时可用 `git -c http.proxy=http://127.0.0.1:7890 ...` 临时指定，不必改全局配置。

## 5. 已确定的交互，不要改动

- **单指单击**：当前芯片的主操作。光标启动时停在「测光」上，直接单击即可测光。在「测光方式」芯片上单击是切换到下一种方式，不进入调节，不需要确认。
- **单指前滑、后滑**：移动光标；调节中按 1/3 档加减。
- **单指双击**：任何情况下退出应用（发出的是返回键，应用不拦截）。
- **单指长按**：在快门优先和光圈优先之间切换，光标不动；同时拦截系统唤起 AI 助手。
- **双指前滑、后滑**：直接把当前优先模式对应的光圈或快门加减 1/3 档；校准中忽略。
- **镜腿功能键**：完全不用，保持系统行为。
- **校准**：点击「校准」芯片进入，单击确定，没有取消手势。
- **测光方式**：三种方式循环：点测 → 平均 → 平均（无框线）→ 点测。芯片只显示当前方式：「点测」「平均」「无框」。
- **已否决的方案**：连续测光模式、语音控制、为 50mm 镜头画取景框线（屏幕显示范围只有横向约 18°，放不下）。不要重新提出。
- **界面**：底部芯片行的上下位置用户已确认保持现状，不要按文档的 80 像素留白调整；内容区用满屏幕宽度。
- **AI 助手拦截的范围**：只在应用显示于屏幕上时拦截；退到后台后恢复系统行为。用户已否决「应用启动后连后台也禁用」的做法。
- **流程要求**：改动前先提交当前状态；每次改动后同步更新 README；发布版必须与现有版本使用同一签名。

## 6. 1.9 的测光方式：实现说明

### 6.1 切换与保存

- 芯片行：`测光 · 测光方式 · ISO · 快门 · 光圈 · 补偿 · 校准`，共 7 个（`HudTypeScale.CHIP_COUNT = 7`）。
- `HudInput.onMainStrip()` 对 `MainSlot.METERING_MODE` 单独处理：返回 `persist = true`，不置 `meter`，不进入调节。
- 方式保存在 SharedPreferences 的 `metering_mode` 键中（枚举名），首次安装默认「平均（无框线）」。老版本升级后没有这个键，也会落到「平均（无框线）」，测光范围与 1.8.1 相同，且不画框。
- 测光区域：`MeterCamera.measure(mode)` 把 `MeteringArea.fraction(mode)` 写入 `CONTROL_AE_REGIONS`。设备不支持测光区域时退回全局测光。
- 第三种的芯片文字是「无框」。用户尚未在「无框」「净平均」「平均 / 无框两行」之间做最终选择，如有新要求改 `R.string.slot_mode_average_plain` 即可。

### 6.2 视差标尺（点测）

镜头位置已由用户重新实测：**测光镜头在左镜腿，位于左镜片显示中心的左侧 3.5 cm、上方 1.5 cm**（1.8 交接文档写的「右眼偏右 3.5 cm、上 1 cm」已作废）。因此目标越近，瞄准位置越偏向**左上方**，标尺从中心伸向左上方，「3~∞」标注在圆点右侧。

在 480×640 基准下：

```text
x = 240 − A / d
y = 320 − B / d
A = 3.5 cm / tan(9.13°) × 240 ≈ 52.2
B = 1.5 cm / tan(12.1°) × 320 ≈ 22.4
```

| 距离 | 瞄准位置 (x, y) | 刻度 |
|---|---|---|
| 3 m ~ ∞ | 中心圆点 (240, 320) | 实心圆点，直径 5 |
| 1.5 m | (205, 305) | 短刻度 8 |
| 1.0 m | (188, 298) | 长刻度 16，标数字 |
| 0.75 m | (170, 290) | 短刻度 8 |
| 0.5 m | (135, 275) | 长刻度，标数字 |
| 0.4 m | (110, 264) | 短刻度 8 |
| 0.3 m | (66, 245) | 长刻度，标数字；连接线终点 |

- 连接线从中心圆点到 0.3 米刻度下端，虚线，线宽 2，虚线段长 4。
- 偏移量与 1/d 成正比：距离减半，偏移量加倍。0.3 米刻度在 x = 66，离左边缘仍有余量；0.25 米时 x ≈ 31，再近就出屏，所以不标 0.3 米以下的刻度。
- **1.8 交接文档中「1.5 米的刻度始终在 1 米刻度和中心的中点上」的说法是错的**：1.5 米处的偏移是 1 米处的 2/3，不是 1/2。
- 所有尺寸（线宽、刻度长、字号、圆点半径）都以 480×640 为基准，由 `ParallaxScale.scaleFor()` 按 `min(宽/480, 高/640)` 等比缩放，标尺居中于屏幕，形状不变。

标定常量集中在 `ParallaxScale`：`CAMERA_LEFT_CM`、`CAMERA_UP_CM`、`HALF_HORIZONTAL_DEGREES`、`HALF_VERTICAL_DEGREES`。真机标定后只改这四个数，其他位置自动跟随。

### 6.3 参考虚线框（平均）

- 满屏宽、4:3 的虚线框，线宽 2，虚线段长 4，不填充，框内不写字。
- 底边取读数行的底边再向上留 2 px（基准像素），由 `MainActivity.paintOverlay()` 把 `adviceView.bottom` 传给 `MeteringOverlayView.readoutBottom`。调节提示行或状态行出现时，读数行上移，框随之移动。
- 平均（无框线）时叠层 View 设为 `GONE`，不绘制任何内容。
- 参考框（`MeteringOverlayView`）以显示区中心为中心绘制，宽满屏、4:3，不再读取底部读数行的位置（`readoutBottom` 已删除）。
- 状态行（`statusView`，显示「测光中」「需要相机权限」等）放在显示区最上方的 `topBar` 容器里（按键提示 `hintView` 在它下方），不放进底部读数区（`hud`）。原因是它每次测光时出现又消失，如果放在读数区里，EV 行会随之上下跳动。不要把它移回 `hud`，也不要用留空占位的方式去修这种跳动，那会把 EV 行顶离屏幕中心太远。
- 进入调节状态时调节行（`adjustView`）仍会出现在 EV 行上方并推移 EV 行；参考框不受影响。

### 6.4 叠层的位置

`MeteringOverlayView` 是 `rootView` 的子 View，位于 `hud`（读数行和芯片行）之上、全屏提示遮罩 `scrim` 之下，id 为 1002。它没有背景，不会触发界面测试中「除优先模式芯片外不得有实心填充」的检查。

## 7. 需要在眼镜上确认的事项

以下内容模拟器无法验证，目前尚未得到真机反馈：

1. **长按触摸板时 AI 助手是否不再被唤起**。1.8.1 在真机上会被唤起；原因是广播接收器没有设置优先级，系统的接收器排在前面。1.9 改为 `IntentFilter.priority = 100`（`GlassKeyMap.RECEIVER_PRIORITY`，与 Rokid 官方示例一致）。若仍被唤起，可尝试 `IntentFilter.SYSTEM_HIGH_PRIORITY`（1000）；若系统发出的是非有序广播，应用层无法拦截，需另行讨论方案。
2. **视差标尺的刻度是否与真实距离对应**。标定方法：找一个与周围明暗差别明显的小目标（如浅色墙上的深色开关面板），在 0.5 米和 1 米处把目标放到对应刻度上测光，与直接对着目标测得的结果比较。先调左右偏移，再调上下偏移。另外，官方标称对角视场角 30°；若真机上刻度整体偏短，可把两个半视角常量调小。
3. 点测区域（1/10）在真机上的实际测光结果是否符合预期。
4. 双指滑动调节时，光标是否会跟着移动。
5. 单指双击在各个界面下是否都能退出应用。
6. 发布版在眼镜上是否以竖屏显示、文字方向正确。
7. 新图标在眼镜的应用列表里是否清晰。
8. 测光读数的准确性：眼镜相机没有公开的曝光标定参数，绝对精度依赖用户校准。

## 8. 1.9 尚未完成的发布步骤

代码已在本地提交，但还没有推送和发布。发布前请：

1. 在眼镜上验证第 7 节第 1、2 项，按需调整 `ParallaxScale` 的常量。
2. 确认第三种测光方式的芯片文字（目前是「无框」）。
3. 执行 `.\gradlew.bat :app:assembleRelease`，推送提交，打标签 `v1.9`，用 `gh release create` 上传安装包。

## 9. 给接手者的提醒

- 先阅读 `README.md`，其中的「界面与交互」「信号与识别」「测光算法」三节与代码保持同步。
- 触摸板信号的依据是 Rokid 官方文档《按键与佩戴和折叠》，信号表已整理在 `GlassKeyMap.kt` 的注释中。广播优先级和 `abortBroadcast()` 的用法见 Rokid 文档站上 YodaOS-Sprite 系列的《按键与侧边触控》和《自启动与按键自定义》。
- 启动应用时界面会先以横屏出现，随即重建为竖屏。界面测试中要等竖屏完成后再查找控件，现有 `MeterUiTest.launchActivity()` 已处理。
- 模拟器上用外部命令发送长按按键（`adb shell input keyevent 183`）不会被系统送达，验证长按请使用界面测试中的 `sendKeyDownUpSync`，或发送广播 `com.android.action.ACTION_AI_START`。一次长按会同时到达按键和广播，600 ms 内只算一次，连续两次测试要间隔 700 ms 以上。
- 上一版 1.7 的源码有备份，位于开发电脑的 `Documents\rokidev-backup\` 中，不在仓库里。
