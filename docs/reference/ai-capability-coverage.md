# 全应用 AI 操作覆盖台账

状态：实施中。本文记录应覆盖的手动操作，不把计划、工具名称、页面打开或编译通过当成功执行。

实施依据：[全应用计划](../superpowers/plans/2027-01-01-full-app-ai-assistant.md)。页面来源：[页面索引](page-index.md)。十八类范围分四包实现，新增能力必须有真实业务接线；各包独立核验状态及证据边界如下。

## 独立检查与修复状态

2027-01-01：四包首轮独立审查均未通过，已由全新代理修复，并按包安排再次独立检查；当前不能作为完整交付。

| 包 | 已确认的接入 | 交付前仍需处理 |
|---|---|---|
| A | 第二轮四项及单次导入内部新档续接均已全新独立核验通过；同轮迁档补丁已提交 ab5b90805，完整目录仍实测普通118项、诊断121项 | 最新正常集成在已有档导入场景触发 Koog 参数转换异常，同轮迁档整组尚未通过，正在全新独立复核；真实模型和系统交互未验 |
| B | 首轮修复及第二轮三项修复均已提交；全新独立核验确认三根因关闭，可交集成 | 全应用联调、真实模型选择和系统组件/通知等实际效果待验 |
| C | 前轮八项已独立关闭；fb0e519fc 普通取消终态与可信元数据已提交，相关 L0 1035项通过；最新真实 VM 普通取消集成用例通过 | 新合同和整轮迁档正在全新复验，Runtime 整类因导入参数异常仍失败；1035对应当时共享测试集合，不是旧1073重复通过；真实识图与教务未验 |
| D | 结果修复2ed6a4693的四项生产实现已独立核实；安全与云修复已提交 ac5395f26/484032b21/60f6af573，相关 L0 已过；最新正常 HTTP/MCP混合域、LAN及报告API用例通过 | 二维码新增回归因未装载学期设置失败，已交全新修复者；安全包正由全新代理复验，当前不作整包通过；模型与系统效果未验 |

下表保留逐操作族验收基线，尚未逐项升级状态。历史模块测试只证明当时编译面，正常 devDebug 定向测试也只证明其实际执行范围；尚未完成当前四包的统一集成验证、真实模型和真机验收。

B 包第二轮三项修复提交为 8c7f3acb4，第三轮全新独立核验在该收口范围内功能符合性和质量均通过，保留前轮其他已修结论及未验边界；该结论不等于全应用或设备验收通过。主控跨档作息原子保存补丁已通过应用层定向验证及独立代码核对，C 的跨档日期规则及撤销已有真实业务回归证据，整包结果仍随 C 独立验收。

A 第二轮修复至 9ac506968，正常 devDebug 的 AiRuntimeIntegrationTest、AiVoiceSessionStateTest、AiAsyncOperationGatewayTest 共19项通过，日志为 `.agents/diag/auto-20270101-165533-affb92232.log`。完整工具目录经真实工厂、Bindings 和官方 Koog 进入测试 HTTP 请求，普通118项、诊断121项，集合一致且没有截断；该数量是当时目录实测，不是操作族或叶项覆盖率。证据来自 affb92232 加随后提交的 A 接线及 C/D 在途代码，不代表这几个提交的独立干净版本、当前后续源码或远端真实模型已通过。

D 修复至 2faed6553，正常 devDebug 的 AiAppToolsTest、AiLanOperationGatewayTest、AiAgentControllerTest 共23项中22项通过，日志为 `.agents/diag/auto-20270101-170133-2faed6553.log`，整体结果为失败。单档公开回执和原撤销、传输出口范围、生产 LAN 桥已有通过证据；新建档导入后续授权因 A 的 activateImportTarget 未转发外部上下文回调而失败，保留原失败断言等待修复，不以其他22项代替整组通过。

上述新档失败已由 b8f9d5d56 的一行回调转发修复；日志 `.agents/diag/auto-20270101-170905-2c67f2a11.log` 与同名摘要目录的六份原始 XML 确认，合并原引擎和外部六类定向测试实际42项、失败/错误/跳过均0，原新档用例通过。实际工具请求仍为普通118项、诊断121项。该次正常任务编译包含 C 的 cf77e2071 与 D 的 2faed6553，结果对应 2c67f2a11 加本次 A 补丁及四个他人共编文件；不替代各包独立复验、全量单测、远端模型或设备验收。

最新统一正常任务日志为 `.agents/diag/auto-20270101-173806-ab5b90805.log`，七份原始 XML 保存于 `.agents/diag/20270101-173806-ab5b90805-testDevDebugUnitTest/`。实际执行67项，65项通过、2项失败，生产和测试源码编译均通过。七类分别为 Runtime15/1失败、Voice2/0、Async4/0、AppTools7/1失败、LAN2/0、Controller15/0、TimetableTools22/0；迁移的混合域授权用例仍在后者，未丢覆盖。

两处真实失败分别为二维码测试未重新加载学期设置导致日程被正确裁剪，以及 Runner 将 Koog 参数树转为字符串后重解析、破坏导入文本中的引号转义。已有档导入失败后，循环内新档导入及两种手动切档场景尚未执行，不能算通过。该次 HEAD 前后均为 ab5b90805，但运行期间无关暂存变化使 wrapper 标记 WITHHELD，因此不作为稳定树验收；原始 JUnit 失败仍然有效。后续 26a755e39 是其他会话清理旧测试的提交，不将本次结果泛化到其全部改动。

标准 `pages/ai` L0 已恢复九个纯依赖源码，平台混合用例完整迁到正常 Android 单测；最新日志 `.agents/diag/l0-ai-20270101-173416-60f6af573.log` 为77项通过，不含 Runtime 或迁移的平台用例。

## 证据口径

- 旧能力：此前已有课表 AI 代码；不等于本次 Koog 与全应用接入已验证。
- 待接入：尚未确认真实执行链路。
- 已接未验：已找到工具定义、真实执行入口与返回结果，尚缺该类操作所需验证。
- 自动通过：记录具体测试及代码版本；不替代真实模型或系统交互。
- 模型通过：实际模型正确调用、结果经本地回读核实。
- 真机通过：用户完成设备上的实际操作，并记录可核对结果。
- 等待用户：明确记录选文件、登录、授权、桌面或系统确认；不能记为已完成。

字段型操作需要逐项覆盖可见字段、枚举和依赖条件。下表中的字段清单是同一操作族的验收项目，不用于伪造“逐字段已完成”数量。最终分别报告应接操作、已接操作、自动验证、真实模型和真机证据；在叶项未登记前不发布完整覆盖百分比。

## A：引擎、任务续接与助手自身

| 编号 | 验收项目 | 对应源入口 | 当前证据 |
|---|---|---|---|
| A01 | 自定义聊天地址、模型、参数；工具调用与结果回传；多轮结束 | AiEndpoint、AiProtocol、AiAssistantPage | 旧JSON循环，Koog待核验 |
| A02 | 停止、超时、失败；切档后迟到结果不串会话 | AiAssistantPage、OkHttpAiClient | 旧能力；新全局会话待核验 |
| A03 | 新建、切换、清空会话，临时会话与草稿 | AiAssistantPage、AiLocalStore | 手动已有，AI自管理待核验 |
| A04 | 学习偏好查看、修改、删除与按档隔离 | AiAssistantPage、AiLocalStore | 手动已有，AI自管理待核验 |
| A05 | 模型服务增改删、切换、图片模型、参数、模型列表及测试 | AiSettingsPage | 手动已有，AI自管理待核验 |
| A06 | 密钥编辑清除、已有读取写入权限；不把密钥送模型 | AiSettingsPage | 手动已有，受控交互待核验 |
| A07 | 图片添加移除、PDF选页、对照原图、识别纠错 | AiAssistantPage、AiImportReviewPage | 旧能力；完整字段待核验 |
| A08 | 文件、图片、登录、确认、分享、权限等待及真实回传 | ShellPageIndex、各域Host | 新共用链路待核验 |
| A09 | 页面跳转和Activity重建保留任务；进程重建不重放写入 | ShellWiring、PagesShellActivity | 新共用链路待核验 |
| A10 | 开始停止取消录音、转写、修正后发送、权限申请中连点 | AiAssistantPage、Manifest | 新能力待核验 |
| A11 | 独立转写URL/模型、凭据引用、服务失效、临时录音清理 | AiSettingsPage、AiLocalStore | 新能力待核验 |

## B：设置、外观、提醒与小组件

| 编号 | 验收项目 | 对应源入口 | 当前证据 |
|---|---|---|---|
| B01 | 语言、转场速度、震动、返回手势/动画/方向 | SettingsGeneralPage、NavigationBackPrefs | 手动已有，AI待核验 |
| B02 | 开关明确赋值；数值和枚举遵守页面范围与禁用条件 | SettingsActionDispatcher、SettingsPageModel | 共用写入待核验 |
| B03 | 手动滑杆防抖与AI交错，不覆盖无关新值；失败不报成功 | SettingsHost、TimetableSettingsModelStore | 共用写入待核验 |
| B04 | 明暗、字体模式/字重/字号、主题色与预设 | SettingsAppearancePage | 手动已有，AI待核验 |
| B05 | 保存、应用、改名、复制、删除、导入和导出主题 | SettingsHost、SettingsActionDispatcher | 手动已有，AI待核验 |
| B06 | 背景色、壁纸选择清除、位置缩放、模糊和随周滑动 | AppearanceEditorHost、SettingsBackdropFlowPage | 手动已有，AI待核验 |
| B07 | 最近壁纸应用、移除和撤销；Bing浏览刷新应用及自动更换 | BingGalleryHost、ManagedWallpaperStore | 手动已有，AI待核验 |
| B08 | 默认材质、顶栏玻璃、表面材质、课卡外观 | SettingsMaterialPanels | 手动已有，AI待核验 |
| B09 | 液态玻璃预设、深色增强、独立深色档与作用范围 | SettingsMaterialPanels | 手动已有，AI待核验 |
| B10 | 折射、带宽、边缘陡缓、色散、高光强度/宽度、磨砂、染色 | SettingsMaterialPanels | 手动已有，逐参数待核验 |
| B11 | 外观草稿预览、保存取消、各范围恢复默认 | AppearanceEditorHost、SettingsResetPage | 手动已有，AI待核验 |
| B12 | 自动高度、隐藏周末、非本周课、周视图考试和日程 | SettingsTimetablePageSettingsPage | 手动已有，AI待核验 |
| B13 | 时间栏模式/宽度、节高、课卡间距、浮钮透明度 | SettingsTimetablePageSettingsPage | 手动已有，AI待核验 |
| B14 | 截屏分享提示及平台支持门控 | SettingsTimetablePageSettingsPage | 手动条件可见，AI待核验 |
| B15 | 浅深色星期栏字体/强调色、时间轴字体色 | SettingsTimetablePageSettingsPage | 手动已有，AI待核验 |
| B16 | 课卡课程名/教师/教室/时间/上下课字样/周数/说明/标记 | SettingsCourseCardPage | 手动已有，逐字段待核验 |
| B17 | 课卡水平垂直排版、普通和紧凑字号 | SettingsCourseCardPage | 手动已有，AI待核验 |
| B18 | 日视图色、统一课卡色、重新配色、冲突徽标与透明度 | SettingsCourseCardPage、CourseRecolorSheet | 手动已有，AI待核验 |
| B19 | 浅深色课卡标题/详情颜色及联动 | SettingsCourseCardPage | 手动已有，AI待核验 |
| B20 | 当前可见导航形态、菜单/首页标题样式 | SettingsHomeNavigationPage | 手动已有，AI待核验 |
| B21 | 首页菜单与底栏候选、增删、相对及完整排序、恢复默认 | DockMenuEditors、SettingsActionDispatcher | 手动已有，AI待核验 |
| B22 | 按钮功能与图标、数量限制、重复请求稳定 | SettingsHomeNavigationPage、GlassDockIconPickerScreen | 手动已有，AI待核验 |
| B23 | 城市搜索选择、当前位置、重定位和失败重试 | WeatherSettingsHost、WeatherCityPickerPage | 手动已有，AI待核验 |
| B24 | 天气总开关、日/周/详情显示、现象/温度/降水 | SettingsWeatherPage | 手动已有，逐字段待核验 |
| B25 | 假期标记、自定义假期增改删、范围和类型 | SettingsHolidayHost | 手动已有，AI待核验 |
| B26 | 法定节假日查询、检查更新、更新日志 | SettingsHolidayAdvancedHost | 手动已有，AI待核验 |
| B27 | 课前/课中/下课前提醒及提前量、时间格式和矫正 | ReminderTimingPage、LiveDisplayHost | AI旧设置只含课前开关/分钟 |
| B28 | 课中通知、上岛、阶段联动、课前快捷动作 | DisplaySettingsPage、LiveDisplayHost | 手动已有，AI待核验 |
| B29 | 课程名/简称/地点/倒计时/阶段/前缀字段 | DisplaySettingsPage | 手动已有，逐字段待核验 |
| B30 | 标签图像内容/样式/Logo/圆角/颜色/字号/字重/偏移/质量 | DisplaySettingsPage | 手动已有，逐字段待核验 |
| B31 | 展开图标、详情字段显示与排序、默认值和预览启停 | DisplaySettingsPage | 手动已有，AI待核验 |
| B32 | 后台最近任务显示及原保活/无障碍/勿扰授权入口 | LiveKeepAliveSettingsPage | 手动已有，真实授权待用户 |
| B33 | 全部已有小组件类型预览与请求添加桌面 | HomeWidgetHost、SettingsHomeWidgetPage | 手动已有，桌面确认待用户 |
| B34 | 小组件实例绑定课表或跟随当前档 | HomeWidgetHost | 手动已有，AI待核验 |
| B35 | 组件背景/课色/地点/倒计时/隐藏已完/明日课/提前量/样式/高度/圆角 | SettingsHomeWidgetPage | 手动已有，逐字段待核验 |
| B36 | 主题与菜单即时刷新、提醒重排、小组件刷新，失败回读 | SettingsHost、LiveDisplayHost、HomeWidgetHost | 全链路待核验 |

## C：课表、课程、任务考试日程、作息与导入

| 编号 | 验收项目 | 对应源入口 | 当前证据 |
|---|---|---|---|
| C01 | 日周月切换、指定日期/教学周、今天/当前周、前后月份 | TimetableWeekPage、DayViewPage、MonthViewPage | 手动已有，AI视图控制待核验 |
| C02 | 课程详情/相关课程/冲突、备注/任务入口、总览及排序 | CourseActionSheet、CourseOverviewPage | 查询旧能力，UI状态待核验 |
| C03 | 档案列表、新建、切换、改名、复制、删除和清课 | TimetableProfilesController | 手动已有，AI待核验 |
| C04 | 开学日期、学期周数、同步当前周 | SettingsSemesterHost | 前两项AI旧能力 |
| C05 | 课程名、简称、教师、地点、性质、说明、颜色 | AddCoursePage、AddCourseFormModel | AI部分旧字段，补全待核验 |
| C06 | 同课多排课增改删、星期、节次、周次与作息来源 | AddCoursePage | AI部分旧字段，补全待核验 |
| C07 | 连续/指定周、全选/单/双周、模板填充、简称生成 | AddCourseFormModel、AddCourseTemplateModel | 手动已有，AI待核验 |
| C08 | 单次或系列修改、调课、停复课、删除和教室变更 | CourseActionDispatcher、CourseFollowupSheets | AI部分旧能力 |
| C09 | 整课备注、单次备注及关联任务 | CourseNoteSheet、CourseActionDispatcher | AI部分旧能力 |
| C10 | 整日调课预览、冲突与确认 | DayMoveSheet | AI旧能力，完整接入待核验 |
| C11 | 任务全字段增改删、完成/未完、课程和日期筛选、逾期 | TaskHost、TaskListController | AI部分旧能力 |
| C12 | 日程全字段增改删、启停、颜色、跨天、重复、单次/系列 | ScheduleHost、ScheduleItemService | AI部分旧能力 |
| C13 | 考试名称/课程/日期时间/地点/座位/备注、增改删 | AddExamFormReducer、ExamListPage | AI部分旧字段，补全待核验 |
| C14 | 查询空闲与冲突、任务预计用时、分段学习计划与不足提示 | AiCalendar、AiChanges | AI旧能力，迁移待核验 |
| C15 | 作息模板新建改名复制删除、引用查看、应用和分享 | TimeSchemeHost、TimeSchemeManagementModel | AI仅部分应用能力 |
| C16 | 节次编辑增删重置，早中晚/课长/课间快速生成 | TimeSchemeEditorPage、TimeSchemeQuickGenerateSheet | 手动已有，AI待核验 |
| C17 | 日期作息规则增改启停删、共享影响预览 | ScheduleDateRulePage | AI部分旧能力 |
| C18 | 地点组关键词/匹配方式/优先级/作息、增改启停删和应用 | LocationTimeGroupController | AI部分旧能力 |
| C19 | 全部导入来源、已有或新档目标、随机色和配色组 | ImportEntryHost | 手动已有，AI待核验 |
| C20 | ICS、表格文件、模板下载、图片/PDF、旧识别粘贴 | ImportHosts、AiImageCourseImportHost | 部分AI旧能力 |
| C21 | 逐课纠错、校历周次对齐、节次补齐、更新/覆盖和真实数量 | ImportReviewPage、ImportConfirmation | 手动已有，AI完整续接待核验 |
| C22 | 学校搜索、适配列表刷新导入详情、地址修改清除及复制 | WarehouseImportHosts、WarehouseAdapterDetailPage | 手动已有，AI待核验 |
| C23 | 登录、刷新、桌面模式、执行导入、回退手动和取消重试 | WarehouseWebLoginHost | 手动已有，登录待用户 |
| C24 | 录制回放保存放弃、暂停继续、调试运行保存删除和日志 | WarehouseCustomDebugHost、WarehouseImportLogPage | 手动已有，AI待核验 |
| C25 | 自动更新开关/时机/间隔/时刻、立即执行、待确认、撤销和解绑 | CourseAutoRefreshStore、WarehouseCheckHost | 手动已有，AI待核验 |
| C26 | 重复确认、过期、只读档、撤销保留无关改动和失败不部分保存 | AiChanges、ImportConfirmation | AI部分旧测试，新全链路待核验 |

## D：传输、同步、统计、应用功能和外部接口

| 编号 | 验收项目 | 对应源入口 | 当前证据 |
|---|---|---|---|
| D01 | 当前/全部/模板导出，选择备份、预览范围、确认恢复 | DataTransferHost | 手动已有，AI待核验 |
| D02 | 二维码发送范围、停止，扫码、重新扫描和确认导入 | QrTransferHosts | 手动已有，扫码待用户 |
| D03 | ICS档案/日期范围/事件类型/假期筛选、生成保存分享 | IcsExportHost | 手动已有，AI待核验 |
| D04 | 系统日历同步、移除、权限与确认 | IcsExportHost | 手动已有，系统结果待核验 |
| D05 | 课表图、统计图、作息模板的既有分享 | TimetableShareLauncher、StatisticsShareIntent | 手动已有，AI待核验 |
| D06 | 局域网服务开关、复制地址、保活 | LanEditHost | 手动已有，AI待核验 |
| D07 | 云服务配置、测试、连接断开、启停、模式、目录、设备名 | CloudSyncController | 手动已有，AI待核验 |
| D08 | 立即同步、冲突选择、状态与失败 | CloudSyncController | 手动已有，AI待核验 |
| D09 | 云备份创建刷新详情、恢复删除撤销、数量/时长/保护 | CloudBackupDetailHost、CloudSyncController | 手动已有，AI待核验 |
| D10 | 情侣导入导出解绑、云连接拉取上传、周偏移、叠加颜色 | CoupleTimetableSettingsController | 手动已有，AI待核验 |
| D11 | 统计范围/周次、明细课程、分析、成就和分享 | CourseStatisticsPage、StatisticsAnalysisPage | AI仅旧汇总查询 |
| D12 | 每周报告开关与真实调度 | StatisticsSettingsPage | 手动已有，AI待核验 |
| D13 | 更新检查、版本说明/历史、下载取消、安装确认入口 | AboutUpdateHost | 手动已有，AI待核验 |
| D14 | 更新提示/预发布/渠道/下载器/镜像自定义/测速 | AdvancedOptionsPage | 手动已有，AI待核验 |
| D15 | 功能搜索、指南引导、贡献者/许可/仓库/支持和反馈 | UserGuideHost、MoreFeaturesPage、AboutStaticPage | 手动已有，AI待核验 |
| D16 | 取件码等既有外部应用入口，区分发起与完成 | PickupCodesHost | 手动已有，AI待核验 |
| D17 | 问题记录启停标记、列表、课表附件、保存分享及提交 | ProblemReportHost | 手动已有，AI待核验 |
| D18 | 错误上报、本地诊断记录、自检自动刷新独立开关 | LiveSelfCheckHost、DiagnosticsSettingsHost | 手动已有，AI待核验 |
| D19 | 日志级别/网络/视图/排序/展开/更早记录/刷新/复制/导出/清空 | DiagnosticsLogHost | 手动已有，AI待核验 |
| D20 | 内存刷新自动刷新/复制；性能刷新/原始数据/导出/清理 | MemoryStatsHost、PerfReportHost | 手动已有，AI待核验 |
| D21 | 假期覆盖、选课/通知测试、临时课、崩溃卡顿、组件展示 | LiveSelfCheckHost、LiveTestingFixtureHost | 仅手动可见构建，AI待核验 |
| D22 | 创建批准撤销连接、权限范围、预览回执及撤销 | AiAgentController、LanEditPage、agent.js | 旧课表接口，新范围待核验 |
| D23 | MCP初始化/目录/调用，HTTP旧合同；长流程非阻塞回执查询 | AiAgentController、LanEditHttpServer | 旧课表接口，新共用链待核验 |
| D24 | 旧单档Token保持原范围，新全局多档授权不自动扩大 | AiAgentController | 新范围待核验 |

## 不开放的历史或平台受限项

- 首页下拉快捷导入当前没有可见控件，本次不从历史字段或分支恢复。
- 不支持截屏分享提示、预测性返回的系统，不注册相应操作。
- 正式构建没有的测试与诊断入口，不借 AI 开放。
- 对方导入档案的只读限制、菜单槽位、禁用字段与规则引用限制，继续生效。

## 最终交叉验收

- [ ] 语音修改背景、菜单排序和课卡显示字段，与文字路径状态一致。
- [ ] 导入后修改课程和提醒，回读真实结果，重复确认不重复导入。
- [ ] 备份恢复后主题、菜单、提醒、小组件与存储一致。
- [ ] 等待文件或登录时切档、退出、重建，原请求不写错目标。
- [ ] 多项操作部分失败时逐项展示；取消和迟到结果不重放写入。
- [ ] 对每个工具映射到本表和实际字段叶项，补充测试、模型、真机证据。
- [ ] 全新代理独立审阅通过；发现的问题由全新修复代理处理并复验。

本台账初始检查点按操作族记录，尚不构成完成数量。最终完成状态必须以代码注册、真实业务执行和对应验证证据三者核对。
