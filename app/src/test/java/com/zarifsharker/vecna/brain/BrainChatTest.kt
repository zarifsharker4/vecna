package com.zarifsharker.vecna.brain

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The rotation rule: try the working keys in order, move to the next key on any failure, never hang. */
@RunWith(RobolectricTestRunner::class)
class BrainChatTest {

    private val server = MockWebServer()
    private val kv = MapKv()
    private lateinit var store: BrainStore
    private lateinit var provider: BrainProvider
    private var addedCounter = 0L

    @Before
    fun setUp() {
        server.start()
        store = BrainStore(kv, FakeBox)
        provider = BrainProvider(
            id = "test",
            label = "Test Provider",
            wire = BrainWire.OPENAI,
            baseUrl = server.url("/v1").toString().trimEnd('/'),
            checkUrl = server.url("/v1/models").toString(),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun saveKey(id: String, key: String, status: BrainStatus = BrainStatus.UNTESTED) {
        store.save(
            BrainKey(
                id = id, key = key, providerId = provider.id, providerLabel = provider.label,
                model = "test-model", models = listOf("test-model"), status = status, addedAt = ++addedCounter,
            )
        )
    }

    private fun reply(text: String) = MockResponse().setResponseCode(200)
        .setBody("{\"choices\":[{\"message\":{\"content\":\"$text\"}}]}")

    private fun chat() = BrainChat(store, { emptyList() }, BrainSender.client(), listOf(provider))

    @Test
    fun aRateLimitedKeyHandsOverToTheNextKey() {
        saveKey("first", "sk-first-key-1111", BrainStatus.WORKING)
        saveKey("second", "sk-second-key-2222", BrainStatus.WORKING)
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(reply("Hello from the second key."))

        val answer = chat().ask("system", "Who are you?")

        assertEquals("Hello from the second key.", answer.text)
        assertEquals("Test Provider", answer.providerLabel)
        assertEquals(BrainStatus.FAILED, store.all().first { it.id == "first" }.status)
        assertTrue(store.all().first { it.id == "first" }.reason.contains("rate-limiting"))
        assertEquals(BrainStatus.WORKING, store.all().first { it.id == "second" }.status)
    }

    @Test
    fun workingKeysAreTriedBeforeFailedOnes() {
        saveKey("failed", "sk-failed-key-1111")
        saveKey("working", "sk-working-key-2222")
        store.setStatus("failed", BrainStatus.FAILED, "The key was rejected.")
        store.setStatus("working", BrainStatus.WORKING)
        server.enqueue(reply("Answered by the working key."))

        val answer = chat().ask("system", "Hello")

        assertEquals("Answered by the working key.", answer.text)
        // Only one request was made: the failed key was not tried first.
        assertEquals(1, server.requestCount)
        assertEquals(BrainStatus.FAILED, store.all().first { it.id == "failed" }.status)
    }

    @Test
    fun aNetworkErrorMovesOnToTheNextKey() {
        saveKey("first", "sk-first-key-1111", BrainStatus.WORKING)
        saveKey("second", "sk-second-key-2222", BrainStatus.WORKING)
        server.shutdown()
        // The first call cannot connect, so the rotation gives up on it and tries the second, which also cannot connect.
        try {
            chat().ask("system", "Hello")
            fail("expected NoBrain")
        } catch (e: BrainChat.NoBrain) {
            assertTrue(e.message!!.contains("Brain screen"))
            assertTrue(e.message!!.contains("could not reach"))
        }
        assertTrue(store.all().all { it.status == BrainStatus.FAILED })
    }

    @Test
    fun noKeyAnsweringGivesAMessageThatPointsAtTheBrainScreen() {
        saveKey("only", "sk-only-key-1111", BrainStatus.WORKING)
        server.enqueue(MockResponse().setResponseCode(500))

        try {
            chat().ask("system", "Hello")
            fail("expected NoBrain")
        } catch (e: BrainChat.NoBrain) {
            assertTrue(e.message!!.contains("Brain screen"))
            assertTrue(e.message!!.contains("server problem"))
            assertTrue(e.message!!.length < 400)
        }
        val key = store.all().single()
        assertEquals(BrainStatus.FAILED, key.status)
        assertTrue(key.reason.contains("server problem"))
    }

    @Test
    fun anEmptyKeyListSaysSoWithoutCallingAnyone() {
        try {
            chat().ask("system", "Hello")
            fail("expected NoBrain")
        } catch (e: BrainChat.NoBrain) {
            assertTrue(e.message!!.contains("Brain screen"))
        }
        assertEquals(0, server.requestCount)
    }

    /** The key is sent to the detected provider only. */
    @Test
    fun theKeyTravelsToTheProviderAsABearerToken() {
        saveKey("only", "sk-secret-key-9999", BrainStatus.WORKING)
        server.enqueue(reply("OK"))

        chat().ask("system", "Hello")

        assertEquals("Bearer sk-secret-key-9999", server.takeRequest().getHeader("Authorization"))
    }

    private class MapKv : BrainStore.Kv {
        private val map = mutableMapOf<String, String>()
        override fun get(key: String): String? = map[key]
        override fun put(key: String, value: String) {
            map[key] = value
        }
    }

    private object FakeBox : SecretBox {
        override fun seal(plain: String): String = "sealed:" + plain.reversed()
        override fun open(sealed: String): String = sealed.removePrefix("sealed:").reversed()
    }
}
