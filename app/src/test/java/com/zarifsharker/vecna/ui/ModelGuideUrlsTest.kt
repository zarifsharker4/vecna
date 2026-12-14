package com.zarifsharker.vecna.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.regex.Pattern

class ModelGuideUrlsTest {
    @Test
    fun everyModelHasADirectResolveLink() {
        val pattern = Pattern.compile("^https://huggingface\\.co/[^/]+/[^/]+/resolve/main/[^/]+\\.gguf\\?download=true$")
        for (m in ModelGuideActivity.MODELS) {
            assertTrue("bad download URL: ${m.downloadUrl}", pattern.matcher(m.downloadUrl).matches())
            assertTrue("bad page URL: ${m.pageUrl}", m.pageUrl.startsWith("https://huggingface.co/") && !m.pageUrl.contains("/resolve/"))
            assertTrue("bad file name: ${m.fileName}", m.fileName.endsWith(".gguf"))
        }
        assertTrue(ModelGuideActivity.MODELS.isNotEmpty())
    }
}
