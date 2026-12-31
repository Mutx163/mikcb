package com.mutx163.qingyu.pages.guide

import com.mutx163.qingyu.testutil.readKotlinSourceNoStrings
import com.mutx163.qingyu.testutil.readKotlinSourceNormalized
import com.mutx163.qingyu.testutil.stripKotlinComments
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 首启隐私门的**源码接线守卫**（B1，2026-11-10）。
 *
 * 为什么需要它：这类接线最容易「模型绿、界面没接」——`PrivacyConsentPreferences`
 * 单测全绿，但壳冷启动没调闸、或某条路径又把 `PagesShell(` 渲染出来，用户照样
 * 第一次就能跳过隐私页。判据与 `DiagnosticsWiringGuardTest` 同一套：读源码文本。
 *
 * 2026-11-10 复核加固（hy模型 1 提的「字符串包含能误绿」）：
 * - `PagesShell(` 用**结构断言**：全文件只允许 1 个调用点，且必须落在
 *   `if (firstRunDone) { … }` 的块内；`else` 块里出现即红。
 * - `CrashLogInstaller.install()` 只允许 1 处，且在 `initializeAnalyticsIfNeeded`
 *   方法体里（该方法自己查同意键 ⇒ 只可能在同意后跑到）。
 * - `initializeAnalyticsIfNeeded` 的**调用方文件集合**钉死为
 *   `UmengApplication.kt`（定义 + 内部调用）与 `LiveSelfCheckHost.kt`（调试页两处）。
 *
 * 2026-11-11 P6-G1（守卫剥离统一）：私有 `codeOf` 换成 testutil 共享件
 * （`readKotlinSourceNoStrings` / `readKotlinSourceNormalized` / `stripKotlinComments`），
 * 并把两处裸子串判据升级成结构断言：
 * - `FirstRunPrivacyGate(`：全文件恰好 1 个调用点，且落在 `if (firstRunDone)` 的 else 分支；
 * - `UserGuideHost(`：全文件恰好 1 个调用点，且落在 `"i.userGuide"` 路由分支内。
 *
 * 咬合探针：把 `FirstRunPrivacyGate(` 那次调用整行注释掉 / 把 `requestNotificationPermissionOnce()`
 * 那次调用注释掉 ⇒ 对应用例红（注释掉的接线不算接线）；还原后绿。
 */
class FirstRunPrivacyWiringGuardTest {

    @Test
    fun `首启四个选择经隐私门续接原操作且返回可重选`() {
        val page = readKotlinSourceNoStrings(FIRST_RUN_GATE.replace("FirstRunPrivacyGate", "UserGuidePage"))
        val actions = page.substringAfter("private fun FirstRunActions(", "").substringBefore("@Composable")
        val welcome = page.substringAfter("if (page == 0) {", "").substringBefore("return@HorizontalPager")
        assertTrue("selectFirstRunChoice(FirstRunChoice.Later)" in welcome)
        assertTrue("FirstRunActions(::selectFirstRunChoice)" in welcome)
        for (choice in listOf(FirstRunChoice.Import, FirstRunChoice.Manual, FirstRunChoice.Restore)) {
            assertTrue("首屏缺少 $choice", "onChoice(FirstRunChoice.$choice)" in actions)
        }
        assertTrue("pageCount = { pageCount }" in page && "onFirstRunChoice?.let { 2 } ?: TOTAL_GUIDE_PAGES" in page)
        val select = page.substringAfter("fun selectFirstRunChoice(", "").substringBefore('}')
        assertTrue("firstRunChoice = choice" in select && "proceed(choice, false)" in select)
        assertTrue("onFirstRunChoice?.invoke(choice, checked)" in page)
        assertTrue("if (target == GuideTarget.Privacy) goToPage(1)" in page)
        assertTrue("proceed(firstRunChoice, privacyChecked)" in page)
        val restore = page.substringAfter("if (target == GuideTarget.Restore) {", "").substringBefore('}')
        assertTrue("goToPage(0)" in restore && "onRestoreBackup()" in restore)

        val host = readKotlinSourceNoStrings(FIRST_RUN_GATE.replace("FirstRunPrivacyGate", "UserGuideHost"))
        assertTrue("onFirstRunChoice = onFirstRunChoice" in host)
        val gate = readKotlinSourceNormalized(FIRST_RUN_GATE)
        assertTrue("if (!returnToWelcome && !FirstRunPrivacyFlow.needsGuide(accepted, seen))" in gate)
        assertTrue("BackHandler(onBack = back)" in gate)
        assertTrue("FirstRunPrivacyFlow.proceed(choice, privacy, startup, checked)" in gate)
        assertTrue("FirstRunPrivacyFlow.onWelcomeBack(privacy, startup)" in gate)
        assertTrue("""GuideTarget.Import -> onCompleted("g1.importEntry")""" in gate)
        assertTrue("""GuideTarget.Manual -> onCompleted("d1.addCourse")""" in gate)
        assertTrue("GuideTarget.Home -> onCompleted(null)" in gate)
    }

    @Test
    fun `本地恢复只在进入传输页时选一次文件且云端恢复打开备份列表`() {
        val guide = readKotlinSourceNormalized(FIRST_RUN_GATE.replace("FirstRunPrivacyGate", "UserGuideHost"))
        assertTrue("onRestoreBackup = { chooseRestore = true }" in guide)
        val local = guide.substringAfter("GuideStrings.restoreLocalFile.text", "")
            .substringBefore("GuideStrings.restoreCloudVersion.text", "")
        assertTrue("""onOpenPage("g3.restoreFile")""" in local)
        val cloud = guide.substringAfter("GuideStrings.restoreCloudVersion.text", "")
        assertTrue("""onOpenPage("f.backupList")""" in cloud)

        val route = readKotlinSourceNormalized(SHELL_INDEX).substringAfter("\"g3.restoreFile\",", "").trimStart()
        assertTrue(route.startsWith("\"g3.dataTransfer\" -> DataTransferHost("))
        assertTrue("pickFileOnEntry = pageId == \"g3.restoreFile\"" in route.substringBefore("repository ="))
        val transfer = readKotlinSourceNoStrings(
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/transfer/DataTransferHost.kt",
        )
        assertTrue("pickFileOnEntry: Boolean = false" in transfer)
        assertTrue("pickerOpened by rememberSaveable { mutableStateOf(false) }" in transfer)
        val pick = transfer.substringAfter("if (pickFileOnEntry && !pickerOpened) {", "").substringBefore('}')
        assertTrue("pickerOpened = true" in pick && "importLauncher.launch(" in pick)
    }

    @Test
    fun `冷启动必须先过首启门再挂壳`() {
        val code = readKotlinSourceNoStrings(ACTIVITY)

        val definitionAt = code.indexOf("private fun PagesShell(")
        assertTrue("找不到 PagesShell 定义（解析可能坏了）", definitionAt >= 0)
        // 定义里的 `PagesShell(` 匹配从 "PagesShell" 开始，不在 "private fun " 起点；
        // 精确定位它，避免把函数定义误算成第二个调用点。
        val definitionCallAt = code.indexOf("PagesShell(", definitionAt)
        val calls = Regex("""PagesShell\s*\(""")
            .findAll(code)
            .map { it.range.first }
            .filter { it != definitionCallAt }
            .toList()
        assertEquals("PagesShell( 只允许 1 个调用点（多于 1 个说明有旁路）", 1, calls.size)

        val branchAt = code.indexOf("if (firstRunDone) {")
        assertTrue("找不到 if (firstRunDone) 分支", branchAt >= 0)
        val branchEnd = matchingBrace(code, code.indexOf('{', branchAt))
        assertTrue(
            "壳调用不在 if (firstRunDone) 分支内——未同意也能渲染首页",
            calls[0] in branchAt..branchEnd,
        )

        // P6-G1（2026-11-11）：这里原来是裸子串 `"FirstRunPrivacyGate(" in code`——只要
        // 源码里任何一处字符串 / 注释提到它就能满足（注释已由共享剥离器剥掉，字符串字面量
        // 也被 readKotlinSourceNoStrings 中性化，但它本身仍不能证明「闸真的挂上了」）。
        // 改成结构断言：全文件**恰好 1 个调用点**，且落在 `if (firstRunDone)` 的 else 分支里。
        val gateCalls = Regex("""FirstRunPrivacyGate\s*\(""")
            .findAll(code)
            .map { it.range.first }
            .toList()
        assertEquals(
            "FirstRunPrivacyGate( 全文件只允许 1 个调用点（多一处说明首启门挂了两次 / 有旁路）",
            1,
            gateCalls.size,
        )
        val elseAt = code.indexOf("} else {", branchAt)
        assertTrue("找不到 firstRunDone 的 else 分支（首启闸必须挂在这里）", elseAt >= 0)
        val elseEnd = matchingBrace(code, code.indexOf('{', elseAt))
        assertTrue(
            "首启闸没挂进 `if (firstRunDone) { … } else { … }` 的 else 分支" +
                "——未同意的用户会直接看到首页（或闸挂在了永远走不到的位置）",
            gateCalls[0] in elseAt..elseEnd,
        )
        // 5-1（评审组 2026-11-10）：只断言「出现过 isFirstRunComplete()」会被
        // `mutableStateOf(true)` 绕过（守卫仍绿、未同意直接见首页）。这里钉初值原文。
        assertTrue(
            "firstRunDone 的初值必须来自 privacyPrefs.isFirstRunComplete()" +
                "（改成 mutableStateOf(true) 会让未同意用户直接进首页）",
            Regex("""mutableStateOf\(\s*privacyPrefs\.isFirstRunComplete\(\)\s*\)""").containsMatchIn(code),
        )
    }

    @Test
    fun `未同意分支里不许再出现壳`() {
        val code = readKotlinSourceNoStrings(ACTIVITY)
        val branchAt = code.indexOf("if (firstRunDone) {")
        assertTrue("找不到 if (firstRunDone) 分支", branchAt >= 0)
        val elseAt = code.indexOf("} else {", branchAt)
        assertTrue("找不到 firstRunDone 的 else 分支", elseAt >= 0)
        val elseEnd = matchingBrace(code, code.indexOf('{', elseAt))
        assertTrue(
            "else 分支里出现了 PagesShell( —— 未同意会看到首页",
            "PagesShell(" !in code.substring(elseAt, elseEnd),
        )
    }

    @Test
    fun `通知权限申请只允许在首启门块内一次`() {
        val code = readKotlinSourceNoStrings(ACTIVITY)

        val gateAt = code.indexOf("LaunchedEffect(firstRunDone) {")
        assertTrue("找不到 LaunchedEffect(firstRunDone) 块", gateAt >= 0)
        val gateEnd = matchingBrace(code, code.indexOf('{', gateAt))

        // 5-2（评审组 2026-11-10）：只比「首次出现下标」会被两种改法绕过——
        // postFrameCallback 里再加一次调用（权限框提前弹）、或删掉唯一那次（永不弹）。
        // 这里钉「全文件恰好 1 个调用点，且落在 LaunchedEffect(firstRunDone) 块内」。
        val definitionAt = code.indexOf("private fun requestNotificationPermissionOnce(")
        assertTrue("找不到 requestNotificationPermissionOnce 定义", definitionAt >= 0)
        val definitionCallAt = code.indexOf("requestNotificationPermissionOnce()", definitionAt)
        val calls = Regex("""requestNotificationPermissionOnce\s*\(\)""")
            .findAll(code)
            .map { it.range.first }
            .filter { it != definitionCallAt }
            .toList()

        assertEquals(
            "requestNotificationPermissionOnce() 全文件只允许 1 个调用点" +
                "（多一处就会在首启门打开前再弹一次系统权限框）",
            1,
            calls.size,
        )
        assertTrue(
            "通知权限申请不在 LaunchedEffect(firstRunDone) 块内" +
                "——冷启第一帧就会把系统权限框盖在隐私页前面",
            calls[0] in gateAt..gateEnd,
        )
    }

    @Test
    fun `复看路由也必须走抽出的宿主`() {
        // 这一条要**保留字符串内容**：路由锚点 `"i.userGuide"` / `"i.more"` 本身就是字面量，
        // 中性化后就无处定位分支了。用 Normalized 档（剥注释、留字面量），再在分支切片内
        // 做结构断言——不再是「全文件出现一次 `UserGuideHost(` 就算过」。
        val code = readKotlinSourceNormalized(SHELL_INDEX)

        val calls = Regex("""UserGuideHost\s*\(""")
            .findAll(code)
            .map { it.range.first }
            .toList()
        assertEquals(
            "UserGuideHost( 全文件只允许 1 个调用点（多一处说明有分支绕开抽出的宿主）",
            1,
            calls.size,
        )
        val routeAt = code.indexOf("\"i.userGuide\"")
        assertTrue("找不到 \"i.userGuide\" 路由分支（解析可能坏了）", routeAt >= 0)
        val routeEnd = code.indexOf("\"i.more\"", routeAt)
        assertTrue("找不到 \"i.userGuide\" 之后的 \"i.more\" 路由（分支边界取不到）", routeEnd > routeAt)
        assertTrue(
            "ShellPageIndex 的 i.userGuide 分支没接 UserGuideHost（又退回直拼渲染层？）",
            calls[0] in routeAt..routeEnd,
        )
    }

    @Test
    fun `友盟与崩溃落盘只在同意后`() {
        val code = readKotlinSourceNoStrings(UMENG_APPLICATION)

        val initAt = code.indexOf("fun initializeAnalyticsIfNeeded(")
        assertTrue("找不到 initializeAnalyticsIfNeeded 定义", initAt >= 0)
        val initBody = code.substring(initAt, matchingBrace(code, code.indexOf('{', initAt)))
        assertTrue(
            "initializeAnalyticsIfNeeded 没查 accepted_privacy_policy —— raw 入口可以绕过同意",
            "hasAcceptedPrivacyPolicy()" in initBody,
        )

        val installs = Regex("""CrashLogInstaller\.install\(\)""")
            .findAll(code)
            .map { it.range.first }
            .toList()
        assertEquals("CrashLogInstaller.install() 只允许 1 处（在 initializeAnalyticsIfNeeded 里）", 1, installs.size)
        assertTrue(
            "CrashLogInstaller.install() 出现在 initializeAnalyticsIfNeeded 之外",
            installs[0] in initAt..matchingBrace(code, code.indexOf('{', initAt)),
        )

        val onCreateAt = code.indexOf("override fun onCreate()")
        assertTrue("找不到 Application.onCreate", onCreateAt >= 0)
        val onCreateEnd = matchingBrace(code, code.indexOf('{', onCreateAt))
        assertTrue(
            "Application.onCreate 里还在安装崩溃落盘 —— 未同意就会写本地日志",
            "CrashLogInstaller.install()" !in code.substring(onCreateAt, onCreateEnd),
        )
    }

    @Test
    fun `init 调用方文件集合被钉死`() {
        val callers = mutableSetOf<String>()
        for (root in SOURCE_ROOTS) {
            val dir = repoFile(root)
            if (!dir.isDirectory) continue
            dir.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .forEach { file ->
                    if ("initializeAnalyticsIfNeeded(" in
                        stripKotlinComments(file.readText(), neutralizeStrings = true)
                    ) {
                        callers += file.name
                    }
                }
        }
        assertEquals(
            "initializeAnalyticsIfNeeded 出现了新的调用方：必须确认它带同意门，并更新本守卫",
            setOf("UmengApplication.kt", "LiveSelfCheckHost.kt"),
            callers,
        )
    }

    @Test
    fun `普通日志落盘接入隐私同意门控且同意后刷新放行`() {
        val logStore = readKotlinSourceNoStrings(APP_LOG_STORE)
        val appendAt = logStore.indexOf("fun append(")
        assertTrue("找不到 AppLogStore.append 定义", appendAt >= 0)
        val appendBody = logStore.substring(appendAt, matchingBrace(logStore, logStore.indexOf('{', appendAt)))
        assertTrue(
            "AppLogStore.append 必须经 LogGate.shouldRecordLog 判隐私同意",
            "shouldRecordLog(" in appendBody,
        )

        val rawAt = logStore.indexOf("fun appendRawPayload(")
        assertTrue("找不到 AppLogStore.appendRawPayload 定义", rawAt >= 0)
        val rawBody = logStore.substring(rawAt, matchingBrace(logStore, logStore.indexOf('{', rawAt)))
        assertTrue(
            "AppLogStore.appendRawPayload 必须判隐私同意门控",
            "privacyConsentGate()" in rawBody,
        )

        val umeng = readKotlinSourceNoStrings(UMENG_APPLICATION)
        val onCreateAt = umeng.indexOf("override fun onCreate()")
        assertTrue("找不到 UmengApplication.onCreate", onCreateAt >= 0)
        val onCreateBody = umeng.substring(onCreateAt, matchingBrace(umeng, umeng.indexOf('{', onCreateAt)))
        assertTrue(
            "UmengApplication.onCreate 必须接入 AppLogStore.configureGates 隐私门控",
            "AppLogStore.configureGates(" in onCreateBody && "hasAcceptedPrivacyPolicy()" in onCreateBody,
        )

        val initAt = umeng.indexOf("fun initializeAnalyticsIfNeeded(")
        assertTrue("找不到 initializeAnalyticsIfNeeded", initAt >= 0)
        val initBody = umeng.substring(initAt, matchingBrace(umeng, umeng.indexOf('{', initAt)))
        assertTrue(
            "initializeAnalyticsIfNeeded 校验同意后必须同步刷新内存门控",
            "privacyConsentAccepted.set(true)" in initBody,
        )

        val gate = readKotlinSourceNoStrings(FIRST_RUN_GATE)
        assertTrue(
            "FirstRunPrivacyGate 同意落盘完成后必须立刻刷新应用日志门控",
            "UmengApplication.refreshPrivacyConsentGate(" in gate,
        )
    }

    // ------------------------------------------------------------------ 工具

    // P6-G1（2026-11-11）：私有剥离器 `codeOf` 已删除，改用 testutil 共享件
    // `readKotlinSourceNoStrings` / `readKotlinSourceNormalized` / `stripKotlinComments`
    // ——各守卫自写一份时强弱不一，最弱的版本连嵌套块注释都剥不干净（注释掉的接线照样绿）。

    private fun matchingBrace(text: String, openIndex: Int): Int {
        var depth = 0
        for (i in openIndex until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        error("大括号不平衡（起点 $openIndex，文件可能被截断）")
    }

    /** 从工作目录向上找仓库根，再定位文件（目录扫描用；单文件读一律走 testutil 共享件）。 */
    private fun repoFile(relative: String): File {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val candidate = File(dir, relative)
            if (candidate.exists()) return candidate
            dir = dir?.parentFile
        }
        error("找不到 $relative（工作目录 ${File("").absolutePath}）")
    }

    private companion object {
        const val ACTIVITY =
            "android/app/src/main/kotlin/com/mutx163/qingyu/pages/PagesShellActivity.kt"
        const val SHELL_INDEX =
            "android/app/src/main/kotlin/com/mutx163/qingyu/pages/ShellPageIndex.kt"
        const val UMENG_APPLICATION =
            "android/app/src/main/kotlin/com/mutx163/qingyu/UmengApplication.kt"
        const val APP_LOG_STORE =
            "android/app/src/main/kotlin/com/mutx163/qingyu/infra/AppLogStore.kt"
        const val FIRST_RUN_GATE =
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/guide/FirstRunPrivacyGate.kt"
        val SOURCE_ROOTS = listOf(
            "android/app/src/main/kotlin",
            "android/app/src/composeP1/kotlin",
        )
    }
}
