<p align="center">
  <img src="docs/app-icon.svg" width="96" alt="轻屿课表">
</p>

<h1 align="center">轻屿课表</h1>

<p align="center">
  Android 高校课表应用。导入教务课表，在桌面或 HyperOS 超级岛查看下一节课。
</p>

<p align="center">
  <a href="https://github.com/Mutx163/mikcb/releases/latest"><strong>下载正式版 APK</strong></a> ·
  <a href="https://www.pgyer.com/qingyu">蒲公英下载</a> ·
  <a href="https://163366.xyz/schools.html">查适配学校</a> ·
  <a href="https://docs.163366.xyz/docs/">使用文档</a>
</p>

<p align="center">
  <sub>Android 13 及以上 · arm64-v8a</sub>
</p>

<p align="center">
  <img src="android/app/src/main/res/drawable/widget_preview_today_strip.png" width="440" alt="桌面小组件预览，下一节课是高等数学，08:00 至 09:40，第 6 周" />
</p>

## 导入课表

在“导入课表”中选择来源。学校还没适配时，可以用截图或文件导入。

| 课表来源 | 导入方式 |
| --- | --- |
| 学校教务系统 | 选择“教务系统导入”，搜索学校，登录教务网站后导入。 |
| 课表截图 | 选择“识图导入”，从相册选图，核对课程和周次。 |
| 其他课表应用 | 导出 `.ics` 日历文件，再选择“.ics 日历导入”。 |
| Excel 或 CSV 文件 | 选择“表格导入”，按模板填写后导入 `.xlsx` 或 `.csv` 文件。 |

[导入指南](https://163366.xyz/course-import.html) · [参与学校适配](https://github.com/Mutx163/qingyu_warehouse) · [反馈问题](https://github.com/Mutx163/mikcb/issues)

## 课程与提醒

- **查看课表** 按天或按周查看课程、教室和教师。叠加两份课表，找出两个人都有空的时段。
- **上课提醒** 按课表批量设置系统闹钟。课前、课中和临近下课时都能收到提醒。
- **桌面与通知** 桌面小组件显示下一节课和考试倒计时，[HyperOS 超级岛](https://163366.xyz/hyperos-timetable.html)显示上课进度和下课提醒。
- **课时统计** 按周或学期查看课时分布，用热力图找空课时段。
- **分享与备份** 离线扫码互传课表，导出日历或完整备份。多台设备可以用 [WebDAV 同步课表](https://163366.xyz/webdav-timetable-sync.html)。
- **外观与语言** 自定义壁纸，切换实体卡片或液态玻璃。支持简体中文、繁体中文（台湾、香港）、英语、日语和韩语。

<details>
<summary>锁屏后收不到课程提醒？</summary>

先允许应用发送通知。使用 HyperOS 超级岛时，还要开启焦点通知。

如果锁屏后提醒中断，在系统设置里允许自启动，把后台耗电策略设为“无限制”。应用内的“维护与自检”提供后台保活设置。仅在使用上课自动免打扰时，才需要授予免打扰访问权限。

</details>

<details>
<summary>展开 2.x 界面截图</summary>

<p align="center">
  <a href="docs/screenshots/01-week-timetable.png"><img src="docs/screenshots/01-week-timetable.png" width="23%" alt="周课表全貌" /></a>
  <a href="docs/screenshots/02-day-agenda.png"><img src="docs/screenshots/02-day-agenda.png" width="23%" alt="今日日程视图" /></a>
  <a href="docs/screenshots/03-super-island.png"><img src="docs/screenshots/03-super-island.png" width="23%" alt="HyperOS 超级岛联动" /></a>
  <a href="docs/screenshots/04-home-widgets.png"><img src="docs/screenshots/04-home-widgets.png" width="23%" alt="桌面小组件矩阵" /></a>
</p>
<p align="center">
  <a href="docs/screenshots/05-weather-integration.png"><img src="docs/screenshots/05-weather-integration.png" width="23%" alt="天气与日程感知" /></a>
  <a href="docs/screenshots/06-appearance-customization.png"><img src="docs/screenshots/06-appearance-customization.png" width="23%" alt="外观与液态材质" /></a>
  <a href="docs/screenshots/07-timetable-settings.png"><img src="docs/screenshots/07-timetable-settings.png" width="23%" alt="课表设置中心" /></a>
  <a href="docs/screenshots/08-about-app.png"><img src="docs/screenshots/08-about-app.png" width="23%" alt="关于轻屿课表" /></a>
</p>

</details>

## 下载与更新

在 [GitHub 最新正式版](https://github.com/Mutx163/mikcb/releases/latest)的 **Assets** 中选择以 `.apk` 结尾的安装包。国内可用[蒲公英](https://www.pgyer.com/qingyu)或 [GitCode 镜像](https://gitcode.com/mutx/qingyu)。应用内可以切换更新源。

[官网](https://163366.xyz) · [全部版本与更新说明](https://github.com/Mutx163/mikcb/releases) · [隐私声明](./docs/PRIVACY.md) · [安全策略](./SECURITY.md)

## 参与开发

轻屿课表使用 Kotlin、Jetpack Compose 和 [miuix](https://github.com/compose-miuix-ui/miuix)。开发版本见[版本配置](android/version.properties)。

[贡献指南](./CONTRIBUTING.md) · [页面源码索引](./docs/reference/page-index.md) · [构建状态](https://github.com/Mutx163/mikcb/actions) · [行为准则](./CODE_OF_CONDUCT.md)

<details>
<summary>开发环境、编译与测试</summary>

### 开发环境

使用 JDK 21、PowerShell 7 和 Python 3.11 或更高版本。Android SDK、NDK 和组件版本见 [app/build.gradle](android/app/build.gradle)，插件版本见 [settings.gradle](android/settings.gradle)，Gradle 版本见 [Wrapper 配置](android/gradle/wrapper/gradle-wrapper.properties)。

### 编译与测试

```powershell
# L0：单模块 JVM 单测（最快，改哪个域就跑哪个）
pwsh -File scripts/test-kotlin-module.ps1 -Module "pages/<域>"

# L0：通用路由、构建配置与文案检查
pwsh -File scripts/test-kotlin-module.ps1 -Module "pages/navguard"
pwsh -File scripts/test-kotlin-module.ps1 -Module "pages/buildguard"
pwsh -File scripts/test-kotlin-module.ps1 -TestDir i18n

# L1：编译验证（全机互斥闸门，同一时刻只允许一个 Gradle）
pwsh -File scripts/safe-gradle.ps1 :app:compileDevDebugKotlin

# L2：全量 JVM 单测
pwsh -File scripts/safe-gradle.ps1 :app:testDevDebugUnitTest

# 页面样式守卫（只跑自己域；-Write 只删过期例外，绝不新增）
pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain <域>
```

正式包由维护者在 Windows 上构建，流程见[发布规范](./docs/RELEASE.md)。

</details>

<details>
<summary>工程结构与技术架构</summary>

仓库名为 `mikcb`，Android 包名为 `com.mutx163.qingyu`。[Compose 页面](android/app/src/composeP1/kotlin)随 `main` 源集一起编译。

* **界面** 顶栏、底栏、弹层和对话框使用 miuix 官方玻璃组件。
* **状态与数据**：`TimetableRepository` + 不可变设置模型（`TimetableSettingsModel`）+ Compose 状态提升；落盘用 SharedPreferences
* **升级兼容**：设置存储键沿用旧版的 `flutter.*` 前缀；正式包覆盖安装后的数据保留仍需按真机清单验证
* **图形渲染**：miuix-blur（Android 13+ `RuntimeShader`）实现背景捕获与液态玻璃效果链；设备不支持或系统关闭动画时自动降级为实体卡片
* **系统底层集成**：Android Notification / Ongoing Promoted Activity / Foreground Service / AlarmClock
* **数据离线传输**：自研多帧喷泉码二维码（`QrFountainLt`）+ ML Kit 扫码
* **工程集成与监控**：GitHub Actions CI/CD · 友盟移动统计 (U-APM)

[国际化协作](./docs/WEB_AND_L10N_WORKFLOW.md) · [开发进度与待办](./docs/plans/2026-11-03-compose-status.md)

</details>

## 贡献者

<a href="https://github.com/Mutx163/mikcb/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=Mutx163/mikcb" alt="轻屿课表代码贡献者" />
</a>

<details>
<summary>教务适配贡献者</summary>

[轻屿教务适配仓库](https://github.com/Mutx163/qingyu_warehouse)从 [shiguang_warehouse](https://github.com/XingHeYuZhuan/shiguang_warehouse) 同步学校解析规则。感谢上游项目的贡献者。

<!-- CONTRIBUTORS:AUTO:START -->
<img src="docs/contributors/upstream.svg" alt="XingHeYuZhuan/shiguang_warehouse 贡献者" />
<!-- CONTRIBUTORS:AUTO:END -->

以下开发者直接向轻屿教务适配仓库提交了代码。

<!-- CONTRIBUTORS_DIRECT:AUTO:START -->
<img src="docs/contributors/direct.svg" alt="Mutx163/qingyu_warehouse 直接贡献者" />
<!-- CONTRIBUTORS_DIRECT:AUTO:END -->

</details>

<details>
<summary>Star 趋势</summary>

<a href="https://www.star-history.com/?repos=mutx163%2Fmikcb&type=timeline&logscale=&releases=&legend=bottom-right">
 <picture>
   <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/chart?repos=mutx163/mikcb&type=timeline&theme=dark&legend=bottom-right" />
   <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/chart?repos=mutx163/mikcb&type=timeline&legend=bottom-right" />
   <img alt="Star History Chart" src="https://api.star-history.com/chart?repos=mutx163/mikcb&type=timeline&legend=bottom-right" />
 </picture>
</a>

</details>

## 开源许可

轻屿课表采用 [GPL-3.0-or-later](./LICENSE) 许可。第三方依赖见[开源许可清单](./docs/THIRD_PARTY_LICENSES.md)。
