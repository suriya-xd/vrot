package com.suriya.wellness.rules

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class RuleParserTest {
    @Test
    fun `bundled rules file parses and validates`() {
        val text = File("src/main/assets/shortform_rules.json").readText()
        val result = assertInstanceOf(RuleParser.Result.Ok::class.java, RuleParser.parse(text))
        val ids = result.file.rules.map { it.id }
        assertEquals(listOf("yt_shorts", "ig_reels", "fb_reels", "snap_spotlight"), ids)
        val yt = result.file.rules.first()
        assertEquals("com.google.android.youtube", yt.packageName)
        assertEquals(MatcherType.VIEW_ID, yt.matchers.first().type)
        assertEquals("com.google.android.youtube:id/reel_recycler", yt.advanceSignal?.viewId)
    }

    @Test
    fun `round trip keeps the rules`() {
        val file = RuleFile(
            rules = listOf(ShortformRule("moj", "Moj", "in.mohalla.video", listOf(Matcher(MatcherType.PACKAGE_ONLY)))),
        )
        val parsed = assertInstanceOf(RuleParser.Result.Ok::class.java, RuleParser.parse(RuleParser.encode(file)))
        assertEquals(file, parsed.file)
    }

    @Test
    fun `broken JSON and unknown matcher types are rejected`() {
        assertInstanceOf(RuleParser.Result.Invalid::class.java, RuleParser.parse("{ not json"))
        val unknown = """{"rules":[{"id":"x","label":"X","package":"p","matchers":[{"type":"text","value":"Reels"}]}]}"""
        assertInstanceOf(RuleParser.Result.Invalid::class.java, RuleParser.parse(unknown))
    }

    @Test
    fun `validation reports every problem`() {
        val text = """
            {"rules":[
              {"id":"a","label":"A","package":"","matchers":[]},
              {"id":"a","label":"A2","package":"p","matchers":[{"type":"viewId"}]}
            ]}
        """.trimIndent()
        val invalid = assertInstanceOf(RuleParser.Result.Invalid::class.java, RuleParser.parse(text))
        assertTrue(invalid.errors.any { "Duplicate rule id: a" in it })
        assertTrue(invalid.errors.any { "package is empty" in it })
        assertTrue(invalid.errors.any { "at least one matcher" in it })
        assertTrue(invalid.errors.any { "has no value" in it })
    }

    @Test
    fun `single rules from the editor are parsed and validated`() {
        val rule = ShortformRule("moj", "Moj", "in.mohalla.video", listOf(Matcher(MatcherType.PACKAGE_ONLY)))
        assertEquals(RuleParser.RuleResult.Ok(rule), RuleParser.parseRule(RuleParser.encodeRule(rule)))
        val noMatchers = """{"id":"x","label":"X","package":"p","matchers":[]}"""
        val invalid = assertInstanceOf(RuleParser.RuleResult.Invalid::class.java, RuleParser.parseRule(noMatchers))
        assertTrue(invalid.errors.single().contains("at least one matcher"))
        assertInstanceOf(RuleParser.RuleResult.Invalid::class.java, RuleParser.parseRule("""{"id":"x"}"""))
    }
}
