package com.zarifsharker.vecna.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Model lists from the three answer shapes, and the default choice. */
@RunWith(RobolectricTestRunner::class)
class BrainModelsTest {

    private fun provider(wire: BrainWire, preferred: List<String> = emptyList()) =
        BrainProvider("p", "P", wire, "https://example.test/v1", "https://example.test/v1/models", preferred = preferred)

    @Test
    fun openAiStyleListsAreRead() {
        val body = """{"data":[{"id":"gpt-4o"},{"id":"text-embedding-3-small"},{"id":"whisper-1"}]}"""
        assertEquals(listOf("gpt-4o"), BrainModels.parse(provider(BrainWire.OPENAI), body))
    }

    @Test
    fun geminiListsKeepOnlyModelsThatCanChat() {
        val body = """{"models":[
            {"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent"]},
            {"name":"models/gemini-2.5-flash-lite","supportedGenerationMethods":["generateContent"]},
            {"name":"models/text-embedding-004","supportedGenerationMethods":["embedContent"]},
            {"name":"models/imagen-3.0","supportedGenerationMethods":["predict"]}
        ]}"""
        val models = BrainModels.parse(provider(BrainWire.GEMINI), body)
        assertEquals(listOf("gemini-2.5-flash", "gemini-2.5-flash-lite"), models)
        assertEquals("gemini-2.5-flash", BrainModels.pick(provider(BrainWire.GEMINI, listOf("flash")), models))
    }

    @Test
    fun aPreferredModelWinsOverTheFirstOne() {
        val models = listOf("claude-opus-4", "claude-3-5-haiku", "claude-3-5-sonnet")
        val picked = BrainModels.pick(provider(BrainWire.ANTHROPIC, listOf("claude-3-5-haiku")), models)
        assertEquals("claude-3-5-haiku", picked)
    }

    @Test
    fun withoutAPreferenceASmallModelIsChosen() {
        assertEquals("gpt-4o-mini", BrainModels.pick(provider(BrainWire.OPENAI), listOf("gpt-4o", "gpt-4o-mini")))
    }

    @Test
    fun aBrokenAnswerGivesNoModelsInsteadOfAStacktrace() {
        assertTrue(BrainModels.parse(provider(BrainWire.OPENAI), "not json").isEmpty())
        assertNull(BrainModels.pick(provider(BrainWire.OPENAI), emptyList()))
    }
}
