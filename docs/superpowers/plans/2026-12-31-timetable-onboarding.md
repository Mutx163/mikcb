# 轻屿课表 · 首次使用、多课表与上课时间接力清单

**唯一派工入口**　`docs/superpowers/plans/2026-12-31-timetable-onboarding.md`。适用于同一台电脑、同一 Git 工作区的多个会话。一次只接一项，做完交接，由用户派下一轮。不要派子代理、另开分支或另写进度表。

> **本轮 UI 精修派工口令，原样发给 4 个会话**
>
> 读 AGENTS.md 和 docs/superpowers/plans/2026-12-31-timetable-onboarding.md。只接 UI 精修，运行「自动认领」时把脚本里的 `$queue = 'Q'` 临时改成 `$queue = 'V'`，不改文件。先读「原功能保留与验收」，盘点本组现有操作。画布只参考视觉层级，禁止一比一照抄或按图删功能。领一组并行精修、验证、提交、回填，目标 30–60 分钟，缺实图标明未验。不要接 Q 任务或另派会话。

> **原功能派工口令，继续用于 Q 系列**
>
> 读取 AGENTS.md 和 docs/superpowers/plans/2026-12-31-timetable-onboarding.md，按「自动认领」领取一个前置已完成的空闲任务。按任务卡实现、验证、限定路径提交并回填清单，完成后停止。已有认领就跳过，无可领任务就报告阻塞。不要碰其他人的改动。

**验收依据**　[原画布 v4](kettu://artifact/art_01MB5TW8QMZ9CZC3HTD9BK2WXW) · [首次使用](kettu://artifact/art_01MB5TW8QMZ9CZC3HTD9BK2WXW/frame/welcome) · [新增第二套](kettu://artifact/art_01MB5TW8QMZ9CZC3HTD9BK2WXW/frame/profiles) · [上课时间](kettu://artifact/art_01MB5TW8QMZ9CZC3HTD9BK2WXW/frame/bells) · [交互原型](http://127.0.0.1:3425/a/weyrbuzwxyxn67ry6yakaw37lu/)。表中画框 ID 可替换链接末段。画框和验收样例只展示部分状态。功能以原应用和本表明确约定的流程变更为准，画布没画的也要保留。原型里的学校、日期、课程数和时间只作样例。

**基线**　Android Kotlin / Compose / miuix，核对至 `320379b71`。保留[课表 P0](2026-12-31-timetable-p0.md) 的教务更新预览、撤销、分档检查与整天调课。复用当前仓库、导入器和作息计算，在本地完成。不要把原型的模拟数据或存储方式搬进产品。

## 进度表

**本轮只派 V01–V04，四组同时开始，各自负责开发到验收。** Q01–Q22 保留功能开发历史，Q21 导航和 Q22 功能复核照常推进。两组进度分开统计。前置列各项都完成后可领。「待领」且无认领文件才算空闲。「完成」表示代码及本项本地验证完成，视觉、真机结果另记。末列写 `负责人 / 提交号 / 验证命令与结果 / 证据或交接`。

| 编号 | 前置 | 状态 | 交付 | 画框 ID | 交接记录 |
| --- | --- | --- | --- | --- | --- |
| Q01 | - | 完成 | 启动与返回规则 | welcome privacy | 292fcac02bb7 / 6a04d6633 / `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/guide` 82 项通过，真机未验 / M/guide/PrivacyConsentPreferences 的 `FirstRunPrivacyFlow.proceed`、`onWelcomeBack` 返回 `GuideTarget`。M/guide/UserGuideModel 用 `FirstRunChoice` 保留四选一，`TimetableEntry.onCancel` 决定返回处，写入成功才调 `afterSuccess(TimetableSuccess)`，仅 FirstRun + CoursesSaved 进外观。Q06、Q21 接新入口，旧指南保留。补修 f286afa6c7f6 / a9f1137ed / 同命令新增 3 项先失败，修复后 85 项通过 / 隐私或指南写盘失败撤销对应内存标记，重试、返回及重建不误放行，接口不变。 |
| Q02 | - | 完成 | 校历与首课日期计算 | adjust | d8ab0fbf5e49 / cdb163b5c / `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/import` 957 项通过，真机未验 / M/import/ImportSharedModel 的 `ImportWeekAlignment.Draft(originalCourses, semesterStart, semesterWeekCount, weekOffset).preview()` 返回 `courses、firstLesson、needs`。Q07、Q12 保留原课并用 copy 改参数，教务 weekOffset = firstCourseWeek - 1。SemesterStart 用本地日期时间，Inferred、Missing 待确认。与 SemesterSettingsLogic 共用 WeekCalculator，超周数返回 ReviewWeeks。 |
| Q03 | - | 完成 | 实际钟点与影响预览 | fixed extra | 800e960bd75a / 0da6e6c3a / `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/time_scheme` 229 项通过，真机未验 / M/time_scheme/TimeSchemePreview 的 `resolve(profile, course, date)` 返回钟点、来源、缺节与推算标记，固定时间保留，不能完整推算时 clock 为空。`impact(profile, proposed, proposedSettings)` 按实际课次返回前后结果和 clockChanged，校历缺失时日期为空。Q20 传入上次套用签名、教务规则 ID 和基础模板 ID 可预览到期切回。TimeSchemeUsageIndexFactory 按档案保留副本归属。 |
| Q04 | - | 完成 | 新建、复制与切换数据 | duplicate | 9ae0b3e256e4 / 720ae69a4 / `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/timetable` 575 项通过，同脚本 `-TestDir app -ExtraSources android/app/src/main/kotlin/com/mutx163/qingyu/pages/course/AddCourseEntryTimeSchemeModel.kt` 382 项通过，真机未验 / M/timetable/TimetableProfilesController 的 `prepareProfile(name)` 返回 `TimetableProfileDraft(id, name, sourceProfileId, settings)`，不写盘。同名按 ID 区分，确认空表才调 `createProfile(draft)`，复制用 `duplicateProfile(id, name)`，切换用 `switchProfile(id)`。`items()` 提供 courseCount、semesterStartDate、firstSectionStartTime。M/app/TimetableRepository 的 `replaceAllProfilesAndSettings` 支持 preferredEmbeddedSettings，失败回滚。 |
| Q05 | - | 完成 | 恢复备份与结果回传 | restore backup | 861f313e1c7f / 6a0e99aac / `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/transfer` 378 项、`pages/sync` 420 项通过，`pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain` 分别传 transfer、sync 均通过，真机未验 / Q21 仅在恢复入口给 C/transfer/DataTransferHost、C/sync/CloudBackupDetailHost 传 `onRestoreResult`。M/transfer/DataTransferImportLogic 的 `BackupRestoreResult.Success` 接 `entry.afterSuccess(TimetableSuccess.BackupRestored)` 直达首页，`Cancelled` 接 `entry.onCancel`，`Failed` 留页重试。普通传输和设置入口不传，保留撤销。 |
| Q06 | Q01 | 完成 | 欢迎页与隐私入口 | welcome privacy | 78707600ccab / 7b8f57b7b / `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/guide` 86 项通过，稍后入口绕过同意的错误样本被拦截，`pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain guide` 通过，真机未验 / Q21 接 C/guide/FirstRunPrivacyGate 的 onCompleted，导入、手填、本地与云端恢复分别到 g1.importEntry、d1.addCourse、g3.restoreFile、f.backupList，null 回首页。FirstRun 取消到 Welcome 时传 `returnToWelcome = true` 重选，设置复看仍用 UserGuideHost。壳内启动时自动申请通知权限留 Q21 调整。 |
| Q07 | Q02,Q03 | 完成 | 共用核对页与草稿 | term verify manualdate | 7ce379cb4612 / 4cd921688 / `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/import -ExtraSources android/app/src/main/kotlin/com/mutx163/qingyu/pages/time_scheme/TimeSchemePreview.kt` 962 项通过，`pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain import`、六语生成与文案检查通过，真机未验 / M/import/ImportReviewModel 的 `ImportReviewDraft(target, calendar, times, manual)` 由入口持有，C/import/ImportReviewPage 接 `onDraftChange、onBack、onConfirm`。Q14 收 `ImportReviewConfirmation(targetId, semesterStartDate, semesterWeekCount, courses, editedSections, mode)`，周次已对齐，节次为空沿用目标，Manual 走手填，Update、Replace 可调 `planApply`。未接 ImportHosts，未写盘。 |
| Q08 | Q03,Q04 | 完成 | 作息保存与隔离 | shared saved | 44f4602ea125 / 1b7c0597f / `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/time_scheme` 233 项、同脚本 `-Module pages/import` 957 项、`-TestDir app -ExtraSources android/app/src/main/kotlin/com/mutx163/qingyu/pages/course/AddCourseEntryTimeSchemeModel.kt` 382 项通过，真机未验 / M/app/TimetableRepository 的 `createTimeScheme(name, sections)` 仅存，传 `applyToActiveProfile = true` 同时套用，`applyTimeScheme(id)` 仅切本表。Q19 调 `updateTimeScheme` 默认隔离共用主模板，确认共同修改才传 `confirmedShared = 预览时的 snapshot`，`time_scheme_usage_changed` 需重新核对。Q14、Q15 扩节用 `updateTimeSchemeForImport`，失败先恢复设置再删 `Applied.createdSchemeId` 指向的副本。 |
| Q09 | Q04 | 完成 | 管理与新建界面 | profiles chooser create duplicate | eef639a73fd7 / 1c475447f / `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/timetable` 577 项通过，`pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain timetable`、`python tool/gen_compose_arb_catalog.py --check`、`python scripts/i18n-copy-gap.py --check`、`python scripts/i18n-cjk-baseline.py --check` 均通过，真机未验 / Q21 在 C/timetable/TimetableProfilesPage 传 `navigation = TimetableProfileNavigation(controller, onImport, onManual, onView)`。前两项回调接 `TimetableProfileDraft`，按 `TimetableEntry.NewProfile` 取消回新建。查看、切换成功、确认空表或复制成功走 `onView()` 直达课表。未传 navigation 保留旧回调，同名按 ID 区分。 |
| Q10 | Q01,Q04 | 完成 | 首页空态与课前提醒 | empty home remind secondempty secondhome | e5dbe9f4cfc8 / ee6f72a44 / `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/live` 211 项、同脚本 `-Module pages/timetable` 575 项、`-TestDir app -ExtraSources android/app/src/main/kotlin/com/mutx163/qingyu/pages/course/AddCourseEntryTimeSchemeModel.kt` 382 项通过，`pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain` 分别传 live、timetable 均通过，真机未验 / C/app/TimetableHost 的 `onEmptyTimetableAction(TimetableEntry.EmptyTimetable, activeProfileId, action)` 接 importCourses、addCourse:course，未接时沿用菜单，timeSchemes 与标题沿用原导航。首页调用 LiveReminderTimingHost 的 homeSnapshot 预览首课，14:00 提前 10 分为 13:50，主动开启才申请通知权限。Q21 须移除 PagesShellActivity 的启动调用 requestNotificationPermissionOnce 并同步 FirstRunPrivacyWiringGuardTest，接空表续填返回首页。 |
| Q11 | Q01 | 完成 | 首次完成后的可选外观 | appearance | 6adfe612b8d8 / d53ecf03a / `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/guide` 86 项、`pages/settings` 1100 项、同脚本 `-TestDir app -ExtraSources android/app/src/main/kotlin/com/mutx163/qingyu/pages/course/AddCourseEntryTimeSchemeModel.kt` 382 项通过，`pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain settings` 通过，真机未验 / Q21 仅在 `GuideTarget.Appearance` 调 `C/app/FirstRunAppearanceHost(wiring.settingsModel, wiring.timetable, onHome)`，onHome 刷新 settingsRevision 并回课表。预览首个有课周，返回或稍后再说丢弃试选，仅应用写入。设置仍用 AppearanceEditorHost。 |
| Q12 | Q02 | 完成 | 独立修改校历 | settings adjust | 2d28be108958 / 058c983b7 / `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/settings` 1103 项、同脚本 `pages/import` 957 项通过，`pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain settings`、六语目录与文案两项检查通过，真机未验 / Q21 沿用 `b.semester` 的 C/app/SettingsSemesterHost 和设置卡片。M/settings/SemesterSettingsLogic.saveCalendar 按档案 ID 保存校历和当前周，切档拒绝旧确认。选择器用 Q02 原课零偏移预览首课和超周提示，修正校历不平移课程，顺延留在导入核对。 |
| Q13 | Q03 | 完成 | 逐节与批量编辑 | edit quick newtime | 21a1da5f0f6a / 38b025c53 / `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/time_scheme` 232 项通过，`pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain time_scheme` 通过，真机未验 / Q07、Q14 用 M/time_scheme/TimeSchemeEditorModel.forSections(sections) 持有草稿，C/time_scheme/TimeSchemeEditorPage 中 `TimeSchemeDraftEditor(model, requiredMaxSection, onDraftChange, onBack, onConfirm)` 传目标已用最大节次，无课传 0。只在确认后回传 List<SectionTime>，返回不写盘。Q19 用原 `TimeSchemeEditorPage` 的 actionLabel、onSave 接预览，`validateForSave(requiredMaxSection)` 按目标范围校验。 |
| Q14 | Q01,Q07,Q08,Q13 | 完成 | 确认写入与新课表落盘 | second newtime secondcheck | cdd99607dc4c / cd4481612 / scripts/test-kotlin-module.ps1 的 -Module pages/import 补 TimeSchemePreview.kt、TimetableProfilesModel.kt、TimetableStrings.kt 后 966 项通过，-Module pages/time_scheme 236 项通过，-TestDir app 补 AddCourseEntryTimeSchemeModel.kt 后 382 项通过。回读覆盖重复确认、切走再切回、取消、失败回滚重试和 08:00／08:30 隔离，真机未验。 / Q15–Q18 选定目标时创建并保留 M/import/ImportConfirmation(repository, targetId, newProfile)，已有档传 ID，首启无档用 TimetableRepository.DEFAULT_PROFILE_ID，新表传 Q04 的 TimetableProfileDraft 及其 ID，预览前无需建档。用 target 和 TimeSchemePreview(baseline) 创建 Q07 核对草稿，提交 confirm(ImportReviewConfirmation, randomColorsEnabled)，周次不再顺延。仅 Result.Applied(profileId, importedCount) 继续成功流程，Rejected 检查目标或作息，Failed 可重试，Unavailable 表示已取消、写入中或已完成。退出导入调 cancel()，从编辑返回保留同一实例。旧导入入口保留，新路径确认时一次写入，模板共用时只改目标档。 |
| Q15 | Q14 | 完成 | 导入入口、表格与日历 | source secondsource mismatch | b851207a35f1 / 4569a7894 / `scripts/test-kotlin-module.ps1 -Module pages/import` 补 TimeSchemePreview.kt、TimetableProfilesModel.kt、TimetableStrings.kt 后 968 项通过，复现日历 08:30 被改为 08:00 后修复，两种选择均已回读。`scripts/compose-style-lint.ps1 -Domain import`、六语目录与两项文案检查通过，系统选文件取消与外部打开已核对接线，真机未验 / Q21 给 C/import/ImportEntryHost 的已有档入口传 `onNewProfile`，新表传 `newProfile` 草稿隐藏新建。给 IcsImportHost、SpreadsheetImportHost 传按目标 ID 和草稿保留的 `confirmation: ImportConfirmation`，`onImported(profileId)` 只处理成功并负责导航，退出走 `onBack`。外部打开不沿用其他入口草稿，默认锁定当前档并沿用 ImportShellBridge。 |
| Q16 | Q14 | 完成 | 教务网页日期去重 | school webdate webverify | e1a22750ccaf / 98308a8ce / `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/import` 补 TimeSchemePreview.kt、TimetableProfilesModel.kt、TimetableStrings.kt，旧宿主提前写校历被拦截，修复后 969 项通过，含日期、首周、取消、逐条更新与撤销。`pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain import` 通过，真机未验 / Q21 给 C/import/warehouse/WarehouseWebLoginHost 传已有档 targetId 或待建 newProfile，未传沿用当前档，成功走 onImported。网页确认优先，回放读 semesterConfig，缺日期在 ImportReviewPage 补一次，确认走 Q14。经用户确认在实际选校空态 WarehouseCourseImportPage 用 onBack 换来源，Q15、Q21 保留来源页返回路径。 |
| Q17 | Q14 | 完成 | 截图导入 | source term second | 89f524d31da3 / 65b1f5168 / `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/import` 补 TimeSchemePreview.kt、TimetableProfilesModel.kt、TimetableStrings.kt，复现切档误覆盖后修复，969 项通过。`pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain import`、六语目录及两项文案检查通过，全局与真机未验 / Q21 给 C/import/warehouse/AiImageCourseImportHost 传选定目标时保留的 `confirmation: ImportConfirmation`，新表用草稿及其 ID，`onImported(profileId)` 只接成功，退出调 onBack。旧入口默认锁定当前档并沿用 ImportShellBridge。返回纠错保留校历和作息，切档拒绝旧确认，已回读验证同名新旧表隔离。 |
| Q18 | Q14 | 完成 | 手填首课与日常加课 | manual manualdate daily selector fixed | 69e806e49ad0 / 913825267 / `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/course` 286 项通过，追加 Q07、Q14 相关源码、两组导入测试和两项临时仓库回读后共 317 项通过，`pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain course` 通过，真机未验 / Q21 在 C/course/AddCoursePage 仅给 FirstRun、EmptyTimetable、NewProfile 传 `manualConfirmation = 选定目标时保留的 ImportConfirmation`，首启无档用 DEFAULT_PROFILE_ID，新表传草稿及其 ID。核对返回保留表单、校历和作息，退出表单取消并走 onBack。仅写入成功回调 `onManualSaved(profileId)`，接 entry.afterSuccess(TimetableSuccess.CoursesSaved)。日常长按新增和编辑沿用原 onSave。 |
| Q19 | Q08,Q13 | 完成 | 上课时间与模板管理 | bells impact library switch shared saved | d4f69fd3ebaf / 40f5ad0a4 / `pwsh -NoProfile -File scripts/test-kotlin-module.ps1 -Module pages/time_scheme` 244 项通过，`pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain time_scheme`、六语目录及两项文案检查通过，真机未验 / Q21 保留 `d3.timeSchemes` → `TimeSchemeManagementHost` 与 `d3.timeSchemeEditor` → `TimeSchemeEditorHost`，`pendingTimeSchemeEditId` 空串表示从本表节次新建草稿，null 表示无编辑请求。仅存后关闭和返回均不应用，主动切换另行预览。共用模板默认只改本表，确认共同修改才传预览快照。 |
| Q20 | Q03,Q08 | 完成 | 校区、冬夏与课程例外 | place season course extra | e6f980eb8b6a / ec58a36fe / `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/time_scheme` 238 项、同脚本 `pages/schedule` 74 项、`pages/course` 285 项通过，三域 `pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain`、六语目录和文案检查通过，真机未验 / Q21 在 ShellPageIndex 的 LocationTimeMatchHost 和 ShellWiring 的 CourseActionSheet 各传 `snapshot = snapshot`，接入当前档真实排课与钟点来源。未传时只显示命中地点和原详情。日期规则页已接结束次日提示，手建规则不自动切回。预览走 `snapshot.previewWithRules(prefs).activeCourseTime(course, date)`，未写模板。 |
| Q21 | Q05,Q06,Q09,Q10,Q11,Q12,Q15,Q16,Q17,Q18,Q19,Q20 | 完成 | 统一导航与真实入口联通 | welcome secondhome chooser | 740e580ab7a7 / 110a49e7f、43b67e7a1（整合 272b7dcca 并本地快进） / `pwsh -NoProfile -File scripts/test-kotlin-module.ps1 -Module` 依次验 pages/shell 329、pages/guide 87、pages/import 974、pages/timetable 577、pages/live 211、pages/course 286、pages/time_scheme 246、pages/schedule 74、pages/transfer 378、pages/sync 420、pages/settings 1103；同脚本 `-TestDir app` 382。import 补 TimeSchemePreview.kt、TimetableProfilesModel.kt、TimetableStrings.kt，app 补 AddCourseEntryTimeSchemeModel.kt。工作树与合入后的 main 各 5067 项通过，含 DiagnosticsWiringGuardTest、RootEntryBackGuardTest、FirstRunPrivacyWiringGuardTest、TimetableNavigationGuardTest 和真实仓库回读；前轮 L0 约 247 秒，main 复验 157 秒。90 文件局部 Compose 编译 36.5 秒、0 错误，非全局构建。日志分别在两处 `.agents/diag/l0-*-43b67e7a1.log`，局部编译证据在 Q21 工作树 `build/q21-compose-check-ca9efa4a/{sources.args,compiler.log,result.json}`。 / 保留首启四入口、取消重选、旧指南与启动迁移；仅首启存课成功进外观，恢复成功直达课表、失败留页。按入口保留档案 ID 与新表草稿，文件/截图重新选来源新建确认，日常加课、外部文件和首页快捷导入保持原能力。文末八路径的本地核验覆盖稍后补录、网页日期 0/1 次补问、各来源与恢复、08:00/08:30 隔离、空表/复制、三种作息范围、教务更新撤销；新老用户的提醒模型已验 14:00 提前 10 分为 13:50、换档按新表预览、同源偏好与仅主动开启申请权限。新增「周视图 → 更多 → 上课前提醒 → 切换课表」在当前基线仍有星期栏上方提醒按钮，V03 待合；Q22 须在 V03 合入后重验移入更多、列表/宫格、已开/未开不占课表行与星期栏位置。文末全部真实操作、重开与系统权限拒绝/返回、44 帧、浅深色/320dp/1.3 倍字均无真机或实图证据，保留未验；全局未跑、未碰设备、未推送发布。保留 Q01–Q20、V01–V04 代码与记录，主检出 9 个无关未提交文件及暂存区已逐字节保留。 |
| Q22 | Q21 | 待续 | 独立复核与交付 | 全部 | 2027-01-01 主会话补验代码通过：8605 项完整开发版单测零失败，含界面编译；11:05 安装包已完成管理、取消、导入入口、模板编辑与提醒实机抽查；剩余首启、实际写入和多环境待续，见文末，原记录保留 / 8ac6db9ffc6c / 跨域回归 36e4b7b49，任务板独立提交见 Git 历史 / 独立复核 main 6e1d91ff1 的 Q01–Q21、V01–V04；期间 5c0295803 仅改文档站更新日志，已快进纳入。本地按域 L0 最终有效 5070 项通过（shell 329、guide 87、import 975、timetable 578、live 212、course 286、time_scheme 246、schedule 74、transfer 378、sync 420、settings 1103、app 382），首轮约 283 秒，新增回归后 import 42 秒、live 14 秒；6 域样式与 3 项六语检查通过。新增真实仓库重载：秋季 6 门 08:00 / 20 周 / 2026-09-07 与春季 5 门 08:30 / 18 周 / 2027-02-22 取消、一次确认、重复确认、反复切换均隔离；提醒开关两态及两档不同提前分钟重载后分别保留，14:00 提前 10 分为 13:50，换表按目标课程重算。44 帧及原功能保留已逐组核对源码、写入和返回路径，未发现需重开责任项的已确认回归。列表/宫格菜单实操、星期栏实际位置、系统权限、重启和视觉均待真机/实图；本轮无 UI 实操证据，不报视觉通过。详见文末 Q22 证据，日志在保留工作树 .agents/diag/q22-6e1d91ff1/；不跑全局、不碰设备、不推送发布。 |
| V01 | Q06,Q11 | 完成 | 欢迎与个性化 | welcome privacy appearance | f63ea9d41f0d / 106d48784、75aca871c / `pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain` 分别传 guide、settings 均 0 违规，`pwsh -NoProfile -File scripts/test-kotlin-module.ps1 -Module` 传 pages/guide、pages/settings 分别 87、1103 项通过，同脚本 `-TestDir app -ExtraSources android/app/src/main/kotlin/com/mutx163/qingyu/pages/course/AddCourseEntryTimeSchemeModel.kt` 382 项通过，两文件独立 Compose 编译通过 / 首启导入、手填、恢复、稍后 → 欢迎页主次按钮和右上角稍后添加 → 未同意先过隐私页，失败留页、返回重选，恢复仍选本地或云端，隐私测试通过。首次存课后四行下拉 → 放大首个有课周，11 色勾选、明暗、材质和菜单直接选 → 仅底部应用写入，右上角稍后再说或返回丢弃试选，保存失败留页。复看权限与完整编辑器保留。源码互查 V02 6915a3511 四来源、配色及文件确认，缺日期禁确认，取消不写、失败留页，成功才回传。未见入口丢失。测试日志在 V01 工作树 `.agents/diag/l0-*-20270101-000339-106d48784.log`。无渲染截图，视觉待验，浅深色、320dp、1.3 倍字体长名、按钮遮挡、滚动与互查仅静态核对，真机未验。 |
| V02 | Q07,Q15,Q16,Q17,Q18 | 完成 | 导入与核对 | source secondsource term webverify verify manualdate second secondcheck mismatch | edd5070ae8bc / 6915a3511 / `scripts/test-kotlin-module.ps1 -Module pages/import` 补 TimeSchemePreview.kt、TimetableProfilesModel.kt、TimetableStrings.kt，974 项通过，`scripts/compose-style-lint.ps1 -Domain import` 0 待修、0 过期，两页 Compose 定向编译及文案检查通过。证据在 V02 工作树 `.agents/diag/l0-import-20261231-235951-45887299d.log` / 对照 45887299d，四种图标入口仍在资料组，已有表传入新建回调才显示新建和「当前课表」，新表显示名称。配色移除彩色图标，偏好加载后可开关，开启可选色组。首课钟点由行内改为大字，课名与教室分列，清单改为按需展开，已选日期从摘要的修改校历进入。缺日期、固定、推算和覆盖风险独立可见。导入及手填显示数量，已有内容且非手填可切换覆盖并在底部确认目标。文件冲突弹窗可返回重选，截图返回纠错，教务空闲时从更多菜单检查差异，有记录可撤销。以上入口核对源码，网页日期、文件两种钟点、手填、切档、取消与失败重试均有单测。复看 V01 106d48784 欢迎四入口与隐私、应用及跳过源码，未见入口丢失。C/import 两页 @Preview 已补，浅深色、320dp、1.3 倍字体无实图，视觉待验，互看实图、真机与总导航联调未验。 |
| V03 | Q09,Q10 | 完成 | 空课表、多课表与提醒入口 | empty home remind secondempty secondhome profiles chooser create duplicate | f3a2428ce16b / e76eeaa21（含 22e7a0539、c22159857、fb606ffde），bc09ae863 整合 Q21 主线 85c5f5464，d508f8612 再整合发布说明提交 3f728e2e0，均本地快进 / 合入后的 main 跑 `pwsh -NoProfile -File scripts/test-kotlin-module.ps1 -Module` 传 pages/timetable、pages/live，578、211 项通过，共 789 项，最新复验约 26 秒；`pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain` 传 timetable、live 均 0 待修、0 过期；`python tool/gen_compose_arb_catalog.py --check`、`python scripts/i18n-copy-gap.py --check`、`python scripts/i18n-cjk-baseline.py --check` 均通过，六语新增说明和目录一致 / 前后差异：空表顶栏横排 → 网格前可滚动卡片，图标、上下导入主按钮和手填次按钮，上课时间仍可达；整表无课按全部课程判断，本周无课可翻周，考试和日程仍在网格，日周月、顶部菜单、长按空格及拖选多节沿用原回调。独立提醒按钮 → 整表有课的周视图更多菜单只追加一次，列表和宫格共用完整条目与回调，空表、预览、日月不加；标题和星期栏间及网格底部无提醒行，切档重建提醒状态。首课 14:00 提前 10 分为 13:50、换档按新表预览已单测；首页与完整设置共用存储，仅主动开启缺权限时申请，拒绝返回的接线已核对。管理当前档 → 底色加文字，课程数/开学日/第一节对齐，窄屏改纵排，复制次按钮与查看/切换主按钮区分；重命名、清空当前表、删除及确认保留，最后一套限制、情侣档只读保留。新建/复制旧弹窗 → 大面板只滚表单、底部确认取消与系统栏让位，表单名称单行，管理与空态长名称两行省略；导入/手填只交草稿，稍后添加才建表，失败留页，按 ID 复制同名非当前档与副本修改隔离已回读，六语说明调整时间只影响新表。源码互看 V04 当前作息首卡、编辑及批量入口，空表上课时间可达 / 证据在保留的 V03 工作树 `.agents/diag/l0-timetable-20270101-093537-d508f8612.log`、`l0-live-20270101-093537-d508f8612.log`、`v03-latest-style-i18n-checks.log`、`v03-acceptance.json`；真实仓库及源码证据见 TimetableProfilesControllerTest、ProfileDuplicateGlobalSettingsContractTest、TimetableProfilesDialogGuardTest、ReminderTimingModelTest。范围仅 10 个 V03 文件，最初 9 个未提交文件及暂存区原样保留，随后由发布说明会话提交为 3f728e2e0，最新整合保留该提交且文件字节仍一致、主检出与暂存区干净，证据见 `v03-main-before.json`、`v03-main-after-code-merge.json`、`v03-main-before-latest-merge.json`、`v03-main-final.json` / 无渲染截图，浅深色、320dp、1.3 倍字、键盘确认取消、长名称、菜单实操、提醒已开/未开及切档的星期栏实际位置、V03/V04 实图互查均视觉待验；系统权限拒绝/返回、重开与真机未验，Q22 合入后补验。全局未跑、未碰设备、未推送发布，保留 Q01–Q20、Q21 及 V01/V02/V04 全部代码和交接。 |
| V04 | Q13,Q19,Q20 | 完成 | 上课时间与模板 | bells quick library impact switch shared saved | f63fc84c4c7c / 7de1c3156 / `pwsh -NoProfile -File scripts/test-kotlin-module.ps1 -Module pages/time_scheme` 246 项通过，临时抽取摘要逻辑另验 8 例通过，`pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain time_scheme` 0 违规，局部 Compose 编译、六语生成与文案检查通过 / 证据见 `TimeSchemeManagementModelTest`、`TimeSchemeUsageIndexFactoryTest`、`TimeSchemeWiringGuardTest` 与工作树 `.agents/diag/l0-time_scheme-20261231-235929-45887299d.log`。前 3 节 → 前两节及各时段首节，可展开收起。模板更多 → 当前在首卡、其他在各自卡右上角，课表或课程引用时可查看使用情况，仅其他模板可应用。两处均保留编辑、改名、复制、文件及二维码分享，正在使用或有引用不可删除。无模板也可从首卡编辑 → 顶部批量设置，下方点节次逐节改，增减与重置沿用原限制。保存 → 预览列明影响与例外，仅存后关闭或返回均不应用，共用模板仅改当前会隔离，明确共同修改才更新引用，引用变化拒绝写入。校区与冬夏 → 自动切换下的地点匹配和日期规则，命中地点、日期边界、单条指定及固定时间例外已核对。以上为源码与本域测试结果。V03 在制首屏源码互看，空表「上课时间」可达，管理页保留只读限制。无渲染截图，浅色、深色、320dp、1.3 倍字及 V03 实图互查均视觉待验，菜单实操、真机与全局未验。 |

## 自动认领

先读根目录规则，跑 `git status --short` 和 `git log --oneline -5`。核对近期同主题提交，已有实现就复核补缺。用 PowerShell 7 在仓库根运行下段。占位文件写在本工作区 Git 元数据目录，不进提交。认领时无需改进度表。把输出的唯一代号带入交接记录，换会话不能冒领。

~~~powershell
$board = 'docs/superpowers/plans/2026-12-31-timetable-onboarding.md'
$queue = 'Q'
$claims = Join-Path (git rev-parse --path-format=absolute --git-common-dir) 'qingyu-start-1231'
[void][IO.Directory]::CreateDirectory($claims)
$owner = [guid]::NewGuid().ToString('N').Substring(0,12)
$jobs = foreach ($line in Get-Content -LiteralPath $board -Encoding utf8) {
    if ($line -match '^\| ([QV]\d{2}) \| ([QV0-9,\-]+) \| ([^| ]+) \|') {
        [pscustomobject]@{ Id=$Matches[1]; Needs=$Matches[2]; State=$Matches[3] }
    }
}
$done = @($jobs | Where-Object State -eq '完成' | ForEach-Object Id)
$mine = foreach ($job in $jobs) {
    if (-not $job.Id.StartsWith($queue)) { continue }
    if ($job.State -ne '待领') { continue }
    if ($job.Needs -ne '-' -and ($job.Needs.Split(',') | Where-Object { $_ -notin $done })) { continue }
    $path = Join-Path $claims ($job.Id + '.claim')
    try { $stream = [IO.File]::Open($path, 'CreateNew', 'Write', 'None') }
    catch [IO.IOException] { if (Test-Path -LiteralPath $path) { continue }; throw }
    try { $stream.Write([Text.Encoding]::UTF8.GetBytes("$owner $(Get-Date -Format o)")) }
    finally { $stream.Dispose() }
    $job.Id
    break
}
if ($mine) { "领到 $mine / $owner / $path" }
if (-not $mine) { '暂无可领任务。检查前置、阻塞和现有认领。' }
~~~

- 领到后立刻重读本行、前置交接和目标文件 diff。状态已变或撞到别人的修改，释放自己的占位并避开该项，勿改别人的文件。检查占用用 `Get-ChildItem -LiteralPath $claims -Filter '*.claim'`。若会话异常退出，先查提交、未提交改动和原负责人交接，确认无人继续才接管，不按时间抢占。
- **共享文件排队**。凡需改六份 `i18n/*.arb` 和生成目录、页面索引及其数据源，先用同样的 `CreateNew` 方式独占 `shared.claim`，再读最新文件，改、生成、检查、按路径提交后释放。锁被占用先做本项其他工作。不得把别人的索引变化混入提交。需要移除功能或迁移时按仓库要求同步原→现对照表。新增整页与索引须同一次提交。
- **回填也排队**。业务提交完成后，独占 `board.claim`，重读最新版，只改本行状态和末列，完成时勾选对应任务卡。Q21、Q22 可同步填写文末验收证据，Q22 发现回归可重开受影响项。保留表格列数，单独按路径提交本文件，放开表锁，再释放自己任务的占位。用 `Remove-Item -LiteralPath` 只删内容匹配自己代号的文件。清单或共享文件锁均在操作结束时释放，不能在等待另一个锁时持有。
- 卡住写「阻塞」，主动交接未完工作写「待续」，都记录已提交部分、失败证据、下一步和解除条件，释放自己的占位。条件满足后，接手者在表锁内改回「待领」再认领。避免孤立半成品。无可领项时只汇报，勿自行开新任务。

若调度方已分配独立工作目录，开工先对照主线进度。所有会话共用上面的认领目录。分支提交后由集成人按最新主线合入本组改动、回填对应行再释放认领，避免分支旧清单覆盖其他组。沿用当前工作区的会话按上文常规流程办理。

## 本轮 UI 精修 · 四组并行

从四组具备开工条件起计时，目标 30–60 分钟。前 5 分钟确认画框、文件和差异。第 5–30 分钟优先做好每组首屏，高风险状态随改随测。第 30–45 分钟补齐深色、小屏和大字，分组提交。余下时间用合入后的版本交叉检查和修正。提前达标即可交付，超时写清剩余问题，不能靠省略验收赶进度。

**共同标准**　每屏有一个最明确的操作。统一沿用项目标题、卡片边距、字体和主题色。优先用 miuix 原生组件，保留原有手势、返回、保存和无障碍语义。只改下列 C 目录里的界面及直接相关的测试，不改公共组件、存储、总导航、导入算法或回调签名。需要文案或索引时按上文串行提交，先做其他布局。估算为界面改动行数，动手前按实际范围执行仓库确认规则。

- [x] **V01 欢迎与个性化**　写 `guide/UserGuidePage`、`settings/AppearanceEditorPreviewStage` 首启部分，约 100–180 行。[欢迎](kettu://artifact/art_01MB5TW8QMZ9CZC3HTD9BK2WXW/frame/welcome)保留品牌图标和留白，使用主题浅色衬底，突出导入，手填、恢复和稍后导入有清晰层次。隐私同意仍必经。[外观](kettu://artifact/art_01MB5TW8QMZ9CZC3HTD9BK2WXW/frame/appearance)放大首个有课周的可读区域，课名和配色可辨。直接展示可选色和选中标识，明暗、材质、菜单用可见选项替代四行下拉。切换即时预览，跳过不保存试选。核验 guide、settings，复看指南和设置内完整编辑器不受影响。
- [x] **V02 导入与核对**　写 `import/ImportEntryPage`、`import/ImportReviewPage`，约 100–180 行。[导入](kettu://artifact/art_01MB5TW8QMZ9CZC3HTD9BK2WXW/frame/source)保留四种资料的图标和分组，目标课表名明确，配色降为次要选项。[核对](kettu://artifact/art_01MB5TW8QMZ9CZC3HTD9BK2WXW/frame/term)让首课起止钟点最醒目，课名和教室分列，日期、星期、周次、节次作辅助信息。课程清单按需展开，底部确认操作清楚显示数量或更新范围。已选日期只给摘要与修改入口，缺失、固定、推算和覆盖风险不能折叠隐藏。核验 import，覆盖网页已选日期、文件时间冲突、手填首课及第二套课表。
- [x] **V03 空课表、多课表与提醒入口**　写 `timetable/TimetableWeekPage` 空态、顶栏菜单和 `timetable/TimetableProfilesPage`，约 170–280 行。[空课表](kettu://artifact/art_01MB5TW8QMZ9CZC3HTD9BK2WXW/frame/empty)用图标、短标题、上下排列的导入和手填按钮，保留上课时间次入口。本周无课仍能翻周。[管理](kettu://artifact/art_01MB5TW8QMZ9CZC3HTD9BK2WXW/frame/chooser)用底色和文字标明当前，课程数、开学日、第一节对齐，复制与切换区分主次。[新建](kettu://artifact/art_01MB5TW8QMZ9CZC3HTD9BK2WXW/frame/create)用原生整页或可滚动大面板分开名称、沿用作息和三种添加方式，说明更改只影响新表。核验 timetable，键盘打开仍可确认和取消，复制、只读档和长名称均可用。
- [x] **V04 上课时间与模板**　写 `time_scheme/TimeSchemeManagementPage`、`TimeSchemeEditorPage`、必要时同域 `TimeSchemeManagementDialogs`，约 120–220 行。[上课时间](kettu://artifact/art_01MB5TW8QMZ9CZC3HTD9BK2WXW/frame/bells)突出当前课表和真实钟点，摘要覆盖实际存在的上午、下午、晚间，保留展开全部。让批量设置容易找到，沿用原编辑入口，逐节编辑仍可达。[模板](kettu://artifact/art_01MB5TW8QMZ9CZC3HTD9BK2WXW/frame/library)分开当前、其他作息和自动切换，删除重复的「正在使用」禁用按钮。核验 time_scheme，检查无模板、仅存、仅改当前、共同修改、校区及冬夏例外，影响范围确认前可见。

### 原功能保留与验收

**V03 同步修正 Q10 的首页提醒入口。** [首次有课](kettu://artifact/art_01MB5TW8QMZ9CZC3HTD9BK2WXW/frame/home)和[第二套有课](kettu://artifact/art_01MB5TW8QMZ9CZC3HTD9BK2WXW/frame/secondhome)表达的是可以主动设置提醒。周视图标题与星期栏之间不放独立按钮，网格底部也不固定占一行。整表有课时在现有「更多」菜单提供一次「上课前提醒」，列表和宫格都可用，不挤掉原条目。沿用 `onOpenReminder` 打开当前课表首课预览，开关状态和提前分钟在弹窗内显示。保留「设置 → 超级岛与通知 → 提醒时段」完整入口。空表和预览不加快捷项，不自动弹窗。Q21 负责取消启动时自动申请通知权限，Q22 按文末路径复核。Q10 已完成记录保留。

**功能优先。** 画框放不下就调整布局。突出主操作时保留次要操作、更多菜单、手势、无障碍入口和原有触发条件。不能把可操作项换成静态摘要，不能为贴图隐藏风险或删减测试。V04 仅可去掉重复且无操作的「正在使用」禁用按钮，当前作息仍须可辨认、可管理。

各组对照精修前 `45887299d` 的实际页面、菜单和调用方，遇到更早的入口变化再查引导改造前 `b5d48880f`。以下是容易漏掉的功能，未列出的原有能力同样保留。

- **V01**　首次可导入、手填、从本地或云备份恢复、稍后导入。保留隐私同意、全部预设色、明暗、材质、菜单样式、应用及跳过。设置内完整外观编辑和复看指南的权限检查仍可用，无须把高级设置搬到首启。
- **V02**　保留四类导入、已有课表导入时的新建入口、随机配色及开启后的色组选择。核对页能展开课程、修改已选日期。文件时间选择、截图纠错、教务更新差异、覆盖确认和撤销仍按原条件可用。取消、返回、失败重试不得误写另一套课表。
- **V03**　除复制、切换外，检查更多菜单中的重命名、清空当前表、删除及确认，保留最后一套限制和情侣课表只读。区分整表无课、本周无课、无课程但有考试或日程。空态不遮挡已有内容，保留翻周、日周月切换、顶部菜单、长按空格和拖选多节加课。
- **V04**　分别打开当前和其他作息的更多菜单，核对查看使用、应用、编辑、改名、复制、文件和二维码分享、删除与引用限制。保留逐节编辑、增减节次、重置、批量生成、保存范围确认、校区匹配和冬夏切换。

**合入前**，已开工的独立目录和集成人先用 `git show main:docs/superpowers/plans/2026-12-31-timetable-onboarding.md` 读最新要求。各组在原交接列记录变动及高风险项的「原操作 → 现在从哪里进入 → 触发条件 → 验证结果或未验」，可引用已有证据。互查时从入口追到实际执行和返回，覆盖正常、取消、异常及受限状态。集成人对照基线和待合入差异，发现入口消失、无法触达、点了无效、写错目标或测试覆盖缩水，交原责任组修复并复验，不能标完成。无需新增任务或会话。

### 视觉交付标准

1. 每组对照链接中的画框，在正常浅色屏检查首屏主次，再用深色、窄屏与 1.3 倍字体检查长名称、按钮、遮挡和滚动。重点看时间能否一眼读出、当前课表能否一眼认出、下一步是否明显。不能用颜色作为唯一标记。
2. 各组并行跑本域样式检查与相关模块验证，复用前置行记录的额外源码参数。每组回填至少一处前后差异、实际渲染证据位置和未验项。优先用已有 Compose 渲染预览或用户提供的应用截图。没有实图写「视觉待验」，不能用画布、源码检查或测试数代替视觉通过。不得自行操作用户设备。
3. V01 与 V02、V03 与 V04 两两互看对方首屏，发现问题由原组修复，复看结果记在各自末列。无需新增验收会话。合入后沿用 Q22 的首次导入和新增第二套路径走查。Q22 若已先完成，只补验受影响路径。四组证据齐全、互查通过、无未解决的遮挡或错误引导，才可报视觉验收通过。

## 共用约定与写入边界

- 代码根为 `android/app/src/{main,composeP1,test}/kotlin/com/mutx163/qingyu/`。下文 `M` 指 main，`C` 指 composeP1，省略前缀的域名位于各自的 `pages/` 下，文件名省略 `.kt`。测试在 test 同域。每项只写名下文件和直接相关的测试、新增同域实现。其他文件只读。必须跨界时先在交接列写清受影响项和接口，协调为串行。
- **按用户操作传递上下文**。Q01 定义首次、空表续填、已有课表导入、新建草稿和日常加课的去向。Q02 给出校历与日期依据，Q03 算真实时间，Q04 提供建表参数。Q07 组合核对草稿，Q14 接收确认结果并提交。各生产方在本行写出函数或类型及路径，消费方先读真实签名。沿用已有工程类型，禁止用课程数猜首启、用课表名识别目标或用今天冒充已确认日期。
- **冲突文件**。`M/app/TimetableRepository` 如需变更仅按 Q04 → Q08 → Q14 顺序提交。Q09 只用 Q04 公开行为。Q13 不写 `C/app/TimeSchemeHost`，留给 Q19。Q15 独占 `C/import/ImportHosts`。Q21 独占 `M/pages/{PagesShellActivity,ShellPageIndex,ShellWiring,ShellRoute,shell/ShellPageCatalog}`。各页先提供可验证的输入、返回结果及兼容旧入口的调用方式，不抢改总导航，不留点了无反应的按钮。共用文案映射和共用测试若多人要写同样排队。
- **完成一个任务**　先复现本项风险，对会改数据或流程的分支先用真实实现证明旧行为，再最小修改并复跑。仅界面变化按现有界面检查。遵守 AGENTS.md 的大改确认、miuix、文案、索引和 Git 规则。先报本项实际文件和预计行数，需确认的改动按用户授权范围做。应用与原型有差异时保留原有数据和既有入口能力，写明取舍。

## 任务卡

### 第一批可独立实施

- [x] **Q01 启动与返回规则**　写 M/guide 的 UserGuideModel、PrivacyConsentPreferences，按需调整 StartupFlowPreferences。先读 C/guide/FirstRunPrivacyGate 和 M/pages/PagesShellActivity。用明确的入口和返回目标承接导入、手填、恢复、稍后导入，区分同意隐私、已看指南和已成功添加课程。验 FirstRunPrivacyGateTest、UserGuideModelTest，覆盖未同意退出、写失败不放行、同意后返回重选不重复勾选、老用户直达首页、跳过后重启不拦截。交给 Q06、Q10、Q11 和 Q21。
- [x] **Q02 校历计算**　写 M/import/ImportSharedModel 中的 ImportWeekAlignment 及同域首课推算，复用 SemesterSettingsLogic 和现有教务周次换算。输入原始周次、开学日、总周数、顺延量和来源，区分网页已确认、文件提供、推算与缺失。输出调整后的周次、首个真实上课日和应补项。验 2026-09-07 开学、第 2 周周一为 09-14，顺延 1 周为 09-21，再次编辑不累加；单周、跨月、课程超周数、无课可预览。不得写盘。
- [x] **Q03 有效上课时间**　写 M/time_scheme 的预览计算和 TimeSchemeUsageIndexFactory，读取 M/core/TimeSchemeLogic、M/app/TimetableHostLogic 与现有日期规则。按目标课表、排课和实际日期输出起止时间、来源、变动范围、固定时间例外与缺少节次。不另写一套优先级。验内置作息、单条指定、同课程 ID 出现在副本、地点、冬夏、固定时间不变、节次不足标推算，不悄悄覆盖或截断。用 TimeSchemeUsageIndexFactoryTest 和同域回归。
- [x] **Q04 课表档案**　写 M/timetable/TimetableProfilesController、TimetableProfilesModel。现有 createProfile 会立即激活，只在确认时调用写入；生成新建参数不落盘。新表沿用来源实际作息，含未建模板的自定义节次，独立校历，不带走原课程或调课规则。复制走 duplicateProfile，保留源档内容及本机全局外观，支持确认名称。提供课程数、开学日、第一节时间。验 TimetableProfilesControllerTest，覆盖重名、空名、只读情侣档、非当前档复制、失败回滚和重载切换。保留重命名、删除与清空限制。
- [x] **Q05 恢复备份**　写 C/transfer/DataTransferHost、C/sync/CloudBackupDetailHost 相关恢复分支及对应模型。保留本地和现有云备份的范围确认，提供成功、取消、失败结果给 Q21。恢复成功沿用备份课程、校历、作息与调课规则，直达恢复后的课表，不再确认开学日或挑外观。验 DataTransferImportLogicTest、CloudBackupDetailWiringTest，取消选文件、损坏文件、恢复失败均不冒报成功，不改旧档。来源选择界面由 Q06 接。

### 页面和数据能力

- [x] **Q06 欢迎与同意**　写 C/guide/{UserGuidePage,UserGuideHost,FirstRunPrivacyGate}。欢迎首屏可选导入、手填、恢复、稍后导入，按 Q01 续接所选操作。跳过导入仍需完成必要的隐私同意。保留政策阅读、拒绝退出、从设置重新查看指南和老用户迁移。验 FirstRunPrivacyWiringGuardTest，分别从四入口返回，不能自动跳到权限页或旧日期页。
- [x] **Q07 共用核对页**　写 M、C/import 下的核对模型和视图，复用 ImportFlowModel，勿改 ImportHosts。接入 Q02、Q03。展示目标名称、课程列表、首课日期/星期/周次/节次/钟点，校历可改、节次可展开。已选开学日只显示摘要和「修改校历」，缺失才就地补齐，手填复用同一规则。验展开折叠、改日再改作息、返回保留输入、取消不写盘、已有课表保留更新或覆盖选择。向 Q14 交付确认事件。
- [x] **Q08 作息保存范围**　写 M/app/TimetableRepository 的模板写入路径及 M/time_scheme 相关逻辑。核对 createTimeScheme、updateTimeScheme、applyTimeScheme 和导入更新的作用范围。「仅存为模板」不切换，改共用作息默认只改本表，明确选择共同修改才影响已列出的引用。验 TimetableRepositoryTimeSchemeTest、TimetableRepositoryImportTimeSchemeTest，保存后重读两表、取消和失败无残留，保留单条指定和地点规则。向 Q14、Q19 暴露真实写入方式。
- [x] **Q09 管理与新建**　写 C/timetable/TimetableProfilesPage 及同域新建界面。标出正在使用、课程数、开学日和第一节，区分查看、切换、复制。新建显示沿用谁的时间，导入或手填只交出草稿，「稍后添加」明确创建并切到新空表。对照 TimetableProfilesDialogGuardTest，验返回不建表、复制后改名不改原档、切换不重走首启。向 Q21 交付各入口事件。
- [x] **Q10 首页与提醒**　写 C/app/{TimetableHost,LiveDisplayHost}、C/timetable/TimetableWeekPage、C/live/ReminderTimingPage 相关分支。无课程时可导入、手填、查看上课时间，只有本周无课不能误报空课表。标题可进管理。有课后提醒可选，用户主动开启时才请求相应权限。验空表稍后补录、切换后刷新、首课 14:00 提前 10 分钟预览 13:50、拒绝仍可看课表。复用 ReminderTimingModelTest。
- [x] **Q11 外观**　写 C/app/AppearanceEditorHost、C/settings/AppearanceEditorPreviewStage 和首次使用的外观选择内容，复用 M/guide/GuideSettingsMapping。首次直接导入或手填成功后用刚保存的课表预览明暗、配色与菜单样式，提供跳过。返回或跳过不撤销课程、不误存试选外观。跳过导入、恢复、日常操作和第二套课表不再自动展示。验 GuideSettingsMappingTest、AppearanceEditorDataContractTest 与设置重进。
- [x] **Q12 课表设置**　写 C/app/SettingsSemesterHost、M/settings/SemesterSettingsLogic。保留单独修改开学日、周数与校准当前周的路径，标明作用课表，复用 Q02，区分修正校历和移动原始周次。验 SemesterSettingsLogicTest，开学前、周数缩短、切回另一表与取消更改，不重复平移课程。
- [x] **Q13 作息编辑器**　写 C/time_scheme/{TimeSchemeEditorPage,TimeSchemeQuickGenerateSheet}、M/time_scheme/{TimeSchemeEditorModel,TimeSchemeQuickGenerateInput}。同一编辑器支持逐节、分时段起始钟点、节数、时长、课间与大课间。向核对页返回调整后节次，独立编辑交给 Q19 预览。验 TimeSchemeQuickGeneratePreviewTest、TimeSchemeEditorOverlapPolicyTest，覆盖重叠、跨时段、删去已用节次、返回保留草稿、退出不写盘。

### 写入与各入口接入

- [x] **Q14 确认写入**　写 M/import 共用确认逻辑及必要的 M/app/TimetableRepository 写入，组合 Q04、Q07、Q08、Q13。目标固定为已选档案 ID 或待建草稿，预览前不调用会切换档案的写入。首次、续填、第二套和已有档更新共用一次确认；复用原有事务、回滚和更新机制。日期、作息、课程和激活状态一致后才返回成功。验 ImportFlowModelTest 及真实仓库回读，覆盖重复确认、异步期间切档、写入失败、返回取消、08:00 → 08:30 只改新表。交付各来源如何传入草稿、提交与取消。
- [x] **Q15 导入来源与文件**　写 C/import/{ImportEntryPage,ImportHosts,IcsImportPage,SpreadsheetImportPage} 及 M/import 对应模型。按资料选择来源。已有档可先新建，已选新建时明确「导入至…」，不重复给新建或恢复。表格和日历进入 Q07/Q14，冲突可保留文件钟点或跟随课表。验 IcsImportModelTest、ImportEntrySignalLogicTest，覆盖 CSV/XLSX、日历 08:30 对作息 08:00、选文件取消、外部打开、原有配色与更新语义。
- [x] **Q16 教务网页**　写 C/import/warehouse/{WarehouseWebLoginHost,WarehouseCoursesImportDialogs,WarehouseSchoolAdaptersPage} 和 M/import/warehouse/WarehouseCoursesImportApply 相关路径。追踪 confirmCoursesImport、网页实际回传和已记录学期，传递日期来源与首课周。已确认直接进综合预览，未确认只补一次，默认今天或旧表日期不算确认。学校找不到可换来源。验 WarehouseCoursesImportApplyTest，覆盖有/无日期、改周次后不二次顺延、已有档的教务差异确认与撤销、取消不写入。
- [x] **Q17 截图**　写 C/import/warehouse/AiImageCourseImportHost、AiImageCourseImportPage 和 M/import/warehouse/AiImageImportApply。保留识别与纠错能力，将修正结果送入共用核对，缺失校历或节次时一次处理。验 AiImageImportApplyTest，识别失败可重选，取消或切档无写入，修正结果和最终课程一致，新表导入不覆盖旧表。
- [x] **Q18 手填和日常加课**　写 C/course/AddCoursePage、M/course/{AddCourseFormModel,AddCourseEntryTimeSchemeModel}。首课先填课程，缺校历才补，保存回正确档案；日常新增或编辑直接保存，沿用现有冲突处理。单条排课可自动或指定模板，固定时间改节次前说明影响。验 AddCourseFormModelTest、AddCourseEntryTimeSchemeModelTest，覆盖长按空格预填、返回重改、空表补课、第二套手填与编辑原课程。
- [x] **Q19 上课时间和模板**　写 C/app/TimeSchemeHost、C/time_scheme/TimeSchemeManagementPage、TimeSchemeManagementDialogs、M/time_scheme/TimeSchemeManagementModel。入口先展示当前作息，无模板也可查看、逐节改、批量设。模板库突出当前使用，预览实际受影响课程和例外，接 Q08 三种保存范围。保留分享与删除引用限制。验 TimeSchemeManagementModelTest、TimeSchemeWiringGuardTest，尤其「仅存为模板」两条返回路径都不应用，切换前后可核对。
- [x] **Q20 高级规则与详情**　写 C/time_scheme/LocationTimeMatchHost、LocationTimeMatchPage、C/app/ScheduleHost、C/schedule/ScheduleDateRulePage、C/course/CourseActionSheet 相关分支。显示地点命中、冬夏范围与切回日期、真实课程最终钟点和推算提示。复用现有规则及 Q03，勿改共用模板写入。验 LocationTimeMatchModelTest、ScheduleDateRuleAutoApplyHostTest，覆盖跨日边界、规则与单条指定并存、固定时间、详情和周视图一致。

### 集成与独立复核

- [x] **Q21 导航联通**　独占上文总导航文件及 pages/shell 对应接线测试。沿用 FirstRunPrivacyGate → PagesShellActivity → ShellPageIndex 实际路径，检查 i.userGuide、i.startup、g1.importEntry、g3.restoreFile、f.backupList、c1.profiles、d1.addCourse、d3.timeSchemes 和提醒设置。把各项真实回调接回正确页面，包括系统返回、外部文件、首页快捷导入和原设置入口。保留迁移路径。验 DiagnosticsWiringGuardTest、RootEntryBackGuardTest、首启隐私接线和下表全路径，清除重复确认与重复跳转，记录尚待真机项。
- [ ] **Q22 独立复核**　由未负责 Q21 的会话接手。逐项核对已提交代码、测试、44 帧和下表，用真实仓库重载验证隔离，查旧入口绕过、共用模板误写和权限提前申请。按「原功能保留与验收」复查合入后各入口及操作结果，区分仅源码核对和实际操作通过。仅写本表及必要的跨域回归测试。发现问题写明复现、责任项和影响，将相应责任项与需重验的下游改为「待续」，复核项最后重验。未获授权的全局构建与真机分别留为未验，不得凭原型标注应用通过。

## 每项验证与最终回填

按实际改动域逐个运行，例如 `pwsh -File scripts/test-kotlin-module.ps1 -Module "pages/guide"`。可用域包括 `import`、`import/warehouse`、`timetable`、`course`、`settings`、`time_scheme`、`schedule`、`live`、`transfer`、`sync`、`shell`。界面变动按域跑 `pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain guide`，替换为实际域。文案变动按根规则同步六语、生成和检查；改源码守卫须证明错误样本能被拦下。报告真的跑过的命令、失败原因和未覆盖部分。按路径提交前看 `git diff --cached --name-status`，提交后核对自身路径，无授权不推送、不跑全局任务、不碰设备。

| 用户路径 | 应看到的结果 | 应用验证证据 |
| --- | --- | --- |
| 首启 → 稍后导入 → 同意 → 重开 → 补录 | 首页可用，没有虚构课程，不再强制引导。手填首课后日常加课不再问日期 | 本地模型/接线测试通过：FirstRunPrivacyGateTest、UserGuideModelTest、FirstRunPrivacyWiringGuardTest、TimetableNavigationGuardTest；源码核对同意后才续接 Later，首次手填传 manualConfirmation，日常保存走原 onSave。重开指引模型已测，应用重启与补录实操待真机。 |
| 首启 → 网页已确认日期 / 未确认日期 → 核对 → 外观 | 分别补问 0 次 / 1 次。日期、周次和钟点同屏可改，外观跳过不丢课，拒绝提醒照常可用 | 本地通过：WarehouseCoursesImportApplyTest 的网页优先/无日期不沿用旧表/录制学期、ImportReviewModelTest、GuideSettingsMappingTest、AppearanceEditorDataContractTest；源码确认只在首次 CoursesSaved 后进外观，跳过不写外观、不撤课。网页与权限拒绝实操待真机。 |
| 首次手填 / 截图 / 表格 / 日历 / 恢复 | 每种都到正确课表，日历可保留文件时间，恢复不再配置日期与外观 | 本地通过：ImportFlowModelTest、AiImageImportApplyTest、IcsImportModelTest、AddCourseFormModelTest、DataTransferImportLogicTest、CloudBackupDetailWiringTest；源码追到各 Host 的确认结果，只有 Applied/Success 才完成导航，失败留页；恢复走 BackupRestored 回首页。系统选文件、识图服务、云备份实际操作待真机。 |
| 新老用户 → 周视图 → 更多 → 上课前提醒 → 切换课表 | 提醒已开、未开均不占课表行，切换前后星期栏位置一致。列表和宫格各验一次。首课 14:00 提前 10 分钟预览 13:50，换表后按新表预览。仅主动开启且缺权限时申请，拒绝或返回仍能看课表，重开后两处设置一致 | 本地通过：ReminderTimingModelTest 新增真实仓库和 LiveDisplayStore 重载，开关两态、秋季提前 10 分/春季提前 15 分分别保留，预览 13:50/08:15；原例覆盖换表 07:50。源码核对两种菜单收到同一完整 menuItems 与回调，仅有课周视图追加一次，标题与星期栏间无提醒控件，网格底部无提醒行，remember(activeProfileId) 重置弹窗；启动无申请，唯一申请在主动开启回调。列表、宫格各一次菜单实操及已开/未开/切档前后星期栏坐标均未验；权限拒绝/返回、应用重启后两入口一致待真机/实图。 |
| 秋季 6 门 08:00 → 新建春季 5 门 08:30 → 切换 → 重开 | 两表课程、日期和作息各自保留。未确认退出或保存失败时只有秋季，名称重试不会多建 | 本地真实仓库重载通过：ImportFlowModelTest 新例精确覆盖 6/5 门、两套日期及 20/18 周、08:00/08:30，取消不增档、重复确认不可写、四次切换重读完整两档及共用模板不变。原失败注入例覆盖末笔写失败、完整回滚、重试仅建一次。重开为重建 TimetableStore/TimetableRepository 并反序列化内存键值存储，未替代 SharedPreferences/应用杀进程实测。 |
| 新建 → 手填 / 稍后添加 / 复制 → 修改 | 新空表停在新表，复制保留课程与校历，改副本不动来源，旧表日常加课正常 | 本地通过：TimetableProfilesControllerTest、ProfileDuplicateGlobalSettingsContractTest、TimetableProfilesDialogGuardTest、AddCourseFormModelTest；含按 ID 复制同名非当前档、重开回源及失败回滚。源码确认 Import/Manual 只交草稿、Later 才建档，成功才回首页，改名/清空/删除保留确认和受限结果。弹窗、键盘、长名及手填全导航实操待验。 |
| 内置作息 → 预览 → 仅存 / 仅当前 / 共同修改 | 保存范围和实际变化一致，校区、冬夏、手选、固定时间、节次不足都可解释 | 本地通过：TimetableRepositoryTimeSchemeTest、TimetableRepositoryImportTimeSchemeTest、TimeSchemeUsageIndexFactoryTest、TimeSchemeManagementModelTest、LocationTimeMatchModelTest、ScheduleDateRuleAutoApplyHostTest；真实仓库回读保存范围、共用默认隔离、明确共同修改及过期引用拒绝。源码确认仅存后的关闭/返回都不应用，所有例外用核心解析器。模板各菜单、切换和冬夏边界实际运行待真机。 |
| 老用户已有档 → 更新教务 → 撤销 → 切换 | 无首启拦截，原有差异预览、撤销、调课和外部入口可用，另一档内容不变 | 本地通过 import、timetable、shell 全部本域测试，包含教务逐条更新/撤销/失败回滚、调课及外部文件接线；源码确认旧入口经相同 ImportConfirmation，选定目标后锁 ID，外部文件不承接其他入口草稿，旧指南与迁移入口保留。联网更新、撤销后切表和外部打开实操待真机。 |

全局开发版编译：本轮未执行。全局单测：本轮未执行。真机走查：本轮未执行。Q21/V01/V02/V04 已记录的局部 Compose 编译为前置历史证据，本轮只重新编译 L0 模型及测试，未重新编译 UI，也未生成应用截图。

### Q22 独立复核证据（2027-01-01）

本会话未参与 Q21 或 V01–V04 实现。基线 6e1d91ff1；读取已提交 main 的任务板，根 AGENTS.md 不在 Git 中，已读主检出根规则。认领与回填锁均在 Git 公共目录，代号 8ac6db9ffc6c。仅增加上述两项跨域回归及本任务板，不改产品代码。结论限于已读源码与本轮本地测试：未确认真实回归，无责任项重开；视觉和真机保持未验。

**44 帧对照。** 已读取画布 art_01MB5TW8QMZ9CZC3HTD9BK2WXW v4 的 canvas.json、全部 44 个 HTML 及 journey.js/flow.js 中动态替换的状态；原型数据、权限模拟和静态按钮均未当作应用运行结果。按「原功能保留与验收」核对时，home/secondhome/remind 以板内 V03 菜单修订为准；日期规则以真实核心的手建规则不自动切回为准。

| 画框组（共 44 帧） | 已核对的真实实现与保留操作 | 证据级别 |
| --- | --- | --- |
| welcome privacy source school term appearance home remind empty webdate webverify verify（12） | FirstRunPrivacyGate/UserGuidePage 保留四入口、同意及拒绝；ImportEntryHost 四来源、新建、配色；网页日期有无分别问 0/1 次，核对可改日期与作息、展开课单；外观 11 色、明暗、材质、菜单、应用和跳过，设置复看与完整编辑保留；首页提醒走更多菜单。 | 源码与 guide/import/settings/shell/live 本地测试通过；首屏层级、全部状态及系统交互无应用实图。 |
| manual manualdate adjust restore backup mismatch（6） | AddCoursePage 首次核对与日常直接存分开；SettingsSemesterHost 独立修校历、不平移课程；本地/云端恢复保留范围确认、取消/失败/成功分流；日历文件时间与课表时间两种选择保留，返回可重选。 | 源码与 course/settings/import/transfer/sync 本地测试通过；系统选择器、联网和全路径实操待验。 |
| settings bells edit quick impact course（6） | TimeSchemeManagementHost 无模板也能编辑；逐节、增减、重置、批量生成及大课间保留；保存先看真实影响，课程详情传入当前快照解释最终钟点；独立校历入口可达。 | 源码与 time_scheme/course/settings 本地测试通过；编辑弹层、滚动和实际渲染待验。 |
| library switch shared selector place season fixed extra saved（9） | 当前和其他模板均可管理，查看使用按引用显示，应用只在其他模板，编辑/改名/复制/文件与二维码分享/删除及引用限制保留；单条指定、地点、冬夏、固定和推算来源均走核心逻辑；仅存后关闭/返回不应用，共同修改需匹配预览快照。 | 源码与 time_scheme/schedule/course/app 本地测试通过；二维码/系统分享、规则边界运行及菜单实操待验。 |
| profiles create secondsource second newtime secondcheck secondhome chooser secondempty duplicate daily（11） | 新建只传草稿，稍后才建空表；切换/复制/重命名/清空当前/删除及确认、最后一套和情侣只读限制保留；整表无课按全课程判断，本周无课可翻周，无课有考试/日程仍画网格；日周月、长按空格、拖选多节回调保留。 | 源码与 timetable/import/course/shell 本地测试及新增两档重载通过；键盘/长名/手势/考试日程遮挡/星期栏实际位置待实图或真机。 |

**本轮可复跑命令与日志。** 在本工作树执行 `pwsh -NoProfile -File scripts/test-kotlin-module.ps1 -Module pages/<域>`，域和数量见 Q22 行；import 的 ExtraSources 为 `TimeSchemePreview.kt`、`TimetableProfilesModel.kt`、`TimetableStrings.kt` 三个 M 路径，app 用 `-TestDir app -ExtraSources android/app/src/main/kotlin/com/mutx163/qingyu/pages/course/AddCourseEntryTimeSchemeModel.kt`。最终有效 5070 项，既有模型测试与源码守卫均计在内，不能称为 UI 操作 5070 次。日志目录 `.agents/diag/q22-6e1d91ff1/`，首轮 `results.json`、`l0-<域>.log`；新增后采用 `l0-import-final.log`（975）和 `l0-live-delivery.log`（212）替换首轮相应结果。提醒测试起草时曾把提醒误当整机全局偏好而失败；核对 TimetableStore 的档案内嵌设置后改成两档分别保存与重载，最终通过，未据此虚报产品缺陷。

`pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain <域>` 分别跑 guide、settings、import、timetable、live、time_scheme，均通过；`python tool/gen_compose_arb_catalog.py --check`、`python scripts/i18n-copy-gap.py --check`、`python scripts/i18n-cjk-baseline.py --check` 均通过，见同目录 style-<域>.log、catalog.log、copy-gap.log、cjk.log。

### 主会话补验过程（2027-01-01）

Q22 保留待续，剩余工作为实机和视觉验收。原有 6e1d91ff1 的历史证据保留。以下是中间排查记录，修复后的最终结果见下一节。日志位于 `.agents/diag/onboarding-acceptance-20270101-1798768620313/`。

- 本轮起点 b125df9d0。按域重跑覆盖 guide 87、import 975、course 286、time_scheme 246、schedule 74、transfer 378、sync 420、settings 1104、shell 330、app 382。import 和 settings 最初启动失败分别因参数传递及新增跨域引用，补齐后通过，见 l0-import-final.log、l0-settings-final.log。这些是各次运行结果，期间主线持续更新，不能合并声称最新提交全绿。
- 完整开发版单测 `pwsh -NoProfile -File scripts/safe-gradle.ps1 :app:testDevDebugUnitTest` 实际执行 8575 项、失败 3 项。日志 gradle-dev-unit.log。Kotlin 编译在该次调用通过，运行期间 HEAD 与工作区发生变化，包装器明确标记 RESULT-WITHHELD，本次不能背书某一提交。
- 已修菜单多余分隔线 74ea81912，行间线检查恢复。已修提醒弹窗缺少标准 insideMargin 的问题 e16cde791，补验 sheetguard 24 项、live 212 项通过，两个域样式检查均无待修。见 l0-sheetguard-accept-final.log、l0-live-accept-final.log、style-live-final.log。
- 当时未解决项一，TimetableProfilesDialogGuardTest 要求更多菜单有 HorizontalDivider，与 RowDividerGuardTest 禁止新增分隔线冲突。该次 timetable 重跑 579 项、失败 1 项。后续已按危险色和原确认操作保留要求修正并复验。
- 当时未解决项二，DomainBoundaryImportGuardTest 检出 import 域跨引 TimeSchemePreview、TimetableProfileDraft 以及 settings 域跨引 TimetableStrings。用户随后批准最小方案，已将共用类型归入共享层并同步引用，实际提交涉及 29 个文件，未放宽守卫。
- 后续定向 Gradle 被正在编辑的 SettingsHost 与 IcsExportPage 编译错误阻断，见 gradle-sheet-targeted.log。属运行时共享工作区状态，等待对应改动完成后重跑，不覆盖他人未提交内容。
- 经用户当场授权操作实体测试机。已实际打开首页更多菜单、课前提醒预览（首课 14:00、提前 20 分显示 13:40）、课表管理和新建表单，返回无崩溃。device-menu.png、device-reminder.png、device-profiles.png 为应用实图。未修改课程或系统设置。手机安装时间从 09:33 更新至 10:14，不能将不同时间证据视为同一安装包。
- 批量执行复用 Kettu 的 agent-device 0.22.7 活跃会话，未安装插件或替换设备驱动。两条只读检查成功、3385ms，5 步导航批次完成、18257ms，其中一次 settle 用满约 10 秒且未稳定，不能据此判页面结果正确。见 native-readcheck-result.json、native-to-profiles-result.json。后续断言因应用窗口不可读而停止，截图确认设备已在其他应用，立即释放设备，无继续输入。
- 排查时待完成上述失败项修复、完整单测和实机。修复与完整单测已完成，用户使用测试机期间保留实机待验。

### 最终自动化验收（2027-01-01，代码通过、实机待验）

- 用户授权的最小修复已提交。1d6387347 将共用作息预览和课表草稿移到共享层，业务计算、字段和数据写入保持原样。设置页通过本域文案表引用原有 dayMoveTitle，六语键不变。没有新增兼容包装或复制计算。
- 75c2c57f0 修正菜单守卫，验证两处危险色与原确认操作，增加错误颜色和分隔线失败样本。02b8cbb8f 修复顶栏默认值对象误报，并核对新版更多按钮内容槽的真实图标，错误图标与内容绑定样本会失败。e16cde791、74ea81912 的弹层边距和多余分隔线修复保留。
- 13 组本地测试共 5104 项通过，见 shared-fix/results.json。import 和 settings 不再需要借其他页面模块才能独立编译。顶栏两组定向验证 19 项通过，见 shared-fix/gradle-topbar-targeted.log。测试数是模型、源码守卫和其他单测数量，不能当作实际 UI 操作次数。
- 完整开发版 `pwsh -NoProfile -File scripts/safe-gradle.ps1 :app:testDevDebugUnitTest` 通过，8605 项、0 失败、0 错误、0 跳过，823 份 XML，耗时 1 分 21 秒。包含界面 Kotlin 编译，无需再跑相同变体编译。见 shared-fix/gradle-dev-delivery.log，归档 `.agents/diag/20270101-104528-02b8cbb8f-testDevDebugUnitTest/`。
- 此次运行前后 HEAD 均为 02b8cbb8f，工作区仍有 SettingsHost 和 IcsExportPage 两处其他会话未提交修改及本清单。实际结果对应该 HEAD 加当时工作区内容，未把它说成纯提交或可安装包的验收。运行前后状态集合相同，包装器正常输出测试总数。
- ArbCatalog 同步、文案缺口和中文硬编码检查通过，live/timetable 样式检查无待修。自身修复已提交，不暂存、提交或回滚其他会话改动，没有出包、安装、推送或修改设备系统设置。
- 手机仍为 10:14 安装的 3.2.0-0-debug，不能代表后续源码修复。复查时系统界面覆盖应用，已释放设备。首次导入与跳过、第二套配置、两种菜单、权限拒绝、重启、浅深色/320dp/1.3 倍字和键盘仍需连续实机验收。等待测试机可用，不再重跑已通过的自动化。

**本次原→现对照。** 功能和数据行为保持一致，以下只调整代码归属或验收判据。

| 原位置或判据 | 当前位置或判据 |
| --- | --- |
| M/time_scheme/TimeSchemePreview 及其预览数据类型 | M/app/TimeSchemePreview，供导入、作息与课程共用 |
| M/timetable/TimetableProfilesModel 中 TimetableProfileDraft | M/core/TimetableProfileDraft，字段保持一致 |
| SettingsHomeNavigationPage 跨引 TimetableStrings.dayMoveTitle | SettingsStringsExt2.dayMoveTitle，使用原六语键 |
| 课表更多菜单守卫要求 HorizontalDivider | 核对危险色、原确认操作与禁止新增行线 |
| 顶栏覆盖自检把默认值对象当组件 | 按独立组件名称识别，默认值对象排除，真调用保留 |
| 更多按钮必须直接传图标 | 内容槽也可用，核对真实更多图标和无障碍文案 |

### 连续实机抽查（2027-01-01，已完成范围与限制）

用户当场授权连续操作测试机。本轮设备为 25060RK16C，Android 17，安装包 3.2.0-0-debug，最后安装时间 11:05:28。源码在此后仍有并行修改，安装包没有可核验的提交号，实机结果只适用于该安装包。日志和实图在 `.agents/diag/onboarding-acceptance-20270101-1798768620313/shared-fix/device-20270101-1798773325354/`，汇总为 summary.json。

- 课表管理明确显示当前「测试」20 门、08:20，另一套「默认课表」17 门、08:00。实测切到默认表，再切回测试表，最终恢复原选中课表。名称、课程数和第一节保持一致，未新建档案或修改已有课程。profiles.png、profiles-restored.png 为两次真实渲染。
- 课表更多菜单的重命名、复制、清空课程与删除可达，重命名弹窗未修改名称时确认禁用，取消返回正常。未执行复制、清空或删除，不把入口可达当作写入行为通过。
- 新建表单显示沿用哪套作息、导入/手填/稍后添加，选择稍后后按钮变为「创建课表」。打开键盘后确认和取消可见，取消后仍只有原两表。中文注入因工具未启用测试输入法失败，ASCII 注入在原输入法下出现候选、校验不符，只记录工具限制，未改变设备输入法或判定应用输入失败。new-keyboard-actual.png 保存实际键盘状态。
- 导入页四来源、当前目标、新建入口、随机配色与色组选择均有实图。打开 .ics 页、进入系统文件选择、取消，再回导入及首页正常。没有选择课程文件或确认入库，核对页日期去重、实际导入和失败重试仍未实测。
- 上课时间页面实际钟点可读，编辑入口进入逐节列表，批量设置面板显示分时段节数和起始时间，取消返回正常。模板更多菜单有应用、编辑、重命名、复制、分享、删除，未执行写入或系统分享。time-templates.png、time-batch.png、template-more.png 保存对应状态。
- 完整提醒设置与首页「更多 → 上课前提醒」均实测可达。原已开启、20 分钟设置保持不变，首页预览「模具设计 · 周一 · 13:40」。返回后标题与星期栏之间没有新增按钮行。菜单底部需要在弹层内部上滑才能看到提醒项，通用 scroll 曾选中背景滚动区并关闭弹层，随后根据实图在菜单内滑动成功，不判为功能缺失。reminder-settings.png、reminder-preview.png 为应用实图。
- 成功执行 22 个批次、89 条工具命令，批次耗时中位数约 3.2 秒。这是操作日志统计，不等于 89 条测试通过。失败批次保留在 summary.json，重命名和批量设置两次因期望按钮文本不准确而超时，读取真实控件后已继续，输入与滚动限制见上文。
- 本轮正常浅色、当前屏宽的所查页面没有发现操作按钮遮挡。首启欢迎/隐私/跳过到外观的完整路径、空表续填、真实课程写入、深色/320dp/1.3 倍字、通知权限拒绝、进程重启及联网导入尚未覆盖。未清空应用、关闭权限或安装测试包来改造现有环境。已释放设备控制。

**仍待验收。** 首次使用和实际导入写入、空表续填、备份恢复、深浅色与小屏大字、权限拒绝和应用重启，以及共享模板实际保存、联网与分享流程。已完成的实机入口与取消路径不再重复列为全未验，Q22 保持待续。
