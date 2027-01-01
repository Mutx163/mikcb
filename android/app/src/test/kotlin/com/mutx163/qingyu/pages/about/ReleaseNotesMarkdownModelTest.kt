package com.mutx163.qingyu.pages.about

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** [buildReleaseNotesMarkdownBlocks] / [parseInline] 的契约测试。 */
class ReleaseNotesMarkdownModelTest {

    @Test
    fun `ten published histories retain every entry and resolve module icons and highlights`() {
        val root = generateSequence(File(".").absoluteFile, File::getParentFile)
            .first { it.resolve("docs/releases/v3.2.0.md").isFile }
        val versions = mapOf(
            "v3.2.0" to 45, "v3.1.2" to 7, "v3.1.1" to 24, "v3.0.0.1" to 25,
            "v3.0.0" to 75, "v2.1.4.1" to 21, "v2.1.3.4" to 2, "v2.1.3.3" to 60,
            "v2.1.3.2" to 54, "v2.1.3.1" to 26,
        )
        for ((version, expectedCount) in versions) {
            val release = root.resolve("docs/releases/$version.md").readText()
            assertEquals(version, release, root.resolve("android/app/src/main/assets/docs/releases/$version.md").readText())
            val blocks = buildReleaseNotesMarkdownBlocks(release, stripDeclaredHighlights = true)
            val entries = blocks.filter { it.kind == MdBlockKind.BULLET }
            assertEquals(version, expectedCount, entries.size)
            assertTrue(version, entries.all { block ->
                val entry = splitReleaseNotesModuleEntry(block.spans.joinToString("") { it.text })
                entry != null && entry.title.isNotBlank() && entry.description.isNotBlank()
            })
            val digest = buildReleaseNotesDigest(release)
            assertEquals(version, expectedCount, digest.total)
            assertTrue(version, digest.unresolvedHighlights.isEmpty())
        }
    }

    @Test
    fun `version update starts at changes while keeping ordinary prose and final caveats`() {
        val release = generateSequence(File(".").absoluteFile, File::getParentFile)
            .map { it.resolve("docs/releases/v3.2.0.md") }
            .first { it.isFile }.readText()
        val blocks = buildReleaseNotesMarkdownBlocks(release, stripDeclaredHighlights = true)
        assertEquals(MdBlockKind.HEADING2, blocks.first().kind)
        assertEquals("新增 · 8", blocks.first().spans.joinToString("") { it.text })
        assertEquals(45, blocks.count { it.kind == MdBlockKind.BULLET })
        assertTrue(blocks.last().spans.joinToString("") { it.text }.contains("也待真机验证"))
        val prose = buildReleaseNotesMarkdownBlocks(
            "> **本次重点**：支持新功能\n\n> 更新前请先备份。\n\n普通导语。",
            stripDeclaredHighlights = true,
        )
        assertEquals(
            listOf("更新前请先备份。", "普通导语。"),
            prose.map { block -> block.spans.joinToString("") { it.text } },
        )
        assertEquals(
            3,
            buildReleaseNotesMarkdownBlocks(
                "> Key points: New feature\n\n## New\n- One\n\nFinal caveat.",
                stripDeclaredHighlights = true,
            ).size,
        )
    }

    @Test
    fun `plain release entry splits module title and complete description`() {
        val entry = splitReleaseNotesModuleEntry("通用：返回手势可自定义。设置入口：通用。退出方向可跟随手势。")!!
        assertEquals(ReleaseNotesModule.GENERAL, entry.module)
        assertEquals("返回手势可自定义", entry.title)
        assertEquals("设置入口：通用。退出方向可跟随手势。", entry.description)
        assertEquals("仅调整标题", splitReleaseNotesModuleEntry("通用：仅调整标题")!!.title)
        assertEquals("", splitReleaseNotesModuleEntry("通用：仅调整标题")!!.description)
        assertNull(splitReleaseNotesModuleEntry("修复登录：页面偶发空白。"))
        assertNull(splitReleaseNotesModuleEntry("未收录功能：仍保留原文。"))
    }

    @Test
    fun `public release and store extraction keep all 45 entries without visual markup`() {
        val root = generateSequence(File(".").absoluteFile, File::getParentFile)
            .first { it.resolve("docs/releases/v3.2.0.md").isFile }
        val release = root.resolve("docs/releases/v3.2.0.md").readText()
        assertEquals(release, root.resolve("android/app/src/main/assets/docs/releases/v3.2.0.md").readText())
        val storeEntries = release.lineSequence().filter { it.startsWith("- ") }.map { it.removePrefix("- ") }.toList()
        assertEquals(45, storeEntries.size)
        assertTrue(storeEntries.all { splitReleaseNotesModuleEntry(it) != null })
        assertTrue(storeEntries.none { it.contains("**") || it.contains("![") || it.contains('<') || it.contains('|') })
        val text = buildReleaseNotesMarkdownBlocks(release).map { block -> block.spans.joinToString("") { it.text } }
        assertTrue(text.last().contains("也待真机验证"))
        assertTrue(storeEntries.any { it.contains("任何人都能通过问题链接") })
        assertTrue(storeEntries.any { it.contains("导出时默认不附带") })
    }

    @Test
    fun `full release notes retain the introduction and final caveat in order`() {
        val release = generateSequence(File(".").absoluteFile, File::getParentFile)
            .map { it.resolve("docs/releases/v3.1.2.md") }
            .first { it.isFile }
        val blocks = buildReleaseNotesMarkdownBlocks(release.readText())
        val text = blocks.map { block -> block.spans.joinToString("") { it.text } }
        assertTrue(text[0].startsWith("本次重点："))
        assertTrue(text[1].startsWith("本版接在 3.1.1 之后"))
        assertEquals(7, blocks.count { it.kind == MdBlockKind.BULLET })
        assertEquals("未验", text[text.lastIndex - 1])
        assertTrue(text.last().contains("尚未在真机上完整验收"))
        assertTrue(buildReleaseNotesMarkdownBlocks("# v3.1.2").isEmpty())
    }

    @Test
    fun `strips leading version heading and blank lines`() {
        val blocks = buildReleaseNotesMarkdownBlocks("# v1.2.3\n\n### 新增\n- 一条")
        assertEquals(MdBlockKind.HEADING3, blocks[0].kind)
        assertEquals("新增", blocks[0].spans.joinToString("") { it.text })
        assertEquals(MdBlockKind.BULLET, blocks[1].kind)
    }

    @Test
    fun `keeps version heading when not stripped`() {
        val blocks = buildReleaseNotesMarkdownBlocks("# v1.2.3\n正文", stripVersionHeading = false)
        assertEquals(MdBlockKind.HEADING1, blocks[0].kind)
    }

    @Test
    fun `heading levels map to four kinds`() {
        val kinds = buildReleaseNotesMarkdownBlocks(
            "# A\n## B\n### C\n#### D\n##### E",
        ).map { it.kind }
        assertEquals(
            listOf(
                MdBlockKind.HEADING1,
                MdBlockKind.HEADING2,
                MdBlockKind.HEADING3,
                MdBlockKind.HEADING4,
                MdBlockKind.HEADING4,
            ),
            kinds,
        )
    }

    @Test
    fun `bullet and numbered lists`() {
        val blocks = buildReleaseNotesMarkdownBlocks("- 无序\n1. 有序")
        assertEquals(MdBlockKind.BULLET, blocks[0].kind)
        assertEquals(MdBlockKind.NUMBERED, blocks[1].kind)
        assertEquals("1", blocks[1].marker)
        assertEquals("有序", blocks[1].spans.joinToString("") { it.text })
    }

    @Test
    fun `rule detected`() {
        val blocks = buildReleaseNotesMarkdownBlocks("上\n---\n下")
        assertEquals(listOf(MdBlockKind.PARAGRAPH, MdBlockKind.RULE, MdBlockKind.PARAGRAPH), blocks.map { it.kind })
    }

    @Test
    fun `multi line paragraph joins with space`() {
        val blocks = buildReleaseNotesMarkdownBlocks("第一行\n第二行")
        assertEquals(1, blocks.size)
        assertEquals(MdBlockKind.PARAGRAPH, blocks[0].kind)
        assertEquals("第一行 第二行", blocks[0].spans.joinToString("") { it.text })
    }

    @Test
    fun `inline bold and plain split`() {
        val spans = parseInline("**粗体**普通")
        assertEquals(2, spans.size)
        assertTrue(spans[0].bold)
        assertEquals("粗体", spans[0].text)
        assertEquals("普通", spans[1].text)
        assertTrue(!spans[1].bold)
    }

    @Test
    fun `inline code span`() {
        val spans = parseInline("用 `code` 包起来")
        val codeSpan = spans.firstOrNull { it.code }
        assertEquals("code", codeSpan?.text)
    }

    @Test
    fun `inline link captures url`() {
        val spans = parseInline("见[这里](https://example.com/x)")
        val link = spans.firstOrNull { it.linkUrl != null }
        assertEquals("这里", link?.text)
        assertEquals("https://example.com/x", link?.linkUrl)
    }

    @Test
    fun `inline italic underscore`() {
        val spans = parseInline("_斜_")
        assertTrue(spans.any { it.italic && it.text == "斜" })
    }

    @Test
    fun `blockquote rendered as paragraph`() {
        val blocks = buildReleaseNotesMarkdownBlocks("> 本次重点：X")
        assertEquals(MdBlockKind.PARAGRAPH, blocks[0].kind)
        assertEquals("本次重点：X", blocks[0].spans.joinToString("") { it.text })
    }

    @Test
    fun `blank input yields no blocks`() {
        assertTrue(buildReleaseNotesMarkdownBlocks("   \n\n").isEmpty())
        assertNull(parseInline("").firstOrNull { it.text.isNotEmpty() })
    }
}
