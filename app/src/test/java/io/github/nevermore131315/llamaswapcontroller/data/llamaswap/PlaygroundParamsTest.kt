package io.github.nevermore131315.llamaswapcontroller.data.llamaswap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaygroundParamsTest {
    @Test
    fun `parse enforces type and range`() {
        assertEquals(0.7, PlaygroundParam.TEMPERATURE.parse("0,7"))
        assertEquals(40L, PlaygroundParam.TOP_K.parse(" 40 "))
        assertEquals(-1.5, PlaygroundParam.PRESENCE_PENALTY.parse("-1.5"))
        listOf("", "abc", "NaN", "-1", "9").forEach { assertNull(it, PlaygroundParam.TEMPERATURE.parse(it)) }
        assertNull(PlaygroundParam.TOP_K.parse("1.5"))
        PlaygroundParam.entries.forEach { assertTrue(it.key, it.parse(it.initial) != null) }
    }

    @Test
    fun `survives saving, including values that are off`() {
        val params =
            PlaygroundParams(systemPrompt = PlaygroundParamEntry(true, "hi"))
                .with(PlaygroundParam.SEED, PlaygroundParamEntry(on = false, text = "7"))
        val json = LlamaSwapJson.encodeToString(PlaygroundParams.serializer(), params)
        assertEquals(params, LlamaSwapJson.decodeFromString(PlaygroundParams.serializer(), json))
    }

    @Test
    fun `an empty system prompt counts as off`() {
        assertFalse(PlaygroundParams(systemPrompt = PlaygroundParamEntry(true, "  ")).anyOn)
    }

    @Test
    fun `images shrink to fit and are never enlarged`() {
        assertEquals(2048 to 1536, PlaygroundImages.fit(4000, 3000))
        assertEquals(945 to 2048, PlaygroundImages.fit(1080, 2340))
        assertEquals(640 to 480, PlaygroundImages.fit(640, 480))
        assertEquals(2048 to 1, PlaygroundImages.fit(20000, 2))
        assertEquals(1, PlaygroundImages.sampleSize(4000, 3000, 2048))
        assertEquals(4, PlaygroundImages.sampleSize(8192, 100, 2048))
    }
}
