# 全应用 AI 助手实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox syntax for tracking.

**目标：** 用户当前能通过界面完成的应用操作，都具备可查询、可执行、可核实结果的 AI 入口；文字与语音共用执行能力。

**架构：** Koog 承担模型交互与多轮工具调用。各功能域薄适配已有业务入口；按钮、应用内 AI 和获授权外部客户端共用业务执行。文件选择、登录和系统授权进入现有交互流程，完成后恢复任务。

**技术：** 现有 Kotlin、Compose、miuix、存储与 QingyuHttp；Koog 固定正式版本 1.5.0 起步。语音采用 Android 标准录音与可配置的 OpenAI 兼容音频转写接口，不要求聊天模型具备转写能力。

**Spec：** 本轮用户的“手动能操作的功能，AI 也能操作”及十八类功能清单，范围见本文覆盖表。旧合同为 [课表助手设计](../specs/2027-01-01-ai-timetable-assistant-design.md)，历史交付见 [旧计划](2027-01-01-ai-timetable-assistant.md)。

**状态：** 用户已批准按全计划实施，并要求四个 Codex 子代理并行、全新代理审查、再由新代理修复。按下表合并为四个完整功能包推进，保留十二项任务及完整覆盖验收；当前共享工作区执行，不授权发布或设备操作。

| 功能包 | 原任务 | 交付责任 |
|---|---|---|
| A 引擎、会话与语音 | 1、2、10 | 共用契约、Koog、网络、全局装配、会话续接、助手自身操作及语音 |
| B 设置、外观、提醒与组件 | 3、4、8 | 设置写入、菜单排序、主题壁纸材质、天气假期、提醒和组件 |
| C 课表业务与导入 | 5、6 | 课程任务考试日程、档案作息、全部导入和教务更新 |
| D 同步、传输、全局功能与 MCP | 7、9、11 | 分享备份同步情侣、统计更新诊断及外部接口 |
| 主控与全新审阅／修复代理 | 12及各包检查 | 全量台账、集成验证、独立审阅、问题修复和交付 |

## 范围与旧合同的关系

- 旧设计中“不引入通用 Agent 框架”“语音不属于必要范围”由本轮需求替代。旧计划完成状态不能作为本次全应用交付证据。
- 保留当前模型配置、对话历史、临时会话、附件、Markdown 回复、导入核对、修改预览、确认、撤销和 MCP/HTTP 行为；迁移前先查调用方。
- 以当前构建真实可见、真实可用控件为准。索引当前有 95 个页面，但页面数不是操作数；模型历史兼容键、注释旧功能和已移除控件不自动恢复。
- 具体排除：通用设置里的首页下拉快捷导入当前已隐藏，虽然字段和 dispatcher 分支仍在，本轮不开放给 AI。截屏分享提示、预测性返回等继续按系统和设备能力决定是否提供。
- 十八类功能均纳入最终覆盖；分批是实施顺序，三个工具或任一首批功能不能作为最终交付。
- 文件、登录、验证码、权限、添加桌面和系统安装由原界面承接。打开入口只算流程已发起，不能算业务完成。
- 不新增软件原本没有的自动选课、请假、后台语音唤醒、语音播报、任意代码执行或第三方应用内部自动点击。

## Global Constraints

- 遵循 AGENTS.md：计划审阅后再实施大改动；不覆盖他人修改、不自动切换分支或工作树；只提交自己的路径，不推送。
- 规划基线为 1ec31dfe5；当时 SettingsHost.kt 和 IcsExportPage.kt 有他人未提交修改。实施前重读状态、历史与目标文件差异。
- 当前工程 minSdk 33、compileSdk 37、JVM 21；不为接入随意升级工具链、Compose、miuix 或全局网络库。
- 纯业务模型放现有域；Koog、网络、Android 适配放 platform/ai，不能污染 L0 共享面。
- 不手写通用 Agent 循环、模型适配框架、工作流引擎、语音识别算法或跨系统事务框架。
- 请求走 QingyuHttp，保留逐请求超时、取消、响应大小限制、失败分类和网络日志。凭据、录音、课表和对话正文不写入诊断日志。
- 外部参数只在入口解析为明确类型；内部复用现有类型与约束，不新增重复校验、预支重试、无关兼容包装或单次工具抽象。
- AI 可用能力由构建、系统／设备能力、权限、目标档案和业务状态决定；不能借历史键或内部方法突破手动入口限制。
- 普通可逆设置不新增统一审批弹窗；沿用删除、覆盖、恢复等已有确认语义。跨文件、网络、本地设置的复合指令按项报告，不承诺全部原子回滚。
- Compose 遵循页面套件和官方 miuix；用户文案同步六份 ARB 和生成目录。只有新增、改名或删除整页入口才生成页面索引。
- 只跑相关域 L0；Koog、Android、Compose 验证通过 safe-gradle 排队。全局编译和全量测试由用户安排；出包、安装和真机由用户操作，缺证据标未验。

## 路径与共同接口

| 缩写 | 仓库目录 |
|---|---|
| M | android/app/src/main/kotlin/com/mutx163/qingyu |
| C | android/app/src/composeP1/kotlin/com/mutx163/qingyu |
| T | android/app/src/test/kotlin/com/mutx163/qingyu |
| A | android/app/src/main/assets |

以下均为拟新增名称，不是对当前实现的描述：

- M/pages/ai/AiOperations.kt：AiExecutionContext(requestId, profileId, date)；AiOperationCall 使用按域划分的明确参数类型；AiOperationResult 区分 Completed、NeedsUserAction、Cancelled、Failed。
- M/pages/ai/AiCapabilityCatalog.kt：list(context: AiExecutionContext): List<AiCapability>，描述稳定操作 ID、参数、作用域、当前可用状态和已有确认要求；目录参数结构与工具注册共用定义。
- M/pages/ai/AiOperations.kt 同时定义纯 Kotlin 的 AiOperationExecutor 接口：suspend fun execute(call: AiOperationCall, context: AiExecutionContext): AiOperationResult。M/platform/ai/AiOperationBindings.kt 实现它，由组合根注入；纯业务控制器不得引用平台实现或 Koog。
- M/pages/ai/AiOperations.kt 定义外部同步接口所需 AiExternalOperationGateway：submit(call, context) 返回带稳定 operationId 的回执，status(operationId) 查询状态；平台用现有协程作用域执行长流程。此桥接只解决同步 HTTP 边界，不另建通用任务调度器。
- M/pages/ai/AiPendingAction.kt：resume(pendingId, userResult)、cancel(pendingId)，结果绑定原请求与档案；只管理等待交互，不实现第二个 Agent 引擎。
- M/app/SettingsOperations.kt：明确赋值、持久化和变更通知。页面取反先求目标值，再调用同一写入入口。

目录和域适配服务于应用内及外部助手，不扩展成通用插件平台。

## 完整范围映射

| 原清单 | 实施任务 | 验收范围 |
|---|---|---|
| 页面导航与课表查看 | 2、5、9 | 打开返回、视图、日期周次、详情、筛选排序 |
| 课表档案与学期 | 5 | 新建切换复制改名删除、清课、学期、整日调课 |
| 课程、备注、单节课 | 5、8 | 全表单、多排课、单次系列、备注、提醒 |
| 任务、日程、考试 | 5、8 | 完整表单、实例与系列、提醒、学习计划 |
| 作息与匹配规则 | 5 | 模板、快速生成、引用影响、日期地点规则 |
| 通用与自动更新设置 | 3、6 | 明确赋值、返回偏好、更新确认与撤销 |
| 主题、背景、材质 | 4 | 草稿、文件、主题档、颜色和高级参数 |
| 课表页面与课卡 | 3、4 | 条件禁用、浅深色档、布局和全部字段 |
| 菜单与底栏 | 3 | 增删相对排序、数量限制、图标和默认值 |
| 导入与教务 | 6 | 全部现有来源、目标、核对、录制调试和登录 |
| 导出分享与局域网 | 7、11 | 文件、二维码、日历、服务及外部授权 |
| 云同步与情侣课表 | 7 | 连接、冲突、保留、恢复、解绑和叠加 |
| 提醒与超级岛 | 8 | 阶段、字段、图像、顺序、参数和调度 |
| 桌面小组件 | 8 | 全部已有类型、实例绑定、添加确认和刷新 |
| 天气与节假日 | 4 | 城市定位、显示、自定义假期和数据更新 |
| 统计与分析 | 9 | 范围、明细、成就、分享和周报 |
| AI 自身与语音 | 1、2、10、12 | 配置历史偏好、附件、取消、录音转写 |
| 更新帮助与诊断 | 9 | 手动已有操作、构建门控、反馈与测试入口 |

## Review Focus

1. 重复关闭开关或执行排序不再取反、不再错移；任务 3 测试明确目标状态。
2. 等待期间切档或手动改设置，旧请求不写新档，旧整份快照不覆盖无关新值；任务 2、3、5 验证。
3. 页面退出、系统交互取消、迟到回调和进程重建不导致重复写入或静默重放；任务 2、6、7 验证。
4. 写盘后主题、字体、底栏、提醒、周报、小组件随之更新；失败不报成功；任务 3、4、8、9 验证。
5. 多项操作中途失败，按项报告实际结果，撤销遵循各业务已有能力；任务 1、7、12 验证。

## 顺序与工作量

共 12 项任务，预计新增和修改约 7,000–12,000 行，包含关键行为测试；实际数量随已存在共用入口的复用程度调整。重复出现的文件是同一文件的后续小补丁，不能按出现次数累加文件总数。列出的现有文件是必读和接线范围，能直接复用而无需修改的文件不应为凑清单改动。

各项按同一节奏推进：先为该项列明的关键行为补能失败的用例，再做最小实现，运行相关检查并提交。复用已有测试能够证明的行为，不重复建立一套同义测试。

顺序：1、2 建立共用契约；3、4 先实现用户重点提出的设置、菜单和外观；5 补齐数据操作；6、7 接流程；8、9 补齐系统与其余功能；10 接语音；11 对齐外部接口；12 全量收口。实施默认逐项推进，不以并行修改共享宿主为前提。

## Task 1：Koog 与能力目录

**依赖：** 无。**预估：** 700–1,100 行。

**新增：** M/pages/ai/AiOperations.kt、AiCapabilityCatalog.kt；M/platform/ai/AiKoogRunner.kt、QingyuKoogHttpClient.kt、AiOperationBindings.kt；T/platform/ai/AiKoogRunnerTest.kt；docs/reference/ai-capability-coverage.md。

**修改：** android/app/build.gradle、M/pages/ai/AiProtocol.kt、M/platform/OkHttpAiClient.kt、M/pages/ShellWiring.kt。旧客户端仍服务模型测试与模型列表，不整体删除。

**接口：** 产出上文共同接口和运行入口；复用 AiEndpoint、现有密钥读取与 QingyuHttp。

- [ ] 从当前控件、长按、菜单和宿主回调逐项建立覆盖台账，记录来源、稳定 ID、参数、作用域、执行入口、接入状态和验证证据；排除历史兼容键。
- [ ] 固定 Koog 1.5.0 所需核心与模型客户端，核对发布产物和依赖树；使用官方工具调用策略，不引入整套服务端或观测组件。
- [ ] 网络适配走 QingyuHttp，保留地址子路径、可选参数、取消和超时。工具调用请求不沿用旧普通回复的强制 JSON 提示协议。
- [ ] 运行真实 Koog 循环测试：模型接口边界给固定响应，依次调用本地工具、回传结果和生成回复；断言请求包含真实工具与结果，不能只测自制假运行器。
- [ ] 验证 /proxy/v1/ 地址、参数省略、不支持工具的服务、停止和重复工具调用；第三方依赖测试走 Gradle，不污染 L0。
- [ ] 使用开发构建控制项切换验证，保持旧配置与历史可读；相关测试通过后按路径提交。

## Task 2：全局接线与用户交互续接

**依赖：** 1。**预估：** 400–700 行。

**新增：** M/pages/ai/AiPendingAction.kt；C/pages/ai/AiActionHost.kt、AiSessionViewModel.kt；M/platform/ai/AiAssistantTools.kt；T/pages/ai/AiPendingActionTest.kt、T/platform/ai/AiAssistantToolsTest.kt。

**修改：** C/pages/ai/AiAssistantPage.kt、M/pages/ShellPageIndex.kt、M/pages/ShellWiring.kt、M/pages/PagesShellActivity.kt、M/platform/AiLocalStore.kt。

**接口：** 消费 NeedsUserAction，按原请求恢复或取消；路由使用现有导航。

- [ ] 用 Activity 作用域的 AiSessionViewModel 持有运行任务与等待状态，覆盖配置变更；不能只依赖 rememberShellWiring。ViewModel 不持有 Activity、旧界面回调或旧壳，界面按当前宿主承接交互请求。
- [ ] 助手只显示会话与执行状态，执行器从全局接线注入。为选文件或登录而导航不取消任务；用户点击停止、取消当前流程或结束会话则明确取消。
- [ ] 导航、详情、日期周次、视图与筛选传递明确目标；业务完成以宿主返回结果为准。
- [ ] 以现有文件选择实现发起、等待、完成和取消。仅保存最小待处理描述，不保存 Activity、回调或密钥。
- [ ] 测试页面切换、Activity 重建、进程重建、切档、后退、重复和迟到回调。导入确认实例只在同一存活会话内复用；进程重建后仅恢复待继续描述，重新建立确认实例与数据基线，不静默提交旧确认。
- [ ] AiAssistantTools 覆盖新建／切换／清空会话、临时会话、学习偏好，以及服务增删切换、模型和请求参数、服务测试等已有操作。密钥编辑、清除和权限扩大进入现有明确用户交互，不把密钥正文送给模型或让模型自行授权。
- [ ] 保留 Markdown、底栏与键盘避让、历史、临时会话、附件、来源课程上下文；验证后提交。

## Task 3：通用设置、课卡字段、菜单和底栏

**依赖：** 1、2。**预估：** 600–1,000 行。

**新增：** M/app/SettingsOperations.kt、M/platform/ai/AiSettingsTools.kt、M/pages/settings/SettingsOperationCatalog.kt、T/pages/settings/AiSettingsOperationsTest.kt。

**修改：** M/app/SettingsActionDispatcher.kt、TimetableSettingsModel.kt；C/app/SettingsHost.kt；M/pages/NavigationBackPrefs.kt、ShellWiring.kt、PagesShellActivity.kt；按需调整 C/pages/settings/DockMenuEditors.kt 和 M/pages/settings/SettingsPageBridge.kt 的调用。

**接口：** SettingsOperations 负责明确赋值、保存和变更通知；工具适配不直接写任意存储键。

- [ ] 先让按钮和 AI 共用写入路径，再接语言、震动、返回偏好、转场、课卡字段和课表布局；选项与禁用条件使用现有页面描述。
- [ ] 分清全局与课表偏好；只合并本次字段，不让旧整份模型覆盖新设置。页面已有防抖队列及退出 flush 一并迁移为字段补丁，防止拖动中的旧快照稍后覆盖 AI 新值。落盘后直接通知当前壳和主题状态。
- [ ] 菜单、底栏支持添加移除、按项目 ID 相对排序、完整顺序、恢复默认和图标，沿用候选、数量限制与构建门控。
- [ ] 测试关闭两次仍关闭、排序两次不变、满格限制、滑杆防抖与 AI 交错、切档不串偏好和保存失败不报成功；不支持截屏分享或预测性返回的平台不注册相应操作。
- [ ] 不通过 dispatcher 历史分支复活已移除控件；相关域测试和样式检查通过后提交。

## Task 4：外观、背景、天气和节假日

**依赖：** 2、3。**预估：** 700–1,200 行。

**新增：** M/platform/ai/AiAppearanceTools.kt、AiWeatherHolidayTools.kt、T/platform/ai/AiAppearanceToolsTest.kt。

**修改：** C/app/AppearanceEditorHost.kt、WeatherSettingsHost.kt、SettingsHolidayHost.kt、SettingsHolidayAdvancedHost.kt；C/pages/settings/BingGalleryHost.kt；M/pages/settings/SettingsMaterialPanels.kt、AppearanceEditorState.kt；M/platform/ManagedWallpaperStore.kt 仅补共用入口所需变动。

**接口：** 设置使用任务 3；图像和定位使用任务 2；读写仍以现有天气、假期及壁纸逻辑为准。

- [ ] 接入主题档、字体、明暗、页面与课卡颜色、默认材质、液态玻璃全部可见参数、草稿保存取消、恢复默认。
- [ ] 接入壁纸选择、位置缩放、模糊、随周滑动、最近记录应用删除撤销、Bing 浏览应用和自动更换，复用托管文件逻辑。
- [ ] 接入城市搜索定位、天气显示字段、自定义假期和法定节假日更新。
- [ ] 测试主题联动、浅深色独立值、草稿和手动操作交错、选图取消、定位拒绝及删除撤销；文件网络仅在边界给固定输入。
- [ ] 验证保存后当前主题和首页立即更新，失败回到实际保存状态；通过后提交。

## Task 5：全部课表数据操作

**依赖：** 1、2。**预估：** 1,000–1,600 行。

**新增：** M/platform/ai/AiTimetableTools.kt、AiCourseTools.kt、AiAgendaTools.kt、AiTimeSchemeTools.kt；T/pages/ai/AiFullCourseActionsTest.kt；T/platform/ai/AiProfileActionsTest.kt。

**修改：** M/pages/ai/AiModels.kt、AiProtocol.kt、AiChanges.kt、AiCalendar.kt；C/app/TimetableHost.kt、TaskHost.kt、ScheduleHost.kt、TimeSchemeHost.kt、DayMoveSheet.kt、CourseRecolorSheet.kt 的必要接线。

**复用：** M/app/CourseActionDispatcher.kt、ScheduleItemService.kt、TimetableRepository.kt；M/pages/timetable/TimetableProfilesController.kt；M/pages/course/AddCourseFormModel.kt；M/pages/time_scheme/LocationTimeGroupController.kt 和模板管理模型。

**接口：** 原有单课表批量提案继续走 AiChanges；档案和模板直接接原控制器，不强塞入单档快照提案。新增字段使用域类型。

- [ ] 补全简称、性质、颜色、多排课、周次选择、模板填充、整课及单次备注和单节课操作；区分原课程、派生课次和课程组。
- [ ] 补全任务、考试、日程全表单和单次／系列范围；提醒接任务 8，保留学习规划与本地空档计算。
- [ ] 接入档案新建、切换、复制、改名、清课、删除、学期和整日调课。
- [ ] 接入作息模板 CRUD、快速生成、引用、应用、分享、日期与地点规则；共享影响沿用原预览。
- [ ] 回归同名歧义、单次系列、重复实例、只读档、切档过期、重复确认、清课保留手写任务与考试、撤销保留后续无关修改；相关域 L0 后提交。
- [ ] 纯档案规则沿用档案域现有测试；AI 档案适配测试依赖真实控制器，归 platform/ai 的 Gradle 测试面，不假称 pages/ai 的 L0 自动包含 timetable 域源码。

## Task 6：导入、教务和自动更新

**依赖：** 2、3、5。**预估：** 600–1,000 行。

**新增：** M/platform/ai/AiImportTools.kt、T/pages/import/AiImportContinuationTest.kt。

**修改：** C/pages/import/ImportHosts.kt、ImportReviewPage.kt；C/pages/import/warehouse/AiImageCourseImportHost.kt、WarehouseImportHosts.kt、WarehouseWebLoginHost.kt、WarehouseCustomDebugHost.kt、WarehouseCheckHost.kt。

**复用：** M/pages/import/ImportConfirmation.kt、ImportReviewModel.kt、ImportFlowModel.kt、CourseAutoRefreshStore.kt，以及现有适配器、录制回放和识图解析。

**接口：** 工具发起原导入会话并接收真实确认结果，不用课程增删另造导入语义。

- [ ] 覆盖 ICS、表格、图片／PDF 页、旧粘贴和学校适配器，传递原入口、目标档和同一确认实例。
- [ ] 接配色、校历、周次、作息、逐项纠错、更新覆盖和真实结果数量。
- [ ] 接登录、适配地址、录制回放、调试记录、日志和自动更新配置、待确认变化、撤销与解绑。
- [ ] 测试文件取消重选、登录返回、切档、重复确认、一条更新命中多排课、识图未知字段、失败不部分写入。
- [ ] 使用测试文件跑真实解析到仓储回读；真教务及识图准确率交用户实测，单独记证据；验证后提交。

## Task 7：导出、分享、同步和情侣课表

**依赖：** 2、5。**预估：** 700–1,200 行。

**新增：** M/platform/ai/AiTransferTools.kt、AiSyncTools.kt、T/platform/ai/AiTransferSyncToolsTest.kt。

**修改：** C/app/IcsExportHost.kt；C/pages/transfer/DataTransferHost.kt、QrTransferHosts.kt、LanEditHost.kt、PickupCodesHost.kt；C/pages/sync/CloudSyncControllerPage.kt、CloudBackupDetailHost.kt、CoupleTimetableSettingsHost.kt。

**复用：** M/pages/sync/CloudSyncController.kt、CoupleTimetableSettingsController.kt，以及文档、分享、二维码、系统日历、备份恢复适配器。

**接口：** 区分文件生成、等待选择目标、外部流程已发起和真实成功；启动外部界面不能证明分享或安装完成。

- [ ] 接当前／全部／模板导出、恢复、二维码、ICS 筛选、保存分享、日历同步与移除。
- [ ] 接云配置、测试连接、同步模式、冲突、立即同步、备份详情／保留／保护、恢复和撤销。
- [ ] 接情侣导入导出、连接、拉取上传、解绑、周偏移、叠加和配色，保留对方只读约束。成功写入立即发出情侣域变更通知，不再只靠退出设置页时增加刷新序号。
- [ ] 接局域网开关、地址复制、保活，以及取件码等现有外部入口。
- [ ] 验证取消目标、重复恢复、冲突断网、部分完成和外部未知结果；不记录凭据、不承诺全部回滚；通过后提交。

## Task 8：提醒、超级岛和小组件

**依赖：** 2、3、5。**预估：** 600–1,100 行。

**新增：** M/platform/ai/AiLiveWidgetTools.kt、T/platform/ai/AiLiveWidgetToolsTest.kt。

**修改：** C/app/LiveDisplayHost.kt、LiveSettingsPageHost.kt、HomeWidgetHost.kt、LiveSelfCheckHost.kt；C/pages/course/ClassAlarmSheet.kt 的执行接线；M/pages/live/LiveDisplayStore.kt、M/platform/permission/PermissionSystemActions.kt 仅补共用入口缺口。

**接口：** 保存、通知调度、组件刷新复用原入口；选图、权限和桌面添加走任务 2。

- [ ] 接课前课中下课前时间、通知上岛开关、矫正、阶段联动和快捷动作。
- [ ] 接全部显示字段、标签图像、Logo、展开图标、字号颜色偏移质量、详情顺序及预览启停。
- [ ] 接单节课、考试和日程提醒；保留拒绝授权时原行为，设置保存不等同于系统授权。
- [ ] 接全部已有组件类型、实例绑定、字段、倒计时、外观、默认值和添加桌面；预览不能算已添加。
- [ ] 验证提醒按档保存、切档回读、重复调度、绑定和刷新；通知、上岛及桌面效果由用户真机验收并单列结果。

## Task 9：统计、更新、帮助和诊断

**依赖：** 2、3、5。**预估：** 500–900 行。

**新增：** M/platform/ai/AiStatisticsTools.kt、AiAppTools.kt、T/platform/ai/AiAppToolsTest.kt。

**修改：** C/pages/statistics/CourseStatisticsPage.kt、StatisticsSettingsPage.kt；C/pages/about/AboutUpdateHost.kt；C/app/DiagnosticsSettingsHost.kt、DiagnosticsLogHost.kt、MemoryStatsHost.kt、PerfReportHost.kt、ProblemReportHost.kt、LiveTestingFixtureHost.kt；C/pages/guide/UserGuideHost.kt。

**复用：** 现有统计模型、分享、周报调度、下载更新、问题记录、日志和诊断；普通页面打开走任务 2。

**接口：** 统计数值本地计算；外部链接和提交沿用原动作及明确用户触发条件。

- [ ] 接统计范围、周次、明细、分析、成就、分享及真实周报调度。
- [ ] 接更新、版本、渠道镜像、测速、下载取消；安装报告等待系统确认。
- [ ] 接指南、贡献者、开源许可、仓库、支持和反馈已有查询与打开操作。
- [ ] 接问题记录／标记／附件／保存分享提交、日志筛选排序导出清理、内存性能和自检；测试、崩溃卡顿仅在手动可见构建提供并沿用确认。
- [ ] 单列错误上报、本地诊断记录、自检自动刷新三个开关；验证错误上报显示值与 analytics opt-out 存储方向相反时仍正确赋值，不与网络日志筛选混淆。
- [ ] 逐项核对页面索引尾部入口，含展示册和引导的交互；不能用“其它已完成”代替具体操作记录；验证后提交。

## Task 10：语音输入

**依赖：** 1、2；全功能验收还需 3–9。**预估：** 450–800 行。

**新增：** M/platform/ai/AiVoiceInput.kt、AiTranscriptionClient.kt、T/platform/ai/AiTranscriptionClientTest.kt。

**修改：** android/app/src/main/AndroidManifest.xml；C/pages/ai/AiAssistantPage.kt、AiSettingsPage.kt；M/platform/AiLocalStore.kt；M/pages/ai/AiModels.kt、AiStrings.kt；i18n/app_en.arb、app_ja.arb、app_ko.arb、app_zh.arb、app_zh_HK.arb、app_zh_TW.arb，以及生成的 M/app/ArbCatalog.kt。

**接口：** Android MediaRecorder 录 M4A；在 AiModels.kt 新增独立 AiTranscriptionEndpoint，地址字段输入完整转写 URL，默认提示形如 https://example.com/v1/audio/transcriptions，不复用聊天地址追加逻辑。模型和凭据独立配置；可引用聊天服务 ID 取密钥，不复制凭据。multipart 包含 file 和 model，JSON 响应取 text，全程走 QingyuHttp。

- [ ] 麦克风授权复用 PermissionFlow／PermissionSystemActions，补必要 Manifest 声明。申请期间禁用重复启动，以真实权限结果启动录音；不能把 PermissionFlow 在 REQUESTING 时返回的 Proceed 当作已授权。
- [ ] 支持开始、停止、取消和转写状态；转写进入现有输入框供修正，点击发送进入同一 Koog 运行器。
- [ ] 不默认保存音频；完成取消失败和页面销毁时关闭录音资源、清理本次临时文件，不后台监听。
- [ ] 标准音频样本验证 multipart、完整 URL 含 /v1 和代理子路径原样保留、不重复拼接 /audio/transcriptions、停止与空结果。聊天服务被删除或清除密钥时，引用它的转写配置明确标记需重配，不遗留可用假象。
- [ ] 验证授权中连点、拒绝后重试、从系统设置返回；真实中文和录音退出由用户真机验收。
- [ ] 对比文字和转写指令的工具调用与最终状态，至少包含背景、菜单排序和课程修改；不只验证识别出文字。同步 ARB 后提交。

## Task 11：内部与外部 Agent 共用能力

**依赖：** 1–9。**预估：** 300–600 行。

**修改：** M/pages/ai/AiAgentController.kt、M/platform/ai/AiOperationBindings.kt；C/pages/transfer/LanEditHost.kt、LanEditPage.kt；A/lan_edit/agent.js、i18n.js、index.html；T/pages/ai/AiAgentControllerTest.kt。

**接口：** MCP 和 HTTP 使用同一目录与执行器；保留旧工具名和结果合同。

- [ ] 内部与 MCP 重复描述、执行分支改为共用目录和域入口。
- [ ] AiAgentController 只依赖纯 AiExternalOperationGateway，由 LanEditHost 注入实现。文件、登录和确认等长流程立即返回 operationId 与等待状态，后续通过操作查询取结果；不得在 @Synchronized 的 route 或网络处理线程中阻塞等待用户，锁只保护短状态变更。
- [ ] 新授权分别表达档案目标范围、全局功能域、可用操作集合及 read/confirm/direct 模式；切档操作与修改指定档案区分。原课表 Token 保留当前单档和活动档匹配语义，不自动升级；用户明确选择新范围后才开放全局或多档功能。
- [ ] 网页显示新增范围、等待手机操作、真实结果与可用撤销。
- [ ] 测试旧工具兼容、初始化、档案隔离、过期吊销、只读确认、全局设置未授权拒绝、内部外部同操作结果一致。
- [ ] 网页可见变更按规则在 Kettu 浏览器验证；真实外部客户端单列证据；通过后提交。

## Task 12：全量验收与旧循环清理

**依赖：** 1–11。**预估：** 150–350 行，不含此前任务未完成实现。

**修改：** docs/reference/ai-capability-coverage.md、docs/reference/ai-assistant.md、docs/design/2026-08-24-change-map.md、本计划；C/pages/ai/AiAssistantPage.kt、M/pages/ai/AiProtocol.kt、M/platform/OkHttpAiClient.kt 只清理已迁移且无调用方依赖部分。

- [ ] 台账每项标未接入、已接未验、自动验证通过、真实模型通过、真机通过或等待用户步骤。分别报告应接数、已接数及自动／真实模型／真机证据数；全部已接未验不能算全部完成，只有满足该类操作所需证据才标完成。
- [ ] 交叉核对页面、弹窗、长按、菜单、回调和构建可见性；新控件同步能力记录。源码守卫只查可机械验证的登记关系，不宣称证明全部 UI 已覆盖。
- [ ] 完成“语音改背景、菜单排序与课卡开关”“导入后改课程与提醒”“恢复备份后界面与组件一致”跨域实测，记录各项实际结果。
- [ ] 兼容验证通过后移除旧八轮手写循环和开发控制项，保留仍使用的模型测试与列表能力，不保留永久双引擎。
- [ ] 更新说明与原现对照；未要求发布时不改已发布日志、不出包、不推送。
- [ ] 复读当前 HEAD 和 diff，只提交自己的路径，回收测试临时资源，报告所有未验边界。

## 实施时验证命令

本轮编写计划时没有执行下列编译或功能测试。

1. 每项先跑相关 L0：pwsh -File scripts/test-kotlin-module.ps1 -Module "pages/ai"；其它域使用对应 pages/<域>。
2. Koog 与 Android 测试不属于 L0。用户安排 Gradle 时使用 pwsh -File scripts/safe-gradle.ps1 :app:testDevDebugUnitTest --tests "com.mutx163.qingyu.platform.ai.*"，并补受影响域和现有网络守卫。
3. 全局编译只用 pwsh -File scripts/safe-gradle.ps1 :app:compileDevDebugKotlin；用户安排的全量同变体单测通过后不重复编译。
4. UI 跑本域 scripts/compose-style-lint.ps1 -Domain 对应域名。文案变化运行 python tool/gen_compose_arb_catalog.py，再跑 python scripts/i18n-copy-gap.py --check、python scripts/i18n-cjk-baseline.py --check。
5. 只有整页入口增删改名运行 python tool/page_index.py；新增控制器、工具和普通宿主不触发索引重写。
6. 修改源码守卫须用独立失败样本验证拦截。普通测试测真实业务，不为低影响可逆文案加无关测试。
7. 每项独立提交；提交前看 git diff --cached --name-status，提交限定精确路径。系统权限、语音、提醒、组件、教务和外部连接无真机证据均保持未验。

## 已批准的架构续建批次

2027-01-01 用户明确批准正式实施下列方案，取代先前仅限调研的边界。由主控统一负责，协调会话只读；继续补齐全应用六组入口缺项。保留 Koog 单 Agent、文字与语音共用业务能力、现有域控制器和事务、旧历史与撤销、部分完成、切档续接、取消后已提交事实，以及现 HTTP/MCP 合同。授权不额外包含全局构建、真机、外部付费请求或推送；沿既有授权做相关 L0 和正常定向验证。

| 顺序 | 文件范围与估计规模 | 本批验收 |
|---|---|---|
| 1 运行身份与交互归属 | Runner、Operations、Bindings、Async 网关、VM、助手页、Action/附件宿主、设置预览桥及必要 provider 声明；现有 Runtime/Runner 回归，约12～16文件450～800行 | 跨档隐式操作分别保存、显式同ID跨目标冲突、缓存实时核权、迁档自身重试；停止可用、新草稿保留；手机与外部等待/图片/预览互不误取消，旧授权和已存事实保持 |
| 并行补六组入口 | 助手配置约4～6文件180～320行；日程/帮助/展示/启动约6～9文件300～550行 | 真实转写配置与视觉测试；原日程预设；固定仓库与二维码结果；正确展示页及构建门控；真实启动完成回读，不代替隐私同意 |
| 2 操作事实与聊天分离 | AiOperations、AiOperationBindings、AiModels、AiLocalStore、AiSessionViewModel、AiAssistantPage、现有Runtime测试，约7文件250～400行 | 原始回执与聊天分离；保存原会话/档案/操作ID、部分完成和撤销；模型输入显式选必要事实；旧历史与临时会话语义保留 |
| 3 预览与回执生命周期 | AiChanges、AiCourseTools、AiAgentController及相关既有测试，约4～6文件150～280行 | 取消/替换预览释放，成功回收仍可重复apply/查状态/撤销，私有影响授权不丢；跨外部连接预览归属用稳定授权主体 |
| 4 组合根与任务生命周期 | ShellWiring/Activity、VM、Bindings、Async/LAN桥和既有测试，约6～9文件250～450行 | 组合根装配执行器，聊天Job与外部Job分开，UI仅承接等待；重建不持旧宿主、不重放，停服/撤权/最终释放正确 |
| 5 结构化会话上下文 | AiModels、VM、Runner、LocalStore与现有Runtime回归，约4～6文件150～280行 | 明确对话/事实/来源/当前目标，保持按档、临时和历史版本，不再依赖整段回执混入正文 |
| 6 目录与参数 | Controller目录约1～2文件30～70行；按现有三域工厂分别约4～8文件80～180行 | 单目录请求只计算一次，执行/确认后仍实时核权；参数在边界一次解码，域内复用原类型与schema，协议不变 |
| 7 工具发现测量 | 现有真实Koog受控HTTP与集成回归及简短结果记录 | 比较查课、切档导入再编辑、跨域设置的请求大小/轮数/选择/真实回读；完整可发现与跨域执行保持，真实模型与设备未验单列 |

行数为改动及必要现有回归的估计，不是交付指标。首批共用路径由单一owner负责；Runtime/ViewModel/Bindings/Operations在每批完成后串行交接，跨包provider声明由各owner按同一窄接口适配。每包交付后安排全新独立审阅，重要缺口由另一全新修复者处理。上述批次已批准，推进时不再重复等待同一确认；不以自动测试数量或已注册工具数量宣称全功能覆盖。

第3批新增存储验收：先量测加密receipt字节数、操作累计后的键数与总字节，以及精确撤销真正依赖字段。apply须先从持久化receipt实现幂等短路再释放成功proposal；取消/替换在新proposal成功接替后释放旧对象。区分聊天记录、最小幂等/状态信息与加密撤销快照，检查现有KeyValueStore.keys及Batch事务实现。消除冗余快照不得删除历史、借clearHistory删操作回执、静默缩短撤销期限或破坏跨档精确撤销。没有到期产品合同前不增加期限；C10自定义假期缺口单独先修并独立复审。

首批执行进度（2027-01-01 18:16）：三组完整包的旧API回归已取得真实RED，正常定向61项中17项失败，原XML与日志见覆盖台账；现已进入生产修复，修后验收尚未运行。独立的目录单次计算提前完成并提交76eb0dd1f（仅Controller，13增8删），标准pages/ai L0的77项通过；此结论不含其余Android修复。后续批次保持已批准状态，等待共用文件按序释放。

## 参考与本轮自检

- [Koog 1.5.0](https://github.com/JetBrains/koog/releases/tag/1.5.0)
- [官方调用策略源码](https://github.com/JetBrains/koog/blob/1.5.0/agents/agents-core/src/commonMain/kotlin/ai/koog/agents/core/agent/AIAgentSimpleStrategies.kt)
- [HTTP 适配接口源码](https://github.com/JetBrains/koog/blob/1.5.0/http-client/http-client-core/src/commonMain/kotlin/ai/koog/http/client/KoogHttpClient.kt)
- [音频转写接口与格式](https://developers.openai.com/api/docs/guides/speech-to-text)
- [页面索引](../../reference/page-index.md)

自检：十八类范围均有任务落点；语音、外部授权、设置副作用和交互等待有明确实现位置。现有路径已核对，新增文件明确标注为拟新增。本文仅交付计划，依赖解析、编译、运行和真机均未执行。

并行审阅：三名 Codex 子代理分别核对功能覆盖、生命周期与接线、测试和依赖。已纳入会话／服务自管理、平台门控与隐藏项、字段补丁防抖、Activity／进程重建、同步 HTTP 的异步回执、授权目标模型、语音权限与地址合同、接入与验收分别计数等修订。子代理均只读，未改源代码或运行功能测试。
