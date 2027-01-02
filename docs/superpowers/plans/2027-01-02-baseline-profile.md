# Baseline Profile 接入计划

> **实施说明：** 使用 executing-plans 技能在当前会话逐项执行。代码与构建配置已接入；设备录制、产物校验和收益测量尚未执行。

**Goal:** 为已有课表时冷启动、翻周并回本周、打开课程操作界面、进入设置四条路径生成应用专属 Baseline Profile，并测量实际收益。

**Architecture:** 新增独立的 `:baselineprofile` Android 测试模块，以独立包名 `.profile` 的专用变体录制，生成文本规则供正式版与性能包消费。录制使用未混淆变体，测量使用开启 R8 的 `perfBench`；普通构建只读取已经提交的规则，不连接设备重新录制。

**Tech Stack:** 现有 AGP 9.5.3、Gradle 9.8.2、Kotlin 2.5.0、Compose 与 miuix；新增 AndroidX Baseline Profile Gradle Plugin、ProfileInstaller、Macrobenchmark 与 UI Automator。插件及依赖版本在第一个任务中按官方兼容说明锁定，不将本计划视为版本兼容性验证。

**Spec:** 本会话确认的四条场景及仓库 `AGENTS.md`、`docs/reference/testing-policy.md`。核对基线为 `485be3278`，共享工作区存在其他在途改动。

## 实施状态（2027-01-02）

- [x] 接入官方插件 1.5.0、ProfileInstaller 1.4.1、Macrobenchmark 1.5.0 与 UI Automator 2.4.1。
- [x] 测试模块的录制、测量 Kotlin 编译通过；生成、测量和正式版打包任务空跑通过。
- [x] 实际变体配置确认 `prodRelease`、`perfBench` 共读 main 下生成规则目录；录制目标关闭混淆，性能包保留 R8，两者使用独立 `.profile` 包名和同一 release 签名。
- [x] 四条路径和两种编译模式的测量用例已实现。合成备份由真实导出器生成并被读取器验证；复用同步域检查共 410 项通过。
- [x] timetable 样式检查待修 0、过期 0，CJK 棘轮检查通过。
- [ ] 设备内准备数据，实际走通四条路径并生成 Profile。
- [ ] 用户出包后核对安装包中的应用专属规则，完成性能对比。

实施调整：测量模块以 build type fallback 指向原有 `perfBench`，app 不放行插件合成的 `perfBenchmarkBench`，确保测量保留原有性能探针行为。周视图 Pager 补了一个不可见测试标识，避免用屏幕坐标猜测翻周区域。合成备份通过临时 JVM 用例调用现有导出与读取器生成，不依赖尚未授权的设备导出；临时用例不入库。同步域原有 L0 入口缺少 AI 类型依赖，本次通过 ExtraSources 补入所需真实源码后验证，未修改该入口。收尾在当前会话自行复核，未启动额外评审会话。完整准备和运行命令见 `android/baselineprofile/README.md`。

## 全局约束

- 保持正式包名 `com.mutx163.qingyu`，录制和测量仅安装 `com.mutx163.qingyu.profile`；不开放同正式版包名的录制、测量入口。
- 保持现有 `minSdk = 33`、arm64-only、正式版 R8 和资源裁剪配置。首版使用 Android 13 及以上的 ARM64 专用测试设备，不引入 x86 构建配置。
- Gradle 操作通过 `scripts/safe-gradle.ps1` 排队；全局编译、出包和设备操作按仓库权限分工执行。录制任务也会构建、安装和驱动应用，不作为普通只读检查执行。
- 出包和安装由用户操作；自动录制、自动点击和编译状态重置须在执行前获得对应设备的明确授权。
- 本次不改页面外观、导航、存储或启动任务调度，不增加面向用户的功能入口。优先使用已有可访问文本和语义定位控件。
- 不自动创建分支或 worktree，不覆盖其他会话改动，不新增只检查源码写法的测试。

## 文件与规模

| 路径 | 责任 | 预计手写改动 |
| --- | --- | --- |
| `android/settings.gradle` | 注册官方插件与 `:baselineprofile` 模块 | 5–10 行 |
| `android/app/build.gradle` | 消费 Profile、ProfileInstaller、精确放行专用变体、配置独立生成 | 35–65 行 |
| `android/baselineprofile/build.gradle` | 测试模块、perf 渠道匹配、依赖与设备配置 | 55–85 行 |
| `android/baselineprofile/src/main/AndroidManifest.xml` | 测试模块的最小清单 | 3–8 行 |
| `android/baselineprofile/src/main/kotlin/com/mutx163/qingyu/baselineprofile/ProfileJourneys.kt` | 四条真实 UI 操作，供录制与测量复用 | 70–110 行 |
| `android/baselineprofile/src/main/kotlin/com/mutx163/qingyu/baselineprofile/BaselineProfileGenerator.kt` | 启动与交互分别录制 | 30–50 行 |
| `android/baselineprofile/src/main/kotlin/com/mutx163/qingyu/baselineprofile/StartupAndNavigationBenchmark.kt` | 两种编译模式的启动与帧耗时对比 | 80–120 行 |
| `android/baselineprofile/fixtures/timetable.json` | 经现有备份导出流程生成的合成课表 | 数据文件，不计代码行数 |
| `android/baselineprofile/README.md` | 数据准备、准确任务名、用户执行命令与结果解读 | 约 50–80 行说明 |

预计修改 2 个现有构建文件、新增 7 个文件，手写配置及 Kotlin 合计约 280–450 行；另有本计划和机器生成的规则。规则预计位于 `android/app/src/main/generated/baselineProfiles/baseline-prof.txt` 与 `startup-prof.txt`，不手工编写或承诺生成行数。

默认不修改生产 UI；若实测发现已有语义无法稳定定位，只给对应控件补最小测试标识并说明文件和增量，不以坐标点击绕过。

## 重点核对

- 变体白名单不能误关插件生成的 perf 专用变体，也不能放开 prod 同包名录制变体。
- 生成规则必须可供 `prodRelease` 和 `perfBench` 使用，不能只生成在 perf 私有目录而正式版未消费。
- 首启隐私、欢迎引导、空课表和更新弹窗不能被误当作课表启动终点。
- 对比必须使用同一安装包、课程数据、设备和探针设置；录制或导入耗时不能混入被测场景。
- Profile 缺失或未应用时，要求明确失败，不能悄悄改用预热结果宣称优化有效。

## 任务一：接通官方生成与消费配置

**文件：** 修改两个 Gradle 文件；新增测试模块 Gradle 与清单。

**输入：** 当前 perf 渠道与 bench 构建类型、正式版 R8 配置、精确变体白名单。
**输出：** 一个仅面向 `.profile` 包的录制目标，以及能够读取同一份规则的 `perfBench`、`prodRelease`。

- [ ] 按官方说明核对并锁定 Baseline Profile 插件、Macrobenchmark、UI Automator 和 ProfileInstaller 的兼容版本，不升级现有工具链来迁就模板。
- [ ] 让插件为 perf 的 bench 目标生成未混淆录制变体；保留 `perfBench` 原有 R8 配置作为测量目标。按任务列表核实实际派生名称，只精确放行所需变体。
- [ ] 在 app 侧保存生成规则到源码，关闭构建时自动录制，并将规则合入 main，使正式版与性能包共同消费。录制依赖仅连接 perf 目标，普通 dev 构建不要求设备。
- [ ] 完成配置后，在获准的 Gradle 检查范围内运行 `pwsh -File scripts/safe-gradle.ps1 :app:tasks --all :baselineprofile:tasks --all`；核对生成任务、测量任务、实际包名与任务依赖。将准确命令写入 README，不照搬其他项目的任务名称。
- [ ] 使用准确的生成任务做 `--dry-run`，确认任务图不包含 prod 的录制或安装；对正式版打包任务做 `--dry-run`，确认普通打包不会触发连接设备与录制。

**验收：** 原有五种变体继续可用；新增任务只操作独立测试包；普通构建无设备依赖。配置检查通过只代表生成与消费关系成立。

## 任务二：固定数据与四条操作路径

**文件：** 新增 `ProfileJourneys.kt`、合成课表备份与 README 的准备部分。

**输入：** 现有备份导入、首次引导、课表和设置入口。
**输出：** `MacrobenchmarkScope` 扩展函数 `launchTimetable()`、`switchWeeksAndReturn()`、`openCourseAndReturn()`、`openSettingsAndReturn()`，均返回 `Unit`；录制和测量调用同一实现。

- [ ] 用现有备份导出流程生成一份合成数据：一个档案、20 周、每日 12 节，周一至周五各 6 门课，每门占 2 节，覆盖全部教学周；不含账号、真实个人资料和网络服务凭据。
- [ ] 在被授权的独立测试包内，通过已有入口完成隐私与引导、导入备份，再将开学日调整为本周周一前 4 周，使当前处于第 5 周。两组使用相同语言与主题，沿用并记录设备当前刷新率和系统动画设置；关闭测试包内可选网络功能和提醒，在 README 记录原值及恢复办法。
- [ ] `launchTimetable()` 从桌面入口启动，等待预期课程卡与课表操作控件出现。遇到引导或空课表时结束并报告准备条件未满足，不跳过后继续计时。
- [ ] `switchWeeksAndReturn()` 翻到下一周，再通过原入口回本周，并确认周次与课程回到起点。
- [ ] `openCourseAndReturn()` 点合成课的固定名称，确认课程操作界面出现，再返回课表；不执行编辑或删除。
- [ ] `openSettingsAndReturn()` 从正常导航进入设置，确认设置内容出现，再返回课表；不通过深链替代被测导航。
- [ ] 使用 UI Automator 的条件等待和超时失败，不用固定长时间休眠或屏幕绝对坐标。数据准备、弹窗处理和重新定位到本周都放在计时与录制范围外。

**验收：** 四条路径各走通一次，重复运行返回相同起点；日期变化时按准备说明更新测试学期日期，不修改设备时钟。现有超级岛测试课主要服务时段与提醒，不直接当作工作日密集课表样本。

## 任务三：录制并验证规则进入安装包

**文件：** 新增 `BaselineProfileGenerator.kt`；生成两份规则；补全 README。

**输入：** 任务一的录制目标与任务二的四个扩展函数。
**输出：** 能被 R8 转换并随正式安装包交付的应用专属规则。

- [ ] 用 `BaselineProfileRule.collect` 分开录制两类路径：仅冷启动进入课表的用例设置 `includeInStartupProfile = true`；翻周、打开课程、进入设置的用例保留默认 false，避免把所有交互都塞进启动布局优化。
- [ ] 仅在用户指定的 ARM64 测试设备上执行准确的录制任务。事先说明任务会构建、安装、启动和自动点击测试包，由用户按仓库规则执行，或仅在明确授权的范围内协作。
- [ ] 检查生成规则非空，录制源规则类名未混淆，并包含本应用启动、课表或导航相关代码；保留实际依赖库规则，不人为只筛选应用包名。
- [ ] 用户完成 bench 与 release 出包后，检查 APK 中存在非空的 `assets/dexopt/baseline.prof`；核对构建合并与转换结果，确认两种目标都消费了应用专属规则。仅看到某个依赖库自带的 Profile 不算本任务通过。
- [ ] 提交文本规则与对应录制代码，不提交 APK、设备 trace 或测试设备私有文件。

**验收：** 生成、合并和 R8 转换关系明确，bench 与正式产物携带规则；实际应用效果由下一任务确认。

## 任务四：对比收益并交付

**文件：** 新增 `StartupAndNavigationBenchmark.kt`，补全 README 的命令与测量口径。

**输入：** 同一份携带规则的 `perfBench` APK、固定课表和四条真实操作路径。
**输出：** 两种编译状态下的启动、帧耗时原始数据与明确的收益结论。

- [ ] 对比 `CompilationMode.None()` 与 `CompilationMode.Partial(BaselineProfileMode.Require, warmupIterations = 0)`，每种模式起步运行 10 次；Profile 无法安装或应用时直接失败。两组使用同一 APK，以隔离 Baseline Profile 的编译收益。
- [ ] 冷启动采用 `StartupMode.COLD` 与 `StartupTimingMetric`；以课表课程与操作控件出现作为场景完成条件。现有 `firstFrameCommitted` 和 `timetableInteractive` 分段仅作辅助诊断，不冒充系统 TTFD。
- [ ] 另外三条操作使用 `FrameTimingMetric`，启动和场景定位放在测量准备段；记录帧耗时和超出帧预算情况。当前没有接入 `reportFullyDrawn`，首版不为获取 TTFD 扩展生产启动逻辑。
- [ ] 两组固定设备温度条件、课程数据、网络功能、刷新率和性能探针配置。报告启动中位数、帧耗时 P95、原始报告位置与异常迭代；出现异常、疑似回退或差异接近噪声时只补测受影响场景。
- [ ] 区分收益边界：同一 APK 的编译模式对比不能单独证明 Startup Profile 的 DEX 布局收益。首版不据此宣称整个方案的全部增益，也不以模拟器数据代表实际手机性能。
- [ ] 若有稳定收益且其他路径没有超出波动范围的回退，保留规则；若收益落在噪声内，如实报告并暂不宣传提速，不扩大场景或顺手重构。
- [ ] 只对本任务改动执行必要的编译与现有检查；有获准全局验证时复用其结果，不额外堆叠源码守卫或业务单测。独立提交中文说明，注明设备实测是否完成。

**验收：** 同时交付“规则确实进入并被使用”的证据和“实际收益”的证据。设备阶段未执行时标为代码接入完成、性能未验，不将整项任务标为已验收。

## 本计划的实施边界

代码实施范围已获本会话用户确认。设备录制、出包与全局验证分别遵循已有权限要求。日常构建不新增设备依赖，CI 首版不增加自动设备录制任务。

参考：[生成与构建配置](https://developer.android.com/topic/performance/baselineprofiles/configure-baselineprofiles)、[录制规则 API](https://developer.android.com/reference/kotlin/androidx/benchmark/macro/junit4/BaselineProfileRule)、[官方对比示例](https://developer.android.com/codelabs/android-baseline-profiles-improve)。
