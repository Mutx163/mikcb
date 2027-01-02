# 软件标准：miuix 组件优先（禁止自研 UI / 交互 / 动画）

> 状态：**生效**。由用户于 2026-10-28 明确拍板。适用于本项目全部前端界面（Flutter 端按 `flutter_miuix`/官方口径对齐；Compose 端 `composeP1` / `composeUi` 全部页面）。
> 关联：`docs/reference/miuix-api-mapping.md`、`docs/reference/miuix-demo/`（官方 demo 只读副本）、`AGENTS.md`。

> 2026-12-04：项目已升级到 miuix 0.9.5-rc04，移除本地 `miuix-ui` fork。
> 顶栏 / 底栏 / 底部弹层 / 对话框 / 玻璃面已改用官方 `miuix-glass` + `miuix-material` 组件；
> 旧的「弹窗玻璃试点」「液态坞自绘」例外登记随之关闭，历史行只作记录（弹窗玻璃行已移入下方「已关闭例外」`EX-C01`）。
>
> 当前参考版本（2027-01-02）：应用依赖已为 **0.9.5-rc08**，以 `android/app/build.gradle` 为准。
> 查用法先核对[同版本官方示例](https://github.com/compose-miuix-ui/miuix/tree/v0.9.5-rc08/example/shared/src/commonMain/kotlin)与组件源码；
> `docs/reference/miuix-demo/` 仍是 2026-10-27 的 `bb7bde3` 只读快照，里面的版本、能力缺口与迁移统计只代表当时。
> 官方 main 可以辅助研究，但只有已进入当前依赖的能力才能直接用于应用；下方历史例外证据不因此视为全部复核完成。

## 一句话标准

**能用 miuix 组件的，一律用 miuix 组件。不自研。**

## 硬规则

1. **组件**：所有可见 UI（按钮、卡片、列表、顶栏、底栏、弹层、对话框、开关、选择器、图标等）
   必须来自 `top.yukonga.miuix.kmp.*`（`miuix-ui` / `miuix-preference` / `miuix-icons-symbol` /
   `miuix-blur` / `miuix-material` / `miuix-glass` / `miuix-squircle` / `miuix-shader` / `miuix-nav` 等官方 artifact），
   或官方 demo 里对它们的直接用法。
2. **交互与动画/转场**：必须使用 miuix 官方能力，**不得**用底层 Compose/Flutter 原语
   手搓一套替代品。典型禁止项：
   - 页面/视图转场用 `AnimatedContent` / 自写 `slideIn*` `fadeIn*` / `PageRouteBuilder`
     之类自研转场 —— **必须**用 `miuix-nav` 的 `NavDisplay`
     （默认使用 `NavTransitions.MiuixDefault`；用户在返回动画中选择“卡片展开”后，绑定真实来源锚点的入口才使用官方 `NavTransitions.Expansion`；
     默认效果为 `NavDisplayEffects.Default`，已审批的返回动画档位仍按登记范围执行）。
   - 手搓弹层、下拉、气泡、设置行 —— 用 `Overlay*` / `*Preference` 等官方组件。
   - 手写模糊/圆角/折射 —— 用 `miuix-blur` / `miuix-squircle`。
3. **本地薄封装只允许「不改变行为」的情形**：例如 `QingyuCard` 仅在内部直接调用 miuix `Card`
   并做主题/内边距透传时才允许；一旦开始自己画形状、自己写动画、自己模拟按压反馈，即视为自研，
   触碰第 2 条。能直接用 miuix 组件的，**优先直接用**，不要为封装而封装。
4. **例外（迫不得已才自研）**：
   - 前提：miuix 明确没有该能力，且无法用现有 miuix 组件组合出来。
   - 流程：**必须先取得用户明确同意**，并在下方「例外审批登记」里写明：自研内容、理由、
     miuix 为何不可行（贴源码出处）、影响范围、后续替换计划与复核触发条件。
   - 未经审批的自研 = 违规，评审/守卫应拦截。
   - 官方公开扩展点（如 `SnackbarHost(content = ...)` / `SearchBar(trailingIcon = ...)`）、
     官方 demo 同款原语、纯数据绘制与值动画不按「自研替代 miuix」计，但仍登记备查（B 类）；
     miuix 有组件而为了与发布版观感一致不采用的，按产品偏离单列（C 类），须用户拍板。

## 落地与守卫

- 评审时按本文件逐条核对；发现自研替代 miuix 已有能力即打回。
- 登记表结构、编号与路径由 `python scripts/verify-miuix-exception-registry.py` 校验（改动本表或升级 miuix 必跑）。
- 通用路由守卫已落在 `android/app/src/test/kotlin/com/mutx163/qingyu/pages/navguard/MiuixNavigationGuardTest.kt`。
  它扫描 `main` 和 `composeP1` 两棵应用源码，拦截禁用转场调用及别名导入；导航壳另禁自拼淡入淡出。
  已审批的页内显隐不按路由转场拦截。源码缺失或空读时失败，不用整文件豁免放过新违规。
  本地入口：`pwsh -File scripts/test-kotlin-module.ps1 -Module pages/navguard`。真机转场表现仍需另验。
- 本文件由 `AGENTS.md` 引用；新增/修改页面时先读本文件。

## 例外审批登记

当前生效 **32 条**（`EX-01`…`EX-32`：A 类能力缺口 12 条、B 类官方扩展点/原语 16 条、C 类观感偏离 4 条）；另有已关闭 1 条（`EX-C01`）只留在下方历史表。

**分类与审批口径**：

- **A 类 · 能力缺口**：miuix 无对应能力/组件、无法用现有组件组合，属于自研替代。须用户明确同意；审批须能追溯到用户原话/日期，代理拍板须写明授权来源。
- **B 类 · 官方扩展点 / 官方原语**：使用官方公开槽位、官方 demo 同款原语、Compose 值动画/静态投影/数据与位图绘制、miuix 未提供容器时用 Compose foundation 通用容器；不替代 miuix 组件本体，评审/Chief 确认后登记备查。
- **C 类 · 观感偏离**：miuix 有可替代组件，但为了与发布版 1:1 观感不采用官方默认形态；须用户拍板。
- 「本会话登记」只记登记人，不算审批；「授权来源待补」表示原记录未附可核对的用户授权出处，下次复核前补齐。
- 行号仅对应登记时版本，定位以符号名为准；替换计划中的「待补」须在下次复核前补齐。
- 证据版本：`EX-03` 已按 0.9.5-rc08 回收旧补丁；`EX-01`…`EX-08` 其余项登记时按 0.9.4 核验；`EX-09`…`EX-29` 已按 0.9.5-rc04 核验；`EX-30` 按当前 0.9.5-rc06 核验；每次升级 miuix 必须重跑复核并更新全表证据。
- 本表结构、编号与路径由 `python scripts/verify-miuix-exception-registry.py` 校验；升级 miuix 或改动本表后必须运行。

| 编号 | 日期 | 类别 | 位置（符号；行号仅参考） | 自研内容 | 为什么 miuix 不行（出处） | 影响范围 | 登记人 | 审批人及依据 | 替换计划 / 复核触发 |
|---|---|---|---|---|---|---|---|---|---|
| EX-01 | 2026-10-31 | A | `android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/HomeWidgetPreviewCarousel.kt`（`WidgetPreviewSection` / `PreviewDots` / `PreviewImage`） | ① 用 `androidx.compose.foundation.pager.HorizontalPager` 做**卡片位图轮播**；② 自绘 10 个指示点（当前页 14×5、其余 5×5、圆角 3、`animateDpAsState`）；③ 位图本身用 `Modifier.shadow` 加投影（Dart 是 `blurRadius 18 / offset(0,5) / spread -2`） | miuix 0.9.4 的组件清单里**没有轮播 / 图片分页控件**：`miuix-ui` 的 `basic` 包只有 Card/Button/List/Scaffold 等，`utils` 里只有一个 `PagerGestureUtils.kt`（手势接管工具，不含分页容器本身）；`Card` 也没有 elevation/shadow 参数（`basic/Card.kt:163-183` 的 `BasicCard` 只画 `squircleSurface`），指示点更没有对应物。同仓先例：`pages/settings/MaterialSheetBody.kt:224` 的 `HorizontalPager` 也是同一路做法 | 仅「桌面小组件」设置页的效果预览区（10 张真实卡片位图）；不影响其它页面、不影响桌面下发路径 | Lead（代为登记） | 用户要求页面与 Flutter 原版一致（`settings_home_widget.dart:405-499`；原话与日期待补） | 待补 |
| EX-02 | 2026-11-01 | A | `android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/WallpaperPositionPickerPage.kt:138-178`（`rememberTransformableState`）、`:232-238`（`Modifier.transformable`） | 壁纸取景页的**平移 + 捏合手势层**：用标准 Compose `Modifier.transformable` 同时接单指拖动与双指缩放，手势只产出 `alignX` / `alignY` / `scale` 三个数；不写动画、不画形状、不做按压反馈 | miuix 0.9.4 **没有图片取景 / 平移缩放 / 裁剪组件**。实证：解包 7 个 `*-sources.jar`（`miuix-ui` / `miuix-preference` / `miuix-icons` / `miuix-blur` / `miuix-squircle` / `miuix-shader` / `miuix-nav`，共 330 个 `.kt`），`grep -rn "transformable\|detectTransformGestures\|rememberTransformableState\|TransformableState"` **0 命中**；`zoom\|pan\|crop\|pinch` 只命中 `expand` / `TooltipAnchorPosition` 等无关词；`miuix-ui` 没有 `Image` / `AsyncImage` 组件（全包无 `fun Image(`）；`utils/PagerGestureUtils.kt` 只接管 `HorizontalPager` 手势，`Slider` / `SliderPreference` 是数值滑杆；官方 demo 里也没有取景/裁剪页（`docs/reference/miuix-demo` 只找到 `ZoomOut` 图标） | 仅 `WallpaperPositionPickerPage.kt` 的手势接线；取景几何、夹取与落盘都在纯函数 `SettingsWallpaperPositionPage`（`main/.../SettingsWallpaperPositionPage.kt:135-219`），不涉及共享套件 / 主题 / 页面壳 | 本会话 | 用户 2026-11-01 明确同意（「继续做你刚刚建议的」） | 待补 |
| EX-03 | 2027-01-02 | B | `components/QingyuSlider.kt`（`QingyuSlider` / `QingyuSliderPreference`） | 保留调用方已有参数的薄透传，轨道点击、拖动、关键点吸附、结束回调与触感全部交给官方 `Slider` / `SliderPreference`；原点击手势层、换算副本已撤销 | 0.9.4 缺少轨道点击时曾获批补丁；0.9.5-rc08 的 `basic/Slider.kt` 已原生处理点击，当前不再存在该能力缺口。此行保留同一入口的迁移对照，不授权新增自绘 | 全部 Compose 数值滑杆；保留点行编辑数值与结束写回的调用方行为 | 本会话 | 用户 2027-01-02 明确要求将七项官方示例借鉴全部实施 | 入口兼容形参仍有调用方时保留薄透传，不再复制官方手势或换算 |
| EX-04 | 2026-11-02 | A | `android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/timetable/TimetableWeekPage.kt`（`dayExpand` / 展开窗口的 `drawWithContent`）、`android/app/src/main/kotlin/com/mutx163/qingyu/pages/timetable/HomeViewExpandMotion.kt` | 首页「周 ↔ 日」的**页内展开动画**：一个 `Animatable` 驱动 0..1，选中列按 `homeViewExpandWindow` 的纯几何长到整屏；窗口边界只在 draw 阶段读动画值（不重组 / 不重排）。曲线与时长对齐 Flutter `DayViewExpandMotion`（210ms × 用户倍率、`Cubic(0.25,0,0.75,1)`）。**2026-11-03 按用户真机口径（「直角切口廉价丑陋」）升级为圆角形变窗口**：`clipPath(RoundRect)` 从选中列格插值到整屏，种子圆角 28dp 全程保持满值、只在贴边前最后 0.002 带内收平（逐点照抄 Flutter `anchorExpandRadius`/`anchorExpandCornerSettleBand`，`hyperos_navigation.dart:162-174`、`hyperos_miuix_spec.dart:884`；技法与 miuix 官方内部件 `CascadingMorphContent` 的 RoundRect 插值同款）；含「减少动画」降级（`ANIMATOR_DURATION_SCALE==0` 时双向 snapTo 落定，`dce80419`）。落定帧 progress=1 ⇒ 圆角恰为 0 ⇒ 裁切 no-op。**2026-11-03 阶段 A（摘要卡飞行）**：星期栏选中格 → 日视图摘要卡的元素飞行——起点按星期栏实测宽度与时间列换算成格位、终点取真摘要卡的 `boundsInRoot` 实测（禁写死比例）；几何 / 圆角（14→16dp，终点与 `QingyuShapes.CARD_CORNER` 同值）/ 文案切换（0.45）/ 卡面淡入（前 30%）全部收在纯函数 `HomeViewExpandFlight.kt`（JVM 可测），渲染层只调用不另写插值；飞行层挂在裁切窗口的**兄弟层**（起点在内容区局部 y<0，要越过星期栏）；真摘要卡在飞行期间由 `drawWithContent` 在绘制期门控隐藏（不触发重组）；玻璃卡面零 `alpha`，只对文字 / 图标取 alpha | miuix-nav 只管**路由**转场（`NavTransitions` 作用在 `NavDisplay` 条目上），没有「同一页内两个视图态之间的锚点展开」能力；miuix-ui 的形变件 `CascadingMorphContent`/`MorphHeaderRow` 是 **internal** 且仅下拉菜单专用（0.9.4 sources 实证）；Flutter 原版这一条本身就是自绘几何（`timetable_anchored_day_overlay.dart` + `day_week_morph_layout.dart`），不是任何导航库的预设。若硬用 `NavDisplay` 的 `Replace`，会得到用户实报的「从左侧滑入」。2026-11-03 补充实证：0.9.4 全部 sources 与当时的 `third_party/miuix-ui` 副本中 `SharedTransition` / `sharedElement` / `SharedBounds` **0 命中**，官方不提供「两个层级间的共享元素飞行」，只能由页面按实测 bounds 自算 | 仅首页课表（`c1.week` 宿主）的周/日展开层、摘要卡飞行层与星期栏点击；不涉及设置页、弹层或其它路由转场（那些仍走官方 `NavDisplay`） | 本会话 | 用户 2026-11-02 明确要求「按原版 Flutter 的切换动画补齐」；2026-11-03 真机否掉直角版后用户拍板「直接落方案 A」（圆角形变升级） | 待补 |
| EX-05 | 2026-11-04 | B | `android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/AppearanceEditorScreen.kt`（预览卡 `drawBehind` 浮影） | 预览卡圆角浮影改用 `Modifier.drawBehind` 自绘：圆角矩形 + `android.graphics.BlurMaskFilter(32dp)`、外扩 2dp、黑 α0.4，alpha 按入场 `grow` 门控；等价 Dart `BoxShadow(blurRadius 32 / spreadRadius 2 / 0x66000000)`（`settings_appearance_editor.dart:1783-1791`）。**不是**自研 UI/交互/动画，仅一处静态绘制效果 | 官方 miuix `Card` 无 elevation/shadow 参数（同表 2026-10-31 行实证：`basic/Card.kt` 的 `BasicCard` 只画 `squircleSurface`）；Compose `Modifier.shadow(elevation=32dp)` 是 elevation 平台投影（大、偏下），实测即"预览下方一大块黑阴影、比预览还大"，与 Dart 均匀柔和 BoxShadow 不等价，官方 shadow 参数无法达成同等观感 | 仅外观编辑页预览卡一处；不涉及共享套件 / 主题 / 其它页面 | 本会话 | 用户授权 Chief 代为拍板（用户 2026-11-04 要求幕僚长代做执行类决策）→ 去 `elevation=32dp` 改 `drawBehind` 画 BoxShadow 等价 | 待补 |
| EX-06 | 2026-11-10 | A | `android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/live/DisplaySettingsPage.kt`（`ExpandedDetailGroup` / `DetailRow`） | 展开详情「已显示」区的**拖动手柄排序手势层**：行首手柄格挂 `pointerInput` + `detectDragGestures`，拖动期间整行用 `Modifier.offset` 跟手位移，松手按 `round(delta / 56dp)` 换算目标位后回调一次；不写动画、不缩放、不自绘形状、不模拟按压反馈。手柄图标用 miuix 官方 `MiuixIcons.Sort`（官方图标集直接用法，不作为自研计入）。读屏走行上的「上移 / 下移」`CustomAccessibilityAction`，不出现可视箭头按钮 | miuix 0.9.4 的 7 个 `*-sources.jar`（约 330 个 `.kt`）里**没有任何列表重排 / 拖动排序组件**：`reorder` / `sortable` / `drag` 的命中只有 `Slider` / `ColorPicker` / `NumberPicker` 自身的 `draggable`，不是列表重排；`miuix-preference` 的 `*Preference` 也没有拖动/重排参数。发布版本身就是拖动手柄形态（`live_settings_subpages.dart:2043-2150` 的 `ReorderableListView` + `ReorderableDragStartListener`），而 Compose 没有内置 `ReorderableListView`。仓内先例：`pages/settings/DockMenuEditors.kt` 的 `EnabledReorderList`（首页八宫格 / 玻璃坞编辑器）同一套 `detectDragGestures*` 手势 + miuix 官方图标，用户此前已接受该交互语言 | 仅「上课前提醒显示 / 课中与下课提醒显示」页的展开详情排序交互一处；排序模型 `LiveDisplayLogic.reorderDetailField` / `moveDetailFieldBy` 已有 JVM 单测；不涉及共享套件 / 主题 / 页面壳 | 未注明 | Chief 2026-11-10 裁决批准（原话「不算自研，但要登记」）；依据：发布版即拖动手柄、miuix 0.9.4 无重排组件、仓内已有同一套手势先例、无自写动画/缩放；授权来源待补 | miuix 出重排组件时迁移到官方件 |
| EX-07 | 2026-11-14 | B | `android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/guide/UserGuidePage.kt:181-184`（`HorizontalPager`；状态 `rememberPagerState` 在 `:137-140`；页数 `TOTAL_GUIDE_PAGES = 5`，`:243`） | 用户指南 5 页（欢迎 / 隐私 / 权限 / 个性化 / 小贴士）的**横向分页容器**：只负责页切换与当前页，翻页用官方 pager 自带动画；隐私未勾选时 `userScrollEnabled = false` 锁页。不画形状、不自写转场 | miuix 0.9.4 七个 sources（约 330 个 `.kt`）**无分页容器**；`utils/PagerGestureUtils.kt` 只接管 `HorizontalPager` 手势、不含容器本身。官方 demo 自己就用同一个 Compose pager：`docs/reference/miuix-demo/example/shared/src/commonMain/kotlin/AppContent.kt:763`（状态 `:163`）、`.../component/TabRowSection.kt:72`（状态 `:56`） | 仅用户指南页内的横向翻页；不涉及路由（仍走官方 `NavDisplay`）、主题、共享件 | 未注明 | Chief 2026-11-14 批准登记（授权来源待补） | 官方出分页容器、或 demo 换掉该用法时同步迁移；在那之前**不替换**（与上游 demo 同款，单独替换等于与 demo 分叉） |
| EX-08 | 2026-11-14 | B | `android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/guide/HyperosShowcasePage.kt:447-450`（`AccordionRow` 内的 `AnimatedVisibility`；`enter = fadeIn(tween(150)) + expandVertically(tween(150))`、`exit = fadeOut(tween(150)) + shrinkVertically(tween(150))`；行本体 `:417`） | 展示册「手风琴折叠行」的**页内展开 / 收起**：正文淡入 + 纵向展开 150ms、收起反向；不涉及页面 / 路由转场，不画形状、不做按压反馈 | miuix 0.9.4 无展开 / 收起容器（`CascadingMorphContent` / `MorphHeaderRow` 是 internal 且仅下拉菜单）。官方 demo 用同一套 Compose 写法做同类展开：`docs/reference/miuix-demo/example/shared/src/commonMain/kotlin/component/SwitchSection.kt:78`（`fadeIn() + expandVertically()` / 反向 shrink）、`.../SettingsPage.kt:135` 与 `:143`（设置行的条件展开） | 仅展示册页内折叠行；不影响其它页面 | 未注明 | Chief 2026-11-14 批准登记（授权来源待补） | 官方出展开 / 收起容器时迁移；在那之前**不替换**（与 demo 同款） |
| EX-09 | 2026-11-14 | B | `android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/GlassDockIconPickerScreen.kt:174-177`（官方 `SearchBar` 的 `trailingIcon` 内） | **覆盖官方默认清空键**：官方默认实现就在 miuix-ui 0.9.5-rc04 sources `commonMain/top/yukonga/miuix/kmp/basic/SearchBar.kt:280-293`——`CapturedAnimatedVisibility(visible = query.isNotEmpty(), enter = fadeIn(), exit = fadeOut())` + `SearchCleanup` 图标；本处动画逐字复用官方默认，只把键换成 48×44dp 触区、可本地化的「清空」朗读、无涟漪（默认触区仅图标大小 + 默认内边距、朗读写死英文 `Search Cleanup`、带涟漪） | 显隐动画**不是自研**，与官方默认同款；覆盖点是官方默认做不到的三项：48×44dp 触区、可本地化朗读、去涟漪——`SearchBar` 只把 `trailingIcon` 整体开放（`:169`，调用在 `:277-278`），默认键这三项写死在 `:287-292`。可核对的 demo 同款用法：`docs/reference/miuix-demo/example/shared/src/commonMain/kotlin/component/SuperSearchBar.kt:164`（栏内动作横向展开 / 收起）、`:198`（结果浮层 `fadeIn` / `fadeOut`） | 仅该页搜索栏清空键的显隐、触区与朗读；不影响滚动、路由、主题 | 未注明 | Chief 2026-11-14 批准登记（授权来源待补） | 向 miuix 提 PR，让默认 `trailingIcon` 支持 ≥44dp 触区 + 可传无障碍文案；合并后删掉同族五处覆盖、整体回收 |
| EX-10 | 2026-11-14 | B | `android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/about/OpenSourceLicensesPage.kt:119-122`（官方 `SearchBar` 的 `trailingIcon` 内） | **覆盖官方默认清空键**（同上）：官方默认（同一文件，完整路径见上一条）`SearchBar.kt:280-293` 本身就是同一套 `CapturedAnimatedVisibility + fadeIn/fadeOut`；本处只换 44dp 触区、可本地化朗读、无涟漪，动画参数不变 | 动画与官方默认同款，不构成自研；官方默认触区不足 44dp、可本地化朗读、去涟漪三项（`:287-292` 写死）。demo 同款用法见 `docs/reference/miuix-demo/example/shared/src/commonMain/kotlin/component/SuperSearchBar.kt:164`、`:198` | 仅该页搜索栏清空键的显隐、触区与朗读；不影响列表、加载态、路由 | 未注明 | Chief 2026-11-14 批准登记（授权来源待补） | 同族五处一并回收——等上游默认 `trailingIcon` 支持 ≥44dp 触区 + 可传无障碍文案后删除本仓覆盖；在那之前**不单独替换**（五处口径必须一致） |
| EX-11 | 2026-11-14 | B | `android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/showcase/MiuixShowcasePage.kt:162-165`（官方 `SearchBar` 的 `trailingIcon` 内） | **覆盖官方默认清空键**（同上）：官方默认 `SearchBar.kt:280-293` 同款动画（同一官方文件，完整路径见上两条）；本处只换 44dp 触区、可本地化朗读、无涟漪。展示册对 R1/R3/R7 有豁免，**动画标准不在豁免内**，故与同族一并登记 | 动画与官方默认同款，不构成自研；官方默认触区不足 44dp、可本地化朗读、去涟漪三项（`:287-292`）。demo 同款用法见 `docs/reference/miuix-demo/example/shared/src/commonMain/kotlin/component/SuperSearchBar.kt:164`、`:198` | 仅展示册搜索栏清空键的显隐、触区与朗读；不影响展厅其它示例、路由 | 未注明 | Chief 2026-11-14 批准登记（授权来源待补） | 同族五处一并回收（同 `OpenSourceLicensesPage` 那条）；在那之前**不替换** |
| EX-12 | 2026-12-18 | C | `android/app/src/composeP1/kotlin/com/mutx163/qingyu/components/BackToTodayFab.kt:118-180`（出入场）、`:142-178`（胶囊本体）、`:206-214`（投影常量） | 首页日/周视图「今」浮钮的**自绘玻璃胶囊**：`qingyuGlassPanel` 液态玻璃 + `dropShadow`（主色 40% / 10dp / 下移 4dp）+ 单字 20sp；`AnimatedVisibility` + `fadeIn` / `scaleIn` 出入场（320ms / 200ms，底边中心 0.6→1），点击用 `clickable(indication = null)`，不画图标、不做按压反馈 | 官方 0.9.5 `GlassFloatingActionButton` 是**固定正方形/圆形**：参数只有单个 `size`（`glass/GlassFloatingActionButton.kt:79-90`），`GlassButtonSurface` 内部 `.size(size)` 锁死宽高（`glass/GlassIconButton.kt:186`），放不下「单字宽胶囊」；官方 `basic/FloatingActionButton` 只有实心 `containerColor` + `shadowElevation`（`basic/FloatingActionButton.kt:36-52`），无 backdrop / 玻璃。用户口径是「玻璃胶囊上的单字『今』」（`BackToTodayFab.kt:45-51`），明确不是圆形/圆球；2026-11-10 迁移退化审计加图标 + 全文字当天被用户报坏 | 仅首页日/周视图一颗浮钮；不影响底栏、页面壳 | 本会话 | 用户 2026-12-18 指示「把 B 里面的都做一下」 | 官方 `GlassFloatingActionButton` 支持非正方形尺寸后迁移回官方件 |
| EX-13 | 2026-12-30 | A | `pages/timetable/month/MonthGridHandle.kt`、`pages/timetable/month/MonthViewPage.kt`、`pages/timetable/TimetableWeekPage.kt` | 月视图用嵌套滚动联动顶栏、日历和 QingyuPageList，在一周、整月、全屏间拖动和吸附，保留 miuix IconButton 点按 | 官方没有页内三档折叠日历。GlassBottomSheet 是模态浮层，PullToRefresh 是刷新，Snackbar 内部的 anchoredDraggable 未作为公共组件导出 | 仅月视图及首页月态 | 本会话 | 用户 2026-12-30 确认「按三档联动和等高顶栏实施」 | 官方出页内可折叠面板时迁移 |
| EX-14 | 2026-12-18 | A | `android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/DockMenuEditors.kt:527-570`（`detectDragGesturesAfterLongPress` 在 `:535`） | 底栏 / 八宫格「已启用」列表的**长按拖动排序**：`detectDragGesturesAfterLongPress` 跟手位移，拖动行 `graphicsLayer` 放大 1.02 + 8dp 投影，松手按 `round(delta / pitch)` 换算目标位；读屏走行上的「上移 / 下移」自定义动作 | 0.9.5 全部 sources 无列表重排：`Reorder` 仅 1 处普通英文注释命中（`PullToRefresh.kt:474`），`reorderable` / `sortable` / `detectDragGesturesAfterLongPress` 均 0 命中；`miuix-preference` 的 `*Preference` 无重排参数 | 首页底栏与八宫格编辑器共用 `EnabledReorderList`；不涉及页面壳 | 本会话 | 用户 2026-12-18 指示「把 B 里面的都做一下」 | 官方出重排组件时迁移 |
| EX-15 | 2026-12-18 | A | `android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/timetable/TimetableWeekGrid.kt:240-300` | 周视图空档的**长按拖选区间**：`detectDragGesturesAfterLongPress` 抓起始格，拖动扫过的格实时改 `markerEnd` 并触感反馈；抬手把区间交给加课表单。网格本身按旧选型白名单自绘（`docs/plans/2026-10-26-compose-miuix-components.md` §「必须自绘」②） | 官方 0.9.5 无课表网格 / 区间选择组件；网格是自绘布局，官方没有可挂接的格子命中与选区能力，手势无法单独换成官方控件 | 仅首页周视图空档手势；不影响课表渲染、长按菜单与其它手势 | 本会话 | 用户 2026-12-18 指示「把 B 里面的都做一下」 | 随课表网格整体迁移时一并处理 |
| EX-16 | 2026-12-18 | A | `android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/settings/AppearanceEditorChrome.kt:392-440` | 外观编辑页的**全屏加载罩**：`AnimatedVisibility`（入场瞬时、退场 `fadeOut(260ms)`）包 `fillMaxSize` 半透明底 + 官方 `InfiniteProgressIndicator`（共享 `QingyuLoadingScrim`）+ 14sp 文案 | 官方 0.9.5 无通用全屏加载罩 / 遮罩组件；`Scrim` 只作为 `GlassBottomSheet` 内部实现（`glass/GlassBottomSheet.kt:92-121` 的 `dimColor`，只服务模态浮层），`WindowDialog` 是模态对话框，都不等价 | 仅外观编辑页；其它加载态已统一到 `QingyuLoading*` | 本会话 | 用户 2026-12-18 指示「把 B 里面的都做一下」 | 官方出加载罩 / 遮罩组件时迁移 |
| EX-17 | 2026-12-18 | B | `pages/timetable/TimetableWeekPage.kt:1180`、`pages/timetable/day/DayViewPage.kt:926`、`pages/timetable/month/MonthViewPage.kt`、`pages/settings/MaterialSheetBody.kt:224`、`pages/settings/WallpaperSheetBody.kt:399` | 页面 / 内容分页用 Compose `HorizontalPager`：周 ↔ 日切换、月历按月或按周翻页、材质与壁纸预览翻页；只负责页切换与当前页，翻页用 pager 自带动画 | 官方 0.9.5 无公共分页容器：`utils/PagerGestureUtils.kt` 只提供 `HorizontalPager` 的嵌套滚动接管（`:125` 注释明写「Use as HorizontalPager's pageNestedScrollConnection」），容器本身仍是 Compose foundation。同类已有两条登记：`HomeWidgetPreviewCarousel`（2026-10-31）、`UserGuidePage`（2026-11-14） | 5 个页面：周/日视图、月视图、材质弹层、壁纸弹层；不涉及路由转场 | 本会话 | 用户 2026-12-18 指示「继续做」 | 官方出分页容器时统一迁移 |
| EX-18 | 2026-12-18 | B | `pages/import/warehouse/WarehouseCourseImportPage.kt:166-183`（官方 `SearchBar` 的 `trailingIcon`） | **覆盖官方默认清空键**：动画逐字复用官方默认 `CapturedAnimatedVisibility + fadeIn/fadeOut`，只换成 ≥44dp 触区、可本地化朗读、无涟漪 | 官方默认触区不足 44dp、朗读写死英文 `Search Cleanup`、带涟漪（miuix-ui 0.9.5-rc04 sources `commonMain/top/yukonga/miuix/kmp/basic/SearchBar.kt:280-293`；触区/朗读/涟漪写死在 `:287-292`）；`SearchBar` 只把 `trailingIcon` 整体开放（`:169`，调用在 `:277-278`）。与 2026-11-14 已登记的三处同一族 | 仅该页搜索栏清空键；不影响列表、路由、主题 | 本会话 | 用户 2026-12-18 指示「继续做」 | 同族五处一并回收，等上游默认键支持 ≥44dp 触区 + 可传无障碍文案 |
| EX-19 | 2026-12-18 | B | `pages/weather/WeatherCityPickerPage.kt:452-474`（官方 `SearchBar` 的 `trailingIcon`） | **覆盖官方默认清空键**：动画逐字复用官方默认 `CapturedAnimatedVisibility + fadeIn/fadeOut`，只换成 ≥44dp 触区、可本地化朗读、无涟漪 | 官方默认触区不足 44dp、朗读写死英文 `Search Cleanup`、带涟漪（miuix-ui 0.9.5-rc04 sources `commonMain/top/yukonga/miuix/kmp/basic/SearchBar.kt:280-293`；触区/朗读/涟漪写死在 `:287-292`）；`SearchBar` 只把 `trailingIcon` 整体开放（`:169`，调用在 `:277-278`）。与 2026-11-14 已登记的三处同一族 | 仅该页搜索栏清空键；不影响列表、路由、主题 | 本会话 | 用户 2026-12-18 指示「继续做」 | 同族五处一并回收，等上游默认键支持 ≥44dp 触区 + 可传无障碍文案 |
| EX-20 | 2026-12-18 | B | `pages/statistics/charts/ChartPrimitives.kt:159` / `:290` / `:352` / `:403`、`pages/statistics/charts/CourseRankingCard.kt:293`、`pages/statistics/charts/StatsInfoCards.kt:247`、`pages/statistics/charts/StatisticsExportCards.kt:81`、`pages/statistics/StatisticsShareImageRender.kt:172`、`pages/statistics/StatisticsShareIntent.kt:454` | 统计图表的 `Canvas` 自绘：柱 / 环 / 折线 / 排名、分享长图与导出卡片；只画数据，不接管点击与滚动 | 0.9.5 sources 无图表组件：`Chart` / `Plot` / `Graph` / `Diagram` 词边界 **0 命中**，`miuix-ui` 没有数据可视化件；图表几何与 Dart 统计页逐像素对齐，不属于设置行 / 列表控件 | 统计页、分享长图、导出卡片；不涉及其它页面 | 本会话 | 用户 2026-12-18 指示「继续做」 | 官方出图表组件时迁移 |
| EX-21 | 2026-12-18 | B | `pages/transfer/QrMatrixCanvas.kt:38` | 二维码矩阵用 `Canvas` 逐模块绘制 | 0.9.5 sources 无二维码 / 条形码组件：`qrcode` / `QrCode` / `barcode` **0 命中** | 仅局域网传输 / 取件码的二维码；不影响其它页面 | 本会话 | 用户 2026-12-18 指示「继续做」 | 官方出二维码组件时迁移 |
| EX-22 | 2026-12-18 | A | `android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/timetable/TimetableWeekdayHeader.kt:314`（`TimetableWeekdayHeader` / `WeekdayRow` / `WeekdayCell`）、`pages/timetable/TimetableWeekGrid.kt`（`TimetableWeekGrid`） | 周视图星期栏、周网格的**自绘布局与绘制**：格子、分隔线、当前周高亮都按实测尺寸画（设置页旧 `SettingsWeekPreview.kt` 已删除，改为真组件挖洞预览，见 `SettingsPreviewCutoutGuardTest`，不在本例外内） | 0.9.5 sources 无课表网格 / 星期栏组件；旧选型白名单（`docs/plans/2026-10-26-compose-miuix-components.md` §「必须自绘」②）已认定课表网格必须自绘，本行把它迁入登记表 | 首页周视图；不涉及设置页预览（已改真组件）与月视图（另一行） | 本会话 | 用户 2026-12-18 指示「继续做」 | 随课表网格整体迁移时处理 |
| EX-23 | 2026-12-18 | A | `pages/timetable/month/MonthGrid.kt`（`MonthGrid` / `MonthWeekRow`）、`MonthDayCell.kt`（`MonthDayCell`） | 月历网格和日期格展示周次、日期和安排标记 | 0.9.5 无日历 / 月历网格组件 | 仅月视图页的日历网格 | 本会话 | 用户 2026-12-18 指示「继续做」 | 官方出日历网格时迁移 |
| EX-24 | 2026-12-18 | C | `pages/timetable/month/MonthDayAgenda.kt`（「加课」胶囊） | 月视图加课按钮的 1dp 描边胶囊。2026-12-30 今天按钮已改用与更多相同的玻璃球 | 官方 TextButton 的默认轮廓和反馈会改变描边胶囊的观感 | 仅月视图加课按钮 | 本会话 | 用户 2026-12-18 指示「继续做」 | 官方出小尺寸描边胶囊时迁移 |
| EX-25 | 2026-12-18 | C | `pages/live/DisplaySettingsPage.kt:1004-1075`（`StagePreviewFab`） | 上课前/课中显示页底部的**玻璃浮钮**：`QingyuGlassSurface`（液态玻璃）+ `dropShadow`（10dp）+ 48dp 触区 + 文案；不入场动画、不模拟按压反馈 | 官方 `GlassFloatingActionButton` 固定正方形/圆形（`glass/GlassFloatingActionButton.kt:79-90`，`GlassButtonSurface` 内 `.size(size)` 锁死宽高），官方 `basic/FloatingActionButton` 只有实心色 + elevation；本钮是带文案的宽胶囊，放不进正方形（同 `BackToTodayFab` 行） | 仅显示设置页底部动作钮；不影响其它 FAB | 本会话 | 用户 2026-12-18 指示「继续做」 | 官方 `GlassFloatingActionButton` 支持非正方形尺寸后迁移 |
| EX-26 | 2026-12-18 | B | `components/QingyuColorChips.kt:249`、`pages/sync/CoupleTimetableSettingsPage.kt:459` | 两处 `Modifier.shadow` 投影：颜色色块、情侣课表设置卡；只画静态 elevation 阴影，不写模糊 / 圆角 / 折射 | 官方 `Card` 无 elevation / shadow 参数（2026-10-31 行实证：`basic/Card.kt` 的 `BasicCard` 只画 `squircleSurface`）；`Modifier.shadow` 是平台 elevation，唯一能贴近 Dart 柔和投影的做法（同 2026-10-31 轮播行、2026-11-04 预览卡行） | 外观编辑页色块、情侣页卡片；不涉及页面壳 | 本会话 | 用户 2026-12-18 指示「继续做」 | 官方 Card 暴露 elevation/shadow 时迁移 |
| EX-27 | 2026-12-18 | C | `pages/timetable/TimetableTopBar.kt:216-256`（`HomeTopBarActionBall` / `HomeTopBarActionBallChrome`） | 首页右上角**菜单球**：自绘圆形玻璃钮（`QingyuGlassSurface` 液态玻璃）+ `Modifier.shadow`（2dp）+ `clickable`，内部放官方图标 | 官方 `IconButton` 会在球的圆形玻璃外再叠一层 squircle 圆底，真机成「双圈」（KDoc `:216-222`，2026-11-08 用户实报）；官方 `GlassIconButton` 的材质与按压反馈是官方玻璃，无法沿用本项目已批准的液态 lens / vibrancy 材质 | 仅首页顶栏右侧菜单球；不影响菜单弹出、顶栏其它动作与其它页面 | 本会话 | 用户 2026-12-18 指示「继续做」 | 官方玻璃钮支持自定义材质且不叠双圈时迁移 |
| EX-28 | 2026-12-18 | B | `android/app/src/composeP1/kotlin/com/mutx163/qingyu/components/AppSnackbar.kt`（`AppSnackbarHost` 的 `content` 槽 → `AppToastCapsule`） | 轻提示**胶囊外观**：贴内容（`IntrinsicSize.Max`）、圆角 16、正文居中、动作是右侧纯文字，宽度上限屏宽 × 0.78 | 官方 0.9.5 `Snackbar` 只有**满宽横条 + 左对齐正文 + 填充式动作胶囊**，且没有宽度 / 对齐参数：`Snackbar.kt:422-435` 的 `Row(defaultMinSize(48.dp))` 里 `Text(weight(1f))` 会吃满可用宽度，签名也没有 `textAlign` / `maxWidth`。官方公开的 `SnackbarHost(content = ...)` 槽本来就是给「换外观」用的，队列 / `SnackbarDuration` 计时 / 滑走 / `AnimatedVisibility` 进场 / `liveRegion` 播报仍全在官方宿主里，只换内容 | 全站轻提示（112 处系统 Toast + 9 处自绘胶囊收口后的唯一出口）；不影响页面布局 | 未注明 | 用户 2026-12-18 明确要求「用官方组件，但是视觉能不能做到原来的样子」 | 官方 `Snackbar` 暴露宽度 / 对齐参数时迁回官方 `Snackbar` |
| EX-29 | 2026-12-30 | A | `pages/statistics/StatisticsMedal.kt`、`AchievementMedalViewer.kt`、`MedalPose.kt`、`MedalMesh.kt`、`MedalTexture.kt` | 墙面使用同源缩略图，查看器按需加载单枚 OpenGL ES 网格。12 枚主题轮廓、金属浮雕、有厚度的侧边和背面浅刻。查看器支持弧线展开、原位收回、慢转、按住暂停、双轴拖动、切换、翻面与复位，触摸按可见轮廓和镂空判定 | 0.9.5-rc06 的 Badge 只标状态，PressFeedback 只做按压倾斜，无法组合出有厚度的双面异形、连续旋转及对应触摸判定 | 仅课程统计勋章墙和居中查看器。容器与按钮用 miuix `PopupLayout`、`IconButton`，返回用 AndroidX `BackHandler` | 本会话 | 用户 2026-12-30「每一个硬币上面的元素能不能加上我们的软件 logo？」及「轻屿课表 logo 展示的不是很好，你看看怎么样展示比较好，更有美观精致感，然后勋章可以不是圆的，你可以做各种形状，自由发挥，但是要精致，好看，美观」。最终确认「按去掉 Logo、背面浅刻名字这版落地」。2026-12-31 确认「就用这个模型，开始接入软件，保持高性能，高精度」 | 官方提供立体勋章与旋转查看组件后替换 |
| EX-30 | 2026-12-31 | A | `android/app/src/main/kotlin/com/mutx163/qingyu/pages/NavigationBackAnimation.kt`、`android/app/src/main/kotlin/com/mutx163/qingyu/pages/PagesShellActivity.kt`（`navEffects`） | 返回动画档位（Miuix 默认 / 无动画 / 缩放 + 退出方向）与手工构造的 `NavDisplayEffects`（圆角裁切模式、缩放档主题底色），对齐 XMillet 的返回动效 | 0.9.5-rc06 的 `NavTransitions.MiuixDefault` 与 `NavDisplayEffects.Default` 只提供固定预设，没有缩放退场、退出方向和无动画档位，也没有公开参数在默认对象上切换圆角裁切模式与底色；系统预测返回仍走 `miuix-nav` 的 `NavDisplay` | 仅 `PagesShellActivity` 页面栈转场和设置「返回与动效」分组 | 本会话 | 用户 2026-12-31 对本版待办清单第 4 项（自研返回动画是否随本次发布）指示「可以，全部都做一下」 | 官方提供可配置返回动画档位与 `NavDisplayEffects` 预设后迁移 |
| EX-31 | 2027-01-02 | B | `components/QingyuGroupedCardItems.kt`、`pages/settings/SettingsPageRenderers.kt`、`pages/about/OpenSourceLicensesPage.kt` | 直接采用官方示例 `GroupedCardItems.kt` 的条件行显隐、按行惰性分段、首尾 squircle 与接缝补绘配方；仅接入项目圆角、主题和边距 | rc08 没有独立发布的分段分组组件，官方示例在应用层组合 `CapturedAnimatedVisibility`、`squircleSurface` 与 `LazyListScope.items`；来源为 v0.9.5-rc08 / `14a5fe7c8f897f65f3041bc3348b19a1b7fc89cd`，属于官方直接用法 | 通用设置、底栏附加选项的条件行；开源许可长列表。短静态组保留原卡片 | 本会话 | 用户 2027-01-02 明确要求将七项官方示例借鉴全部实施 | 官方发布同等分组组件时直接迁入；升级时核对示例显隐、圆角与接缝处理 |
| EX-32 | 2027-01-02 | B | `pages/guide/MoreFeaturesPage.kt`、`pages/guide/MoreFeaturesSearchOverlay.kt` | 采用 rc08 `SuperSearchBar.SearchPager` / `SearchStatus` 的搜索四态、顶部位置与背景显隐配方，输入、取消与系统返回交给官方 `SearchBar` / `InputField`，结果槽使用官方 demo 的 `CapturedAnimatedVisibility` 退出快照 | 官方发布组件提供搜索栏，示例在应用层组合入口位置和搜索状态；仅适配现有功能分组、关键词高亮与导航，不新增通用动画系统 | 全部功能页的搜索展开、取消与直接搜索入口；保留过滤和功能导航 | 本会话 | 用户 2027-01-02 明确要求将七项官方示例借鉴全部实施 | 升级时核对同版本搜索示例与组件的焦点、返回和动画完成行为 |

**已关闭例外（不计入生效条数）**：

| 编号 | 登记日期 | 关闭日期 | 位置（已删除） | 原自研内容 | 关闭原因与证据 |
|---|---|---|---|---|---|
| EX-C01 | 2026-11-03 | 2026-12-04 | `components/glass/GlassOverlayDialog.kt`、`components/glass/QingyuDialogGlass.kt`（文件已删除） | 弹窗表面玻璃封装（官方 `OverlayDialog` + `miuix-blur` 组合，原试点唯一调用点为加课页删除确认） | 2026-12-04 升级 miuix 0.9.5-rc04 后改用官方玻璃/材质组件，试点封装文件已删除；见 `.agents/notes/implemented/architecture/2026-11-03-dialog-glass-pilot.md` |

## 2026-11-01 例外复核记录（只记录，不是审批）

> 历史记录（2026-11-01，后续状态以顶部登记表为准；未登记项已于 2026-12-18 全部整改/并入登记）。

**口径**：本节列出的未登记项**没有**用户审批，不算例外登记；处理方式只能是「改用官方件 / 补审批 / 明确记为已知差异」。登记表只收用户点头的条目。

**复核方法（可复现，每次升级 miuix 都必须重跑并更新全表证据版本）**：

```bash
# 1. 解包当前依赖版本的 sources（当前 0.9.5-rc04；2026-11-01 首次复核为 0.9.4）
MIUIX_VERSION=0.9.5-rc04
find ~/.gradle/caches/modules-2/files-2.1/top.yukonga.miuix.kmp -path "*${MIUIX_VERSION}*" -name '*-sources.jar'
# 2. 逐个解包后搜候选能力
grep -rn "transformable\|detectTransformGestures\|rememberTransformableState" --include='*.kt' .
grep -rnE "Reorder|reorderable" --include='*.kt' .
grep -rnE "\b(Chart|Plot|Graph|Diagram)\b" --include='*.kt' .
grep -rniE "qrcode|barcode" --include='*.kt' .
grep -rnE "fun (Image|AsyncImage|NetworkImage|BitmapImage)\(" --include='*.kt' .
# 3. 官方 demo 同口径再搜一遍
grep -rniE "transformable|crop|pinch|zoom" docs/reference/miuix-demo --include='*.kt'
# 4. 登记表自检
python scripts/verify-miuix-exception-registry.py
```

**已登记行复核**：2026-10-31 轮播行仍然成立（无轮播容器、`Card` 无 elevation/shadow、引用的 `MaterialSheetBody.kt:224` 仍是 `HorizontalPager`）。没有需要撤回的旧登记。

**未登记清单（自研且 0.9.4 无对应物，按规则 4 应补审批）**：

| # | 位置 | 自研内容 | 0.9.4 核对结论 | 建议 |
|---|---|---|---|---|
| 1 | `pages/timetable/month/MonthPanelDragArea.kt:81-90`、`MonthGridHandle.kt:72-84`、`MonthViewPage.kt:97` / `:206-210` | 日历/议程两段式面板的纵向拖拽 + 松手吸附（`pointerInput` + `Animatable`） | 无折叠面板组件；`OverlayBottomSheet` 是浮层，`PullToRefresh` 是刷新，`Snackbar` 内部的 `anchoredDraggable` 不是公共组件 | 补审批或改官方方案（2026-12-18 已按原样登记，见上表） |
| 2 | `pages/settings/DockMenuEditors.kt:524-544` | 底栏 / 八宫格「已启用」长按拖动排序（`detectDragGesturesAfterLongPress` + `graphicsLayer`） | 无 reorderable list / 拖动排序组件（`Reorder` 0 命中） | 补审批或改官方方案（2026-12-18 已按原样登记，见上表） |
| 3 | `pages/statistics/charts/*.kt`、`pages/statistics/CourseStatisticsPage.kt:441` / `:772` / `:915` | 统计图表 `Canvas` 自绘（柱 / 环 / 折线 / 排名等） | 无 chart / plot / graph 组件（词边界搜 0 命中） | 补审批（图表属数据可视化，不是设置行）；2026-12-18 已登记 |
| 4 | `pages/transfer/QrMatrixCanvas.kt:38` | 二维码矩阵 `Canvas` 绘制 | 无 QR / barcode 组件（0 命中） | 补审批或记为已知差异；2026-12-18 已登记 |
| 5 | `pages/guide/UserGuidePage.kt:145`、`pages/timetable/TimetableWeekPage.kt:207`、`pages/timetable/day/DayViewPage.kt:331`、`pages/settings/MaterialSheetBody.kt:224`、`pages/settings/WallpaperSheetBody.kt:346` | 页面 / 内容分页用 Compose `HorizontalPager` | 无分页容器；`PagerGestureUtils.kt` 只接管 `HorizontalPager` 手势 | 2026-12-18 已登记：`UserGuidePage` 为 `EX-07`，其余 5 处分页为 `EX-17`，`HomeWidgetPreviewCarousel` 为 `EX-01` |
| 6 | `pages/timetable/TimetableWeekdayHeader.kt:314`、`pages/timetable/TimetableWeekGrid.kt` | 星期栏 / 周网格自绘 | 无课表网格组件 | 旧选型白名单（`docs/plans/2026-10-26-compose-miuix-components.md` §「必须自绘」②）有依据；**绘制** 2026-12-18 已迁入上表 `EX-22`，周网格**长按拖选手势**为 `EX-15`；设置页旧 `SettingsWeekPreview.kt` 已删除，改为真组件挖洞预览 |

**待核清单（可能可直接换官方件，优先整改而不是登记）**：

| # | 位置 | 现状 | 官方可替代 |
|---|---|---|---|
| 1 | `pages/timetable/TimetableProfilesPage.kt:291-301` | **已整改**（2026-12-04）：自绘 Toast 浮层换成官方 `SnackbarHost` + `snackbarHostState.showSnackbar` | `basic/Snackbar.kt`（已接入） |
| 2 | `pages/timetable/day/DayViewCourseCard.kt:96-105`、`DayViewScheduleCard.kt:76-85` | **已整改**（2026-12-04）：卡片内进度改共享 `QingyuLoadingProgressBar`（官方 `LinearProgressIndicator`） | `basic/ProgressIndicator.kt`（已接入） |
| 3 | `pages/guide/HyperosShowcasePage.kt:499-502`、`pages/settings/AppearanceEditorChrome.kt:410-416` | 展示册手风琴 **2026-11-14 已登记**；加载罩 **2026-12-18 已登记**（只登记罩体，`AnimatedVisibility` 与官方 `SearchBar` / `Tooltip` 同款原语，不另计） | 无展开/收起组件，按例外登记 |

> 已移除：`pages/course/CourseOverviewPage.kt` 排序弹层（2026-11-03 换成官方 `WindowListPopup` + `ListPopupColumn` + `DropdownImpl`，常驻组合 + `show` 驱动）。

**判为非例外（已核实，不登记）**：

- `pages/shell/GlassDockNavigationBar.kt:141` + `components/liquid/*`：`lens` / `vibrancy` / `innerShadow` / `CombinedBackdrop` / `DampedDragAnimation` / `InteractiveHighlight` 六个件在 0.9.4 发布物里 **0 命中**，但整段来自官方 demo（`docs/reference/miuix-demo/example/shared/src/commonMain/kotlin/component/`，Apache-2.0），按硬规则 1 的「官方 demo 直接用法」判为不构成自研例外。风险：0.9.x 升级时 demo 与发布物可能继续分叉，升级时要重验。
- `pages/settings/AppearanceEditorScreen.kt` 的 `consumeAllPointerEvents`：命中测试兜底，不产生可见 UI / 动画，不属于本标准管的自研 UI。
- `pages/live/DisplaySettingsPage.kt` 展开详情行首的 `MiuixIcons.Sort`：miuix 官方图标集直接用法，属「官方扩展点非自研」，**不并入**上方 2026-11-10 的拖拽排序例外行——那一行登记的是手势层，图标本身不是自研。
- `pages/shell/HomeWallpaperBackdrop.kt` 的壁纸 `drawRect`：miuix 无 `Image` 组件，属位图渲染而不是组件替代；本次登记行的「无 Image 组件」已把这条事实写死。

**旧选型白名单的过期项**（`docs/plans/2026-10-26-compose-miuix-components.md` §「必须自绘」，写于本标准之前）：

| 旧条目 | 现状 | 处理 |
|---|---|---|
| ① 日期 / 日历 / 时间选择器 | **部分过期**：时间选择器已用官方 `NumberPicker` 两列（`composeP1/.../SettingsHost.kt:797-840`）；日期选择器已用三列官方 `NumberPicker`（`SettingsSemesterHost.kt:219-282`）；只有月历层仍无官方对应物（未实现，`SettingsSemesterHost.kt:75-76` 已注明需另行拍板） | 把「时间选择器」从必须自绘里删掉；「月历层」若要 1:1 再单独立项审批 |
| ② 课表网格 / 周视图 | 仍成立（`TimetableWeekGrid` 自绘；设置页旧 `SettingsWeekPreview.kt` 已删除，改为真组件挖洞预览） | 迁入本表 `EX-22` / `EX-15` |
| ③ 中间凸起 notched 导航 | **已不使用**：`grep notch` 只命中外观编辑页的转场预览，不是底栏 | 旧条目可删或标「未采用」 |
| ④ 骨架屏 shimmer | **已不使用**：`composeP1` 里 `shimmer` 0 命中（搜到的「骨架」都是页面骨架） | 旧条目可删或标「未采用」 |
| ⑤ 滚动顶栏实时模糊 | **已过期**：`components/QingyuPageScaffold.kt:82-98` 已按官方 demo 接线 `layerBackdrop` + `textureBlur`，属官方 `miuix-blur` 能力 + 自行接线，不是「必须自绘」 | 从必须自绘里删掉 |

## 2026-12-18 复核（B 类并入登记）

本轮把「自研控件 / 手势 / 动画（未登记）」的 6 项全部处理完，结论基于 miuix **0.9.5-rc04** 的 sources（`miuix-ui` / `miuix-glass` / `miuix-material`）：

| B 项 | 处理 | 依据 |
|---|---|---|
| 首页「今」浮钮玻璃胶囊 + 出入场 | **登记**（见上表 2026-12-18） | 官方 `GlassFloatingActionButton` 固定正方形/圆形（`GlassButtonSurface` 内 `.size(size)`），官方 `basic/FloatingActionButton` 只有实心色 + elevation，均放不下单字胶囊 |
| 月视图两段式面板拖拽 + 吸附 | **登记** | 无页内折叠面板；`GlassBottomSheet` 是模态浮层，`anchoredDraggable` 仅 `Snackbar` 内部 |
| 底栏 / 八宫格拖动排序 | **登记** | `Reorder` / `reorderable` / `sortable` / `detectDragGesturesAfterLongPress` 在 0.9.5 sources 均无公共件 |
| 周视图空档长按拖选 | **登记**（`EX-15`，仅手势；网格绘制同日已按旧白名单②迁入 `EX-22`） | 无课表网格 / 区间选择组件 |
| 外观编辑页全屏加载罩 | **登记** | 无通用遮罩；`Scrim` 只服务 `GlassBottomSheet` |
| 行透明度 / 壁纸位图淡入 | **判为非例外**（见下） | 值动画，不替代 miuix 组件；官方自己 60 处用 `animateFloatAsState`（如 `GlassFloatingActionButton.kt:89`） |

**判为非例外（2026-12-18 补充，不登记）**：

- `pages/transfer/PickupCodesPage.kt:149` 的行透明度、`pages/shell/HomeWallpaperBackdrop.kt:196` 的位图淡入：都是 `animateFloatAsState` 驱动的**值动画**（alpha / 位图交叉淡化），不替代任何 miuix 组件；官方 miuix 自身在 0.9.5-rc04 sources 的 60 处使用同一原语，属「同款 Compose 值动画」，不占登记表。
- `BackToTodayFab.kt:118-132` 的 `fadeIn` / `scaleIn`：与官方 `SearchBar` / `Tooltip` 的显隐同一套原语；该行登记的例外是**胶囊形态与玻璃材质**，不是动画原语。

**C 类同日并入登记（2026-12-18）**：分页容器 5 处、搜索栏清空键覆盖 2 处、统计图表 7 个文件、二维码 1 处、周/月网格绘制、月视图药丸 / 加课 / 日历卡投影、显示设置页浮钮、两处阴影、首页顶栏菜单球。登记行见上表 `EX-12`…`EX-28`。

## 当前落地状态（2026-10-28，已落地）

- Compose 页面壳 `PagesShellActivity` 已接入 **miuix-nav 的 `NavDisplay`**：底部四槽与页面层
  都放进返回栈（`ShellRoute = Dock(itemId) | Page(id) | ZoomPage(id)`），转场统一用
  `NavTransitions.MiuixDefault` + `NavDisplayEffects.Default` —— **没有一行自研动画**。
  2026-11-01 补：外观编辑页走 `ZoomPage`，用官方 `NavTransitions.None`（瞬时切换）把
  位移让给页面自己的缩放入场（Dart `HomeMenuEntry.zoomTransition` 同口径）——
  仍然是官方预设 + 官方按路由 `entry(transition = …)`，**不需要登记例外**。
  玻璃坞也由壳层搬进了栈底条目（`pages/shell/HomeGlassDock.kt`），与首页同属一棵子树。
- 因 `miuix-nav` 0.9.4 是 Java21 字节码且 `entry<T>` 为 `inline`，`:app` 已整体迁到 JVM21：
  - 根 `android/build.gradle`：`subprojects` 里 `:app` → `JVM_21`，其余子项目仍 `JVM_17`。
  - `android/app/build.gradle`：`compileOptions` 21 + `miuix-nav` 依赖。
  - `android/gradle/gradle-daemon-jvm.properties`：`toolchainVersion=21`。
  - `.github/workflows/*.yml`：`setup-java` 的 `java-version` 17 → 21。
  - 本机：`~/.gradle/gradle.properties` 的 `org.gradle.java.home` 指向已装的 Temurin JDK 21。
- 验证：`L1 :app:compileComposeUiDebugKotlin` 绿、`L2 :app:testComposeUiDebugUnitTest` 绿（均在 JDK21）。
  真机观感（L4）待用户核对。
- 迁移的坑与结论见 `.agents/notes/proposed/architecture/2026-10-28-compose-shell-page-transition-miuix-nav.md`。

