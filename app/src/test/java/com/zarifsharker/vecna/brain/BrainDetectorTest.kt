package com.zarifsharker.vecna.brain

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Detection with fake HTTP answers: a valid key, a 401 key, a 429 key and a network error. */
@RunWith(RobolectricTestRunner::class)
class BrainDetectorTest {

    private val server = MockWebServer()
    private var stopped = false

    @Before
    fun start() {
        server.start()
    }

    @After
    fun stop() {
        if (!stopped) server.shutdown()
    }

    private fun provider(id: String, preferred: List<String> = emptyList()): BrainProvider = BrainProvider(
        id = id,
        label = id.replaceFirstChar { it.uppercase() },
        wire = BrainWire.OPENAI,
        baseUrl = server.url("/$id/v1").toString().trimEnd('/'),
        checkUrl = server.url("/$id/v1/models").toString(),
        preferred = preferred,
    )

    private fun models(vararg names: String): MockResponse {
        val data = names.joinToString(",") { "{\"id\":\"$it\"}" }
        return MockResponse().setResponseCode(200).setBody("{\"data\":[$data]}")
    }

    @Test
    fun aValidKeyIsDetectedAndItsModelsAreSaved() {
        server.enqueue(models("gpt-4o", "gpt-4o-mini"))
        val result = BrainDetector(serverClient(), listOf(provider("openai"))).detect("sk-valid-key-123")

        assertTrue(result is BrainDetector.Result.Detected)
        val detected = result as BrainDetector.Result.Detected
        assertEquals("openai", detected.provider.id)
        assertEquals(listOf("gpt-4o", "gpt-4o-mini"), detected.models)
        assertEquals("gpt-4o-mini", detected.model)
        assertEquals("/openai/v1/models", server.takeRequest().path)
    }

    @Test
    fun aRejectedKeyIsSkippedAndTheNextProviderIsKept() {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(models("test-model"))
        val result = BrainDetector(serverClient(), listOf(provider("first"), provider("second"))).detect("sk-owner-of-second")

        val detected = result as BrainDetector.Result.Detected
        assertEquals("second", detected.provider.id)
        assertEquals("test-model", detected.model)
    }

    @Test
    fun aRateLimitedKeyGivesAPlainReasonAndNotAStackTrace() {
        server.enqueue(MockResponse().setResponseCode(429))
        val result = BrainDetector(serverClient(), listOf(provider("one"))).detect("sk-rate-limited")

        val rejected = result as BrainDetector.Result.Rejected
        assertTrue(rejected.reason.contains("rate-limiting"))
        assertFalse(rejected.reason.contains("Exception"))
        assertTrue(rejected.reason.length < 160)
    }

    @Test
    fun aNetworkErrorGivesAPlainReason() {
        server.shutdown()
        stopped = true
        val result = BrainDetector(serverClient(), listOf(provider("one"))).detect("sk-no-network")

        val rejected = result as BrainDetector.Result.Rejected
        assertTrue(rejected.reason.contains("could not reach"))
    }

    @Test
    fun aProviderWithoutAModelListProvesItsKeyWithACheapCall() {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("{\"choices\":[{\"message\":{\"content\":\"OK\"}}]}")
        )
        val result = BrainDetector(serverClient(), listOf(provider("newprovider", listOf("best-model"))))
            .detect("sk-new-provider-key")

        val detected = result as BrainDetector.Result.Detected
        assertEquals("newprovider", detected.provider.id)
        assertEquals("best-model", detected.model)
        assertEquals("/newprovider/v1/models", server.takeRequest().path)
        assertEquals("/newprovider/v1/chat/completions", server.takeRequest().path)
    }

    @Test
    fun aShortPasteIsRefusedBeforeAnyCall() {
        val result = BrainDetector(serverClient(), listOf(provider("one"))).detect("sk-1")
        assertTrue(result is BrainDetector.Result.Rejected)
        assertEquals(0, server.requestCount)
    }

    private fun serverClient() = BrainSender.client()
}
