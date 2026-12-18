package com.mutx163.qingyu.pages.timetable

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 首页顶栏「更多」按钮必须是**常驻玻璃球**（2026-11-10）。
 *
 * 用户口径：「三个点要圆圈底 + 阴影」。发布版顶栏动作键本来就是一颗浮着的玻璃球
 * （`FHeaderActionBall`），迁移时两档都退成了裸图标 —— miuix `IconButton` 默认
 * `backgroundColor = Color.Unspecified`，`squircleSurface` 不画底，肉眼就是一根光秃秃的「⋯」。
 *
 * 这条守卫钉三件事（写明"长什么样"的文本级判据，像素观感归真机）：
 *
 * 1. 列表档 / 八宫格档**都要**走 [HomeTopBarActionBall] 那套球（`HomeTopBarActionBallChrome`
 *    是纯视觉层，列表档要用它垫在官方菜单下面）；
 * 2. 八宫格档不许再退回裸官方 `IconButton`（那正是「没有圆圈底」的原状）；
 * 3. 列表档的官方菜单必须把底色让成透明 —— 它自己会画一层 squircle 圆底，不让位就是
 *    「双重圈圈」（2026-11-08 用户实报）。
 */
class HomeTopBarMenuBallGuardTest {

    private val source by lazy { stripKotlinComments(readSource(TOP_BAR_PATH)) }

    @Test
    fun `两个菜单档都必须画玻璃球`() {
        val listBranch = branch("if (homeMenuStyle == HomeMenuStyle.LIST)")
        assertTrue(
            "列表档没有用官方 `GlassIconButton(`：右上角又会变回裸图标或非玻璃按钮。",
            listBranch.contains("GlassIconButton("),
        )
        assertTrue(
            "列表档按钮没有挂官方弹出锚点（`glassPopupAnchor(`）——菜单无法从球变形展开。",
            listBranch.contains("glassPopupAnchor("),
        )
        assertTrue(
            "列表档按钮内容没有挂 `glassPopupAnchorContent(`——展开时球里的图标不会参与变形。",
            listBranch.contains("glassPopupAnchorContent("),
        )
        assertTrue(
            "列表档 `GlassIconButton` 没传 `backdrop = ballBackdrop`：" +
                "顶栏外没采样源会退化成白实心 fill，玻璃态看起来就是纯白球。",
            listBranch.contains("backdrop = ballBackdrop"),
        )
        assertTrue(
            "八宫格档没有用 `HomeTopBarActionBall(` 画球（自带点击的那件）：" +
                "又退回裸 `IconButton` 了吗？",
            source.contains("HomeTopBarActionBall("),
        )
        assertTrue(
            "列表档没有调用官方玻璃菜单（`GlassIconDropdownMenu(`）",
            source.contains("GlassIconDropdownMenu("),
        )
    }

    @Test
    fun `选中菜单条目先撤弹出层再换页`() {
        assertTrue(
            "菜单条目被选中后没有先撤掉 PopupLayout 遮罩（`menuMounted.value = false` 应紧跟 " +
                "`menuSelectState.value(id)`）：那层全屏遮罩挂在壳的根 Scaffold 上、盖住所有页面，" +
                "会继续吞掉目标页头几次点击 —— 表现就是「进设置页后要等一会才点得动」。",
            Regex("""menuMounted\.value = false\s*menuSelectState\.value\(id\)""").containsMatchIn(source),
        )
    }

    @Test
    fun `八宫格档不许退回裸官方 IconButton`() {
        assertFalse(
            "又出现了 `IconButton(onClick = { showMenu = true })`：miuix IconButton 默认不画底，" +
                "这颗按钮就会变回「没有圆圈底」的裸图标。",
            source.contains("IconButton(onClick = { showMenu = true })"),
        )
    }

    @Test
    fun `列表档的玻璃菜单必须从按钮锚点展开`() {
        val menuBlock = callBlock(source, "GlassIconDropdownMenu(")
        assertTrue(
            "玻璃菜单没有绑定按钮锚点 `anchor = menuAnchor`：会从屏幕角落长出来，而不是从球展开。",
            menuBlock.contains("anchor = menuAnchor"),
        )
        assertTrue(
            "玻璃菜单没有传 `anchorContent = moreIcon`：收起时不会缩回球里的「更多」图标。",
            menuBlock.contains("anchorContent = moreIcon"),
        )
        assertTrue(
            "玻璃菜单没有接页面采样源 `backdrop = ballBackdrop`：玻璃面板与模糊会退化成实底。",
            menuBlock.contains("backdrop = ballBackdrop"),
        )
        assertTrue(
            "玻璃菜单没有接模型条目 `entries = menuEntries`。",
            menuBlock.contains("entries = menuEntries"),
        )
        val listBranch = branch("if (homeMenuStyle == HomeMenuStyle.LIST)")
        assertFalse(
            "列表档又垫了 `HomeTopBarActionBallChrome(`：官方 `GlassIconButton` 自带玻璃圆底，" +
                "再垫一层就是「双重圈圈」。",
            listBranch.contains("HomeTopBarActionBallChrome("),
        )
    }

    @Test
    fun `球配方与全站顶栏玻璃钮同档`() {
        assertTrue(
            "球直径不是 44dp（`private val HomeTopBarBallSize: Dp = 44.dp`）：" +
                "全站顶栏玻璃钮都是 44dp，两种尺寸并存会一眼看出不齐。",
            Regex("""val HomeTopBarBallSize: Dp = 44\.dp""").containsMatchIn(source),
        )
        assertTrue(
            "球缺 `shadow(elevation = 2.dp`：用户明确要了「圆圈底 + 阴影」，没有浮影就还是一块平贴的色块。",
            source.contains("shadow(elevation = 2.dp"),
        )
        assertTrue(
            "球缺 0.75dp 细边（`border(width = 0.75.dp`）：这是玻璃球在白底上不出「灰盘」的那一圈边。",
            source.contains("border(width = 0.75.dp"),
        )
        assertTrue(
            "球的玻璃 spec 不是按 `GlassSpecResolver.resolve(` 重建的那一档：与顶栏玻璃钮的观感会漂开。",
            source.contains("val HomeTopBarBallGlassSpec: GlassSpec = GlassSpecResolver.resolve("),
        )
    }

    @Test
    fun `守卫本身没有空转`() {
        assertTrue(
            "TimetableTopBar.kt 源码读取太短（${source.length} 字符），路径解析可能坏了",
            source.length > 10_000,
        )
        assertTrue(
            "列表档分支截取失败（判据可能匹配到 KDoc 里的字样）",
            branch("if (homeMenuStyle == HomeMenuStyle.LIST)").length > 200,
        )
    }

    /** 取 `marker` 起的那段 `if (...) { … }` 块体（剥注释后）。 */
    private fun branch(marker: String): String {
        val start = source.indexOf(marker)
        if (start < 0) throw AssertionError("找不到 $marker —— 守卫无法验证，按失败处理")
        val braceStart = source.indexOf('{', start)
        if (braceStart < 0) throw AssertionError("$marker 没有块体 —— 守卫无法验证")
        var depth = 0
        for (i in braceStart until source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(braceStart, i + 1)
                }
            }
        }
        throw AssertionError("$marker 的块体花括号不配平 —— 源文件可能被截断")
    }

    /** 按括号配对取出 `marker(` 那一整个调用块。 */
    private fun callBlock(text: String, marker: String): String {
        val start = text.indexOf(marker)
        if (start < 0) throw AssertionError("找不到 $marker —— 守卫无法验证，按失败处理")
        val open = start + marker.length - 1
        var depth = 0
        for (i in open until text.length) {
            when (text[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return text.substring(open, i + 1)
                }
            }
        }
        throw AssertionError("$marker 的实参括号没有闭合")
    }

    /** 剥掉 `//` 与块注释（可嵌套），字符串/字符字面量感知；块注释里的换行保留。 */
    private fun stripKotlinComments(text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        var inLineComment = false
        var blockDepth = 0
        var stringQuote: Char? = null
        while (i < text.length) {
            val ch = text[i]
            val next = if (i + 1 < text.length) text[i + 1] else ' '
            when {
                inLineComment -> {
                    if (ch == '\n') {
                        inLineComment = false
                        sb.append(ch)
                    }
                    i++
                }
                blockDepth > 0 -> {
                    if (ch == '/' && next == '*') {
                        blockDepth++
                        i += 2
                    } else if (ch == '*' && next == '/') {
                        blockDepth--
                        i += 2
                    } else {
                        if (ch == '\n') sb.append(ch)
                        i++
                    }
                }
                stringQuote != null -> {
                    sb.append(ch)
                    if (ch == '\\' && i + 1 < text.length) {
                        sb.append(text[i + 1])
                        i += 2
                    } else {
                        if (ch == stringQuote) stringQuote = null
                        i++
                    }
                }
                ch == '/' && next == '/' -> {
                    inLineComment = true
                    sb.append(' ')
                    i += 2
                }
                ch == '/' && next == '*' -> {
                    blockDepth = 1
                    sb.append(' ')
                    i += 2
                }
                ch == '"' || ch == '\'' -> {
                    stringQuote = ch
                    sb.append(ch)
                    i++
                }
                else -> {
                    sb.append(ch)
                    i++
                }
            }
        }
        return sb.toString()
    }

    private fun readSource(relative: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val candidate = File(dir, relative)
            if (candidate.isFile) return candidate.readText(Charsets.UTF_8)
            dir = dir.parentFile
        }
        throw AssertionError("找不到 $relative —— 守卫无法验证，按失败处理")
    }

    private companion object {
        const val TOP_BAR_PATH =
            "android/app/src/composeP1/kotlin/com/mutx163/qingyu/pages/timetable/TimetableTopBar.kt"
    }
}
