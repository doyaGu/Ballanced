# Ballanced Android 开发版

面向 Android 10 及以上、ARM64 和 Vulkan 1.1。应用层负责游戏入口、资源检查、桌面脚本兼容、触摸布局和存档位置。[NeMo2 Android](../Source/NeMo2/android/README.md) 提供通用运行时、SDK、示例和独立播放器。两者可分别开发和测试。

## 安装和使用

安装 `org.ballanced.app-debug.apk`，首次启动选择自己的游戏目录或 ZIP。APK、SDK 和自动化测试不附带游戏资源。目录可以有外层包装，但只能包含一个 base.cmo。请导入完整安装目录内的资源，保留其相对路径。

- 根目录应含 base.cmo、Database.tdb、Textures、Sounds、Text 和 3D Entities。
- 需要 Text 下的 Tutorial1.txt 至 Tutorial5.txt，以及 3D Entities 下的 Menu.nmo、MenuLevel.nmo、Levelinit.nmo 和 Level 目录。
- Level 下应有 Level_01.NMO 至 Level_12.NMO。对已识别的 v8 Levelinit 数据，检查是否引用 Level_13.NMO。如果引用但文件不存在，导入会中止。其他版本按实际文件判断。删除 13 关版本中的单个地图文件不会把它转换成 12 关版本。
- 使用系统选择器导入，复制到应用私有目录。重导时复用 `files/saves/main`。数据库先读本机存档，首次没有存档时再读导入的数据库。写失败时保留旧文件。卸载或清除应用数据会同时移除本机进度。
- 进入后台、Surface 更换或配置变化引起 Activity 重建时，只要进程仍在，就保留同一原生会话。系统回收进程后从最近任务返回，会校验项目版本并重新打开原入口，使用项目现有存档。此时未落盘的关卡现场会丢失。
- 可直接触摸菜单。默认使用八向摇杆，左上角切换为八个方向键并记住选择。右侧提供确认、跳过、暂停、转向和按住俯视。录名支持 A–Z、数字和空格。系统返回键回到项目选择。
- 录名复用引擎提供的系统编辑框。窗口失焦会清理按键和触点。Android 音频焦点由引擎统一申请，进入后台时释放。暂停时保留 SDL 播放流和脚本对单个声音设置的状态。

## 在仓库根目录构建

先按 [引擎说明](../Source/NeMo2/android/README.md) 配置 JDK 21、Python 3.11、CMake、Ninja 和 Android SDK。请确保全部子模块已经检出。构建使用已检出的 NeMo2 及 Player 源码。保存或迁移改动时需要同时保留子模块内的修改。

~~~powershell
python Source/NeMo2/android/tests/check.py --out build/arm64/tests --consumer android
python Source/NeMo2/android/build.py --out build/arm64 --app Source/NeMo2/android/sample --app Source/NeMo2/android/player --app android/app
~~~

输出在 `build/arm64`。除引擎的 AAR、双视图示例和 Player 外，会生成 `org.ballanced.app-debug.apk`。只构建游戏时保留最后一项 `--app android/app` 即可。没有网络时使用引擎文档中的 SDL 压缩包和字体目录参数。

原生依赖构建完成后，可用 Android Studio 或 Gradle 9.3.0 构建。下面的参数将应用作为可选消费方加入通用工程。使用本机安装的 Gradle，无需修改引擎的 settings.gradle。

~~~powershell
gradle -p Source/NeMo2/android --project-cache-dir "$PWD/build/arm64/gradle-cache" "-PnemoOut=$PWD/build/arm64" "-Pconsumer=$PWD/android/app" "-PconsumerPackage=org.ballanced.app" assembleDebug
~~~

本次本地使用 CMake 4.1、Ninja 1.12、NDK 28.0.12674087、Build Tools 36.0.0、SDL 3.4.22、AGP 9.0.0。Gradle 离线复验额外传入 `--offline --no-daemon "-Pandroid.builtInKotlin=false" "-Pandroid.aapt2FromMavenOverride=$env:ANDROID_HOME/build-tools/36.0.0/aapt2.exe"`。这两个构建入口的调试包可能使用不同签名。

## 验证范围

### Pixel 9 真机

Android 17（API 37），原生 ARM64，4 KB 页，Mali-G715，Vulkan，2424 × 1080，120 Hz。设备不支持 `shaderClipDistance`。SDL 默认设备创建失败后，光栅器重试并将用户裁剪平面上限设为 0。依赖用户裁剪平面的场景仍需支持该能力的设备。

- 游戏从 ZIP 导入本地资源，进入第 1 关。八向摇杆和方向键都能驱动木球。游戏中切后台一次、暂停菜单中切后台两次，返回后进程和引擎会话不变，背景颜色与暂停状态保留。第三次恢复时有两次 `dequeueBuffer` 告警，随后继续绘制。
- 用 Player 从目录导入两个模型，再从 ZIP 打开嵌套的关卡模型。第 1 关模型旋转前后均绘制 33,705 个三角形，未报告资源缺失。只有隐藏网格的模型显示提示，保留原始可见性。
- 插件冲突、回滚、重试与项目路径检查通过。双视图示例的两个检查点在新进程中分别恢复。
- 第 1 关恢复后用 SurfaceFlinger 采集 8 组短样本。仅统计各组内的 496 个呈现间隔，中位数 8.34 ms，P95 为 8.40 ms，最大 25.05 ms。该时点进程 PSS 约 426 MiB。

#### 持续运行和前后台切换

- 修复前，第 1 关持续运行约 10 分钟，直到系统自动锁屏。同一会话推进约 69,600 帧，没有记录到取图告警。每 30 秒采样一次，20 组样本内共 1,240 个呈现间隔，中位数 8.34 ms，P95 为 8.50 ms。进程 PSS 中位数 498 MiB，峰值采样 503 MiB。锁屏后降到约 166 MiB，解锁后原进程从第 72,001 帧继续。
- 原包连续 12 次切换未触发告警。记录 Vulkan 返回值的诊断包又完成 13 次游戏切换，双视图样例在第 8 次恢复时复现。零等待取图在 79 微秒内返回 `VK_NOT_READY`，约 9 ms 后重新取得图像，期间没有创建新交换链。短时连续绘制也能触发同一告警。
- SDL 在没有取得图像时会将输出宽高置零。光栅器保留上次有效尺寸，避免下次成功时重复报告相同尺寸。排查卡死时应同时核对返回码、帧推进和实际呈现，不能只用尺寸日志判断交换链重建。
- 修复后，第 1 关在同一会话连续运行 15 分钟，帧计数从 2,401 增至 108,901。31 组定时样本内共 1,919 个呈现间隔，中位数 8.34 ms，P95 为 8.41 ms。仍有 23 条取图告警，按告警时间额外采集的窗口中最长呈现间隔为 58.36 ms。未发现崩溃、ANR 或设备丢失。
- 接着在暂停菜单连续切换 12 轮，每次都保留进程、会话和暂停状态。每个新窗口从绑定到首次取得图像耗时 1.72 至 2.12 秒，SurfaceFlinger 均确认后续呈现。第 9 轮恢复后记录到 5 条取图告警。
- 长测进程 PSS 中位数 496 MiB，采样峰值 500 MiB。图形内存从约 274 MiB 升到 338 MiB 后持平，12 轮切换时约 251 MiB。最终退到后台，同一进程 PSS 约 150 MiB。
- 测帧时间时应将内存采样分开。第 1 关交替做了 20 组对照，空闲组和执行 `dumpsys meminfo` 组的最长呈现间隔分别为 17.00 和 91.71 ms，两组均未记录到取图告警。
- 双视图示例在 Pixel 9 和 API 35 模拟器上分别通过 `sample_smoke.py --serial <serial> --resume-cycles 20`。每次返回后，两个视图均在原进程的新 Surface 上取得图像并推进帧计数。随后在新进程中恢复各自的检查点。

### 模拟器和桌面回归

模拟器为 API 35 的 x86_64 环境，使用 ARM64 转译和宿主 GPU。

| 项目 | 本地结果 |
| --- | --- |
| 引擎和应用构建 | CLI 与 Gradle 各构建三个调试包。核对清单中的 35 个运行库、16 KB 对齐和 CLI 签名。AAR 解包后可单独编译示例和游戏接入库 |
| 双视图 | 观察到两个独立视角、触控、单窗暂停、解绑和重绑。源码和 SDK 两种示例均通过首帧、后台写入和重启恢复自动检查 |
| 独立 Player | ZIP 导入单个 NMO，按包围盒取景，静止时停止调度。独立模型缺少贴图，不能验证最终材质外观。CMO 可查看行为层级、沿连线跳转、设置执行次数断点、查看处理耗时及绘制计数 |
| 输入与音频 | 双视图示例通过系统编辑框提交中文和表情，从原生相机名确认消息隔离。音频焦点的申请、后台释放与返回后重新申请已在模拟器验证。JVM 测试覆盖双视图共享、临时中断、永久丢失、拒绝及过期回调。尚未验证扬声器实际输出 |
| 资源和操控测试 | JVM 测试覆盖目录、ZIP、大小写、中文、容量限制、回滚、快照写入中断和校验、12 与 13 关列表及两套八向布局 |
| 游戏 | 完整 13 关 ZIP 可进入菜单，分别试跑第 1 关木球和第 13 关石球，验证旋转菜单拾取、触控移动和前后台切换。经系统目录选择器复现缺第 13 关的混合资源，补充了切换前拒绝的检查 |
| 插件注册 | 复用 CK2 原生插件注册、行为版本选择和关闭流程。独立测试包覆盖 AVIReader、静态组件 GUID 冲突和同进程重试 |
| Player 项目运行 | 从本地 ZIP 载入 base.cmo，未预填 Language 即可进入菜单，触控选关后相机切到 InGameCam。菜单和第 1 关内转屏后原会话继续运行。调试菜单执行步入、步过、步出后能恢复推进 |
| Windows | 专用 Win32 Release 测试构建通过 NeMo2RuntimeManifest、NeMo2Subproject、NeMo2StageInstall 和 CKBehaviorSchedulerEdgeRegressionTest |
| Activity 重建 | 示例旋转屏幕后两个原生会话继续使用各自的世界。Player 和第 1 关运行时调整系统字号，确认会话保留、窗口重建，游戏从原帧继续，触控仍生效 |
| 系统回收进程 | 使用 am kill 结束后台进程，从最近任务回到示例，恢复两个视角和各自暂停状态。Player 重新打开同一中文路径入口，静态模型按需绘制 |
| 原生快照实验 | Win32 静态构建通过 CKBehaviorSchedulerEdgeRegressionTest 和 physics_rt_regression_tests。测试在新的上下文重建相同初始场景，对照随机数、计时、消息、延迟连线、弹簧约束、冲量、位置、速度和一次性延迟接触输出 |

### 发布前仍需完成

1. 用原生 12 关发行版和完整 13 关版各自走通目录、ZIP、逐关通关、解锁、成绩、录名、重导和重启，检查本机进度。
2. 验证断点下的双实例时钟和音频、第三方输入法组合选词，补全表达式断点和行为图可视化。
3. 在 Android 10、16 KB 页环境及其他移动 GPU 上复测，检查长时帧耗时、内存、音频中断和恢复时的交换链超时。Windows 已跑固定功能管线、SDL_gpu 核心像素、裁剪和管线缓存测试，云端 CI、完整桌面回归和全量物理回归仍待验证。

跨进程快照为可选能力。当前定期和事件检查点仅用于主动提供接口的自定义场景。完整关卡中动态对象、数据库与插件私有状态的跨进程恢复仍属实验范围。详见[引擎恢复路径](../Source/NeMo2/android/README.md)。
