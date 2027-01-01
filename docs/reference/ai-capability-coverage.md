# 全应用 AI 操作覆盖台账

状态：Koog 全应用接入、操作事实分离、预览回收、运行时装配和参数统一已实现。2027-01-01 修后正常定向验证共 166 项，失败、错误和跳过均为 0，运行前后输入未变。97 项仍是操作族检查点，不是字段叶项总数，不能据测试数或工具数宣布全部手动功能已验收。真实模型、系统交互及设备结果仍未验。

实施依据：[全应用计划](../superpowers/plans/2027-01-01-full-app-ai-assistant.md)。页面来源：[页面索引](page-index.md)。十八类范围分四包实现，新增能力必须有真实业务接线；各包独立核验状态及证据边界如下。

## 接续验证 2027-01-01

原指挥会话在最终修复阶段中断。本次读取原会话和最后三组子代理记录，新建同模型代理继续修复、独立复核，保留已有代码和提交。此前事实分离已提交 `d8ff437c5`，界面与守卫收口已提交 `f6f3ba78c`；下文 G73、G124 及早期“待实施”描述保留为对应批次的历史证据，当前进度以本节为准。

本次代码已提交 `2e20269f5`，55 条源码与测试路径均与最后正常验证的输入哈希一致，未包含其他主题的在途改动。预览、动态撤销以及新档对话续接和网络注入均经独立源码复核，最后一轮日志、原始 XML 和相关输入哈希也已由新审阅者核实。

- 预览归属：原课表删除后只恢复本预览写过的全局字段，保留当前课表自身设置；实际保存失败保留预览供重试。同一授权省略目标课表时的全局修改也进入撤销记录。新运行时注册前退出旧预览，避免将旧临时颜色当作新基线。
- 跨档撤销：按当前数据与实际撤销计划计算影响，包含后来新增匹配课程的副档，排除无关档案。确认后重新核对影响和授权，变化时拒绝未确认写入。
- 备份导入新档：以实际生成的档案 ID 更新执行上下文、事实和回执，保留原 LAN 授权约束。`mode=new` 的确认范围不再包含实际不会写入的共享日期规则和地点分组。新独审发现的下一轮撤销信息丢失、恢复时改写旧档最后使用时间均已修复：新档仅续接本轮可信提交的必要撤销事实，不复制旧对话或原始回执；整档恢复使用 `restoreCurrentWeek` 保留最后使用时间。回归经过真实 VM 和受控 Koog 的下一轮请求执行 `transfer_undo`，并比较前后同样从 `TimetableStore` 回读的完整档案。
- 网络接线：四处 AI 页面改为接收 `AiClient` 工厂或 `WarehouseFetch` 接口，具体实现由 `ShellWiring` 装配。取消、超时、模型列表和图片测试保留。`ShellPageIndex` 的转发已随共编提交 `1c6a0cf65` 入库，不重复修改。

验证记录：

- 最新修后正常任务：`.agents/diag/auto-20270101-210203-fbcbe4322.log`，`BUILD SUCCESSFUL in 33s`，17 份原始 XML 归档于 `.agents/diag/20270101-210203-fbcbe4322-testDevDebugUnitTest/`，166 项全部通过。HEAD 前后均为 `fbcbe4322`，工作区修改集合前后均为 74 条，无 `RESULT-WITHHELD`，输入文件哈希零变化。结果对应该 HEAD 加本任务及其他共享在途修改，不代表干净 HEAD、prod、全量单测或设备验收。
- 两项新增缺口的修前证据：`.agents/diag/auto-20270101-205607-5dff1e57a.log`，正常编译后 2 项测试均准确失败，分别为下一轮模型请求缺撤销参数、完整档案仅最后使用时间改变。修后 166 项包含两用例及原有保护。
- 修后 AI 领域扩展 L0：`.agents/diag/l0-ai-20270101-210059-1c6a0cf65.log`，114 项通过。
- AI 领域扩展 L0：`.agents/diag/l0-ai-20270101-204625-183b44f55.log`，114 项通过，包含目录、动态撤销和课程确认回归。
- 正常 devDebug 定向任务：`.agents/diag/auto-20270101-204757-183b44f55.log`，生产与测试 Kotlin 编译成功，`BUILD SUCCESSFUL in 1m 48s`。原始 17 份 XML 已复制到 `.agents/diag/20270101-204757-183b44f55-testDevDebugUnitTest/`，165 项全部通过，包含新档导入、预览撤权、运行时替换、动态撤销与完整目录测试。
- 该任务对应 `183b44f55` 加共享工作区。运行期间其他会话修改了未纳入本轮执行的 `AppearanceLiveThemeWiringGuardTest.kt`、`TimetableNavigationGuardTest.kt`，另有范围外路径进入修改集合，wrapper 因此标记 `RESULT-WITHHELD`。运行前后哈希记录确认本任务源码与测试均未变；不把上述 XML 统计改写为 wrapper 的稳定工作区验收，也不用于背书干净 HEAD、prod 或全量单测。
- 设置域 L0 `.agents/diag/l0-settings-20270101-204419-183b44f55.log` 为 1031 项、5 项失败，失败位于三份页面源码守卫，涉及同时进行的设置宿主拆分；本次执行的 AI 设置保存和会话回归通过。该设置域整轮结果仍为失败。
- 共享守卫反馈：`AiSyncTools` 的取消处理改为显式返回原错误码，未改词法扫描器或白名单；`SilentFailureCatchGuardTest` 两项通过。`NetworkArchitectureGuardTest` 七项中仅一项失败，违规清单只剩用户指出的既有独立项 `WarehouseCustomDebugHost.kt`，AI 四处引用均已消除；不把全仓网络守卫记为通过。

三组受控 Koog 请求保留完整普通目录 120 项，覆盖查课、切档导入再编辑、背景与菜单排序，并回读真实仓储。响应由测试提供，不能证明远端模型会自主正确选工具；跨档编辑采样中的编辑步骤直接调用 `AiCourseTools`，不冒充完整 Bindings 链。真实语音、系统权限、通知、小组件、教务登录及外部客户端仍需实际验收。

## 独立检查与修复状态

2027-01-01：四包首轮独立审查均未通过，已由全新代理修复，并按包安排再次独立检查；当前不能作为完整交付。

本次全功能交叉核对确认 IC-01～06 六组入口缺项。另两名全新审阅者从源码确认跨档身份/缓存实时校验两项根因，以及页面忙碌、新草稿和手机/LAN等待、附件、预览归属五项缺口。新增旧API反例已真实运行，具体失败见下文；不据此扩大或推翻 G73 原验证范围。用户现已批准按架构续建方案实施：核心归属、助手配置、日程与帮助等三包由全新实施者并行，Runtime/ViewModel/Bindings 等共用路径由单一owner按批串行交接；后续事实历史分离及生命周期等顺序见[已批准批次](../superpowers/plans/2027-01-01-full-app-ai-assistant.md#已批准的架构续建批次)。这些新批次尚未获得修后验收证据。

| 包 | 已确认的接入 | 交付前仍需处理 |
|---|---|---|
| A | 原第二轮四项及单次导入新档续接独立通过；ab5b90805 的整轮迁档和 242f99277 的官方参数映树纳入 G73，Runtime15 项通过；fa739ff4 最终指定范围 Spec/Quality 独立通过；目录普通118项、诊断121项 | A05/A11转写配置、responseFormat与真实图片测试已由15a9fb213补齐，R1清钥后更新经G124和全新独审；真实模型与系统交互未验 |
| B | 首轮修复及第二轮三项修复均已提交；全新独立核验确认三根因关闭，可交集成 | 全应用联调、真实模型选择和系统组件/通知等实际效果待验 |
| C | 前轮八项已独立关闭；fb0e519fc 普通取消/可信元数据、八种整轮迁档、L0九纯源与混合域完整迁移经 review-C-profile-round4.md 指定范围 Spec/Quality 独立通过；G73 Runtime15、TimetableTools22 项通过 | 历史1035是当时共享集合，不与旧1073相加；日程快捷模板已由c8f9a74cd补齐并经Timetable23项及独审；真实识图与教务未验；指定范围通过不等于 C01–C26 每个叶项通过 |
| D | 结果修复2ed6a4693的四项生产实现已独立核实；安全复验 review-D-safety-round3.md 对 D2-01/03/07/08 及 LAN onFinished 剥离五项 Spec/Quality 均通过；QR夹具7aa7e8db9纳入本次 AppTools7 项通过，Controller15、LAN2 项通过 | 安全结论限该五项；帮助/展示/启动遗漏已由c8f9a74cd补齐并经九文件独审，不能据定向测试宣布 D 全部叶项或全应用完成；模型与系统效果未验 |

下表逐操作族列出当前真实工具、action/operationId、执行入口和证据。字段清单及宿主索引在表后；“自动验证通过”仅指所列反例或场景，不覆盖同族其他叶项。当前已有统一正常 devDebug 定向验证，仍缺完整叶项接入、真实模型与真机验收。

B 包第二轮三项修复提交为 8c7f3acb4，第三轮全新独立核验在该收口范围内功能符合性和质量均通过，保留前轮其他已修结论及未验边界；该结论不等于全应用或设备验收通过。主控跨档作息原子保存补丁已通过应用层定向验证及独立代码核对，C 的跨档日期规则及撤销已有真实业务回归证据，整包结果仍随 C 独立验收。

A 第二轮修复至 9ac506968，正常 devDebug 的 AiRuntimeIntegrationTest、AiVoiceSessionStateTest、AiAsyncOperationGatewayTest 共19项通过，日志为 `.agents/diag/auto-20270101-165533-affb92232.log`。完整工具目录经真实工厂、Bindings 和官方 Koog 进入测试 HTTP 请求，普通118项、诊断121项，集合一致且没有截断；该数量是当时目录实测，不是操作族或叶项覆盖率。证据来自 affb92232 加随后提交的 A 接线及 C/D 在途代码，不代表这几个提交的独立干净版本、当前后续源码或远端真实模型已通过。

D 修复至 2faed6553，正常 devDebug 的 AiAppToolsTest、AiLanOperationGatewayTest、AiAgentControllerTest 共23项中22项通过，日志为 `.agents/diag/auto-20270101-170133-2faed6553.log`，整体结果为失败。单档公开回执和原撤销、传输出口范围、生产 LAN 桥已有通过证据；新建档导入后续授权因 A 的 activateImportTarget 未转发外部上下文回调而失败，保留原失败断言等待修复，不以其他22项代替整组通过。

上述新档失败已由 b8f9d5d56 的一行回调转发修复；日志 `.agents/diag/auto-20270101-170905-2c67f2a11.log` 与同名摘要目录的六份原始 XML 确认，合并原引擎和外部六类定向测试实际42项、失败/错误/跳过均0，原新档用例通过。实际工具请求仍为普通118项、诊断121项。该次正常任务编译包含 C 的 cf77e2071 与 D 的 2faed6553，结果对应 2c67f2a11 加本次 A 补丁及四个他人共编文件；不替代各包独立复验、全量单测、远端模型或设备验收。

历史统一正常任务日志为 `.agents/diag/auto-20270101-173806-ab5b90805.log`，七份原始 XML 保存于 `.agents/diag/20270101-173806-ab5b90805-testDevDebugUnitTest/`。实际执行67项，65项通过、2项失败，生产和测试源码编译均通过。七类分别为 Runtime15/1失败、Voice2/0、Async4/0、AppTools7/1失败、LAN2/0、Controller15/0、TimetableTools22/0；迁移的混合域授权用例仍在后者，未丢覆盖。

两处真实失败分别为二维码测试未重新加载学期设置导致日程被正确裁剪，以及 Runner 将 Koog 参数树转为字符串后重解析、破坏导入文本中的引号转义。该轮已有档导入失败后，新档导入及两种手动切档场景未执行，不能追认该轮通过。该次 HEAD 前后均为 ab5b90805，但运行期间无关暂存变化使 wrapper 标记 WITHHELD，因此不作为稳定树验收；原始 JUnit 失败仍保留。后续 26a755e39 是其他会话清理旧测试的提交，不将其计作本任务成果。

此前正常验证 **G73**：`.agents/diag/auto-20270101-174817-5218674fa.log`，BUILD SUCCESSFUL in 8s；10 份原始 XML 与摘要在 `.agents/diag/20270101-174817-5218674fa-testDevDebugUnitTest/`，73 tests、0 failures、0 errors、0 skipped。Runtime15、AppTools7、Controller15、TimetableTools22、LAN2、Runner4、Transcription1、SettingsScope1、Voice2、Async4 均通过；Runtime stdout 仍为普通118、诊断121工具，八种整轮迁档场景循环完整运行。摘要 aggregate SHA256 为 `463905617bd79cd16b9b9ca965dcbc6b0553a86aef58156724fbfc30202d614c`。

G73 的 HEAD 前后均为5218674fa，STATUS前后同为6条，没有 WITHHELD。实际版本是该 HEAD 加 Runner 官方映树两行补丁、QR测试 reload 一行和四份原他人UI修改；不是干净 HEAD、prod或全量测试验收。两补丁随后分别提交 **242f99277**（Runner）和 **7aa7e8db9**（QR），本次已核真实提交范围，内容对应已测补丁，不据提交后的文档变化重跑或扩大结论。外部审计已退出，fa739ff4 已提交最终 `review-C-profile-round4.md`：C3-01、可信metadata、八种整轮迁档、L0九纯源与混合域迁移、Runner/QR交界 Spec/Quality 均通过。

标准 `pages/ai` L0 已恢复九个纯依赖源码，平台混合用例完整迁到正常 Android 单测；最新日志 `.agents/diag/l0-ai-20270101-173416-60f6af573.log` 为77项通过，不含 Runtime 或迁移的平台用例。

新增反例的正常定向运行：`.agents/diag/auto-20270101-181116-0088bf65b.log`，三个整类61项、17失败、0错误、0跳过，生产及测试编译均通过。Runtime29项中14失败，AppTools9项中2失败，TimetableTools23项中1失败；前两组新草稿、跨档同参/显式ID、缓存撤权与手动切档、LAN等待/预览，助手输出格式/转写配置，以及日程快捷模板均有真实失败记录。其中 Runtime 的外部描述用例超时、旧普通取消用例报 ai_import_running，须排查到目标断言及测试清理，不把这两项冒充已定位行为失败。原三份XML已拷至同前缀 `-testDevDebugUnitTest` 归档；HEAD前后0088bf65b、七条STATUS前后一致，对应HEAD加三个测试补丁及四份原他人UI改动。修后 GREEN 尚未运行。

目录单次计算的独立小补丁已提交76eb0dd1f，仅Controller一个文件13增8删。标准AI域L0 `.agents/diag/l0-ai-20270101-181544-0088bf65b.log` 实际77项通过，包含Controller纯测试；不含Android平台与Runtime，不代替前三包的修后验证。

首批修后正常定向（尚未GREEN）：`.agents/diag/auto-20270101-182225-ba8b4e91d.log`，109项、3失败、0错误/跳过，12份原XML已归档至同前缀 `-testDevDebugUnitTest`。Runtime31/3fail，分别为mixedAppToolsSeparateCurrentTargetsFromGlobalRetries（回执含WorkManager未初始化）、phoneChatActionsKeepExternalWaitAndRejectLateExternalToken（期望CANCELLED实际RUNNING）、phoneStopPreservesExternalPreviewButRollsBackPhoneOwnedFields；需区分异步时序、JVM环境和真实事实边界，不弱化断言。其余106过，包括AppTools11、Timetable23、Controller15、Runner4、Async4、LAN2及SettingsOperations9/SessionRegression6。HEAD前后ba8b4e91d，40条STATUS前后一致、无WITHHELD；对应共享补丁树，不是干净HEAD。原描述超时与旧ai_import_running两项本次已过。

本次全新独审：日程/帮助/展示/启动九文件IC03–06的Spec/Quality通过，未发现重要缺陷；助手IC01/02独审不通过，新增R1为清除独立转写密钥后model/timeout-only无法保存，11项旧绿色未覆盖该状态。核心RI/I2/I3独审未通过：保存或预览已改变后，运行态刷新异常会丢失提交事实，已交全新修复者处理；另修测试等待终态与窄刷新环境边界，保留精确取消和回滚断言。多LAN授权主体隔离、事实/聊天分离、组合根、结构化上下文及预览回执生命周期未完成，目录单计算小补丁不代表整体架构交付。

补充反例已取得真实失败：C10 标准 AI L0 日志 `.agents/diag/l0-ai-20270101-182909-ba8b4e91d.log`，80项中2失败，目标自设放假时prepare及预览后变更假期的apply均未拒绝；法定假日、来源放假、取消旧调课及撤销的保护用例通过。助手R1正常定向日志 `.agents/diag/auto-20270101-183127-2d44abbef.log`，AppTools11项中1失败，清除独立转写密钥后非敏感model-only配置抛ai_invalid_key；编译通过、HEAD/46条STATUS前后一致。这两份为修前证据；修后结果见下一段G124，不沿旧G73或109项中的其他通过项背书。

最新首批正常 GREEN（G124）：`.agents/diag/auto-20270101-183824-2d44abbef.log`，BUILD SUCCESSFUL in 23s，124 tests、0 failures、0 errors、0 skipped。13份原XML已原样复制至 `.agents/diag/20270101-183824-2d44abbef-testDevDebugUnitTest/`，aggregate SHA256为 `c7a8ea830d76b43d404c9a2d3b8e0a3bc84bb4640b85703eb160df21ac254da4`。Runtime32、AppTools11、Timetable23、AiChanges14、Controller15、Voice2、Runner4、Async4、LAN2、SettingsScope1、Transcription1、SettingsOperations9、SessionRegression6全过。此前三Runtime失败均已通过；新增刷新异常回归验证真实保存事实与重试，C10三个行为用例的全部参数组合及R1清钥后更新均通过。

本次HEAD前后2d44abbef、52条STATUS前后一致、无WITHHELD；主控另核全部修改路径SHA256前后零变化。结果对应共享补丁树，包含四原他人UI，不是干净HEAD、prod、全量或设备验收。核心21路径随后精确提交878c90585（638增132删）；领域九路径经原独审哈希与本次输入哈希双重一致核对后提交c8f9a74cd（272增63删）。核心全新复审与C10/助手修后全新复审均已通过，分别核完核心21及数据/助手10路径，尚不宣布完整交付。操作事实与聊天历史分离已正式交新owner实施，共用文件按批串行。

## 证据口径

- 旧能力：此前已有课表 AI 代码；不等于本次 Koog 与全应用接入已验证。
- 待接入：尚未确认真实执行链路。
- 已接未验：已找到工具定义、真实执行入口与返回结果，尚缺该类操作所需验证。
- 自动通过：记录具体测试及代码版本；不替代真实模型或系统交互。
- 模型通过：实际模型正确调用、结果经本地回读核实。
- 真机通过：用户完成设备上的实际操作，并记录可核对结果。
- 等待用户：明确记录选文件、登录、授权、桌面或系统确认；不能记为已完成。

字段型操作需要逐项覆盖可见字段、枚举和依赖条件。下表中的字段清单是同一操作族的验收项目，不用于伪造“逐字段已完成”数量。本次逐行核对97个族，未建立独立、完整的叶项总数，故不发布“应接/已接”叶项计数或覆盖百分比。当前真实模型和真机通过证据均无。

## 执行链与证据索引

路径缩写 M=`android/app/src/main/kotlin/com/mutx163/qingyu`，C=`android/app/src/composeP1/kotlin/com/mutx163/qingyu`，T=`android/app/src/test/kotlin/com/mutx163/qingyu`。表中共同前缀后的斜杠表示并列简记，例如 `sync_status/configure` 指两个真实工具 `sync_status`、`sync_configure`，不是名为 status/configure 的新接口；`action` 和 `operationId` 不互换。

| 索引 | 已读真实文件与证据边界 |
|---|---|
| E0 共用装配 | [AiOperationBindings](../../android/app/src/main/kotlin/com/mutx163/qingyu/platform/ai/AiOperationBindings.kt) 组合 `createAiSettingsTools/createAiTimetableTools/createAiAppTools/AiAssistantTools/AiNavigationTools`；[AiCapabilityCatalog](../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/ai/AiCapabilityCatalog.kt) 按当前definitions找provider，拒绝重复工具。Bindings过滤权限/actionAccess，PROFILE绑定目标；[AiKoogRunner](../../android/app/src/main/kotlin/com/mutx163/qingyu/platform/ai/AiKoogRunner.kt) 使用官方Koog与完整schema，不是旧JSON循环 |
| EH 交互宿主 | [ShellWiring](../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/ShellWiring.kt) 的 Activity VM 装配 → [PagesShellActivity](../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/PagesShellActivity.kt) 常驻 [AiActionHost](../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/ai/AiActionHost.kt)。分派 C/app/AiSettingsActionHost、C/pages/import/AiImportActionHost、warehouse/AiWarehouseImportHost/AiCourseAutoRefreshHost、transfer/AiQrTransferActionHost/PickupCodesHost、sync/AiSyncLoginActionHost/AiSyncConflictActionHost、C/app/AiProblemReportActionHost；执行结果来自真实host，不是通用开页回执 |
| EB 设置自动与独立证据 | 已读 [SettingsOperationCatalog](../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsOperationCatalog.kt)、SettingsOperations、SettingsActionDispatcher、手动SettingsHost及相关spec。原 `l0-settings-20270101-162933-9d9e38dfe.log` 为1079通过，AiSettingsOperationsTest/SessionRegressionTest/ProfileSettingsUpdateTest覆盖实际赋值、范围、防抖、回滚保存；原 `auto-20270101-163449-d57ebfad7.log` SettingsScope1通过。本次G73重验SettingsScope1；`review-B-round3.md` 只对R1–R3独立收口通过，保留前轮其他结论，不扩大成所有字段测试 |
| EL 显示字段 | [LiveOperationCatalog](../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/live/LiveOperationCatalog.kt)、[ReminderOperationCatalog](../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/live/ReminderOperationCatalog.kt) 对照 C/pages/live/DisplaySettingsPage 的 withXxx 回调与 ReminderTimingLogic。AiLiveSettingsOperationsTest检查明确赋值、跟随/图片前置、范围、联动及交错保存；本次G73 Runtime另实跑 `stableLiveDirectoryExecutesPrerequisiteAndChildInTheSameRun`，不假称G73重跑整个live域 |
| EC 课表与导入 | 已读 [AiCourseTools](../../android/app/src/main/kotlin/com/mutx163/qingyu/platform/ai/AiCourseTools.kt)、AiProfileTools、AiTimeSchemeTools、AiImportTools、AiWarehouseTools，AiProtocol/AiChanges/AiCalendar，手动表单/控制器与导入宿主。G73 TimetableTools22、Runtime15、Controller15含真实仓储回读与HTTP/MCP交界；历史 `l0-import-20270101-172415-f005be21b.log` 1035通过与 `l0-ai-20270101-173416-60f6af573.log` 77通过各保留原运行范围。`review-C-profile-round4.md` 最终指定范围Spec/Quality通过，无该范围残留；不是全部导入来源实操通过 |
| ED 传输与安全 | 已读 AiTransferTools/AiSyncTools/AiStatisticsTools/AiAppTools/AiUpdateTools/AiUtilityTools/AiDiagnosticsTestTools 及专属host；G73 AppTools7、Controller15、LAN2和混合域真实回归。`review-D-results-round3.md` 四生产修复Spec通过、仅QR夹具余项，后由7aa7e8db9/G73/EC独立关闭；`review-D-safety-round3.md` 五项Spec/Quality通过。历史sync420、transfer349、显式带平台ai99日志只对应各自当时共享树，不相加或充当系统操作证据 |
| G73 最新正常自动验证 | 见前述日志、10份原始XML和aggregate。具体用例名在各族与本文末的交叉验收表中；73不是能力数，118/121不是操作族或叶项分母 |

`review-*` 报告均位于 `.superpowers/sdd/2027-01-01-full-app-ai-assistant/`，只作独立裁决引用；本台账的接线事实另逐项读源码，不套用作者报告。

## A：引擎、任务续接与助手自身

| 编号 | 验收项目 | 对应源入口 | 当前证据 |
|---|---|---|---|
| A01 | 自定义聊天地址、模型、参数；工具调用与结果回传；多轮结束 | AiEndpoint、AiProtocol、AiAssistantPage | `ai_manage`（服务）＋全部已注册工具；`AiKoogRunner.run → AIAgent/ToolRegistry → Bindings`。G73 Runner 的真实 Koog HTTP 多轮与工具结果回传自动验证通过；聊天非敏感参数已接，输出格式缺项见 IC-02；远端模型未验 |
| A02 | 停止、超时、失败；切档后迟到结果不串会话 | AiSessionViewModel、QingyuKoogHttpClient | `AiSessionViewModel.stop/submit/recordOperation`、`QingyuKoogHttpClient.close`；停止是宿主控制，不另造工具循环。G73 Runtime 的停止后已提交事实、附件迟到和迁档 stale 场景及 Runner 停连用例自动验证通过；实际超时/重建体验未验 |
| A03 | 新建、切换、清空会话，临时会话与草稿 | AiAssistantPage、AiLocalStore | `ai_manage.action=list_conversations/new_conversation/select_conversation/clear_history`，`temporary` → `AiSessionManagement` 的 VM 实现；草稿由 `saveDraft/flushDraft` 保存。G73 临时会话、旧 waiter、清空后不恢复历史场景自动验证通过；完整历史点选未验 |
| A04 | 学习偏好查看、修改、删除与按档隔离 | AiAssistantPage、AiLocalStore | `ai_manage.action=read_preferences/save_preferences`，`text` 为空实现清除 → `AiLocalStore.preferences/savePreferences(profileId)`；临时会话拒绝偏好读写。已接未验；G73 验临时会话隔离，不等于逐项偏好回读通过 |
| A05 | 模型服务增改删、切换、图片模型、参数、模型列表及测试 | AiSettingsPage | `ai_manage.action=list_services/select_service/edit_service/delete_service/configure_service/list_models/test_service`；`vision` 选识图服务，地址变更交 `EDIT_SERVICE → AiSettingsPage`。G73 服务地址受控及模型参数写入通过；`responseFormat` 和视觉测试缺项见 IC-02，其余已接未验 |
| A06 | 密钥编辑清除、已有读取写入权限；不把密钥送模型 | AiSettingsPage | `ai_manage.action=edit_service/clear_key/permissions` → `AiActionHost → AiSettingsPage`，原代次回调在真实保存/清除或权限确认后完成；schema 不接收密钥正文。等待用户输入/确认；G73 地址及本地读写权限过滤通过，密钥系统存储与设备交互未验 |
| A07 | 图片添加移除、PDF选页、对照原图、识别纠错 | AiAssistantPage、AiImportReviewPage | `timetable_import.source=image/paste` → `AiAttachmentRecognitionHost/AiImportActionHost`，手动选图/PDF页、移除、`sourcePreviews` 对照及 `AiImportReviewPage` 纠错。G73 附件识别与新档同一确认、二次纠错确认通过；选文件/页和真实识图等待用户、未验 |
| A08 | 文件、图片、登录、确认、分享、权限等待及真实回传 | ShellPageIndex、各域Host | `AiUserActionKind` 八类 → 全局 `AiActionHost` 分派 B/C/D 专属 host（索引 E0/EH）；`PICK_FILE/PICK_IMAGE/LOGIN/CONFIRM/SHARE/REQUEST_PERMISSION/EDIT_SERVICE` 均区分返回事实。G73 Async4/LAN2 与导入、报告续接通过；系统选择/登录/分享送达等待用户 |
| A09 | 页面跳转和Activity重建保留任务；进程重建不重放写入 | ShellWiring、PagesShellActivity | `rememberShellWiring → Activity ViewModelProvider → AiSessionViewModel.bind`；`PagesShellActivity` 常驻 `AiActionHost`；进程只存 `AiPendingAction` 描述，`resumeInterrupted` 回填文本重建请求。G73 普通/临时续接描述和代次隔离通过；真实 Activity/进程重建未验 |
| A10 | 开始停止取消录音、转写、修正后发送、权限申请中连点 | AiAssistantPage、Manifest | `AiVoiceButton → PermissionFlow/AiVoiceSessionState → AiVoiceInput → AiTranscriptionClient → session.input → submit`；开始/结束/取消是本地录音控件，转写不自动发送。G73 Voice2、迟到转写清理、Transcription1 自动验证通过；麦克风授权及真实语音指令未验 |
| A11 | 独立转写URL/模型、凭据引用、服务失效、临时录音清理 | AiSettingsPage、AiLocalStore | `AiTranscriptionSettings → AiLocalStore.saveTranscription/transcriptionKey` 的 URL/model/credentialServiceId/独立密钥已有手动实现；G73 完整URL与multipart通过、临时文件归属通过。但 provider 无转写配置读取/修改或该保存的续接操作，缺 IC-01；不能以打开 ai.settings 算覆盖 |

## B：设置、外观、提醒与小组件

| 编号 | 验收项目 | 对应源入口 | 当前证据 |
|---|---|---|---|
| B01 | 语言、转场速度、震动、返回手势/动画/方向 | SettingsGeneralPage、NavigationBackPrefs | `settings_update.operationId=general.language/transitionSpeed/haptics/back.predictive/back.swipe/back.animation/back.exitDirection`；前3经 `SettingsOperations`，back 经 `NavigationBackPrefs`。选项来自手动 spec，predictive 按设备门控；已接未验，B原缺陷独立关闭（EB） |
| B02 | 开关明确赋值；数值和枚举遵守页面范围与禁用条件 | SettingsActionDispatcher、SettingsPageModel | `settings_update(operationId,value)` → `SettingsOperationCatalog.assign → SettingsActionDispatcher.dispatch → SettingsOperations.update`；显式布尔值、页面enum/slider规范化及 enabled 均复用。EB 真实重复赋值/范围/禁用/保存失败回归自动通过；非每个字段设备通过 |
| B03 | 手动滑杆防抖与AI交错，不覆盖无关新值；失败不报成功 | SettingsHost、TimetableSettingsModelStore | 同 `settings_update`；手动 `PendingSettingsEdits` 与 AI 经最新模型字段补丁、`TimetableRepository.updateSettingsForProfile` 共用保存。EB 防抖交错/陈旧档/失败及锁外通知回归通过；页面滑动并发体验未验 |
| B04 | 明暗、字体模式/字重/字号、主题色与预设 | SettingsAppearancePage | `settings_update`：`appearance.themeMode/fontMode/fontWeight/fontSize/themePreset` → 手动 spec/dispatcher；预设同步 `foruiTheme/themeSeedColor`。已接未验；主题立即重绘属 B36，不能用全目录测试代替外观检查 |
| B05 | 保存、应用、改名、复制、删除、导入和导出主题 | SettingsHost、SettingsActionDispatcher | `appearance_theme_read/export/edit.action=save/apply/rename/duplicate/delete/import/checkpoint` → `SettingsActionDispatcher` 原主题方法和 `SettingsOperations`；name/id/config，跨全局与档案确认，export复制配置。已接未验；不是通用页面跳转 |
| B06 | 背景色、壁纸选择清除、位置缩放、模糊和随周滑动 | AppearanceEditorHost、SettingsBackdropFlowPage | `appearance_background_color(color)`、`appearance_wallpaper.action=pick/clear/frame(x,y,scale)`；`settings_update` 的 `backdrop.blur/followsWeekPager`（课表页同义ID见 F-B）。`ManagedWallpaperStore/SettingsOperations` 真正落盘；pick等待用户，其余已接未验，EB保留文件归属结论 |
| B07 | 最近壁纸应用、移除和撤销；Bing浏览刷新应用及自动更换 | BingGalleryHost、ManagedWallpaperStore | `appearance_wallpaper.action=read/history_apply/history_remove/history_undo(key)` → 受管历史与 `WallpaperHistoryUndoLedger`；`appearance_bing_list/apply(date)/auto(enabled)` → 真实gallery/downloader/BingWallpaperStore。已接未验；网络失败、文件与当时撤销约束不因目录存在视为验收 |
| B08 | 默认材质、顶栏玻璃、表面材质、课卡外观 | SettingsMaterialPanels | `settings_update`：`material.general.glassMode.row/homeBand.row/surface.homeBand/surface.dock/surface.courseCard`、`material.courseCard.surfaceStyle.row` → Material spec/dispatcher。已接未验；实际能力/显隐走当前行，非历史字段直写 |
| B09 | 液态玻璃预设、深色增强、独立深色档与作用范围 | SettingsMaterialPanels | `settings_update`：`material.general.preset/darkBoost/darkIndependent/scopeDock` 及 `material.courseCard.preset`；darkIndependent反转存储link语义，预设/作用范围复用dispatcher。已接未验；关闭玻璃/联动状态按页面禁用或不提供子行 |
| B10 | 折射、带宽、边缘陡缓、色散、高光强度/宽度、磨砂、染色 | SettingsMaterialPanels | `settings_update` 的三组八参数：`material.general.tuning.*`、`material.general.darkTuning.*`、`material.courseCard.tuning.*`，叶ID详 F-B。`allRows` 收齐稳定schema，执行用当前rows；范围来自 `tuningRows`（通用blur≤40、课卡≤24）。已接未验 |
| B11 | 外观草稿预览、保存取消、各范围恢复默认 | AppearanceEditorHost、SettingsResetPage | `appearance_preview_edit.action=begin/save/cancel` → `SettingsOperations` 会话字段所有权；`appearance_reset(scope)` → `SettingsResetScope/SettingsActionDispatcher.applyResetScope` 并确认。EB跨档取消、全局新值/他人字段、失败保留凭据与重试自动通过；真实退场未验 |
| B12 | 自动高度、隐藏周末、非本周课、周视图考试和日程 | SettingsTimetablePageSettingsPage | `settings_update`：`timetablePage.autoFit/hideWeekends/showOtherWeeks/longPressEmptySlot/weekGridExams/weekGridSchedules` → 同手动 `SettingsTimetablePageSettingsPage`。已接未验；补记原操作族描述未列出的长按空白添加开关 |
| B13 | 时间栏模式/宽度、节高、课卡间距、浮钮透明度 | SettingsTimetablePageSettingsPage | `settings_update`：`timetablePage.timeColumnDisplay/timeColumnWidth/sectionHeight/courseCardGap/backToWeek.opacity`；自动高度启用时节高行禁用，范围取spec。EB禁用和滑杆边界通过，其余字段/渲染已接未验 |
| B14 | 截屏分享提示及平台支持门控 | SettingsTimetablePageSettingsPage | `settings_update.operationId=timetablePage.screenshotShare` 仅 `SDK_INT≥34` 提供；back.predictive复用 `PredictiveBackController.supportsPredictiveBack`。EB不可见平台不登记回归通过；真实系统截屏回调/手势未验 |
| B15 | 浅深色星期栏字体/强调色、时间轴字体色 | SettingsTimetablePageSettingsPage | `settings_update`：`timetablePage.textColors.weekday/weekdayAccent/timeAxis`、`timetablePage.textColors.dark.weekday/weekdayAccent/timeAxis` → COLOR_PICKER允许行、dispatcher六字段。已接未验；颜色参数受入口格式约束 |
| B16 | 课卡课程名/教师/教室/时间/上下课字样/周数/说明/标记 | SettingsCourseCardPage | `settings_update`：`courseCard.show.name/teacher/location/time/timeLabels/weeks/description/indicators`；timeLabels依赖time。spec每行到dispatcher真实字段已核；已接未验，不把八个叶项压成一个工具通过 |
| B17 | 课卡水平垂直排版、普通和紧凑字号 | SettingsCourseCardPage | `settings_update`：`courseCard.verticalAlign/horizontalAlign/cardFontSize/compactFontSize` → 页面enum及字号范围/dispatcher。已接未验；保留字体主题与渲染边界 |
| B18 | 日视图色、统一课卡色、重新配色、冲突徽标与透明度 | SettingsCourseCardPage、CourseRecolorSheet | `settings_update`：`courseCard.dayViewColor/unifiedColor/colorChips/conflictBadge/conflictOpacity`；`appearance_course_recolor.action=new/previous/next(group,matchingTextColor)` → 原课程配色历史。已接未验；colorChips只在统一色开启时加入实际rows |
| B19 | 浅深色课卡标题/详情颜色及联动 | SettingsCourseCardPage | `settings_update`：`courseCard.textColors.link/light.title/light.detail/dark.title/dark.detail` → dispatcher联动原语义。已接未验；启用联动时详情色按手动行禁用，不能绕过 |
| B20 | 当前可见导航形态、菜单/首页标题样式 | SettingsHomeNavigationPage | `settings_update`：`homeNavigation.form/menuStyle/homeTitleStyle` → `SettingsHomeNavigationPage` 当前enum。已接未验；手动host/bridge当前diagnosticsBuild=false，AI不恢复隐藏候选 |
| B21 | 首页菜单与底栏候选、增删、相对及完整排序、恢复默认 | DockMenuEditors、SettingsActionDispatcher | `settings_arrange_navigation(area=menu/dock,action=add/remove/before/after/order/reset,id,relativeTo,order)` → `SettingsOperationCatalog.arrange`。EB真实排序幂等/满格/固定settings/全序校验通过；当前候选来自手动目录，设备显示未验 |
| B22 | 按钮功能与图标、数量限制、重复请求稳定 | SettingsHomeNavigationPage、GlassDockIconPickerScreen | `settings_update.operationId=homeNavigation.showAddButton/dockButtonEntry`；`settings_set_dock_icon(name)` 使用 `GlassDockIconCatalog.names`，空串恢复默认；菜单≤8、dock≤5。已接未验；数量和重复排序见B21自动证据 |
| B23 | 城市搜索选择、当前位置、重定位和失败重试 | WeatherSettingsHost、WeatherCityPickerPage | `weather_search_city(query)/select_city(index)/locate/retry/read` → `WeatherService/AndroidWeatherLocationSource/WeatherProvider`；选择索引来自本次搜索，定位可细/粗权限任一通过。已接未验；系统授权等待用户，真实城市网络/定位未验 |
| B24 | 天气总开关、日/周/详情显示、现象/温度/降水 | SettingsWeatherPage | `weather_enabled(enabled)`、`weather_display(field=day/week/sheet/phenomenon/temperature/probability,enabled)` → WeatherPreferences/档案SettingsOperations；展示子项要求天气启用。已接未验；返回区分偏好保存与forecastReady/failure |
| B25 | 假期标记、自定义假期增改删、范围和类型 | SettingsHolidayHost | `holiday_marking(enabled)`、`holiday_edit_custom.action=add/update/delete(groupId,name,start,end,type=vacation/adjusted_workday)` → HolidayEditorLogic/HolidayProvider；删除沿原确认与日期范围。已接未验 |
| B26 | 法定节假日查询、检查更新、更新日志 | SettingsHolidayAdvancedHost | `holiday_read/holiday_refresh` → `HolidayProvider` 合并法定/自定义数据和当前壳logs，刷新检查remoteFetchSucceeded。已接未验；真实节假日远端更新与日志显示未验 |
| B27 | 课前/课中/下课前提醒及提前量、时间格式和矫正 | ReminderTimingPage、LiveDisplayHost | `live_update.operationId=timing.before_class/during_class/before_minutes/lead_minutes/seconds_threshold/correction_seconds/time_mode` → ReminderOperationCatalog/LiveDisplayCodec/SettingsOperations；during同步beforeEnd，详F-L。G73按档读取自动通过；时间选项域回归见EL，实际通知未验 |
| B28 | 课中通知、上岛、阶段联动、课前快捷动作 | DisplaySettingsPage、LiveDisplayHost | `live_update`：`timing.status_notification/promote`、`during.follow_before`、`before.quick_action/quick_action_minutes`；权限缺失进入 `ai-settings-permission`，副作用 `refreshSettingsRuntime`。G73同轮先解除跟随再改子字段通过；系统上岛/勿扰等待用户且未验 |
| B29 | 课程名/简称/地点/倒计时/阶段/前缀字段 | DisplaySettingsPage | `live_update`：`before.`/`during.` 后缀 `course_name/short_name/location/countdown/stage/hide_prefix/countdown_style`；执行取 `LiveOperationCatalog.display` 当前可用叶项。已接未验；EL仅证明所列赋值/幂等与依赖场景 |
| B30 | 标签图像内容/样式/Logo/圆角/颜色/字号/字重/偏移/质量 | DisplaySettingsPage | `live_update` 的 `label_image/label_style/label_content/label_color/label_weight/label_quality/label_size/label_x/label_y/logo_radius` 两阶段前缀；`live_pick_image/live_clear_image(target=logo)` → 受管图存储，详F-L。G73 during.label_size前置链通过；图片选择等待用户，其余已接未验 |
| B31 | 展开图标、详情字段显示与排序、默认值和预览启停 | DisplaySettingsPage | `live_update`：两阶段 `expanded_icon_mode/detail_order`；`live_pick_image/live_clear_image(target=expanded)`；`live_display_reset/live_detail_reset(duringEnd)`；`live_preview(duringEnd,start)` → AiSettingsActionHost/LiveTestTrigger。顺序为空隐藏全部，跟随时禁独立编辑；已接未验/选图授权等待用户 |
| B32 | 后台最近任务显示及原保活/无障碍/勿扰授权入口 | LiveKeepAliveSettingsPage | `live_hide_recents(enabled)` → 确认后偏好和 `ActivityManager.appTasks`；`live_permission.target=notification/dnd/accessibility/battery/exact_alarm` → `GuidePermissionProbe/WidgetSystemActions`，轮询真实授权。已接未验；授权等待用户，runtimeApplied与settingsSaved分别回报 |
| B33 | 全部已有小组件类型预览与请求添加桌面 | HomeWidgetHost、SettingsHomeWidgetPage | `widget_read/preview(type)/add(type)` 使用 `WidgetProviderCatalog.all/providerClass` → `b.homeWidget` 真预览或 `ai-widget-pin`；添加比较真实新instance IDs。已接未验；桌面确认等待用户，打开预览不算已添加 |
| B34 | 小组件实例绑定课表或跟随当前档 | HomeWidgetHost | `widget_bind_profile(widgetId,profileId)` → `WidgetSystemActions.setWidgetBinding/listTodayWidgetInstances` 回读；空profileId跟随当前档，只接已有实例和真实档案。已接未验；设备实例未验 |
| B35 | 组件背景/课色/地点/倒计时/隐藏已完/明日课/提前量/样式/高度/圆角 | SettingsHomeWidgetPage | `settings_update` 的10叶项 `homeWidget.backgroundStyle/courseAccent/showLocation/showCountdown/hideCompleted/showTomorrow/countdownLead/countdownStyle/heightAdjust/cornerRadius`，详F-B。EB倒计时稳定enum及真实连写回归通过；每种桌面实际效果未验 |
| B36 | 主题与菜单即时刷新、提醒重排、小组件刷新，失败回读 | SettingsHost、LiveDisplayHost、HomeWidgetHost | 所有设置保存经 `SettingsOperations/TimetableRepository`；`refreshSettingsRuntime → LiveUpdateScheduler/AiLivePreviewRefresh/TodayWidgetSupport/WidgetSystemActions`；壳监听主题/天气变化。EB字段落盘/失败/通知回归通过；主题即时渲染、通知重排和组件刷新已接未验 |

## C：课表、课程、任务考试日程、作息与导入

| 编号 | 验收项目 | 对应源入口 | 当前证据 |
|---|---|---|---|
| C01 | 日周月切换、指定日期/教学周、今天/当前周、前后月份 | TimetableWeekPage、DayViewPage、MonthViewPage | `app_navigate(view=day/week/month,action=show/today/current_week/previous_month/next_month,date,week,dayOfWeek)` → `PagesShellActivity` 的 `setCurrentWeek/setHomeSelection/homeMonthDate/switchHomeViewMode`。已接未验；G73完整目录不证明可视导航已点击 |
| C02 | 课程详情/相关课程/冲突、备注/任务入口、总览及排序 | CourseActionSheet、CourseOverviewPage | `app_navigate(courseId,coursePanel=details/related/note/task/conflicts,overviewSort=NAME/SCHEDULE/ADDED)` → `pendingCourseDetailId/courseDetailPanel/pendingTaskCourse` 及原课程详情/总览；查询用 `timetable_query.action=query_courses/check_conflicts`。已接未验，读原行与派生课次分别处理 |
| C03 | 档案列表、新建、切换、改名、复制、删除和清课 | TimetableProfilesController | `timetable_profile.action=list/create/switch/rename/duplicate/delete/clear_courses(id,name)` → `TimetableProfilesController`；删/清沿原确认。G73清课保留手写任务考试、迁档八场景自动通过；C最终独立指定范围通过（EC） |
| C04 | 开学日期、学期周数、同步当前周 | SettingsSemesterHost | `timetable_change.action=update_setting(setting=semesterStartDate/semesterWeekCount,value)` 或 `sync_current_week` → `AiChanges/仓储`；当前周同步前要求校历。已接未验；真实周次界面/通知副作用不由目录证明 |
| C05 | 课程名、简称、教师、地点、性质、说明、颜色 | AddCoursePage、AddCourseFormModel | `timetable_change.action=add_course/update_course/add_course_group/update_course_group`，name/shortName/teacher/location/courseNature/description/color/textColor/credit → `AiChanges → TimetableCourseService`（F-C）。G73真实课程确认保存通过；全字段组合已接未验 |
| C06 | 同课多排课增改删、星期、节次、周次与作息来源 | AddCoursePage | 同课程group动作的完整 `changes` 数组表达增删排课；dayOfWeek/startSection/endSection/weeks/schemeId/hasCustomTime/startTime/endTime，原行id明确定位 → 真实组服务。G73课程写入、组/日期规则相关域证据见EC；各排课组合已接未验 |
| C07 | 连续/指定周、全选/单/双周、模板填充、简称生成 | AddCourseFormModel、AddCourseTemplateModel | `timetable_course_form.action=weeks(startWeek,endWeek,parity=all/odd/even)/template(templateId)/short_name(name)` → `AddCourseFormLogic/AddCourseTemplateLogic`；自定义weeks或weekExpression经 `timetable_change` 保存。G73 formGenerationUsesTheActualCourseFormRules 自动通过；草稿不是已保存 |
| C08 | 单次或系列修改、调课、停复课、删除和教室变更 | CourseActionDispatcher、CourseFollowupSheets | `timetable_change.action=update_course/move_course/suspend_course/resume_course/delete_course/delete_course_group`；sourceDate/weeks分单次与行/组，location改教室 → `CourseActionDispatcher/TimetableCourseService`。已接未验；单次范围已有EC域证据，不泛化实机 |
| C09 | 整课备注、单次备注及关联任务 | CourseNoteSheet、CourseActionDispatcher | `timetable_change.action=set_course_notes/update_course/add_task/update_task`；description整课、sourceDate/note/hasHomework单次、courseId/sourceWeek关联任务；`clearFields`清空。`AiChanges → saveCourseNotes/任务服务`。已接未验，非只打开备注页 |
| C10 | 整日调课预览、冲突与确认 | DayMoveSheet | `timetable_change.action=day_move(from,to)/cancel_day_move(from)` → `DayMoveSchedule.preview/AiChanges`；P1已由ecad48c95修复：AI与手动共用目标自设假期shouldHideCourses及preview，apply重核新增调课目标。单条/批量、预览后假期改变拒写、法定假日允许、来源放假/取消不误拦和精确撤销经AiChanges14项、AI L080项与全新独审；设备点击未验 |
| C11 | 任务全字段增改删、完成/未完、课程和日期筛选、逾期 | TaskHost、TaskListController | `timetable_change.action=add_task/update_task/delete_task`；name/note/courseId/sourceWeek/date/startTime/minutes/completed及clearFields。`timetable_query.action=query_tasks` 的courseFilter=row/group/unlinked、courseId/from/to/overdue/completed/name（F-C）。G73真实新增/去重/迁档任务归属通过；其余已接未验 |
| C12 | 日程全字段增改删、启停、颜色、跨天、重复、单次/系列 | ScheduleHost、ScheduleItemService | `timetable_change.action=add_schedule/update_schedule/delete_schedule` → `ScheduleItemService`；name/location/note/date/to/startTime/endTime/color/enabled/taskId/reminderMinutesBefore/recurrence，sourceDate区分单次/系列，clearFields清空。已接未验；手动10种快捷模板缺目录/原窗口计算入口，见IC-03 |
| C13 | 考试名称/课程/日期时间/地点/座位/备注、增改删 | AddExamFormReducer、ExamListPage | `timetable_change.action=add_exam/update_exam/delete_exam` → `TimetableExamService/AddExamLogic`；name/courseId/date/startTime/endTime/location/seatNumber/note/reminderPreset/customReminderMinutes/clearFields。G73旧HTTP/MCP考试title/date合同通过；全字段与真实提醒已接未验 |
| C14 | 查询空闲与冲突、任务预计用时、分段学习计划与不足提示 | AiCalendar、AiChanges | `timetable_query.action=find_free_slots/check_conflicts` → `AiCalendar` 本地计算；`timetable_change.action=propose_study_plan`，from/to/minutes及子项taskId/minutes/minimumMinutes → `AiChanges` 分段并提示不足。已接未验；非模型凭空排时，域证据见EC |
| C15 | 作息模板新建改名复制删除、引用查看、应用和分享 | TimeSchemeHost、TimeSchemeManagementModel | `timetable_time_scheme.action=list/create/rename/duplicate/delete/apply/share` → 原仓储模板/UsageIndex/TransferPackage+Android分享；id/name，引用阻止删除。G73 quickGeneratePersistsAndReferencedSchemeCannotBeDeleted 自动通过；share仅external_started，送达等待用户且未验 |
| C16 | 节次编辑增删重置，早中晚/课长/课间快速生成 | TimeSchemeEditorPage、TimeSchemeQuickGenerateSheet | `timetable_time_scheme.action=create/update` 的完整sections或quick字段（F-C） → `TimeSchemeQuickGeneratePreset.toSections/validateSectionTimes/仓储`，更新预览共享影响；`timetable_change.action=set_sections`改本档并脱离共享。G73快速生成落盘/引用保护通过，全部编辑组合已接未验 |
| C17 | 日期作息规则增改启停删、共享影响预览 | ScheduleDateRulePage | `timetable_change.action=upsert_date_rule/delete_date_rule`，dateRule.id/name/timeSchemeId/startDate/endDate/enabled → 原校验、跨档预览与原子提交。EC指定metadata/取消收口独立通过；G73混合域共享规则/撤销通过，真实日期自动切换效果未验 |
| C18 | 地点组关键词/匹配方式/优先级/作息、增改启停删和应用 | LocationTimeGroupController | `timetable_change.action=upsert_location_group/delete_location_group`，locationGroup.id/name/timeSchemeId/enabled/priority/keywords(pattern,mode=prefix/contains/exact)；`timetable_time_scheme.action=apply_location_rules` → 原控制器/匹配规划。G73重匹配释放手动覆盖并撤销通过；全关键词组合未验 |
| C19 | 全部导入来源、已有或新档目标、随机色和配色组 | ImportEntryHost | `timetable_import(source,targetId或newProfileName)`、`timetable_import_colors.action=get/set(enabled,groupId,textColorEnabled)` → `ImportConfirmation/ImportRandomColorStore`。G73新旧目标/颜色部分失败/真实CSV数量通过；用户确认/系统来源等待用户 |
| C20 | ICS、表格文件、模板下载、图片/PDF、旧识别粘贴 | ImportHosts、AiImageCourseImportHost | `timetable_import.source=ics/spreadsheet/image/paste/warehouse`，text或bytesBase64/fileName；`timetable_import_template` → 原ICS/表格解码、附件识别/旧粘贴host、真实模板分享。G73CSV与附件同确认通过；系统选文件、PDF页/远端识图未验 |
| C21 | 逐课纠错、校历周次对齐、节次补齐、更新/覆盖和真实数量 | ImportReviewPage、ImportConfirmation | `timetable_import → AiImportActionHost → FileReviewHost/原ImportReviewPage`；原confirmation与draft承接逐课字段、校历、周次对齐、节次扩展、随机色、update/replace选择并返回实际importedCount。G73纠错重新prepare/二次确认/真实保存数量通过；其余复核交互等待用户、未验 |
| C22 | 学校搜索、适配列表刷新导入详情、地址修改清除及复制 | WarehouseImportHosts、WarehouseAdapterDetailPage | `timetable_warehouse_catalog.action=schools/adapters/detail/copy_login_url/copy_script_url`，query/schoolId/adapterId；`timetable_warehouse_records.action=get_url/set_url(url空串清除)` → `WarehouseRepositoryService/WarehouseImportPrefs` 及复制host。G73真实目录详情/脚本地址/只读actions通过；远端学校未验 |
| C23 | 登录、刷新、桌面模式、执行导入、回退手动和取消重试 | WarehouseWebLoginHost | `timetable_import(source=warehouse,schoolId,adapterId,mode)` → `AiWarehouseImportHost/WarehouseWebLoginHost`；`timetable_warehouse_records.action=active_sessions/control` 的refresh/desktop/execute_import/manual/replay_cancel/replay_retry/replay_continue等（F-C）。已接未验；真实登录验证码等待用户，不将开网页算导入完成 |
| C24 | 录制回放保存放弃、暂停继续、调试运行保存删除和日志 | WarehouseCustomDebugHost、WarehouseImportLogPage | `timetable_import.mode=record/replay/debug`；`timetable_warehouse_records.action=list/get_debug/save_debug/delete_macro/delete_debug/control/read_log/copy_log/export_log`，明确sessionId/command、script/url/name、日志category/query。G73调试记录写回、普通取消结束pending且保留saved事实通过；真实WebView录制回放未验 |
| C25 | 自动更新开关/时机/间隔/时刻、立即执行、待确认、撤销和解绑 | CourseAutoRefreshStore、WarehouseCheckHost | `timetable_auto_refresh.action=get/set/run/review/undo/unbind`；enabled/mode=everyLaunch/intervalHours/dailyAt/intervalHours/dailyMinuteOfDay → `CourseAutoRefreshStore/AiCourseAutoRefreshHost/WarehouseCheckHost`。G73显式配置幂等通过；真实检查登录、待确认与网络时机已接未验 |
| C26 | 重复确认、过期、只读档、撤销保留无关改动和失败不部分保存 | AiChanges、ImportConfirmation | `timetable_change`、`timetable_operation.action=status/undo`、`timetable_import` → `AiChanges/ImportConfirmation/context.checkpoint/commit`。G73原确认撤权、编辑越权拒绝、stale、partial事实/正常取消、共享撤销/去重通过；EC指定收口独立通过，非所有失败路径设备验收 |

## D：传输、同步、统计、应用功能和外部接口

| 编号 | 验收项目 | 对应源入口 | 当前证据 |
|---|---|---|---|
| D01 | 当前/全部/模板导出，选择备份、预览范围、确认恢复 | DataTransferHost | `transfer_export(scope=current_timetable/all_data/time_template/selected_courses/selected_course/week_timetable,destination=content/save/share/qr,selectedCourseIds,selectedTimeSchemeIds,includeSharedRules)`；`transfer_restore(source=file/qr,scope,mode=overwrite/merge/new,includeSharedRules)`、`transfer_undo(id,scope)` → 原打包/解析/差异/恢复ledger。G73范围隔离与QR回读通过；文件选择和最终确认等待用户，其他组合已接未验 |
| D02 | 二维码发送范围、停止，扫码、重新扫描和确认导入 | QrTransferHosts | `transfer_export(destination=qr)`、`transfer_restore(source=qr)` → `AiQrTransferActionHost/AiQrTransferSession/QrTransferSendPage/QrTransferScanPage`；发送范围沿原打包，stopSending记最后事实；接收完整解码后仍原恢复确认，重扫在扫描页。G73QR局部覆盖保留包外数据/原周日期通过；实际摄像头、发送播放/重扫未验 |
| D03 | ICS档案/日期范围/事件类型/假期筛选、生成保存分享 | IcsExportHost | `calendar_export(from,to,kinds=course/exam/schedule,destination=content/save/share,skipHolidayCourses)` → `IcsExportLogic/IcsEventCollection/IcsShareWiring`，档案由已授权context定位，可先显式切档。已接未验；保存等待系统文件目标，分享仅external_started |
| D04 | 系统日历同步、移除、权限与确认 | IcsExportHost | `calendar_export(destination=sync)`、`calendar_remove` → 原确认、READ/WRITE_CALENDAR授权、`CalendarSync.handle`真实callback。已接未验；权限等待用户，只有systemActionCompleted回调可称系统操作完成，设备日历未验 |
| D05 | 课表图、统计图、作息模板的既有分享 | TimetableShareLauncher、StatisticsShareIntent | `timetable_share_image(week,dayOfWeek)`、`statistics_share(week,modules)`、`timetable_time_scheme.action=share(id)` → 原PNG生成/模板打包和Android分享。已接未验；回执只external_started、delivered=null，不算接收方送达 |
| D06 | 局域网服务开关、复制地址、保活 | LanEditHost | `lan_status/set_running(enabled)/set_keep_alive(enabled)/copy_address` → `LanEditServiceRuntime/Prefs/ClipboardManager`；真实启动包含原前台服务回滚。已接未验；G73 LAN2验证动态操作桥，不是设备LAN服务/地址可达测试 |
| D07 | 云服务配置、测试、连接断开、启停、模式、目录、设备名 | CloudSyncController | `sync_status/configure(enabled,providerIndex,modeIndex,maxCountIndex,maxAgeIndex,manualBackupProtected,baseUrl,remoteFolder,deviceLabel)/login(testOnly)/disconnect` → `CloudSyncController/WebdavConfigStore`，凭据用 `AiSyncLoginActionHost` 用户输入。ED安全断开同批/换密失效独立通过；配置其余已接未验，真实连接等待用户 |
| D08 | 立即同步、冲突选择、状态与失败 | CloudSyncController | `sync_now` → `CloudSyncController.syncNow/resolveSyncConflict`，`AiSyncConflictActionHost` 使用 `SyncConflictChoice` 原选项；回读pending/error/status，未解决不报同步成功。已接未验；云端、断网及冲突实操未验 |
| D09 | 云备份创建刷新详情、恢复删除撤销、数量/时长/保护 | CloudBackupDetailHost、CloudSyncController | `sync_status/create_backup/backup_detail(id)/restore_backup(id)/delete_backup(id)/undo_restore(id)`；configure中maxCountIndex/maxAgeIndex/manualBackupProtected → 原云控制器/差异/undo。已接未验；恢复确认等待用户，实际云备份与恢复后的界面/组件未验 |
| D10 | 情侣导入导出解绑、云连接拉取上传、周偏移、叠加颜色 | CoupleTimetableSettingsController | `couple_status/login(testOnly,slot=1/2)/disconnect/pull/upload/import/export/unlink/set_offset(delta)/set_color(row=0/1/2,hex)` → `CoupleTimetableSettingsController/CouplePartnerPortImpl`；保留只读和即时域通知。已接未验；登录/文件/外部分享等待用户，真实双端与叠加未验 |
| D11 | 统计范围/周次、明细课程、分析、成就和分享 | CourseStatisticsPage、StatisticsAnalysisPage | `statistics_facts(week,courseName,compareProfileId)` 本地统计/课次/成就/分析；`statistics_view.action=state/week/range/detail/sessions` → 原页会话，`statistics_share(modules)` → 原PNG。已接未验；成就详情展开展示仅由facts提供数据，UI徽章弹层仍手动；字段见F-D |
| D12 | 每周报告开关与真实调度 | StatisticsSettingsPage | `statistics_weekly_report/set_weekly_report(enabled)` → `WeeklyReportToggleLogic/WeeklyReportScheduler` 保存/调度，启用前请求并复核通知权限。已接未验；等待用户授权，真实定时触发和通知未验 |
| D13 | 更新检查、版本说明/历史、下载取消、安装确认入口 | AboutUpdateHost | `update_status/check/download/cancel_download`、`update_history(version)` → 既有manifest检查/下载器/校验/安装启动与bundled日志。已接未验；下载安装仅waiting_system_confirmation、installed=null，系统安装等待用户且未验 |
| D14 | 更新提示/预发布/渠道/下载器/镜像自定义/测速 | AdvancedOptionsPage | `update_configure(channel,source,includePrerelease,promptEnabled,useSystemDownloader,mirrorPreset,mirrorUrlPrefix)`、`update_probe_mirrors` → `AppUpdateSettings/原mirror probe`。已接未验；当前枚举/URL规范化见F-D，不把测速目录当真实网络通过 |
| D15 | 功能搜索、指南引导、贡献者/许可/仓库/支持和反馈 | UserGuideHost、MoreFeaturesPage、AboutStaticPage | `help_features(query)/help_search(query)/help_guide(action=state/page/next/back/permission/refresh)/help_about(action=licenses/contributors/support/feedback/guide/repository/feedback_open/feedback_copy)` 及 `app_navigate` → 原数据/页会话。已有查询/链接已接未验；支持二维码/仓库及启动state/finish已由c8f9a74cd补齐并独审，见IC-04/06；设备效果未验，不能整族标完成 |
| D16 | 取件码等既有外部应用入口，区分发起与完成 | PickupCodesHost | `pickup_codes.action=list/open(entry)` → `AiPickupActionHost/PickupCodeRunner/PickupCodeLauncher` 既有route。ED最后启动核权/即时事实独立通过；已接未验设备行为，pickupCompleted=null，不能称取件完成 |
| D17 | 问题记录启停标记、列表、课表附件、保存分享及提交 | ProblemReportHost | `diagnostics_record_problem(enabled)/mark_problem/problem_records/problem_report(fileName,action=preview/save/submit,includeTimetable,includeScreenshots)` → 原ReportSceneMonitor/ProblemReportHost/ZIP/GitHubIssueApi。G73真实报告API已知/未知结果及凭据/上传URL通过；附件选择、绑定凭据、分享送达/公网提交等待用户且未验 |
| D18 | 错误上报、本地诊断记录、自检自动刷新独立开关 | LiveSelfCheckHost、DiagnosticsSettingsHost | `diagnostics_reporting_status/set_reporting(enabled)`、`diagnostics_recording_status/set_recording(enabled)`、`diagnostics_self_check_refresh/set_self_check_refresh(enabled)` → `AiDiagnosticsPreferences` 与 `AiSelfCheckSession` 原setter。错误上报须下次启动生效，记录按档；已接未验，三个开关独立 |
| D19 | 日志级别/网络/视图/排序/展开/更早记录/刷新/复制/导出/清空 | DiagnosticsLogHost | `diagnostics_logs(level,order,source,limit,offset,networkOnly,view)` 读真实记录；`diagnostics_view(page=logs,action=state/set/refresh/copy/load_earlier/export/clear,expandedIds,deviceInfoExpanded等)` → `AiDiagnosticsPageSession.logs/DiagnosticsLogHost`；另export_logs/clear_logs。ED结果修复独立核实；已接未验，详F-D |
| D20 | 内存刷新自动刷新/复制；性能刷新/原始数据/导出/清理 | MemoryStatsHost、PerfReportHost | `diagnostics_view(page=memory/performance,action=state/set/refresh/copy/export/clear,autoRefresh,showRaw,format)` → `MemoryStatsHost/PerfReportHost` 原会话；memory不接export/clear，`diagnostics_memory`读实际快照。仅诊断构建；已接未验，真实内存/性能页和设备采样未验 |
| D21 | 假期覆盖、选课/通知测试、临时课、崩溃卡顿、组件展示 | LiveSelfCheckHost、LiveTestingFixtureHost | `diagnostics_test.action=status/start_session/cancel_session/start_course/stop_course/fixture_install/fixture_clear/fixture_trigger/holiday_override/showcase`；DEBUG再有crash/anr；`help_showcase.action=state/search/category/remove_history/clear_history/interact` → 原LiveTestTrigger/FixtureActions/Miuix会话。HyperOS交互已由c8f9a74cd补齐并与手动构建门控统一；见IC-05/F-D，设备效果未验 |
| D22 | 创建批准撤销连接、权限范围、预览回执及撤销 | AiAgentController、LanEditPage、agent.js | 创建/批准/撤销连接走 `AiAgentController.manage` 的session-admin HTTP及 `LanEditHost` 手机approve/revoke；这是用户授权管理，Agent Token不可自行管理。展开范围profileIds/appDomains/allowedOperations/allowProfileSwitch；原变更预览/回执/撤销仍真实业务。G73授权/撤权/混合域回执通过；创建批准等待用户，真实控制台未验 |
| D23 | MCP初始化/目录/调用，HTTP旧合同；长流程非阻塞回执查询 | AiAgentController、LanEditHttpServer | `/mcp.initialize/tools/list/tools/call` 与 `/api/agent/v1/execute/operations/{id}` → `AiAgentController → AiLanOperationGateway → AiGlobalOperations.gateway → Bindings`；`get_operation_result/cancel_operation`非阻塞轮询。G73 Controller15/LAN2/Async4及混合域HTTP/MCP自动通过；真实网络客户端未验 |
| D24 | 旧单档Token保持原范围，新全局多档授权不自动扩大 | AiAgentController | 旧 `expanded=false` Token保留单档、活动档及旧tools；新expanded授权才使用共用目录与范围。`sharedDefinitions/authorizeArguments/authorizeOperation` 执行和提交前核实际grant。G73 legacyGrantNeverInheritsSharedDirectory/旧HTTP/MCP考试合同/混合域隔离通过；ED五项独立通过，真实客户端未验 |

## 字段与构建边界补充

### F-B：设置、材质与小组件

普通设置的真实稳定入口是 `settings_update(operationId,value)`，不是任意存储键。`settings_read_app`、`settings_read_profile` 返回当前行的 id、enabled、valueSchema、options，schema允许的 operationId 由 `SettingsOperationCatalog.allRows` 与返回手势完整行产生。执行时重新读取真实页面rows，`assign` 使用该行boolean/options/slider/COLOR_SWATCH及原dispatcher；稳定目录中有子项不等于当前可以越过前置条件。

- 通用字段和课表、课卡、导航、组件 operationId 已逐项列在 B01、B12–B22、B35；不是仅声明这些页被一个设置工具覆盖。语言/字体/主题/对齐/导航/组件的枚举直接取各自spec的options；slider复用min/max/divisions与SettingsSliderValueLogic。只读设置入口按 `AppGlobalSettingsStore.KEYS` 分全局和档案，不把两者混写。
- 材质的八个叶后缀为 `refraction`、`refractionBand`、`edgePow`、`dispersion`、`rimStrength`、`rimWidth`、`blurSigma`、`tint`；分别拼接 `material.general.tuning.`、`material.general.darkTuning.`、`material.courseCard.tuning.`。这是三套实际ID，非一个泛化 `*` 写入接口。取值由 [SettingsMaterialPanels.tuningRows](../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsMaterialPanels.kt) 的LiquidGlassTuning常量和divisions控制；课卡blur上限24，其余通用blur40。深色子项须先独立，课卡液态参数须满足真实表面样式/玻璃开关条件。
- 壁纸模糊/随周滑动还有手动课表页同义ID：`timetablePage.background.blur`、`timetablePage.background.followsWeek`；颜色色板/选图/最近记录是inline或SHEET，不由普通row过滤冒充接入，分别走 `appearance_background_color` 和 `appearance_wallpaper`。
- 小组件倒计时子项只有 `showCountdown=true` 时执行可用；稳定目录种子含该状态，故同一run可先开关再改 `homeWidget.countdownLead/countdownStyle`。预览/添加穷举 [WidgetProviderCatalog.all](../../android/app/src/main/kotlin/com/mutx163/qingyu/WidgetProviderCatalog.kt)：compact/mini_list/medium/large/today_strip/today_wide/stats_compact/stats_medium/stats_strip/exam_card；只有前六种今日课程卡支持逐实例绑定，仍只针对 `listTodayWidgetInstances` 真实列出的实例。
- `appearance_reset.scope` 穷举 [SettingsResetScope](../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsResetPage.kt)，不自行把“首页导航重置”扩大为清除手动未声明的菜单数据；主题checkpoint复用当前预设快照。

### F-L：提醒和显示

[LiveOperationCatalog](../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/live/LiveOperationCatalog.kt) 的字段与手动 [DisplaySettingsPage](../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/live/DisplaySettingsPage.kt) 的withXxx回调逐项对应。`live_update.operationId` 必须带 `before.` 或 `during.` 前缀；时间字段带 `timing.`。

| 类别 | 真实叶ID与值来源 | 当前依赖 |
|---|---|---|
| 基本显示 | `course_name/short_name/location/countdown/stage/hide_prefix` 为boolean；`countdown_style` 为LiveCountdownTextStyle.wireValue | 倒计时格式要求countdown开启；during跟随时只可改follow_before |
| 阶段和快捷动作 | 仅 `during.follow_before`；仅before的 `quick_action/quick_action_minutes`，值为LiveBeforeClassQuickAction与quickActionAutoMinuteOptions | 非NONE才提供快捷提前量；勿扰类动作等待用户授权 |
| 标签图像 | `label_image/label_style/label_content/label_color/label_weight/label_quality/label_size/label_x/label_y/logo_radius`；枚举及范围来自DisplaySettingsModel的MiuiIslandLabel*、LABEL_COLORS、LABEL_*常量 | 开label_image才有子项；logo_radius要求ICON_AND_TEXT且已有logo。`live_pick_image/clear_image` 的target=logo/expanded；没有假路径写入 |
| 展开详情 | `expanded_icon_mode` 为MiuiIslandExpandedIconMode；`detail_order` 为LiveDisplayLogic.defaultDetailFieldsForStage的wireValue唯一数组，空数组隐藏全部 | 选CUSTOM_IMAGE后才能选/清展开图；切离自定义图沿原行为清引用；阶段字段集合不同 |
| 提醒时间 | `timing.before_class/during_class/status_notification/promote` 明确boolean；`before_minutes` 只允许1/5/10/15/20/30/40/50/60；`seconds_threshold`只允许15/30/45/60/90 | during_class沿ReminderTimingLogic联动beforeEnd；before_minutes要求课前开启；lead_minutes按原shouldShowLeadSelect |
| 提醒其余 | `timing.lead_minutes` 用CLASS_REMINDER_START_MINUTES；`timing.correction_seconds` 用TIME_CORRECTION_MIN..MAX；`timing.time_mode` 用LiveDuringClassTimeDisplayMode.value | 所有选项来自 [ReminderTimingModel](../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/live/ReminderTimingModel.kt)，不以任意分钟替代页面档位 |

单课系统时钟动作另由 `course_system_alarm.action=plan/set/open_clock` 承接，字段为courseId/date/leadMinutes(0..120)/minuteOfDay(0..1439)，调用ClassAlarmOperation原计划。set沿确认后拉起系统保存，`saved=null/systemSaveVerifiable=false`；计划可计算不等于系统已存闹钟。

### F-C：业务字段与导入控制

`timetable_query` 的真实action为 `query_courses/query_agenda/query_schedule/query_tasks/query_exams/query_settings/query_statistics/find_free_slots/check_conflicts`。`query_courses`给原始可编辑课程，schedule给派生课次；id不互代。`timetable_change` action以 [AiProtocol.actions](../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/ai/AiProtocol.kt) 及provider.actionAccess为准，普通写入和 `propose_changes` 批量均由同一个AiChanges准备、确认、提交。

| 对象 | 当前已对照的字段和语义 | 执行边界 |
|---|---|---|
| 课程/课程组 | C05–C09所列字段，以及note/sessionNotes[week].text/hasHomework、clearFields；weeks或weekExpression二选一；courseNature=required/elective | AddCourseFormModel/TemplateModel、CourseActionDispatcher、TimetableCourseService；同课多排课用完整group changes集合，单次sourceDate走原拆分语义 |
| 任务 | name/note/completed/courseId/sourceWeek/date/startTime/minutes；clearFields能清关联/期限/时间/预计用时；query_tasks能筛课程组或unlinked、逾期、完成及日期 | 真实任务服务与原isOverdue；删除关联学习日程遵循AiChanges已有行为，不另造筛选页状态 |
| 日程 | name/location/note/date/to/startTime/endTime/color/enabled/taskId/reminderMinutesBefore/recurrence=none/daily/weekly；sourceDate定位单次，省略按原系列；clearFields清提醒等nullable值 | ScheduleItemService原增改/单次更新删除；跨天由date/to表达。手动快捷预设已由schedule_presets/schedule_preset复用并经真实日末保存回归，见IC-03；其余表单字段不因该例自动宣称全验 |
| 考试 | name/courseId/date/startTime/endTime/location/seatNumber/note/reminderPreset/customReminderMinutes；nullable字段用clearFields | AddExamLogic校验和TimetableExamService；reminderPreset=none/min_30/hour_1/hour_1_and_min_30/day_1/day_1_and_hour_1/custom，与手动ExamReminderPreset一致 |
| 作息quick | morningCount/afternoonCount/eveningCount、morningStartTime/afternoonStartTime/eveningStartTime、classDurationMinutes/breakDurationMinutes、breakOverrideRules(afterSection,breakDurationMinutes) | 与完整sections互斥，复用TimeSchemeQuickGeneratePreset；引用、共享影响和删除拒绝由原仓储/UsageIndex判定 |
| 教务控制 | `timetable_warehouse_records.action=control`，command完整集合为status/refresh/desktop/execute_import/copy_login_url/copy_script_path/copy_current_url/copy_web_debug_report/record_start/record_pause/record_resume/record_stop/record_save/record_discard/replay_cancel/replay_retry/replay_continue/manual | sessionId来自active_sessions，只能控制原档存活的 [AiWarehouseControls](../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/import/warehouse/AiWarehouseControls.kt)，实际回调在WarehouseWebLoginHost，登录验证码保持手动 |

`timetable_import` 的已有档/新档、来源、字节和确认实例均真实接入；校历对齐、逐课纠错、节次补齐、更新/覆盖及可选共享保存仍是原核对UI，统一记为**等待用户完成该原流程**，不把“表单能打开”或模型拿到草稿记为导入完成。只有ImportConfirmation.appliedResult才产生saved与实际数量。课程、宏、绑定和共享步骤分别累积事实，原始Cancelled/Failed先收尾pending再保留已存事实；C局部独立通过不替代真实教务/识图。

### F-D：统计、诊断及页面尾部

- 统计 `statistics_view.range=semester/week`、`module=TREND/TIME_UTIL/VENUE/TEACHER/RANKING/COMPARE`；`statistics_share.modules=OVERVIEW/ACHIEVEMENTS/STORIES/DAILY_DISTRIBUTION/NATURE_RATIO/RANKING`。facts输出成就id/name/description/unlocked/progress/target等原数据，不假装已点击徽章弹层。
- 更新 `channel=github/gitcode/pgyer`、`source=original/mirror`、`mirrorPreset=ghfast/gh_llkk/gh_proxy_com/ghproxy_net/custom`；自定义prefix走原normalizeMirrorUrlPrefix。下载后的系统安装不返回installed=true。
- `diagnostics_logs` 支持level=all/error/warn/info/debug/verbose、source=app/native/merged、order=asc/desc、view=structured/raw、offset/limit(1..500)、networkOnly；`diagnostics_view(page=logs)` 可改networkOnly/view/order/level/expandedIds/deviceInfoExpanded，调用同一个手动排序保存和条目/设备展开状态。autoRefresh只由内存页消费，不把provider共用字段当作日志页功能。内存页只state/set/refresh/copy，性能页另含showRaw/export/clear及format=text/json。
- `diagnostics_test` 只在MemoryStatsCollector.isDiagnosticsPackage提供；crash/anr还需BuildConfig.DEBUG并确认。fixture_install/clear保留原确认，fixture_trigger的sectionNumber来自当前真实节次数，stage来自LiveCourseTestStage，leadMinutes为1..30。启动回执不证明通知送达或崩溃/卡顿已发生。
- `help_showcase.interact` 目前实际作用于Miuix展示册，叶field为button/wifi/bluetooth/airplane/remember/autoLogin/triState/radio/slider/steppedSlider/range/verticalSlider/username/location/themeMode/brightness/fontSize/dropdown/spinner/hour/minute/colorSpace/date/basicDialog/confirmDialog/snackbar/progress/resetProgress/bottomSheet/actionSheet/increment/decrement/tab/contourTab/navigation/seedColor/paletteStyle/darkTheme/blurRadius/saturation/squircleRadius/hapticType；字段对应 [MiuixShowcasePage](../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/showcase/MiuixShowcasePage.kt) 的真实ShowcaseInteractionState。HyperOS另由target=hyperos、独立页会话及本页真实状态承接，导航/工具/分派均复用手动developerToolsVisibility，见IC-05；设备未验。
- 页面索引的帮助/关于尾部另逐项核对UserGuideHost、StartupFlowHost、AboutStaticPage、ContributorsPage、OpenSourceLicensesPage、SupportCreatorPage、MoreFeaturesPage、HyperosShowcasePage。指南同意隐私及系统授权仍由用户操作；启动完成、支持二维码和仓库细项见IC-04/06，不能由help_about或app_navigate宽泛覆盖。

## 本次遗漏叶项与修复结果

下列为本次核对发现并已实施修复的六组入口；保留原缺口与当前接线、自动证据边界。精确手动行号、用户后果及最小修复文件范围见 `.superpowers/sdd/2027-01-01-full-app-ai-assistant/integration-coverage-review.md`。修复前不以模型猜参数或打开页算已接。

| 编号/操作族 | 手动真实入口 | 当前修复与验证 |
|---|---|---|
| IC-01 / A11 | AiTranscriptionSettings的完整URL/model/凭据引用/独立密钥保存 | 15a9fb213增加read/configure/edit/clear_transcription_key，转写表单沿原request/token完成真实保存；敏感地址/引用仍审批，清钥后model/timeout可更新且hasKey=false。AppTools11及新独审通过，设备未验 |
| IC-02 / A05 | AiSettingsPage的responseFormat开关与run(true,true)视觉测试 | 15a9fb213发布responseFormat并真实保存；vision=true复用固定PNG与真实HTTP格式的识图测试入口。AppTools11及新独审通过，真实远端识图未验 |
| IC-03 / C12 | AddScheduleItemPage的10种快捷模板及resolveSchedulePresetWindow | c8f9a74cd增加schedule_presets/schedule_preset，复用原标题、颜色、时长及日末规则，原timetable_change确认后保存；Timetable23及九文件独审通过 |
| IC-04 / D15 | 支持页微信/支付宝二维码预览及保存相册；关于/贡献者页主/教务仓库打开和复制 | c8f9a74cd增加二维码state/select/preview/save及主/教务仓库open/copy，复用真实页面状态和原MediaStore保存；九文件独审通过，图库/系统浏览剪贴板未验 |
| IC-05 / D21 | 手动可见构建的HyperosShowcasePage开关/复选/单选/滑杆/输入/1..30选值/手风琴/色板 | c8f9a74cd分开Miuix/HyperOS会话，HyperOS动作写本页真实控件状态；目录、执行及壳分支统一手动developerToolsVisibility。九文件独审通过，不同构建设备未验 |
| IC-06 / D15、C04 | i.startup的日期/周数确认，随后真实学期/当前周保存及has_completed_onboarding回读 | c8f9a74cd增加help_startup(state/finish)，手动与AI共用日期、周数、当前周及onboarding标记保存回读；原确认保留，九文件独审通过，实际启动流程未验；隐私仍用户操作 |

新增request identity与interaction ownership架构调研由其他独立会话负责（`review-request-identity.md`、`review-interaction-ownership.md`）。本次不重复其跨档同参去重、缓存stale/撤权、busy/新草稿、LAN手机等待归属、外观取消细查；不把调研假设写成现场复现，也不改变G73实际通过范围及C/D已通过的局部裁决。

## 不开放的历史或平台受限项

- 首页下拉快捷导入当前没有可见控件，本次不从历史字段或分支恢复。
- 不支持截屏分享提示、预测性返回的系统，不注册相应操作。
- 正式构建没有的测试与诊断入口，不借 AI 开放。
- 对方导入档案的只读限制、菜单槽位、禁用字段与规则引用限制，继续生效。

## 最终交叉验收

| 交叉场景 | 当前实际证据及未完成部分 |
|---|---|
| 语音改背景、菜单排序和课卡字段 | 录音/转写与文字共用submit/Koog执行器已读；G73验证multipart与录音状态归属。没有真实音频到这些三域动作再回读的证据，未验 |
| 导入后改课程与提醒、重复确认 | G73八场景中导入已有/新档后查询并新建任务、保存归属通过；原导入确认与去重证据保留。不等于“导入后改课程和提醒”整场景已跑，模型/设备未验 |
| 备份恢复后主题、菜单、提醒、组件 | G73真实QR局部恢复保护包外数据/原日期通过；设置运行期接线已核。全数据恢复后的主题、导航、通知、桌面一致性未验 |
| 等待时切档/退出/重建 | G73 attachment迟到、stale手动切档、普通VM关闭pending、Async终态、LAN桥过期/解绑通过；真实Activity/进程重建、文件与学校登录全流程未验 |
| 部分事实、取消及迟到回调 | G73普通Cancelled收尾、已存课程/宏/绑定事实、报告已知/未知提交、已存任务停止后保留通过。未覆盖所有多工具组合、网络断开或设备时序 |
| 目录、字段与手动交叉映射 | 本次97族逐行替换旧状态，并登记F-B/F-L/F-C/F-D和IC-01～06。六组入口已修复提交并独审，仍不能据此发布完整叶项总数或覆盖率；G124目录普通120/诊断122仅证明该次实际工具目录进入模型请求，真实模型/设备未验 |
| 全新独立审阅和修复 | 原A/B/C/D指定修复范围已有独立通过记录；六组入口、request identity/interaction ownership与C10均已由新修复者交付并获新独审；guard收口及事实/聊天分离等已批准后续批次仍在实施，不纳首批通过声明 |

当前实现与接续自动验证见本文“接续验证”节。真实模型、系统和设备结果未验，97 个操作族也未形成完整字段叶项验收总数，因此完整交付仍未验收。此表只认可各行明确列出的证据，不把目录数量、源码接线或指定用例通过扩大成全应用验证。
