# 应用专属 Baseline Profile

本模块录制已有课程时的启动、翻周并回本周、打开课程操作界面、进入设置四条路径。普通构建读取已提交的规则，不自动连接设备录制。

当前状态：构建接入和测试代码已完成，尚未进行设备录制，仓库暂时没有本应用生成的 Profile；此时不能宣称正式包已经获得优化。

## 构建关系

- 官方插件和 Macrobenchmark 固定为 1.5.0，ProfileInstaller 为 1.4.1，UI Automator 为 2.4.1。
- 录制目标为 app 的 `perfNonMinifiedBench`，保持非 debuggable，关闭 R8 混淆与裁剪。
- 测试模块的 `perfBenchmarkBench` 使用 `matchingFallbacks = ['bench']`，实际测量 app 原有的 `perfBench`，保留 R8、性能探针和相同的包名配置。app 不启用 `perfBenchmarkBench`，避免测量另一套 BuildConfig 行为。
- 两种 app 目标均为 `com.mutx163.qingyu.profile`；测试模块不提供 prod 渠道，不操作正式包或 `.debug` 包。
- 生成规则保存到 `app/src/main/generated/baselineProfiles/`，由 `prodRelease` 和 `perfBench` 共用。只给 `perfBench` 配置录制模块依赖。

## 测试数据与环境

使用 Android 13 及以上的 ARM64 专用测试设备。沿用 app 的 arm64-only 配置，首版不配置 x86 模拟器。出包、安装和设备操作遵循仓库 `AGENTS.md` 的授权与分工。

1. 安装 `.profile` 测试包，在该包内完成隐私、欢迎和外观引导，确认进入首页。
2. 通过现有备份恢复入口导入 `fixtures/timetable.json`。它由 `TimetableSnapshotBridge.buildSnapshotBytes` 导出，并经 `BackupFileReadLogic.read` 验证校验和；一个档案、20 周、每天 12 节，周一至周五各 6 门、共 30 门合成课程，没有账号或个人资料。
3. 将开学日调整为“本周周一往前 4 周”，使自然周为第 5 周，并回到本周。备份原始开学日为 2026-11-30，跨周后应重新调整；不要修改设备时钟。
4. 使用简体中文和周视图，保持周一第一节的 `BP 01` 在可见区域；顶部周次显示 `5 周`。语言固定是为了让真实可见文本成为操作定位条件。
5. 顶部更多菜单保留“课表设置”入口；在测试包内关闭可选网络功能、自动更新检查和提醒，并提前处理更新弹窗。记录这些测试包设置的原值，结束后恢复，或保留该包作为专用测试环境。
6. 保持两组主题、刷新率、系统动画和性能探针配置一致，设备温度稳定；不要在准备期间临时修改系统显示或动画设置。

数据导入与环境准备发生在录制、计时之前。UI 预期不满足会超时报错，不会自动接受隐私、改设置或把空课表当作成功。四条路径共用 `ProfileJourneys.kt`，正常操作结束回到第 5 周。录制规则不依赖屏幕绝对坐标。

## 无设备的检查

在仓库根目录执行：

```powershell
pwsh -File scripts/safe-gradle.ps1 :baselineprofile:compilePerfNonMinifiedBenchKotlin :baselineprofile:compilePerfBenchmarkBenchKotlin
pwsh -File scripts/safe-gradle.ps1 :app:generateBaselineProfile --dry-run
pwsh -File scripts/safe-gradle.ps1 :baselineprofile:connectedPerfBenchmarkBenchAndroidTest --dry-run
pwsh -File scripts/safe-gradle.ps1 :app:assembleProdRelease --dry-run
```

空跑只核对任务依赖，不会生成、安装 APK 或驱动设备。最后一条的任务图应没有 connected test 或 collect baseline profile 任务；测量任务图中 app 目标应是 `perfBench`。本模块编译通过不代表应用整包编译或实际操作已验。

## 设备录制

以下是真实构建、安装并自动操作设备的任务，由用户按仓库规则执行；Agent 只有在设备和动作范围获得明确授权后才协作执行。运行时只连接指定测试设备。

```powershell
pwsh -File scripts/safe-gradle.ps1 :app:generateBaselineProfile
```

它运行 `BaselineProfileGenerator`，自动为独立测试包采集规则。`startup()` 使用 `includeInStartupProfile = true`；其余操作只加入 Baseline Profile，避免将设置等操作代码全部列入启动布局优化。

生成后检查并提交：

- `android/app/src/main/generated/baselineProfiles/baseline-prof.txt`
- `android/app/src/main/generated/baselineProfiles/startup-prof.txt`

规则应非空，包含未混淆的应用启动、课表或导航代码。不手写规则、不只筛应用包名而丢弃真实依赖路径。

用户完成 `perfBench` 与 `prodRelease` 出包后，检查 APK 内非空的 `assets/dexopt/baseline.prof` 和构建合并记录。仅看到依赖库自带的 Profile，不能证明本应用规则已被消费。

## 收益测量

规则生成并重新出包后，再核对测试数据仍在第 5 周。录制和测量目标使用相同签名，避免通过卸载处理签名问题而丢失测试数据。

```powershell
pwsh -File scripts/safe-gradle.ps1 :baselineprofile:connectedPerfBenchmarkBenchAndroidTest
```

测试会设置目标包的 ART 编译状态。每个场景分别运行 `CompilationMode.None()` 与 `CompilationMode.Partial(BaselineProfileMode.Require, warmupIterations = 0)`，每组 10 次；规则缺失或应用失败时必须报错，不用预热替代。测试结束后的编译状态不代表普通安装初态。

- 启动：`StartupMode.COLD` 与 `StartupTimingMetric`，另等待课程和周次可见，避免只启动到空壳。
- 三条交互：`FrameTimingMetric`，启动与定位放在准备段；操作和返回包含在测量段。
- 现有 `firstFrameCommitted`、`timetableInteractive` 可辅助定位启动阶段；项目未接入 `reportFullyDrawn`，不将这些记录写成系统 TTFD。

产物位于仓库根 `build/baselineprofile/outputs/` 下的 connected test 报告和 additional output；以本次 Gradle 输出列出的具体路径为准。保留原始 benchmark JSON 与 trace，报告设备、版本、测试包 SHA-256、启动中位数、帧耗时 P95、超出帧预算情况和异常迭代。出现异常、疑似回退或差异接近噪声时，只补测受影响场景。

同一 APK 的编译模式对比用于判断 Baseline Profile 的编译收益，不能单独证明 Startup Profile 的 DEX 布局收益。只有稳定改善且其他场景没有超出波动范围的回退，才将方案标为性能验收通过。

## 维护

启动或主要导航路径发生明显变化时重新录制；普通版本构建继续消费已提交规则。首版不增加 CI 设备录制任务。设备阶段未完成时，交付注明“代码接入完成，Profile 未生成、性能未验”。
