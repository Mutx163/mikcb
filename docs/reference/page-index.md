# 页面索引

**共 95 个页面，`Ctrl+F` 搜中文，按住 `Ctrl` 点名字直接打开源码。**

按功能分区成块排列：课表 → 课程 → 日程与任务 → 时间与考试 → 统计 → 导入 → 迁移与导出 → 同步与备份 → 实时显示 → 设置 → 帮助与展示 → 诊断 → 关于 → 设置二级页 → 实时显示子屏。

> 这个文件由 `python tool/page_index.py` 生成，别手改；新增/删除页面后重跑一次并随代码提交。

### AI 助手

[AiAssistantPage][p1] · [AI 识别纠错][p2] · [AiSettingsPage][p3]

### 课表

[日视图][p4] · [月视图][p5] · [多课表管理][p6] · [周视图][p7]

### 课程

[冲突详情][p8] · [添加 / 编辑课程][p9] · [课程总览与编辑][p10]

### 日程与任务

[新增/编辑日程][p11] · [日期作息规则][p12] · [日程列表][p13] · [添加 / 编辑任务表单][p14] · [任务清单][p15]

### 时间与考试

[添加 / 编辑考试][p16] · [考试安排][p17] · [地点时间组编辑][p18] · [地点作息匹配][p19] · [时间模板编辑节次][p20] · [时间模板管理][p21]

### 统计

[深度分析][p22] · [统计分析][p23] · [单节课明细][p24] · [统计设置][p25]

### 导入

[AI 课表图片识别导入][p26] · [.ics 日历导入][p27] · [导入课程][p28] · [核对课表][p29] · [表格导入][p30] · [适配器详情][p31] · [教务系统导入][p32]

[自定义脚本调试记录管理][p33] · [课表导入执行日志][p34] · [教务导入中转][p35] · [学校适配器列表][p36] · [网页登录导入][p37]

### 迁移与导出

[导出日历][p38] · [数据备份与迁移][p39] · [局域网编辑][p40] · [取件码][p41] · [二维码扫码接收][p42] · [二维码发送][p43]

### 同步与备份

[云备份列表][p44] · [云同步][p45] · [情侣课表设置][p46]

### 实时显示

[超级岛][p47] · [后台保活子屏][p48] · [提醒时间子屏][p49]

### 设置

[外观编辑][p50] · [玻璃坞底栏按钮编辑器][p51] · [坞站图标选择][p52] · [八宫格菜单按钮编辑器][p53] · [设置（通用）][p54] · [选择城市][p55]

### 帮助与展示

[澎湃 UI 组件库][p56] · [全部功能目录全览][p57] · [启动引导流程页面][p58] · [用户指南 / 新手引导][p59] · [Miuix 展示册][p60]

### 诊断

[诊断日志查看器][p61] · [临时测试课程][p62] · [内存统计][p63] · [性能报告][p64]

### 关于

[关于软件][p65] · [版本更新][p66] · [高级选项][p67] · [更新日志][p68] · [代码贡献者][p69] · [开源许可详情][p70] · [开源许可][p71] · [支持作者][p72]

[问题反馈][p73]

### 设置二级页

[设置 · 外观][p74] · [外观 · 首页背景（壁纸面板）][p75] · [Bing 壁纸画廊][p76] · [课程卡片设置][p77] · [设置 · 诊断][p78]

[设置 · 节假日（高级）][p79] · [设置 · 节假日][p80] · [首页与导航][p81] · [首页小组件][p82] · [设置 · 实时活动][p83] · [实时活动自检][p84]

[外观 · 材质（课程卡页签）][p85] · [外观 · 材质（通用页签）][p86] · [设置 · 重置][p87] · [设置 · 主题管理][p88]

[设置首页（课表设置）][p89] · [课表页面设置][p90] · [设置 · 学期][p91] · [壁纸取景][p92] · [设置 · 天气][p93]

### 实时显示子屏

[上课前显示子屏][p94] · [下课前显示子屏][p95]


[p1]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/ai/AiAssistantPage.kt
[p2]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/ai/AiImportReviewPage.kt
[p3]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/ai/AiSettingsPage.kt
[p4]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/timetable/day/DayViewPage.kt
[p5]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/timetable/month/MonthViewPage.kt
[p6]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/timetable/TimetableProfilesPage.kt
[p7]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/timetable/TimetableWeekPage.kt
[p8]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/conflict/CourseConflictPage.kt
[p9]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/course/AddCoursePage.kt
[p10]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/course/CourseOverviewPage.kt
[p11]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/schedule/AddScheduleItemPage.kt
[p12]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/schedule/ScheduleDateRulePage.kt
[p13]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/schedule/ScheduleListPage.kt
[p14]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/task/AddTaskPage.kt
[p15]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/task/TaskListPage.kt
[p16]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/exam/AddExamPage.kt
[p17]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/exam/ExamListPage.kt
[p18]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/time_scheme/LocationTimeGroupEditorPage.kt
[p19]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/time_scheme/LocationTimeMatchPage.kt
[p20]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/time_scheme/TimeSchemeEditorPage.kt
[p21]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/time_scheme/TimeSchemeManagementPage.kt
[p22]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/statistics/CourseStatisticsPage.kt
[p23]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/statistics/StatisticsAnalysisPage.kt
[p24]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/statistics/StatisticsSessionPage.kt
[p25]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/statistics/StatisticsSettingsPage.kt
[p26]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/import/warehouse/AiImageCourseImportPage.kt
[p27]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/import/IcsImportPage.kt
[p28]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/import/ImportEntryPage.kt
[p29]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/import/ImportReviewPage.kt
[p30]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/import/SpreadsheetImportPage.kt
[p31]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/import/warehouse/WarehouseAdapterDetailPage.kt
[p32]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/import/warehouse/WarehouseCourseImportPage.kt
[p33]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/import/warehouse/WarehouseCustomDebugPage.kt
[p34]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/import/warehouse/WarehouseImportLogPage.kt
[p35]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/import/warehouse/WarehouseWebLoginHost.kt
[p36]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/import/warehouse/WarehouseSchoolAdaptersPage.kt
[p37]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/import/warehouse/WarehouseWebLoginPage.kt
[p38]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/export/IcsExportPage.kt
[p39]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/transfer/DataTransferPage.kt
[p40]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/transfer/LanEditPage.kt
[p41]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/transfer/PickupCodesPage.kt
[p42]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/transfer/QrTransferScanPage.kt
[p43]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/transfer/QrTransferSendPage.kt
[p44]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/sync/CloudBackupListPage.kt
[p45]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/sync/CloudSyncPage.kt
[p46]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/sync/CoupleTimetableSettingsPage.kt
[p47]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/live/DisplaySettingsPage.kt
[p48]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/live/LiveKeepAliveSettingsPage.kt
[p49]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/live/ReminderTimingPage.kt
[p50]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/AppearanceEditorScreen.kt
[p51]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/DockMenuEditors.kt
[p52]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/GlassDockIconPickerScreen.kt
[p53]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/DockMenuEditors.kt
[p54]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/SettingsPageRenderers.kt
[p55]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/weather/WeatherCityPickerPage.kt
[p56]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/guide/HyperosShowcasePage.kt
[p57]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/guide/MoreFeaturesPage.kt
[p58]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/guide/StartupFlowPage.kt
[p59]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/guide/UserGuidePage.kt
[p60]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/showcase/MiuixShowcasePage.kt
[p61]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/diagnostics/LiveDiagnosticsLogPage.kt
[p62]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/diagnostics/LiveTestingFixturePage.kt
[p63]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/diagnostics/MemoryStatsPage.kt
[p64]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/diagnostics/PerfReportPage.kt
[p65]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/about/AboutStaticPage.kt
[p66]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/about/AboutUpdatePage.kt
[p67]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/about/AdvancedOptionsPage.kt
[p68]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/about/ChangelogPage.kt
[p69]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/about/ContributorsPage.kt
[p70]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/about/OpenSourceLicensesPage.kt
[p71]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/about/OpenSourceLicensesPage.kt
[p72]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/about/SupportCreatorPage.kt
[p73]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/feedback/FeedbackPage.kt
[p74]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsAppearancePage.kt
[p75]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsBackdropFlowPage.kt
[p76]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsBingWallpaperGalleryPage.kt
[p77]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsCourseCardPage.kt
[p78]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsDiagnosticsPage.kt
[p79]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsHolidayAdvancedPage.kt
[p80]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsHolidayPage.kt
[p81]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsHomeNavigationPage.kt
[p82]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsHomeWidgetPage.kt
[p83]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsLivePage.kt
[p84]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsLiveSelfCheckPage.kt
[p85]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsMaterialPanels.kt
[p86]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsMaterialPanels.kt
[p87]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsResetPage.kt
[p88]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsAppearancePage.kt
[p89]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsTimetablePage.kt
[p90]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsTimetablePageSettingsPage.kt
[p91]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsTimetablePage.kt
[p92]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsWallpaperPositionPage.kt
[p93]: ../../android/app/src/main/kotlin/com/mutx163/qingyu/pages/settings/SettingsWeatherPage.kt
[p94]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/live/DisplaySettingsPage.kt
[p95]: ../../android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/live/DisplaySettingsPage.kt
