# Compose 迁移 · 唯一进度账（2026-11-03）

> **本文件是迁移期唯一的进度来源。** 代码与 git 提交是事实源，本文件只是索引与待办；
> 两者冲突时以代码和提交为准，并回头改这里。
>
> 原五份进度/任务文档（派工大表、Phase 3 页面台账、剩余页任务清单、现状交接、全仓体检）
> 已于 2026-11-03 合并至此，各自顶部只留一句「已合并」。它们以后只作规格或历史记录，
> **状态列不再更新**。
>
> **2026-11-11 校准**（依据代码与提交，未改任何代码）：核销 R02 / R06 / R09 / R13 / R14 五条已失真待办；
> 页面 `.kt` 计数、认领区份数与「进行中」份数按实测改写。逐条证据见文末「变更记录」。

---

## 一、口径（三个数字别混用）

| 指标 | 当前值 | 定义与出处 |
|---|---|---|
| 壳路由目录 | **88 总 / 87 可进入 / 0 暂不可用 / 1 常驻** | `ShellPageCatalogTest` 实测 `openable=87` / `UNAVAILABLE=0` / `ALWAYS_VISIBLE=1`（2026-11-08 复核，HEAD `7f8395776`）；这是用户点得到的入口数 |
| 页面文件 | **63 个 `*Page.kt` / 190 个 `.kt`** | HEAD `358af4aad`（2026-11-11 校准实测），`composeP1/.../pages/`；只说明代码规模。旧记 186/188 是 `29dbc4ae2` 的快照 |
| Phase 3 页面单元 | **78**（历史口径） | 旧目录 82 − 暂不可用 3 − 常驻 1；只描述 2026-10-27 的搬运完成度，**不是现在的入口数** |
| 剩余页任务 | **39 页 / 12 批**（历史任务） | 2026-10-30 复核时 28 已落地、11 未完成；后续批次均已交付，本清单只作历史 |
| 弹层审核 | **138 条：126 已不成立 / 11 仍成立 / 1 部分成立**（2026-11-11 复核：其中「标题动作贴边」「IME 叠加」2 条已修，实际仍成立 **9** 条，见 R10） | `2026-11-02-compose-dialog-full-audit.md`（2026-11-03 第四批收尾口径） |
| 文案三本账 | **清零** | 超宽、死键、复述三份基线文件已由 `02cb22f39`（去 Flutter 化收尾，2026-11-08 12:53）删除，不是只剩注释头；结论不变，当前无自动文案门禁 |
| 样式例外 | **8 条**（timetable 4 + import 2 + showcase 1 + about 1） | `tool/compose_style_exceptions/<域>.txt`；timetable = 3×R5 数据色 + 1×R2 结构性，import = 2×R2 弹层内局部滚动，showcase = 1×R5，about = 1×R4 页尾免责声明 12sp，均注明原因；`-Domain all` 实测待修 0 / 过期 0（2026-11-10 复核） |

> 旧文档里的 82 / 78 / 87 / 88 / 165 都是不同日期、不同口径的快照。引用前先看上表，
> 不要把历史页面单元数当成今天可进入的路由数。

---

## 二、四道门（最后一次可考结果）

| 门 | 结果 | 证据 | 是否过期 |
|---|---|---|---|
| **L0 模块单测** | 各域随批交付时绿；`pages/timetable` 的跨域引用已由 `4517d938`（材质契约下沉 `core/`）治理 | 提交 `4517d938`（2026-11-03）；本域 L0 需复跑取证 | 需复跑 |
| **L1 编译** | **通过**（clean HEAD `ab6cfeaaf`）：`scripts/safe-gradle.ps1 :app:compileDevDebugKotlin` | **最近一次 L1 = `ab6cfeaaf`（2026-12-03 16:47）**：`CLEAN-BEFORE`，HEAD before/after 一致，仅 `?? .botharness/`，归档 `.agents/diag/auto-20261203-164729-ab6cfeaaf.log`（同日先行 `--rerun-tasks` / 全量编测源为 `d9fcd6d7d`，`auto-20261203-163529-d9fcd6d7d.log`，两 commit 间仅 `docs/`/`site/` 同步无源码差异）。此前历史里程碑：`c966484bd`（2026-11-16 22:09，`--rerun-tasks`，`BUILD SUCCESSFUL in 1m 41s`，`auto-20261116-220914-c966484bd.log`）、阶段 4 最终全量 `f13367104`（2026-11-15，`BUILD SUCCESSFUL in 2m 10s`，15/15 tasks，`auto-20261115-140641-f13367104.log`）。 | 当次有效（仅本笔账本提交无源码/测试改动） |
| **L2 全量单测** | **8267 例 / 0 失败 / 0 错误 / 0 跳过**（`dev` 与 `prod` 双全量，干净 HEAD `ab6cfeaaf`） | **最近一次可信双绿 = `ab6cfeaaf`（2026-12-03 16:47–16:50）**：`CLEAN-BEFORE`（无已跟踪改动，仅 `?? .botharness/`），HEAD before/after 一致；`dev` 与 `prod` 各自清空 `build/app/test-results/<变体>` 后全量执行，均 **`8267 tests, 0 failures, 0 errors, 0 skipped`（XML 793）**，归档 `.agents/diag/20261203-164740-ab6cfeaaf-testDevDebugUnitTest/summary.txt`（日志 `auto-20261203-164740-ab6cfeaaf.log`）与 `.agents/diag/20261203-164858-ab6cfeaaf-testProdDebugUnitTest/summary.txt`（日志 `auto-20261203-164858-ab6cfeaaf.log`）。同日稍早在 `d9fcd6d7d` 上亦跑过 `--rerun-tasks`（`dev` `BUILD SUCCESSFUL in 5m 22s` / `prod` `BUILD SUCCESSFUL in 3m 54s`），因跑期间机器人并发改动 `docs/donors.json` 并合入 `origin/main` 被闸门 `RESULT-WITHHELD`，不作最终归档。相对 `1f1ebee65`（8265 例，`.agents/diag/20261203-004535-1f1ebee65-testDevDebugUnitTest/summary.txt`）净 +2 例，来自 `660d65b` 新增 `AppLogStoreTest` 1 例 + `FirstRunPrivacyWiringGuardTest` 1 例。历史里程碑：`c966484bd` dev 8251 例（`20261116-222146-c966484bd-testDevDebugUnitTest`）、`3673ff970` dev/prod 双 8173 例（2026-11-13）、`f13367104` 8208 例（2026-11-15）。 | 当次有效（仅本笔账本提交无源码/测试改动） |
| **L4 真机逐页对照** | **0 页** | 仓库内无任何真机截图/录屏/回填记录 | 仍归用户 |

**未推快照（2026-11-17 13:52 实测）**：`git rev-list --count origin/main..HEAD` = **21**、`HEAD..origin/main` = **5**（HEAD `e9d5e4af1`；本地 `origin/main` = `4585324bf`，并用 `gh api repos/Mutx163/mikcb/branches/main` 复核远端真实 head 与本地 ref 一致）。**这份快照只能按「时点 + HEAD」读**：同日 13:36 是 16 / 5、13:44 是 17 / 5、13:52 是 21 / 5，半天内多了 4 笔人的提交（`d104ff3f9` 官网 Clarity、`d2a384f08` 站点六语、`9cae46474` 课卡天气行、`e9d5e4af1` 繁中文案）；本笔账本提交会再 +1。历史：2026-11-16 11:53 实测为 126 / 0，11:54 一次 `git fetch` 把 `origin/main` 快进到 `48789d8ea`（父提交即当时 HEAD `1cf831aca`）后复测 0 / 1；此后远端又前进到 `4585324bf`，故「117 / 3」「126 / 0」「0 / 1」三份快照全部作废。**上一版写的「本笔之后冻结：不再提交」已与事实不符**——`c966484bd` 之后仍在提交，所以 L1/L2 的归档覆盖的是 `c966484bd`，不是当前 HEAD。逐笔清单见下方「修复批次验收口径」。

**修复批次验收口径（2026-11-15，Chief 定）**：本批 13 笔全部在链上——`970abd0b3`（天气：坐标比对 + 冷启动重试 + 加载判据）、`130945d84`（玻璃缝 14dp）、`b002f85c9`（课卡三态小圈）、`beb52ef63`（通知/岛标题不硬截）、`3f69990fb`（L0 归档补第 1–4 步）、`8108296b1` / `68f2936d4` / `c2d10a7a4` / `c452128b9`（文案）、`9a9dc5647` / `6a2353edf` / `36cd91160` / `c9cde4718`（设置）。其中 **3 组咬合探针原文与还原 sha256 可核**（玻璃缝 `E4644A3D…`、三态 `C51132F8…`、标题 `4197762F…`），但 **`c2d10a7a4`、`9a9dc5647`、`6a2353edf`、`36cd91160`、`c9cde4718` 没有任何 L0 归档**。**统一按「代码已落地、未在干净树上验证」记，不得写成「已验证」；只有冻结 HEAD 上跑出的 `--rerun-tasks` 全量 L1 + L2 才是最终证据。** 另：`13269ae6d` 已落标题 4 条 + 开关 5 条守卫（2 文件 +216）；它的两份 L0 归档（`l0-live-20261115-224019-c2d10a7a4.log` 197 例、`l0-guide-20261115-224033-c2d10a7a4.log` 70 例）跑时守卫文件仍是未跟踪态，**同样不算提交态证据**。

**L0 归档覆盖边界（2026-11-15 起脚本内置）**：`scripts/test-kotlin-module.ps1` 自写 `.agents/diag/l0-<域|TestDir>-<时间戳>-<HEAD>.log`，覆盖六行头（`# COMMAND` / `# HEAD` / `# STATUS` / `# TIME` / `# JAVA_TOOL_OPTIONS` / `# ARCHIVE`）+ **测试段全量 stdout**（JUnit 原始输出、UTF-8；成功 / 失败 / 提前 `exit` 都由 `finally` 里的 `Stop-Transcript` 收尾，并记 `# EXIT-TIME`）。**已知缺口**：`d8d8ddd4b` 时 `Start-Transcript` 仍在第 5 步（`:682`），第 1–4 步（定位 kotlinc `:217`、依赖 jar、源码收集、测试类解析 `:640-648`）的输出不进归档；下一笔把该块前移到参数校验之后补齐，并以 `git diff` 证明 `android/`、`i18n/` 零差异（届时本行同步更新）。

**2026-11-12 今日检查点**（口径：全量、非过滤；证据取自 `build/app/test-results/<变体>` 的 XML 汇总，逐轮归档在 `.agents/diag/<时间戳>-<HEAD>-<变体>/summary.txt`；目录名与指纹见**附录 A**）

| HEAD | `dev`（`:app:testDevDebugUnitTest`） | `prod`（`:app:testProdDebugUnitTest`） | 判读 |
|---|---|---|---|
| `0cf4eabfb` | 8075 / 0（19:36:43） | 8075 / **1**（19:39:32）→ 复跑 8075 / 0（19:45:10） | **prod 绿成立，但「怎么成立」值得记**：同 HEAD 两次 prod 的**聚合指纹不同**（`2c97ed31…` vs `e6f3f689…`），且前一次的失败**没被继承** ⇒ 19:45 那批 XML 是被重写的、不是复用旧产物，绿可信（检察重判三重互证）。**但当时的闸门还不具备「自证产物归属」的能力**——`RESULT` 靠目录 mtime、无跑前清空、无四行坐标 ⇒ 结论不是靠机制成立、而是靠事后推理成立，成本高得多。**这正是 R20 要解决的事**。19:39 那次红另有根因（工作树被并发改动），见 R20 判例 |
| `b6ba086ff` | 8075 / 0（19:56:51） | 8075 / 0（19:59:14） | **闸门修复后首个可信双绿**（落盘自检 + `TESTS-NOT-RUN` + 跑前清空均已生效） |
| `5de395341` | 8075 / 0（21:54:06） | 8075 / 0（21:58:45） | **可信双绿**（B1+B2 守卫迁移已入，仍在同一闸门下） |

**声明纪律**：agent 只能声明「编译通过」（L1）或「JVM 单测通过」（L2）；不得声明「能跑 / 能装上 / 已验证」。
CI 权威变体是 `:app:testProdDebugUnitTest`（`.github/workflows/ci.yml` 的「Android JVM Tests」任务）；本地快速 L2 用
`:app:testDevDebugUnitTest`。**交付证据必须写明用的是哪一条**，不要都叫「权威」。

**今日未验边界（2026-11-12，写清楚免得被当成已覆盖）**：

1. **真机观感一律未验**：L4 仍 0 页（R01），岛/通知/弹层/小组件在真机上的表现全部没有截图或录屏证据。
2. **`composeP1` 没有单独的 L1 记录**——但它**不是没编**：Compose 页面源码自 2026-10-29 起挂在 `main` 源集
   （`android/app/build.gradle:149-159`，`kotlin.srcDirs += 'src/composeP1/kotlin'`），随
   `:app:compileDevDebugKotlin` 一起编。别写成「composeP1 未编译」，正确说法是「没有按源集分开的 L1 证据」。
3. **CI 里没有 pwsh**：`.github/workflows/` 全量 grep `pwsh` / `powershell` **0 命中**，`scripts/*.ps1` 只在本地跑
   ⇒ CI 的 `testProdDebugUnitTest` 与本地闸门**不是同一套证据机制**（CI 没有 `TESTS-NOT-RUN` / 落盘自检）。
4. **首轮红 / 复跑绿，不能只写「双绿」**：必须能说清绿是**怎么成立**的——要么由闸门自证（跑前清空 + 四行坐标 + 聚合指纹），要么由事后互证（同 HEAD 两次跑的聚合不同、且失败未被继承）。见 §二 `0cf4eabfb` 一列：绿成立，但靠的是后者；这正是 R20 要消灭的成本。

---

## 三、仍要做（按阻塞归属）

### A. 等用户

| # | 事项 | 现状 / 卡点 |
|---|---|---|
| **R01** | **L4 真机逐页对照** | 0 页，是当前最大产品缺口。按 `2026-11-11-l4-device-checklist-dev.md`（`dev` 变体口径，2026-11-11 起取代 `2026-10-27-compose-phase3-l4-checklist.md`；旧册仍写 `.ui` 包名与已删除的 flavor，只作历史）在 `dev` 变体壳里逐页走；必验：相机取景/解码、WebDAV 上传→下载→冲突→恢复两步确认、通知点击落页、键盘不顶按钮、矮屏弹窗不裁切、课卡铃铛与「已设提醒+取消」、宽屏 Rail、弹窗玻璃试点、桌面小组件刷新。**注意**：`dev` 的 applicationId 带 `.debug` 后缀，**不能代替正式包的「覆盖安装后数据一条不丢」**，后者要另用 `prod` 包验。**2026-11-11 补（R09 核销后的真机项）**：通知落页要单独验两条——① 壳在前台/后台时点通知能进 `d3.examList` / `g3.lanEdit`；② **杀进程后点一条新通知**（R09 已知边缘：`PagesShellActivity.kt:217-220` 的 `savedInstanceState == null` 守卫可能吞掉落点），命中即转为代码修复。**另（R18）**：A6「取消提醒」需要一条已存在的单节课提醒作前置，干净包里造不出来——见 R18 |
| **R02** | ~~横屏/平板解锁~~ | ✅ **已解决**（2026-11-11 校准）：`1e8b953b7`（2026-11-08，去 Flutter 化 P4-B）删掉两个壳 Activity 的 `android:screenOrientation="portrait"`；现主清单里该串只剩解释性注释（`android/app/src/main/AndroidManifest.xml:169-172`，写明「两 Activity 不再锁 portrait」与回退方式），四个源集 manifest 无一处属性级方向锁。**残留**：解锁后的连带面（矮屏弹层、返回手势与 Rail 冲突、配置变更重建）属真机项，归 R01 / R17，不再是产品决策 |
| **R03** | **R2：删 Flutter、出正式包** | `lib/**` 已由 `303220db1`（P4-C）整层删除，回退只能走 git 历史；唯一未完成项是 **P2 真出包未由用户执行**（见 `2026-11-07-deflutter-stage2-p4-deletion-order.md:8`）。L4 真机对照与原正式包仍归用户跑 |
| **R23** | **CI 门禁「会拦」已生效（P1，2026-11-13 推送验证）** | **已推送、CI 首次真绿**：当时 main 为 `c1d977da`，run **`43370831324` = success**，含 `✓ Pin crossguard toolchain (pwsh 7 + python 3)` 与 `✓ Android JVM unit tests`（本地 dev/prod 同一 HEAD 也各 8080/762/0 全绿）。⚠ 该推送是**管理员绕过分支保护直推 main**（服务端原文：`Bypassed rule violations for refs/heads/main: - Changes must be made through a pull request.`），**不是走 PR**；后来人别据此认为 main 允许直推。⚠ 仍未验证：① ubuntu 预装 pwsh ⇒ **tarball 安装分支未触发**；② **CNB 容器构建状态未知**（`gh` 只读 GitHub）——而 CNB 那条正是要靠 tarball 安装的路径。原提交信息：`f4e97ef49` 给 `ci.yml` / `android-build.yml` 加了 crossguard 依赖（pwsh 7.4.6 + python3）的钉版安装与版本断言，`Dockerfile` 给 CNB 容器装了 PowerShell 7（层内 `pwsh -v` 自证），`.cnb.yml` 的 `jvm-test-script` 加了缺工具 fail-fast。**边界**：`compose-merge` 还没进 origin，**改动要等一次真实推送才生效**；在那之前「CI 会拦」仍是承诺，不是事实。**验收清单**（推送后看第一屏）见 `.agents/notes/2026-11-12-ci-gatebook-post-push-checklist.md`：GitHub 侧 pin 步骤须打印 `PowerShell 7.x` + `Python 3.1x` 且 `:app:testProdDebugUnitTest` 真执行（非 skipped）；CNB 侧镜像日志须有 `PowerShell 7.4.6` 且自检通过。**失败分型**：pin 步骤的「版本断言 fail」≠「测试红」，前者没有用例名、后者必带 `> Task` 与用例名，别混着归因。**本地只验到**：三份 YAML 可解析、插入位置正确、未新增 `uses:`；`bash -n` 因本机 WSL 包装报 `E_ACCESSDENIED` 未执行——**「配好了」≠「能拦了」**。**11-14 追加**：远端 main 已到 `28e60fd28`（PR #57 并入 `docs/donors.json` + docs 机器人自动更新）；将来从 `compose-merge` 合 main 时该文件会冲突，取 main 版 |

### B. 等 Lead 拍板

| # | 事项 | 现状 / 卡点 |
|---|---|---|
| **R04** | **超级岛展示层 `P3-L`：两个候选都未建（2026-11-14 校准）** | 不是「RemoteViews 还是 Glance 二选一」，而是**两个都还没建**：现为系统标准通知 + `miui.focus.param` 嵌套 JSON（写入 `LiveUpdateService.kt:2728`、结构见 `:1820` 起 `paramV2`、位图 `miui.focus.pics` 在 `:2732-2740`）。核对：岛链路里 `RemoteViews` / `Glance` **0 命中**；`android/*.gradle` 与 `*.toml` 无 glance 依赖；`RemoteViews` 全仓 94 处**全在桌面小部件**（`widget_*.xml` / `*WidgetProvider.kt`）。⇒ 这是「要不要做」的决定，不是「选哪个」。W1 的验收句里没有「岛」，仍需补判据 |
| **R05** | ~~弹层 4 个决策点~~ | ✅ **已落地**（2026-11-14 核销）：`66f90bfbb`（2026-11-04，「按 R05 拍板——统一不加自动聚焦 + ICS 导出改 QingyuSheet」，动 `IcsExportPage.kt` / `TimetableProfilesPage.kt` + 守卫）+ `8ffa30ba10`（2026-11-10，加课选周 `AddCourseWeekWheelSheet`，`AddCoursePage.kt:1267-1280`）。四点齐：#1 统一不加自动聚焦（`TimetableProfilesPage.kt:533/:607`）、#5 起/止周单列 `NumberPicker`、#7 42dp 空档按拍板保留（`IcsExportPage.kt:279`）、#8 底部 `QingyuSheet` 去标题去右箭头（`:278-289`）。两笔均已在远端 main（`git merge-base --is-ancestor` 为真） |
| **R06** | ~~`src/perf/AndroidManifest.xml` 去留~~ | ✅ **已取消**（2026-11-11 校准）：该文件已不存在——`android/app/src/perf/` 目录还在但**为空**（`git ls-files android/app/src/perf` 返回 0 个跟踪文件，`Test-Path .../AndroidManifest.xml` = false）。`build.gradle:108` 的 `perf {}` 是 `env` 维度的 flavor，不是源集；`assemblePerfBench` 由 flavor 与变体决定，与该 manifest 无关。无需再拍板 |
| **R07** | ~~L0 共享目录编译隔离~~ | ✅ **根治已落地**（2026-11-14 核销）：`scripts/test-kotlin-module.ps1` 已改两段编译——第 1 段只编共享面，并按「相对路径 + 内容 + kotlinc 指纹」SHA256 缓存（`:36-51`）；共享面红时**点名报错共享文件 + `exit 78`（EX_CONFIG）**（`:706-818`）。第 2 段一律追加 `-Xfriend-paths=<共享面 classes>`，让本域看到 `internal`（`:53-63`、`:844-858`）。`-ExcludeShared` 降级为逃生门（`:138`、`:387`），不再是唯一方案。提交：`446a5ac23` / `6d9c2add1`（均在远端 main） |
| **R18** | **单节课提醒：App 内无法新建（产品缺口，2026-11-11 新发现）** | **现状**：`ClassReminderLogic.upsert`（`main: core/ClassReminder.kt:113`）**生产调用点 0 处**，只有单测在调（`test: pages/timetable/ClassReminderSettingsTest.kt:153`/`:161`）；`ClassAlarmSheet`（`composeP1: pages/course/ClassAlarmSheet.kt`，KDoc `:43-48`）三个动作全部抛 `ClassAlarmEvent` → 宿主 `SystemAlarmHelper.fireSetAlarm`（`SystemAlarm.kt:21`/`:29`，`AlarmClock.ACTION_SET_ALARM`）走**系统时钟**，本层不写 `timetable_settings.classReminders`；目前整条链只有**读**（课卡铃铛 `TimetableWeekPage.kt:846-849` 构造 `reminderKeys`，透传 `:1160`/`:1223`）与**删**（`ShellWiring.kt:1297` 调 `ClassReminderLogic.remove`，注释 `:1292`）有生产调用方。**影响**：单节课提醒在 App 内只能读 / 删，**不能在 App 内新建**；且 L4 的 A6「取消提醒」在干净的 `dev` 包里造不出前置数据（得先有一条旧版一次性提醒条目），真机验收会卡在这一步。**需要谁拍板**：**Lead**——要不要在 Compose 侧补「App 内新建」属产品取向（写侧本身不复杂：`upsert` → `saveSettingsPatch` 落盘 → toast；真正要定的是继续只往系统时钟引导、还是复刻旧版一次性提醒语义）。**未排期，不要写成已开工** |
| **R19** | **岛支持只判品牌、无 ROM 版本判断（2026-11-11 新记；性质是效率 / 兼容性改进，不是缺陷）** | **现状（读出）**：`LiveUpdateService.kt:283-290`（`isXiaomiFamilyDeviceCompat`）与 `:1485-1492`（`isXiaomiFamilyDevice`）都只判 `Build.MANUFACTURER` / `Build.BRAND` 含 `xiaomi` / `redmi` / `poco`；全仓**无 Android 系统属性探测**——`ro.mi.*`、`ro.miui.*`、`android.os.SystemProperties` 各 **0 命中**（`getprop` 子串命中 138 处，逐条看全是 `System.getProperty`（JVM 属性）与测试/注释文本，无一处读 Android 系统属性）。**后果**：小米系但**没有焦点通知**的机器（MIUI 12–14、精简版 ROM、用户自己关了焦点通知）仍被 `PromotedFormPolicy.kt:33`（`if (isXiaomiFamily) return true`，不看 SDK；函数体在 `:21-36`）判成「会上岛」⇒ 课前 / 课末进 `computeNextTickDelayMillis` 返回 `1000L` 的窗口（定义现 `:3110`；`:2177` 是提到「返回 1000L」的注释，`updatesEverySecond` 赋值仍 `:3038`）时**逐秒 `notify`**，每次构建照做一层 ROM 可能忽略的 `miui.focus.param` 多层 JSON 与位图（常态心跳 60s `:349`、后台浮现补发 500ms `:77`）。用户只看到一条普通通知，代价全在耗电与主线程；**「ROM 是否真忽略」属推断，代码路径是读出来的**。**非小米设备行为正常（读出）**：`buildMiuiFocusParam` 首行 `if (!isXiaomiFamilyDevice()) return null`（`:1786-1788`；函数头 `:1771`）；Android 16+ 走原生 promoted（`PromotedFormPolicy.kt:35` 的 `sdkInt >= 36 && canPostPromoted`），<16 只有普通通知；不崩、不刷屏（单 id + `onlyAlertAgain` 类设置）。**建议最小防护（未实施）**：`miui.focus.param` 照发；逐秒节奏只在确认 ROM 支持时启用（读 `ro.mi.os.version.code` / `ro.miui.ui.version.code`，读不到按不支持、回落 60s，并留可强制开启的逃生门）；自检页加一档「小米系但版本未知 / 不支持」；非小米设置页标「仅小米设备呈现」、`<16` 隐藏自定义左侧图标项。**文档失真一并记**：官网宣称「需 HyperOS 3.0.300+」，而代码里**没有任何版本判断** —— 文档比代码严格，照官网买设备的用户会碰上行为不一致（官网原文未核实，代码侧已核）。**状态：2026-12-02 已实施（`3c37f79ec`）**——没读 `ro.mi.*` 版本号，改按小米官方口径读 `Settings.System.notification_focus_protocol >= 1` + `canShowFocus` 未被关（查询失败按未知放行），判据在 `PromotedFormPolicy.isXiaomiFocusCapable`，服务内缓存 60s；自检页对「小米但不支持焦点通知」给 `debug_os_not_supported`。逃生门与设置页「仅小米设备呈现」未做；**真机未验**（需小米 HyperOS 与 MIUI 各一台看逐秒节奏与自检结论） |

### C. agent 可做（按优先级）

| # | 事项 | 现状 / 写作用域 |
|---|---|---|
| **R08** | ~~全仓 L1/L2 复跑（原 F19）~~ | ✅ **已销账**（2026-12-03 核销）：`ArbCatalog.kt` 已与 ARB 同步（`gen_compose_arb_catalog.py --check` 通过）；干净 HEAD `ab6cfeaaf` 实测 `L1` + `dev` / `prod` 双全量 `L2` 均 **8267 例 / 0 失败 / 0 错误 / 0 跳过**（XML 793），归档见 §二。 |
| **R09** | ~~通知点击落页~~ | ✅ **已落地**（2026-11-11 核销，依据代码与提交）：① **生产端 + 参数契约** `38df5178d`（2026-11-03）——`NotificationLaunchTarget.kt` 定 `open_route` / `open_lan_edit` 两个 extra，`pageIdFor`(:99) / `pageIdForIntent`(:119) / `postLaunchPage`(:132，解析后移除 extra 防重建重复推页)，生产端两处：`ExamReminderScheduler.kt:360` 写 `open_route=/exams`、`LanEditForegroundService.kt:29` 写 `open_lan_edit=true`；② **壳侧接线** `9427c4fd3`（2026-11-04）——冷启动 `pages/PagesShellActivity.kt:221-223`（`NotificationLaunchTarget.postLaunchPage(intent)`）、`singleTop` 复用 `:428-432`（`onNewIntent` → `setIntent` → `postLaunchPage`）；③ 三份 JVM 单测：`NotificationLaunchPageContractTest` / `NotificationLaunchShellWiringGuardTest` / `NotificationLaunchTargetGuardTest`。**已知边缘（未修，待真机判）**：`PagesShellActivity.kt:221` 的守卫是 `savedInstanceState == null`，进程被回收后点**新**通知若系统同时带回非空 `savedInstanceState`，该落点会被一起吞掉（作者在 `:217-220` 自记此事）；收紧方案是改判「该 Intent 是否真带页面 extra」，本行不预先实施。**真机项归 R01**，不算代码待办 |
| **R10** | **弹层剩余 9 条 + 1 条部分成立（审计原 11 条；`QingyuSheet` 两个底层缺口 `bd0c3eb7` 已销；42dp 一族 4 处已修 1）** | **两个底层缺口 → 已销**（2026-11-11 复核，均为活码、非注释）：① 标题动作贴边 —— `bd0c3eb7` 的私有 `horizontalBleed`（`QingyuSheet.kt:186` 调用、`:236` 定义）：有标题动作时保留 16dp、内容反向外扩，标题不贴边且内容仍满宽；② IME 叠加 —— 同提交引入 `androidx.compose.foundation.layout.ime` 与条件（现 `:176-177`：`imeBottomPx > 0` 时只留 16dp 呼吸，不再多垫 24~40dp）。**审计「11 条仍成立」里这两条已过期，别再按 `2026-11-02-compose-dialog-full-audit.md` 报**。另：`143638290`（11-10）是标题区 / 内边距 / 按钮区统一刻度 + 缩放守卫，IME 判据未变（只随重构移行）——「IME 由 `143638290` 修」与代码不符，见文末变更记录。**42dp 无标题空档（原计 4 处）→ 已修 1 / 未修 3 / 非缺陷 1**：已修 `pages/timetable/WeekSelectorSheet.kt`（`f7723ddd`：标题收回套件标题行 `:108`，删掉自绘 `headline1` + 8dp `Spacer`）；未修 `pages/course/CourseActionSheet.kt:163`、`pages/course/CourseNoteSheet.kt:143`（其注释 `:145-148` 已自记这 42dp）、`app/AppearanceEditorHost.kt`（材质 `:853` / 壁纸 `:886` 两面板不传 `title`，正文自带头）；**非缺陷** `pages/timetable/TimetableTopBar.kt:695`（八宫格「更多」，用户口径就是「不显示标题」，注释 `:697-699`，**别被后人当缺陷翻修**）。**算式（2026-12-03 校准）**：`third_party/miuix-ui/src/main/kotlin/top/yukonga/miuix/kmp/layout/BottomSheetContentLayout.kt:803-808` 现已具备 `if (title == null && startAction == null && endAction == null) return` 提前返回，无标题且无标题动作时已跳过 `6+12dp` 标题行，仅保留 24dp 把手（`42dp` 全占位算式已成历史）；另「自动聚焦 ×4、选周结构、ICS 菜单」已随 **R05**（`66f90bfbb` / `8ffa30ba10`）核销。剩余只留结构性对齐与真机高度复核（R01）。写作用域：`components/`、`pages/course/`、`pages/timetable/`、`pages/settings/`、`third_party/miuix-ui/` |
| **R11** | **弹窗玻璃铺开** | 试点只有加课页删除确认 1 处（`e8cafb75` / `4a8011b3`，守卫钉调用点数=1）。先等真机看采样跟手与低端机帧率，确认后再铺其余 46 处 OverlayDialog 与底部弹层。写作用域：`components/glass/`、`pages/**` |
| **R12** | ~~局域网两个残余~~ | ✅ **已闭环**（2026-11-11 核销，两段修复：`2026-11-03` 主修 + `b1317d213` 补刀）：① **settings 只应用子集 → 已修（2026-11-03）**：`LanTransferLogic.kt:55-58` 的 KDoc 自己记着「~~差异只比 Kotlin 已移植的时间/周次子集~~ **已修（2026-11-03）**」，差异与落盘改用包/盘上的**整份原始 map**（`LanTransferDiffSource.settingsJson`，落盘路径 `LanTransferApplier.kt:343-346` → `settingsReplacePatch`），核心四键仍由 `TimetableSettings` 负责。**11-11 再补一刀**：`normalizeSettingsDocument` 在「整份原始文档比对」改造时被丢弃，导致只改了更新镜像的包也被报「设置已改」；现 `settingsDiffView`（`:600`）比较前按落盘同一口径抹平**设备信任锚两键与 null 值键**（`:345-350` 调两遍归一，`:598` 注释自记「补回 `737a69909` 的 `normalizeSettingsDocument` 口径」）。② **地点分组重算 → 早已具备**：`LanTransferApplier.kt:367`（合并分支）/`:377`（覆盖分支）**都传 `resync = true`**（`:358` 注释），Dart `replaceLocationTimeGroups(resync:true)` 有对应物，**无需再做**。回归：`LanTransferResidualsTest` 8 例随 `b1317d213` 补回。写作用域：`main/transfer/lan/`（本文只记结论，未改代码） |
| **R13** | ~~F18：两条壁纸路由语义~~ | ✅ **已解决**（2026-11-11 校准）：`ShellPageIndex.kt:553-557` 注释原文记「原先 `b.recentWallpaper` 与 `b.backdropFlow` 都落 PICKER、语义重复（R13），已合并为这一条」，判据是 Dart `settings_home_backdrop_flow.dart:439-472`（该页同时含选图行与「最近使用」缩略图条，无独立页）；课表页「最近使用」行改由 `SettingsHost.timetablePageSheetRoute` 映射到同一个 `b.backdropFlow`。**注意**：保留哪一条是实现决定，若产品要恢复两个独立入口需另开需求 |
| **R14** | ~~壁纸取景页「换壁纸」入口~~ | ✅ **已交付**（2026-11-11 校准）：提交 `5ade79faf`（2026-11-03）「取景页补『换壁纸』，选图落盘与补历史抽成共享件」——新增 `ManagedWallpaperStore.kt` / `ManagedWallpaperNaming.kt`，`WallpaperPositionPickerPage.kt` +180 行、`ManagedWallpaperPickChainTest.kt` 149 例；`WallpaperPositionPickerPage.kt:148` 注释自证「『换壁纸』（2026-11-03 R14 补上）」 |
| **R15** | ~~自检页 4 个测试通知按钮~~ | ✅ **已闭环**（2026-11-11 核销）：`LiveSelfCheckHost.kt:496-504` 已是**真管线**——`START` / `CANCEL` / `COURSE_TEST_STOP` 走 `notificationController.trigger(rowId)`，「崩溃」→ `triggerTestCrash()`（定义 `:427`）、「ANR」→ `triggerTestAnr()`（`:444`），「选课测试」先选课再选阶段（`:501`、弹层 `:509-512`），不再弹 `aboutUnavailable`。旧行「`:362-366` 四个分支仍只弹『不可用』」已过期；台账 §9.10 当年那句「已闭环」这次对得上。归位：**真机仍归 R01**（触发后岛/通知是否真弹出） |
| **R16** | **埋点页面级接线** | core 三件与 `TimetableRepository` 单点已提交（`b9e5cdb6` / `9cd1e337`）；`composeP1` 页面侧引用为 0，无持久化/导出/后端 sink。先定要采哪些页面事件与隐私边界（产品决定）。写作用域：`main/core/`、`composeP1/app/` 与各页面宿主 |
| **R17** | **宽屏收尾：首页已落地，只剩真机** | 前三批已落地：三档判据 `499b28d8`、`QingyuPageScaffold` 限宽与 SmallTopAppBar 分支 `75afb7f0`、Rail 判据 `6a564625`、`ShellNavigationRail` 接入 `e2e33583`。**首页课表网格已收口**：`b051d6d8f`（初版：星期栏与周 / 日 / 月共用一个限宽列）→ `7120a9263`（改为**直取**注入层 `maxContentWidth`，600–840dp 竖屏平板不再通栏，与全站 `shouldLimitContentWidth` 同口径）；接线守卫 `TimetableWideContentColumnGuardTest`（6 例，含「紧凑档 <600dp 必须 null」「页面不许再出现 `isWideScreen`」两条反向判据）。**L1 只有群报、无独立归档**：门禁官在 `d39ecc386` 跑过 `:app:compileDevDebugKotlin` = `BUILD SUCCESSFUL in 22s`，未落 `.agents/diag/`。**剩余只有真机观感**（600–840dp 竖屏平板 / 横屏，归 R01）；`R02` 的方向锁已由 `1e8b953b7` 解除。写作用域：`components/`、`pages/shell/`、`pages/timetable/` |
| **R20** | **门禁四类假绿 → 已堵（2026-11-12，已完成）** | 四类：① 无日志（跑完没有任何可考证据）② 坐标不进文件（日志里有数字、但落不到归档，事后无法复查）③ 写不进也报成功（证据落盘失败仍打绿，含 `EXIT_CODE` 取到上一次调用的残留）④ 数字陈旧（编译失败被当成测试失败；结果目录留着上一轮 XML，数字照抄）。**实现锚点** `scripts/safe-gradle.ps1`：证据行 `=== REQUEST / HEAD before / HEAD after / RESULT[...]`（`:99-334`）；`TESTS-NOT-RUN` 三种情形（编译失败 / 任务未执行 / 任务执行但结果目录无产物，`:244-254`）；跑前**清空该变体结果目录**（`:145-157`）；落盘自检缺任一 marker 即报错（`:327-334`）；退出码取本次调用、哨兵 `-1`（`b6ba086ff`）。L0 侧同提交加「kotlinc 未执行 / 无产物」自检。**证据**：`b6ba086ff`；今日三轮归档见 §二「今日检查点」。**判例（2026-11-12，监察重判）**：`0cf4eabfb` 的 prod 首轮红**不是代码问题**——跑期间有人改了 `TimetableWeekPage.kt`（记录为 `STATUS before 1 → after 2`），提交态本身是对的。这正是「闸门没有**工作树 STATUS 比对**告警」的直接后果：跑批期间工作树被动过，闸门不喊，红/绿照算本次头上。（注：今日七份归档里**还没有** `STATUS` 行，那是后续闸门版本补的；本条依据监察重判记录，不是从 `summary.txt` 读出来的。）补列：跑前清空 + 四行坐标落地后，同类并发改动才会被当场点名 |
| **R21** | **守卫迁移：`LEGACY_UNSTRIPPED` 44 → 0（2026-11-14 收尾完成）** | **口径**：表内 **0 / 44** 份（HEAD `b6814e887` 实测；`git show c8fb8fd1f^:` 实数 44）。已修 **44 份**：B1 `c8fb8fd1f` 5 份（`DayViewOverlayPerfWiringGuardTest` / `DockSwitchNoDayReplayGuardTest` / `WeekViewCoupleOverlayWiringGuardTest` / `NotificationLaunchShellWiringGuardTest` / `DayAgendaWallpaperInkWiringGuardTest`），B2 `5de395341` 3 份（`HomeMenuEntryDestinationGuardTest` / `HomeMenuPreviewWiringGuardTest` / `HomePullQuickImportWiringGuardTest`）。+ B3 `5af4956df` 5 + B4 `84e5a64e7` 4 + B8 `0b77315bd`/`d39ecc386` 6 + B6 7 + B7 `f50f1e4d6`/`fe8318f2f`/`f67a1284b`/`21fa3b77a` 7。**B5 的 shell 7 份已清**（`b6814e887`）：`DockInkFallbackGuardTest` / `DockInkGuardTest` / `DockPagerWiringGuardTest` / `HomeBackToRootGuardTest` / `HomeDockInkBandsWiringGuardTest` / `RootEntryBackGuardTest` / `ShellRailWiringGuardTest`；其中 `HomeDockInkBandsWiringGuardTest` 判据读插值串，回默认档（剥注释、留字符串），其余 6 份中性化档。验收：`pages/shell` L0 `OK (315 tests)`、`pages/sheetguard` L0 `OK (23 tests)`，L1 见 §二（最近一次 `1fe6ce3d0`）。**审计口径（历史）**：B1 实测覆盖 26 份、其中 25 份「把判据目标行注释掉仍绿」（25/26）；B3 起改为**逐批探针验证**，不再沿用 25/26 估算——**不要写「25/36」**。**两档选法**（违反即假绿）：判**字面量本身**用默认档（剥注释、留字符串）；判**调用/接线**用中性化档。判字面量的上中性化档会让被查表恒空、判据在空集上恒真。出处：各守卫类注释 + `GuardSourceStrippingPolicyTest.LEGACY_UNSTRIPPED`。写作用域：`android/app/src/test/kotlin/com/mutx163/qingyu/pages/**`；**表已于 2026-11-14 归零** |
| **R22** | **判定四类分法 → 已入档（2026-11-12，记账完成）** | 本账判定只用这四类，别再自造词：**设计边界**（有意不做 / 等上游，例：R04 岛展示层、R18 单节课提醒「App 内新建」）· **性能取舍**（为耗电/帧率放弃，例：R19 逐秒节奏未实施、R11 玻璃先等真机）· **回归**（修好又坏 / 被合并吞掉，例：R12 `normalizeSettingsDocument` 丢失、`LanTransferResidualsTest` 随合并消失）· **配置遗漏**（构建或工具链漏项、静默不编译，例：`build.gradle:153-158`「逐目录登记 srcDirs，漏一个就静默不编译」、CI 无 pwsh 见 §二）。新增条目必须标出属于哪一类 |

> 标 **[Lead]** 的文件由 Lead 改；agent 只交 patch / snippet。共享件（`components/`、`main: platform/`、
> `main: app/`、`*Strings.kt`）的历史锁规则见 `2026-10-29-remaining-pages-tasklist.md` §1.4：
> 改动前抢 `_SHARED-WRITER.md`，改完立刻删锁；现在还需用 `git status` 核实锁文件里的状态不是「已放锁」。

---

## 四、已销账（已提交，别再当缺口做）

| 大项 | 证据 |
|---|---|
| 正式包入口切 Compose 壳 | `1158ee20`；回退方式在 `main/AndroidManifest.xml:159-160` 注释 |
| WebDAV 恢复写回 + 两步制 + 差异概要 + 撤销 | `c701a6b7` / `27f8ac2e` / `8ee25744` / `c6e374cd` / `bc0a02c6` |
| 局域网撤销端点 + 整份快照恢复 + 预演标记 | `eb32ae25` / `45cfb149` / `6c4a40dd` |
| 通知换通道：Compose 壳权限 + 四处点击走 `NotificationLaunchTarget` | `bd1bbeb0`；**但落页仍未做，见 R09** |
| 单节课提醒 `classReminders` 全链 | `50e8af4c` + `7adf26a2` |
| 教务网页原生 confirm/prompt/单选对话框 + 保存配置 + 替换/合并 + 开学日/周次映射 | `2ed2fbba` / `e7a6da08` / `c033cd97` / `fe20187e` / `67629973` / `926a612f` |
| 截屏后提示面板 | `be6b9a68` + `5f0a4e7e` |
| 宽屏前三批（判据 + 限宽 + Rail） | `499b28d8` / `75afb7f0` / `6a564625` / `e2e33583` |
| `pages/timetable` L0 跨域引用治理 | `4517d938`：材质契约下沉 `core/HomeMaterialRenderSpec.kt`，设置域只留 typealias |
| JVM 21 统一（miuix 0.9.4 class file 65 兼容） | `android/app/build.gradle:313`、`android/build.gradle:122` |
| 壁纸取景 `transformable` 手势例外登记 | `docs/reference/miuix-component-first-standard.md` 第 5 条表第 2 行 |
| 弹层审核 126/11/1 | `2026-11-02-compose-dialog-full-audit.md` 复核结论 |
| R02 横屏/平板解锁（原「两个 Activity 锁 portrait」） | `1e8b953b7`（2026-11-08）删除两处方向锁；现仅注释 `main/AndroidManifest.xml:169-172` |
| R06 `src/perf/AndroidManifest.xml` 去留 | 文件已不存在，`android/app/src/perf/` 空目录、0 个跟踪文件（2026-11-11 校准） |
| R13 两条壁纸路由语义 | `ShellPageIndex.kt:553-557` 注释：已合并为单条 `b.backdropFlow`，Dart 判据 `settings_home_backdrop_flow.dart:439-472` |
| R14 壁纸取景页「换壁纸」 | `5ade79faf`（2026-11-03）+ `WallpaperPositionPickerPage.kt:148` 注释；共享件 `ManagedWallpaperStore.kt` / `ManagedWallpaperNaming.kt` |
| R12 局域网两处残余 | ① `LanTransferLogic.kt:55-58`（2026-11-03 整份原始 map）+ `b1317d213`（差异归一）；② `LanTransferApplier.kt:367`/`:377` 两分支 `resync = true` |
| R15 自检页 4 个测试通知 | `LiveSelfCheckHost.kt:496-504` 接 `notificationController.trigger` 与 `triggerTestCrash()`/`triggerTestAnr()`（`:427`/`:444`） |
| R20 门禁四类假绿 | `b6ba086ff`：证据行 + `TESTS-NOT-RUN` + 跑前清空结果目录 + 落盘自检（`scripts/safe-gradle.ps1:99-334`）；可信双绿见 §二 今日检查点（`b6ba086ff` / `5de395341`） |
| R22 判定四类分法 | 见 §三 C 的 R22 行：设计边界 / 性能取舍 / 回归 / 配置遗漏 + 本账判例（R04、R19、R12、`build.gradle:153-158`） |
| 审查文档 P0-2「5 份 `app_strings.xml` 缺日程提醒 4 条」→ **不成立** | 6 个 values 目录（`values` / `-en` / `-ja` / `-ko` / `-zh-rHK` / `-zh-rTW`）各 **4/4** 命中，`res/values/app_strings.xml:21-24`；`docs/reviews/2026-11-11-full-audit.md:36` 那条已过期（审查侧改写时以本行为准，本文档不改审查产物） |

> 以上只证明「代码已提交、门禁当时绿」，**不等于真机验过**。所有真机验收统一归 R01；
> 不要因为某条出现在本表就对外说「已完成」。

---

## 五、接活与避让

1. **认领协议仍有效**（用户 2026-11-03 决定保留）：`.agents/compose-phase3/claims/` 里「有文件的批次 = 有人在做」。
   **但认领文件大面积过期**（2026-11-11 校准实测）：清理前 **199 个文件（120 份 `.md`）**，只有 31 个在 2026-11-01 之后动过；
   头部状态写「进行中」的 **7 份**而工作早已交付，本次已按交付提交清掉这 7 份（B1 / F29 / F28 / F32 / P3-C2 / P3-F / P3-K，
   依据提交见文末变更记录），**清理后 192 个文件（113 份 `.md`）、25 个在 2026-11-01 之后动过、无「进行中」**；
   最新文件回到 `F03-pickup-lan.md`（2026-11-02）。F18 仍无认领文件。
   **核实方法要改**：`.agents/` 被 `.gitignore:140` 忽略（`git ls-files .agents` 返回 0），所以认领区**无法**用
   `git status` / `git log` 核实。要落到产物上：`git cat-file -e HEAD:<目标路径>` 判产物在不在，
   `git merge-base --is-ancestor <提交> HEAD` 判交付提交是否已在 HEAD。
2. **写作用域**：按目录认领；`android/app/build.gradle`、`theme/`、两个壳的 Activity、`lib/ui/`、
   路由表、`AndroidManifest.xml` 都是 **Lead 专属**，泳道不得改。同域必须串行。
3. **当前在途（2026-11-03 15:20 实测，避让）**：
   - 样式守卫重构：`test/.../ComposePageStyleGuardTest.kt`、`scripts/compose-style-lint.ps1`、
     `tool/compose_style_exceptions/**`；
   - 壳/日视图：`PagesShellActivity.kt`、`pages/timetable/day/DayViewPage.kt`、
     `test/.../DockPagerWiringGuardTest.kt`；
   - 传输：`pages/transfer/LanEditHost.kt`（2026-11-02 23:05 起）。
   - 高改动域（先协调）：`pages/import/warehouse`、`pages/timetable`、`pages/about`、`pages/course`、
     `pages/settings`、`pages/sync`、`lib/l10n`（**不要并发跑 `gen-l10n`**）。
4. **索引警告（2026-11-03 实测）**：`git status` 当前有大量幻影条目，57 个 HEAD 里的活文件不在索引里。
   **任何不带路径的提交都会删掉它们**。提交一律 `git commit -- <自己的路径>`，禁止 `git add -A` / `git add .`。
5. **别在别人收口前跑全仓 L1/L2**：结论会冤枉人；先用本模块 L0 修干净，攒够再跑。

---

## 六、交付门槛（一条都不能省）

1. 模型层 + 渲染层都有；
2. JVM 单测绿（写清 L0 模块名 / L2 变体）；
3. 文案与 ARB 逐字对拍；
4. 改断言/守卫/棘轮基线必须做咬合探针（改坏 → 红 → 还原）；
5. `dev` 变体页面壳（`PagesShellActivity`）真机逐页对照——最后一条需要用户配合。

**合并后自查（2026-11-11 加，血案换的）**：每次合并 / 被别人合并后，对**测试文件**跑一遍
`git cat-file -e HEAD:<测试路径>`，确认还在。本仓真的发生过：`LanTransferResidualsTest.kt` 随
`737a69909`（11-03）进库，到 `9bf5de246`（11-04「合并 205 线」）之后从树里整份消失——
`b1317d213^` 已查无此文件、`git log --diff-filter=D` 也**追不到删除提交**（合并把一侧整份吞了、
不留删除记录）。11-11 由白鹭按当前构造器补回 8 例。**测试丢了守卫不会红，只有人找不到文件时才会发现。**

L0 / L1 / L2 的机器与命令见 `AGENTS.md` 与 `.agents/reference/local-toolchain.md`。
L3 出包、L3.5 性能包、L4 真机一律用户跑；**性能只认 Bench 或 release 包**。

**数据契约（冻结，优先级高于本文件的任何排期）**：`2026-10-26-data-contract.md` 里的 prefs key
逐字段 schema 与盘上格式不变；升级必须 A→B / B→A 双向兼容，并按迁移计划 Task 1 的 golden 对拍。
注意：`.agents/golden` 目前只有 UI 截图，没有 `shared_prefs` 原文，**双向数据验收仍缺实物基线**；
动落盘/网络/配置格式前先补这一课，再谈功能。

---

## 七、待拍板清单

| # | 事项 | 决策人 |
|---|---|---|
| 1 | 超级岛展示层 RemoteViews vs Compose Glance（R04） | Lead / 用户 |
| 2 | ~~课表管理新建/重命名已加的自动聚焦是否回退（R05 #1）~~ **已解决**：`66f90bfbb` 已按 R05 统一移除自动聚焦（2026-11-14 R05 核销，2026-12-03 同步本表） | — |
| 3 | ~~`src/perf/AndroidManifest.xml` 去留（R06）~~ **已取消**：文件不存在（2026-11-11 校准） | — |
| 4 | ~~L0 共享目录隔离方案：挪文件 / 扩源集 / 换宿主域（R07）~~ **已解决**：两段式 `-Xfriend-paths` 已由 `446a5ac23` / `6d9c2add1` 落地（2026-11-14 R07 核销，2026-12-03 同步本表） | — |
| 5 | ~~横屏/平板是否解锁（R02）~~ **已解决**：`1e8b953b7` 已删方向锁（2026-11-11 校准） | — |
| 6 | P2 真出包与 L4 真机验收时机（R03；`lib/**` 已由 `303220db1` 删除） | 用户 |
| 7 | ~~弹层 #5 / #7 / #8 的取舍（R05）~~ **已解决**：`66f90bfbb` / `8ffa30ba10` 已落地（2026-11-14 R05 核销，2026-12-03 同步本表） | — |
| 8 | 单节课提醒要不要补「App 内新建」（R18，2026-11-11 新发现） | Lead |

---

## 八、文档地图（谁还是规格，谁只是历史）

| 文档 | 角色 |
|---|---|
| **本文件** | **唯一进度来源**；状态、待办、阻塞归属只改这里 |
| `2026-10-28-compose-master-dispatch-table.md` | 派工明细与逐包验收门槛；状态列已冻结 |
| `2026-10-26-compose-phase3-page-ledger.md` | Phase 3 页面搬运历史台账（82/78 旧口径） |
| `2026-10-29-remaining-pages-tasklist.md` | F01–F24 历史任务清单与复核记录 |
| `2026-11-03-status-handover.md` | 2026-11-03 当日交接快照（已被本文件取代） |
| `2026-10-28-full-software-audit-and-completion-plan.md` | 全仓体检快照与技术债背景 |
| `2026-10-28-compose-phase35-wiring-plan.md` | 分层接线规格（仍然有效） |
| `2026-10-28-compose-phase35-batches.md` | Phase 3.5 历史批次 |
| `2026-11-11-l4-device-checklist-dev.md` | **现行 L4 真机手册（`dev` 变体口径）**，2026-11-11 起取代下面那份；正文提交 `8b84bc13a`（已核实存在于 HEAD） |
| `2026-10-27-compose-phase3-l4-checklist.md` | ~~用户真机逐页清单~~ **已被上一条取代**（历史）：仍写 `.ui` 包名与已删 flavor，只作历史依据 |
| `2026-11-02-compose-dialog-full-audit.md` | 弹层审核明细与 8 个决策点 |
| `2026-11-03-compose-widescreen-adaptive-plan.md` | 宽屏方案；前三批已落地，剩 R17（R02 已解决） |
| `2026-10-26-compose-migration-plan.md` | 总体方案、硬约束、阶段与回退方案 |
| `2026-10-26-data-contract.md` | 盘上格式冻结 schema |

---

## 九、维护规则

- **只有本文件更新状态。** 其他文档顶部有「已合并」标记，改它们只为修规格，不要回填进度。
- 每次 L1/L2 复跑、真机对照、拍板落地，都在本文件对应行补「结果 + 日期 + 提交号」。
- 新增待办必须写清「写作用域 + 阻塞在谁 + 证据」；不能落到某个人的事不要放进来。
- 文档里的行号会漂，优先引用**路由 id、文件名、提交号、测试名**，行号只作辅助。

---

## 变更记录

- **2026-12-03 专项治理、测试加固与全仓双全量取证（HEAD `ab6cfeaaf` + 本笔账本更新）**：
  - 合入远端 docs 机器人更新（`da2679a0f` / `18435b371`）；
  - **`660d65b1a`（`AppLogStore` 接入 `LogGate` 隐私门控）**：补齐首启同意隐私前普通日志与 `force=true` 日志仍写盘缺口（`AppLogStore.kt`、`UmengApplication.kt`、`FirstRunPrivacyGate.kt` + 单测与接线守卫共 +2 例），并将 `.agents/notes/` 提案归档转入 `implemented/`；
  - **`d9fcd6d7d`（失效 Flutter 残留与守卫去假跳过）**：删除 `analysis_options.yaml`、`devtools_options.yaml`、`tool/android_cli_install.ps1`；将 `MemoryStatsCollectorKeyCompatTest` 3 处 `assumeTrue` 改为硬失败（并走咬合探针确认路径失效时 3/255 即红）；清理 6 份单测中已删除的 `composeUi` 源集死路径候选与过期注释；
  - **`ab6cfeaaf`（站点更新日志对齐）**：`site/content/docs/guide/changelog.mdx` 补齐 `v3.0.0.1 预发布` 并按 `docs/releases/v3.0.0.md` 校准 `v3.0.0` 统计数字；
  - **门禁与证据**：`i18n-copy-gap.py --check`（1217 条）、`i18n-cjk-baseline.py --check`（1867 条）、`compose-style-lint.ps1 -Domain all`（待修 0 / 例外 93 / 过期 0）、`check_release_highlights.py`、`release_preflight.sh --offline`（0 FAIL / 1 WARN）、`verify_phase3_ledger.ps1` 全通过；干净工作区 HEAD `ab6cfeaaf` 上 `L1` + **`dev` / `prod` 双全量 `L2` 均 `8267 tests, 0 failures, 0 errors, 0 skipped`（XML 793）**，销账 R08 并同步校准 R10（`BottomSheetContentLayout.kt:803-808` 已跳过空标题行）与 §七 #2/#4/#6/#7。真机 L4 仍归用户未验。

- **2026-12-02 自查审计后修复五处（代码提交；真机全部未验）**：`f73648722` 周视图长按拖选多节贯通到加课页（`initialEndSection`）；`a1697c441` 系统下载管理器通道补 sha256 校验；`98a505d60` 应用内下载失败换 `fallbackUrl` 重试一次；`3c37f79ec` R19 岛判据加 ROM 焦点通知能力；`fae5a1149` 三处过期「未接线」注释；另 `c3d043e19` 站点统计工作流 checkout 改用 `DOCS_PUSH_TOKEN`。L1 `compileDevDebugKotlin` 通过。

- **2026-11-13 发布前合并与推送（只改账；快照 HEAD `c1d977da`）**：`git fetch` 后 `origin/main` 到 `a030734ae`，本地领先 1496 / 落后 67；按 A 策略只对生成物 `docs/donors.json` 取 theirs 完成 `--no-ff` 合并，合并提交 `c1d977da4a05b22baea1893c8f86c4ea07eec1cb`（相对第一父 **10 文件全在 `docs/`，`android/` 0 个**）。合并后三项核对：`v3.0.0.md` 与 assets 镜像 sha256 相同（`cc752d95…`）、`version.properties` 仍 `3.0.0-0`/`150`、`release_preflight.sh` **0 FAIL / 4 WARN，结论「可以打 tag」**。合并后 dev/prod 全量各 **8080 / 762 / 0**，日志与归档见 `.agents/diag/`。随后 `push origin HEAD:main` 双推成功（GitHub `a030734ae..c1d977da4`、CNB `b65016822..c1d977da4`），**CI run `43370831324` success** ⇒ 「CI 会拦」由承诺变成事实。**边界**：本次是管理员绕过 PR 保护直推；tarball 安装分支与 CNB 容器构建仍未验证；**tag 未打、未推**（等老板决定，且建议只推 GitHub 的 tag，避免 CNB 无预发布概念把预发布变正式 Release）。

- **2026-11-12 收口（只改账，未改代码；数字全部带分母与快照 HEAD）**：新增 R20 / R21 / R22，改写 §二 L2 行并加「今日检查点」与「未验边界」，删掉 11-10 的 7667 例旧口径。
  - **R20 门禁四类假绿 → 已堵**：四类（无日志 / 坐标不进文件 / 写不进也报成功含 `EXIT_CODE` 残留 / 数字陈旧）逐条落到
    `scripts/safe-gradle.ps1`：证据行 `:99-334`、`TESTS-NOT-RUN` 三情形 `:244-254`、跑前清空结果目录 `:145-157`、
    落盘自检 `:327-334`、退出码取本次调用（哨兵 `-1`）；提交 `b6ba086ff`。L0 侧同提交加「kotlinc 未执行 / 无产物」自检。
  - **R21 守卫迁移 44 → 36（进行中）**：实测口径 `git show c8fb8fd1f^:` = **44**、`5de395341:` 与工作区 = **36**
    （B1 `c8fb8fd1f` 5 份 + B2 `5de395341` 3 份）。审计覆盖 **26 / 44**，其中 **25 份**可被「注释掉判据目标行」骗绿（25/26）；
    8 份修复全在这 26 份内 ⇒ 同类风险约剩 18 份，**其余 18 份未审计、未复测**。B3–B6 待做、未排期。
    ⚠ 口径纠正：口头版本「剩余 36 条里 25 条可骗绿」把两个分母混了，本账按 **25/26（审计覆盖内）** 记，不写 25/36。
  - **R22 四类分法入档**：设计边界 / 性能取舍 / 回归 / 配置遗漏，逐类给了本账判例（R04 / R19 / R12 / `build.gradle:153-158`）。
  - **今日检查点（§二）**：`b6ba086ff`（19:56:51 dev / 19:59:14 prod）与 `5de395341`（21:54:06 / 21:58:45）为**可信双绿**，两轮各 **8075 例 / 0 失败**，归档在
    `.agents/diag/20261112-195651-…`、`…-195914-…`、`…-215406-…`、`…-215845-…`。`0cf4eabfb` 的 prod 绿**成立**（同 HEAD 两次 prod 聚合指纹
    `2c97ed31…` vs `e6f3f689…` 不同、前一次失败未被继承 ⇒ 19:45 的 XML 是重写的），但当时闸门无「自证产物归属」能力，**绿靠事后推理而非机制**——见二次修正条。
  - **未验边界补四条**：真机观感未验；`composeP1` 无**分源集**的 L1 证据（源码已挂 `main`，`build.gradle:149-159`，随
    `:app:compileDevDebugKotlin` 一起编，**不是**「未编译」）；CI 无 pwsh（workflows 全量 grep 0 命中）；**绿要能说清怎么成立的**（机制 / 事后互证），不能只写「双绿」。

- **2026-11-12 二次修正（监察重判，只改账）**：把 `0cf4eabfb` 从「存疑」改成「**绿成立，但依赖事后互证**」，并给附录 A 补聚合指纹列。
  - **判据（三重互证）**：同一 HEAD `0cf4eabfb` 跑过两次 prod——19:39 `8075 / 1`（聚合 `2c97ed31f59d…`）、19:45 `8075 / 0`（聚合 `e6f3f6894e83…`）；
    **聚合不同 + 前一次的失败没被继承** ⇒ 19:45 那批 XML 是被重写的，不是复用旧产物 ⇒ 绿成立。
  - **但结论的成立方式要留住**：当时闸门还不具备「自证产物归属」（`RESULT` 靠目录 mtime、无跑前清理、无四行坐标）⇒ 绿**不是靠机制成立、而是靠事后推理成立**，
    成本高得多。**这正是 R20 存在的理由**（机制到位后，这类结论本该由闸门自己给出）。
  - **19:39 那次红的根因（监察重判）**：跑期间有人改了 `TimetableWeekPage.kt`（`STATUS before 1 → after 2`），**提交态本身是对的**；
    这是「闸门没有工作树 STATUS 比对告警」的直接后果——并发改动不会喊，红/绿照算本次。已写进 R20 判例。
    ⚠ 今日七份归档里**没有** `STATUS` 行（那是后续闸门版本补的），本条依据监察记录，不是从 `summary.txt` 读出来的。
  - **附录 A 加列**：`AGGREGATE-XML-SHA256`（对排序后的逐份 XML 哈希再哈希）与 `summary.txt` 自身 sha256 **两个都要**——
    前者防「张冠李戴（是不是同一次运行）」，后者防「摘要被改过」；闸门里行名是 `AGGREGATE-SHA256`，同口径同值。

- **2026-11-11 记 R19「岛支持只判品牌、无 ROM 版本判断」（只改账；性质是效率 / 兼容性改进，不是缺陷）**：
  - 读出部分：`LiveUpdateService.kt:283-290` / `:1485-1492` 两个判据只看 manufacturer/brand；`ro.mi.*` /
    `ro.miui.*` / `SystemProperties` 全仓 0 命中（`getprop` 138 处子串全是 `System.getProperty` 与测试文本）；
    `PromotedFormPolicy.kt:32-35` 对小米系直接 `return true`（不看 SDK）；`buildMiuiFocusParam` 对非小米首行
    返回 null（`:1786-1788`）。
  - 推断部分（**已在行内标注为推断**）：MIUI 12–14 / 精简 ROM / 用户关闭焦点通知的机器「被构建但被系统忽略」。
  - 建议防护三条 + 官网文档失真（称需 HyperOS 3.0.300+，代码无版本判断）都写进 R19，**未实施、未排期**，
    等 L2 与用户表态。

- **2026-11-11 R12 / R15 / 审查 P0-2 核销（只改账，代码为实测）**：
  - **R12 两处残余 → 已闭环**，分两段：①`2026-11-03` 已把 settings 从「Kotlin 已移植子集」改成
    **整份原始 map**（`LanTransferLogic.kt:55-58` 的 KDoc 自记「已修（2026-11-03）」、
    `LanTransferDiffSource.settingsJson`、落盘 `LanTransferApplier.kt:343-346`）；`b1317d213`（11-11）
    再补差异归一（信任锚两键 + null 值键，`settingsDiffView` `:600`）。②`LanTransferApplier.kt:367`/`:377`
    两分支均 `resync = true`，Dart 行为早有对应物。回归 `LanTransferResidualsTest` 8 例。
  - **R15 自检页 4 个测试通知 → 已闭环**：`LiveSelfCheckHost.kt:496-504` 走
    `notificationController.trigger(rowId)`，崩溃/ANR 走 `triggerTestCrash()`(`:427`)/`triggerTestAnr()`(`:444`)；
    旧行「只弹不可用」过期，真机效果仍归 R01。
  - **审查 P0-2「`app_strings.xml` 缺日程提醒 4 条」→ 不成立**：6 个 values 目录各 4/4 命中
    （`res/values/app_strings.xml:21-24`）；`docs/reviews/2026-11-11-full-audit.md:36` 需由审查侧重定向，
    本文档不改审查产物。
  - **测试被合并吞掉（账务事实）**：`LanTransferResidualsTest.kt` 于 `737a69909` 在树，
    `9bf5de246`（11-04 合并）后消失，无删除提交可追；`b1317d213` 补回。已在 §六 加「合并后自查」一条。
  - **CJK 基线净 +85 的背景（不是修复，别写成已修）**：那 30 条全部是 `@Preview` 预览名与假数据，
    不是真新增文案；根因是两个守卫对 `@Preview` 口径不一致——`EmptyStateUnificationGuardTest` 有
    `blankPreviewSpans` 豁免（`:196-211`/`:340-356`），`CjkLiteralGateTest` 无此豁免。统一口径并回落基线
    （目标 ≈1080）由木尺那条线在做；本行只解释「基线为什么涨」，不改结论。

- **2026-11-11 R10 复核（只改账）**：
  - **审计 11 条里 2 条已过期**：「标题动作贴边」与「IME 叠加」均已由 `bd0c3eb7`（2026-11-03）修掉，
    代码为活码 —— `QingyuSheet.kt:186` 调 `horizontalBleed`（定义 `:236`）、`:176-177` 的 `imeBottomPx > 0`
    只留 16dp 呼吸。`2026-11-02-compose-dialog-full-audit.md` 的「11 仍成立」按 **9** 条引用。
  - **归属更正（未采信口述的 sha）**：另有说法称 IME 那条由 `143638290` 修。实测 `143638290`（11-10，
    标题区/内边距/按钮区统一刻度 + 缩放守卫）的 diff 里 IME 段落全是**上下文行**（`*` / 空），
    未改判据；`bd0c3eb7` 的 diff 里才有 `+import ...layout.ime` 与 `+val imeBottomPx`。
    故 IME 那条记在 `bd0c3eb7` 名下，`143638290` 只记「统一刻度 + 缩放守卫」。
  - **42dp 一族进展**：已修 1 处 `WeekSelectorSheet`（`f7723ddd`，标题收回套件标题行 `:108`，删自绘
    `headline1` + 8dp `Spacer`）；未修 3 处 `CourseActionSheet.kt:163`、`CourseNoteSheet.kt:143`、
    `AppearanceEditorHost.kt`（材质 `:853` / 壁纸 `:886`）；`TimetableTopBar.kt:695` 为**用户口径的故意无标题**（注释 `:697-699`），计为非缺陷。
  - **算式与出处**：42 = 24dp 把手 + 6+12dp 标题行，两段无条件画在
    `third_party/miuix-ui/.../layout/BottomSheetContentLayout.kt:643-657`，标题行 padding 在 `:806`、
    把手高度在 `:735` ⇒ `title = null` 照占。改库批次影响所有无标题弹层、需一次 L1，标**待排批、不排期**。

- **2026-11-11 补记（新发现，未排期）**：
  - **新增 R18「单节课提醒 App 内无法新建」**（放「等 Lead 拍板」，不排期）：`ClassReminderLogic.upsert`
    （`core/ClassReminder.kt:113`）生产调用点 0，只有 `ClassReminderSettingsTest.kt:153`/`:161` 在调；
    `ClassAlarmSheet` 三动作全走 `SystemAlarmHelper.fireSetAlarm`（`SystemAlarm.kt:21`/`:29`，
    `AlarmClock.ACTION_SET_ALARM`），不写 `classReminders`；整链只有读（`TimetableWeekPage.kt:773-775`）
    与删（`ShellWiring.kt:1284` → `ClassReminderLogic.remove`）。影响：A6「取消提醒」在干净 `dev` 包里
    造不出前置数据。
  - **L4 手册更替**：`2026-10-27-compose-phase3-l4-checklist.md` 已被 `2026-11-11-l4-device-checklist-dev.md`
    （`dev` 变体口径）取代，R01 与 §八 文档地图两处引用同步改指新册；新册正文由 L4 手册那条线提交于
    `8b84bc13a`（2026-11-11，已核实存在于 HEAD；本行只登记更替关系，不复制手册内容）。

- **2026-11-11 校准（只改账，未改代码；依据代码与提交）**：核销五条已失真待办，修正三处计数。
  - **R02 横屏/平板解锁 → 已解决**：提交 `1e8b953b7`（2026-11-08，去 Flutter 化 P4-B）删除两处
    `android:screenOrientation="portrait"`；`git show 1c198b4f3:.../main/AndroidManifest.xml` 当时仍有两条属性行（`:174`/`:190`），
    到 `1e8b953b7` 只剩解释性注释（现行 `main/AndroidManifest.xml:169-172`）。残留真机连带面归 R01/R17。
  - **R06 `src/perf/AndroidManifest.xml` 去留 → 已取消**：`Test-Path` = false，`git ls-files android/app/src/perf` = 0，
    目录存在但为空；`build.gradle:108` 的 `perf {}` 是 `env` flavor 而非源集。
  - **R09 通知点击落页 → 已落地**：`38df5178d`（2026-11-03）定义 `open_route` / `open_lan_edit` 契约与
    `pageIdFor`(:99) / `pageIdForIntent`(:119) / `postLaunchPage`(:132)，生产端 `ExamReminderScheduler.kt:360`、
    `LanEditForegroundService.kt:29`；`9427c4fd3`（2026-11-04）壳侧接冷启动 `PagesShellActivity.kt:221-223`
    与 `onNewIntent` `:428-432`；三份 JVM 单测 `NotificationLaunchPageContractTest` /
    `NotificationLaunchShellWiringGuardTest` / `NotificationLaunchTargetGuardTest`。**已知边缘未修**：
    `PagesShellActivity.kt:221` 用 `savedInstanceState == null` 作守卫，杀进程后点新通知可能被吞（作者自记于 `:217-220`）；
    改为判「Intent 是否真带页面 extra」属后续可选收紧。真机项归 R01（已在其行内补两条必验）。
  - **R13 两条壁纸路由 → 已解决**：`ShellPageIndex.kt:553-557` 注释记已合并为 `b.backdropFlow`（判据 Dart `settings_home_backdrop_flow.dart:439-472`）。
  - **R14 取景页「换壁纸」→ 已交付**：`5ade79faf`（2026-11-03）+ `WallpaperPositionPickerPage.kt:148` 注释；
    同批新增共享件 `ManagedWallpaperStore.kt` / `ManagedWallpaperNaming.kt` 与 `ManagedWallpaperPickChainTest.kt`（149 例）。
  - **计数**：`composeP1/.../pages/` 实测 **63 个 `*Page.kt` / 190 个 `.kt`**（HEAD `358af4aad`，工作区干净），旧记 186/188 作废；
    认领区清理前 **199 个文件（120 份 `.md`）**、31 个在 2026-11-01 之后动过、头部写「进行中」**7 份**（旧记分别是 121 份 / 24 份 / 23 份）；
    清理后 **192 个文件（113 份 `.md`）**、25 个在 2026-11-01 之后动过、无「进行中」。
  - **清过期认领 7 份**（`.agents/compose-phase3/claims/`，该目录被 `.gitignore:140` 忽略，不进 git）：
    `B1-first-run-privacy.md`（`8d2d22f36`/`3f49f0257`）、`F29-wallpaper-whitelist-profiles.md`（`d0671f983`）、
    `F28-i2-school-list.md`（`0abf794ed`）、`F32-i2-import-writeback.md`（`83e8426ac`/`2ed2fbba6`）、
    `P3-C2.md`（`810f801a7`）、`P3-F.md`（`dfdac7f2c`）、`P3-K.md`（`aef4c5c85`）；
    九条提交均以 `git merge-base --is-ancestor <sha> HEAD` 核实为 HEAD 祖先。
  - **F18 归位**：`2026-10-29-remaining-pages-tasklist.md` §七 状态由「🔒 等前置」改为「可开工，待认领」——
    前置 F06 认领文件状态为「已交付（由后续批次落地，2026-11-01 复核）」，且 `claims/` 下无 `F18-*` 文件；未标完成。

- **2026-11-08 L1/L2 复跑**：L1 通过（`BUILD SUCCESSFUL in 57s`，HEAD `cb8f14d1f`）；L2 `:app:testDevDebugUnitTest` **7584 例 / 1 失败**，唯一失败是 `ArbCatalogTest`——`ArbCatalog.kt` 未随 ARB 新键 `liquidGlassPresetCustom` 重新生成（生成器 `--check` 报过期）。刷新生成物后需再跑一次 L2 才能销 R08。
- **2026-11-08 数字校正**：路由 89/88 → **88/87**（`ShellPageCatalogTest` 实测，HEAD `7f8395776`）；`pages/**/*.kt` 176 → **183**（同 HEAD，工作区含未跟踪文件为 184）；样式例外 10 → **7**（timetable 4 + import 2 + showcase 1，`-Domain all` 待修 0 / 过期 0）。
  注意：`2026-11-07-refactor-full-audit.md` 里的 181 是 `3cf8d910b` 基线，不是当前值；例外 5 条同理。
- **2026-11-03 建立**：合并派工大表、Phase 3 页面台账、剩余页任务清单、现状交接、全仓体检五份进度文档；
  统一口径为 89/88/0/1；把 78/82/87/165 标为历史；销账 I2 收尾、截屏面板、教务对话框、WebDAV 恢复、
  通知权限、JVM21、宽屏前三批、timetable L0 跨域；新增 R01–R17 待办与阻塞归属。

---

## 附录 A：2026-11-12 检查点的本机归档

归档是**本机产物**（`.agents/` 被 `.gitignore:140` 忽略，不进 git）：**换机器 / 新克隆查不到，需重跑才能复核**。
下表只记目录名与两个指纹，方便「该找什么、找不到怎么补」；摘要文件都叫 `summary.txt`。

| 检查点 HEAD | 归档目录名 | `summary.txt` 自身 sha256（前 12） | `AGGREGATE-XML-SHA256`（前 12） | `RESULT[...]` |
|---|---|---|---|---|
| `0cf4eabfb`（dev，绿） | `20261112-193643-0cf4eabfb-testDevDebugUnitTest` | `b883959636ec` | `eda3d8b35482` | 8075 / 0 |
| `0cf4eabfb`（prod 首轮，**红**：工作树被并发改动） | `20261112-193932-0cf4eabfb-testProdDebugUnitTest` | `081a7d20f0a6` | `2c97ed31f59d` | 8075 / **1** |
| `0cf4eabfb`（prod 复跑，**绿成立**：与上一行聚合不同 + 未继承其失败） | `20261112-194510-0cf4eabfb-testProdDebugUnitTest` | `867632c17e40` | `e6f3f6894e83` | 8075 / 0 |
| `b6ba086ff`（dev，可信） | `20261112-195651-b6ba086ff-testDevDebugUnitTest` | `bf3e27868c46` | `6528c4d57131` | 8075 / 0 |
| `b6ba086ff`（prod，可信） | `20261112-195914-b6ba086ff-testProdDebugUnitTest` | `7a28874e7ef6` | `ed2fa3f88150` | 8075 / 0 |
| `5de395341`（dev，可信） | `20261112-215406-5de395341-testDevDebugUnitTest` | `244f37460828` | `06f53ab2eb23` | 8075 / 0 |
| `5de395341`（prod，可信） | `20261112-215845-5de395341-testProdDebugUnitTest` | `c3d7db45bda9` | `6c2632fceadc` | 8075 / 0 |

**两个指纹用途不同，缺一不可**：

- `summary.txt` 自身 sha256 ⇒ 防**这份摘要事后被改**（篡改检测）；
- `AGGREGATE-XML-SHA256` ⇒ 防**张冠李戴**（是不是同一次运行）：对**排序后的逐份 XML 哈希**再哈希。
  列名按本账口径写 `AGGREGATE-XML-SHA256`；闸门在 `summary.txt` 里打的行名是 `AGGREGATE-SHA256`
  （同口径、同值），只此两种写法，别再自创。**两次跑聚合不同 = 两批不同产物**，即便用例数一样。

**找不到归档时怎么补**（本地跑，`safe-gradle.ps1` 的剩余参数会原样传给 gradle）：

```bash
pwsh -File scripts/safe-gradle.ps1 :app:testDevDebugUnitTest --rerun-tasks   # dev
pwsh -File scripts/safe-gradle.ps1 :app:testProdDebugUnitTest --rerun-tasks  # prod（CI 同构变体）
```

跑完看 `build/app/test-results/<变体>` 的 XML 汇总与本次新生成的 `.agents/diag/<时间戳>-<HEAD>-<变体>/summary.txt`。
**指纹不同就是另一次运行**，不要拿旧 `summary.txt` 当本次证据（那正是 R20 第 ④ 类假绿）。

---

## 2026-12-04 miuix 0.9.5 官方玻璃收口

- miuix `0.9.4` → `0.9.5-rc04`；AGP `9.5.3` / Kotlin `2.5.0` / Compose `1.13.0` / `compileSdk 37.2`。
- 删除 `android/third_party/miuix-ui` fork、`components/liquid/*`、`GlassDockSpecular`、
  `core/DialogGlassSpec`；顶栏 / 底栏 / 弹层 / 对话框 / 玻璃面改用官方
  `GlassTopAppBar` / `GlassNavigationBar` / `GlassBottomSheet` / `GlassDialog` /
  `glassPanel`。
- 图标从 `miuix-icons` 迁到 `miuix-icons-symbol`（97 文件 / 699 处）。
- L1 `:app:compileDevDebugKotlin` 通过；L2 `testDevDebugUnitTest` 与
  `testProdDebugUnitTest` 双全量通过：8250 例 / 0 failed。
- 未做 L4 真机外观复核；顶栏/底栏/弹层的渐变模糊与材质需用户在设备上看一轮。
