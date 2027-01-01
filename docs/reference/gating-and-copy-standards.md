# 门禁与文案口径（可验证事实清单）

> 本文只记录**能从代码/脚本现场验证的事实**：路径、命令、带日期的数值、判定位置。
> 文案规范见 [界面文案规范](copy-style.md)；流程偏好与团队习惯在本地 `AGENTS.md`。
> 所有数字与断言均标注实测日期与复核命令；与代码不一致时以代码为准，并回来改本文。
>
> 2026-12-22 校准：更新文案缺口、当前版本和本地检查入口；其余标注 2026-11-12/13 的数字仍是历史快照。

## 1. 现行自动文案门禁：两套棘轮

### 1.1 文案缺口棘轮（未翻译 / 非中文语种混入中文）

| 项 | 值 |
|---|---|
| 脚本 | `scripts/i18n-copy-gap.py` |
| 基线 | `android/app/src/test/kotlin/com/mutx163/qingyu/i18n/copy-gap-baseline.txt` |
| JVM 入口 | `pages/crossguard/CrossDomainGateGuardTest.kt` 调用脚本检查；`i18n/CjkLiteralGateTest.kt` 直接调用脚本验证失败样本 |
| 复核命令 | `python scripts/i18n-copy-gap.py`（打印统计）/ `--check`（对基线）/ `--write`（重写基线）/ `--probe`（判据自检） |
| 2026-12-22 实测 | `1217 → 2` 条记录，规则 v1 / 白名单 v1 不变；仅保留 en/ko 的 `spreadsheetStep1Subtitle`，两者都引用真实 CSV 中文列名；`--check` 通过 |

棘轮语义（脚本 `--write` 段自述）：**只降不升** —— 任何新增缺口都会被拒绝写入，一个字节都不动并非零退出。

文案缺口基线允许清零。跨域入口检查脚本、六份 ARB 与基线存在，核对规则版本头后运行脚本；不再维护 Kotlin 扫描镜像或固定文案数量下限。

### 1.2 CJK 字面量棘轮（渲染层中文硬编码）

| 项 | 值 |
|---|---|
| 脚本 | `scripts/i18n-cjk-baseline.py` |
| 基线 | `cjk-literal-baseline.txt`（composeP1 源集）、`cjk-literal-baseline-main.txt`（main 源集），同在 `android/app/src/test/kotlin/com/mutx163/qingyu/i18n/` |
| JVM 入口 | `pages/crossguard/CrossDomainGateGuardTest.kt` 调用脚本检查；`i18n/CjkLiteralGateTest.kt` 直接调用脚本验证失败样本 |
| 复核命令 | `python scripts/i18n-cjk-baseline.py --check` |
| 2026-12-22 实测 | 2 个源集 / 中文字面量 1867 条，未发现新增、上调或未下调，exit 0；这些计数包含已登记的兼容常量，不等于 1867 个待修功能 |

`@Preview` 豁免口径（脚本 `:69-71` 自述）：`@Preview` 必须出现在**行首（允许前导空白）**才算；KDoc 里的 ` * @Preview`、`// @Preview`、字符串里的 `"@Preview"` 都不算。这比旧守卫的全文 `indexOf` 更窄，是刻意的。

## 2. 两条棘轮接在哪里

`CrossDomainGateGuardTest`（包 `com.mutx163.qingyu.pages.crossguard`，文件 `android/app/src/test/kotlin/com/mutx163/qingyu/pages/crossguard/CrossDomainGateGuardTest.kt`）在一次测试里跑**三类判据 + 一组哨兵**：

1. 样式：`scripts/compose-style-lint.ps1`，`-Domain all` 必须绿（`:193-199`）；
2. i18n：`scripts/i18n-cjk-baseline.py --check` 必须绿（`:221-224`）；
3. 文案缺口：`scripts/i18n-copy-gap.py --check` 必须绿，含基线路径检查（`:270-275`）；
4. 哨兵：仓库根与三个入口三份基线必须都在，版本常量被改名/基线缺版本行/两边版本号不一致时必须红（`:127`、`:413-454`）。

**执行入口的事实边界**：
- 设计意图写在该类 KDoc 里：在 `-Module pages/crossguard` 里调用既有入口，让 L0 一条命令同时判样式、i18n 与文案缺口（`:37-38`）；
- 可直接执行 `pwsh -File scripts/test-kotlin-module.ps1 -Module pages/crossguard`；是否进入自动巡检要另查巡检清单，不能写成只有全量单测能跑。
- `pwsh -File scripts/test-kotlin-module.ps1 -TestDir i18n` 直接执行 Kotlin 棘轮；2026-12-22 本地 17 例通过。
- 唯一引用 `pages/crossguard` 的**入口文件**是 `.githooks/pre-commit:77` 与 `.githooks/README.md:24`，但它用 `sed`/`grep` 读 `CanaryFileGuardTest.kt` 里的 `PROBE_WHITELIST` 白名单，**不执行任何 crossguard 测试**。

## 3. 文案宽度 11/17：没有全站级门禁，但设置族有逐行门禁

事实拆成两句，别混：

- **没有全站 / ARB 级宽度门禁**：没有任何脚本按 11/17 扫六语 ARB 全文或 settings 之外的页面；
- **设置族的行控件有逐行门禁**：`android/app/src/test/kotlin/com/mutx163/qingyu/pages/settings/SettingsCopyWidthTest.kt`
  - `:57-66`「所有行标题不超过十一」：`CopyWidthMirror.of(title) > TITLE_MAX_WIDTH` 即红；
  - `:67-78`「所有行说明不超过十七」：同口径看 `subtitle`；
  - `:90-95` 防空转：行控件总数 `count >= 40`，否则「零违规=绿」会骗人；
  - 常量：`TITLE_MAX_WIDTH = 11.0` / `SUBTITLE_MAX_WIDTH = 17.0`（`SettingsSpecTestSupport.kt:152-153`）。
  - 结论：**`pages/settings` 域跑 L0 时，超宽会真的红**。

逐字核对过的排除项：`scripts/typecheck-compose.ps1:245-248` 里的 `17` 全是 Maven 版本号（写法是 `v = "17.3.0"` / `v = "17.0.0"`，不是宽度）；**`11` 在该脚本里没有找到，无法核实**。

- 口径正文在 [界面文案规范](copy-style.md)（标题 ≤11、说明 ≤17、渲染宽度算法：汉字 1 / 全角标点 1 / 半角 0.55 / 占位符整体 3），随仓库维护；本地 `AGENTS.md` 只保留摘要。
- Kotlin 侧 `CopyWidthMirror`（`SettingsSpecTestSupport.kt:138`）是**测试镜像**，规范定义在上述文档。

## 4. 已删除的 Dart 时代判据

| 路径 | 状态（2026-11-12 实测） |
|---|---|
| `tool/copy_style_rules.dart` | 不存在（`Test-Path` = False）；`tool/` 下已无任何 `.dart` |
| `test/architecture/copy_style_guard_test.dart` | 不存在 |

它们随去 Flutter 化 P4-C 删除。历史上引用过它们的位置已改为指向 `AGENTS.md` 文案段（`SettingsSpecTestSupport.kt`、`SettingsCopyWidthTest.kt`）；现行完整口径已迁至 [界面文案规范](copy-style.md)，本地规则保留摘要。

## 5. 发版工具链（可验证事实，2026-11-13 实读/实跑）

**版本源**：`android/version.properties`（`versionName` / `versionCodeBase`）。2026-12-22 实读值：`versionName=3.1.1-0`、`versionCodeBase=152`。`android/app/build.gradle` 在基础代码上加 100000，得到 100152；`versionName` 可被 `OVERRIDE_VERSION_NAME` 覆盖。

**三条发版前命令**（均在仓库根执行，均为本机实跑过的命令形态）：

```bash
bash tool/verify_release_version.sh prerelease   # 正式版用 release
bash tool/release_preflight.sh                   # 要 0 FAIL；WARN 逐条看
python tool/check_release_highlights.py          # Windows 用 python；python3 是商店空壳
```

**tag 换算**唯一实现位置 `.github/workflows/android-build.yml:85` 的 `sed -E 's/-0$//; s/-([0-9]+)$/.\1/'`；`tool/check_release_highlights.py:36-47` 与 `tool/release_preflight.sh` 有同口径副本，边界不完全一致（py 对 `-beta` 这类非数字后缀会拼成 `vA.B.C.beta`）。

**notes 镜像**：`docs/releases/v*.md` 改动必须同笔同步 `android/app/src/main/assets/docs/releases/`（逐字节），由 `FlutterAssetsDecouplingGuardTest` 守；三份 `3.0.0-1-*` 内部文档故意不进镜像。

**判据与流程正文**在 `docs/RELEASE.md`（第四节版本与 tag 规则、第六节前置检查、第七节步骤、第八节 post-tag 验证、第十二节 Tag recovery）。

**2026-12-22 只读核实**：`gh release view v3.1.1` 确认预发布 APK 已上传；GitHub CI run `51004342763` 成功，运行在 `3d3a22bd1`，不覆盖本批未推送改动。三份 YAML 和 19 个不同 Shell 脚本块通过解析/语法检查。CNB 镜像构建、缺少 PowerShell 时的安装分支和真机路径仍未验。

## 6. 技能参考文档的位置（注意：不入库）

`mikcb-release` 技能的参考文档在 `.agents/skills/mikcb-release/`，且 **`.agents/` 被 `.gitignore` 忽略**（见 §4 的同类问题）：新克隆拿不到它们。

因此**以仓库内文档为准**：本文 + `docs/RELEASE.md`。技能文档只是本机助手，口径与本文冲突时以本文与代码为准，并回来改本文。

## 7. 其他相关

- 样式门禁细则：`docs/reference/compose-page-style-rules.md`。
