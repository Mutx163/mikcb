# 贡献指南

感谢考虑为轻屿课表（mikcb）贡献代码、文档或教务适配。

## 开始之前

1. 阅读 [README.md](./README.md) 了解项目定位
2. 阅读 [LICENSE](./LICENSE)（GPL-3.0-or-later）——贡献的代码将按相同协议分发
3. 行为准则见 [CODE_OF_CONDUCT.md](./CODE_OF_CONDUCT.md)
4. 安全问题见 [SECURITY.md](./SECURITY.md)，**不要**在公开 Issue 中报告漏洞

## 命名说明

| 名称 | 含义 |
|------|------|
| GitHub 仓库 `mikcb` | 对外仓库名 |
| Android 包名 `com.mutx163.qingyu` | 应用 ID |
| 产品名「轻屿课表」 | 用户可见名称 |

## 开发环境

工具链版本以 `android/gradle/wrapper`、`android/settings.gradle` 与 `android/app/build.gradle` 为准：
Gradle **9.8.2**、AGP **9.4.1**、Kotlin **2.4.21**、JDK **21**、compileSdk **37** / targetSdk **36** / minSdk **33**。

```powershell
# L0：单模块 JVM 单测（改哪个域跑哪个，最快）
pwsh -File scripts/test-kotlin-module.ps1 -Module "pages/<域>"

# L1：编译验证（全机互斥闸门，同一时刻只允许一个 Gradle）
pwsh -File scripts/safe-gradle.ps1 :app:compileDevDebugKotlin

# L2：全量 JVM 单测
pwsh -File scripts/safe-gradle.ps1 :app:testDevDebugUnitTest

# 页面样式守卫（只跑自己域）
pwsh -NoProfile -File scripts/compose-style-lint.ps1 -Domain <域>
```

`assemble*` / `bundle*` 出包与真机安装由维护者在 Windows 侧执行，agent 不跑这两类任务、不碰设备。

### 提交前必跑（与 CI / Release 一致）

- L1 编译通过、L2 单测全绿（命令见上）
- 改动涉及页面布局 / 卡片 / 字号 / 颜色时，自己域的 `compose-style-lint.ps1` 必须 0 违规
- 新增、改名或删除整页入口时跑 `python tool/page_index.py`，两份页面索引随代码一起提交

本地协作约定见工作区的 `AGENTS.md`。该文件仅在本机使用，不随仓库分发。

### 本地 AI / 协作者主线交付

本地由 AI 或协作者完成的代码、配置、测试和文档任务，验证通过后要把自己的提交合并回本地 `main`。只存在于临时 worktree、detached HEAD 或个人分支中的提交，不能算最终交付。

- 合并前检查 `git status --short`、当前分支和 `HEAD`，只处理本次任务自己的提交和文件。
- 主线中与本次任务无关的未提交改动必须保留，不得使用 `git add .`、强制覆盖或清理命令。
- 目标文件已有改动、主线基线发生变化或出现冲突时，停止自动合并并报告提交哈希与阻塞原因，禁止强行覆盖。
- 合并成功后，在 `main` 上重新确认提交、工作区状态并运行必要的聚焦验证；只在用户明确要求时推送远程。

真机行为（小组件、通知、超级岛、教务 WebView）只能用 `prod` / `bench` 变体手测，不在 JVM 单测覆盖范围内；交付时请写明真机验证了哪条路径。

Android 签名：`android/key.properties` 与 keystore **不要提交**；CI 使用 Secrets。

## 贡献流程

1. Fork 本仓库
2. 从 `main` 创建分支（`feat/…`、`fix/…`、`docs/…`）
3. 小步提交，保持 diff 聚焦
4. 推送并在 GitHub 开 Pull Request（会自动套用 PR 模板）
5. 确保 CI 全绿

### 提交信息

使用 AI 辅助开发时，沿用实际提交者的 Git 身份。禁止 Agent 自动将自己或其他 AI 工具列为作者，也不得在提交说明中为它们添加 `Co-authored-by` 或其他署名。保留实际参与者的共同署名。

推荐 Conventional Commits 风格，与现有历史一致：

- `feat:` 新功能
- `fix:` 修复
- `docs:` 文档
- `test:` 测试
- `chore:` 构建 / CI / 杂项

## 贡献方向

### 应用本体（本仓库）

- UI / HyperOS 体验
- 课表逻辑、提醒、导入、云同步
- 多语言（`i18n/*.arb`，改完跑 `python tool/gen_compose_arb_catalog.py` 重新生成 `ArbCatalog.kt`）
- 文档与官网（`docs/`）

### 教务系统适配（独立仓库）

网页登录导入脚本在 **[qingyu_warehouse](https://github.com/Mutx163/qingyu_warehouse)** 维护。请在该仓库开 Issue / PR。

### 不要提交的内容

- API Key、签名文件、`key.properties`
- 仅本地 IDE / Agent 配置（已在 `.gitignore`）
- 与 PR 无关的大规模格式化

## Issue 指引

使用 GitHub Issue 模板：

- **Bug 报告**：复现步骤 + 版本 + 机型
- **功能建议**：用户场景优先
- **教务适配**：学校名称；代码请走 warehouse 仓库

## 发布

Maintainer 发版流程见 [docs/RELEASE.md](./docs/RELEASE.md)。外部贡献者通常不需要切 tag。

## 许可与第三方组件

- 源码：GPL-3.0-or-later
-  bundled SDK / 资源许可见 [docs/THIRD_PARTY_LICENSES.md](./docs/THIRD_PARTY_LICENSES.md)
- 隐私说明见 [docs/PRIVACY.md](./docs/PRIVACY.md)

## 获取帮助

- [GitHub Issues](https://github.com/Mutx163/mikcb/issues)
- [Releases / 更新日志](https://github.com/Mutx163/mikcb/releases)
