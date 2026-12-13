package com.zarifsharker.vecna.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Storage, masking and the order of the rotation. */
@RunWith(RobolectricTestRunner::class)
class BrainStoreTest {

    private val kv = MapKv()
    private val store = BrainStore(kv, TestBox)

    private fun key(id: String, secret: String, status: BrainStatus = BrainStatus.UNTESTED) = BrainKey(
        id = id, key = secret, providerId = "openai", providerLabel = "OpenAI",
        model = "gpt-4o-mini", models = listOf("gpt-4o", "gpt-4o-mini"), status = status, addedAt = id.hashCode().toLong(),
    )

    @Test
    fun aSavedKeyComesBackAndIsNeverStoredInPlainText() {
        store.save(key("a", "sk-abcdefghijkl7890"))

        val raw = kv.get("keys")!!
        assertFalse(raw.contains("sk-abcdefghijkl7890"))
        assertTrue(raw.contains("enc:"))

        val saved = store.all().single()
        assertEquals("sk-abcdefghijkl7890", saved.key)
        assertEquals("OpenAI", saved.providerLabel)
        assertEquals(listOf("gpt-4o", "gpt-4o-mini"), saved.models)
    }

    @Test
    fun theListShowsFirstFourAndLastFourCharactersOnly() {
        store.save(key("a", "sk-abcdefghijkl7890"))
        assertEquals("sk-a…7890", store.all().single().masked)
        assertEquals("••••", BrainKey.mask("abc"))
    }

    @Test
    fun severalKeysFromDifferentProvidersAreAllKept() {
        store.save(key("a", "sk-aaaaaaaaaaaa1111"))
        store.save(key("b", "sk-bbbbbbbbbbbb2222").copy(providerId = "groq", providerLabel = "Groq"))
        assertEquals(listOf("a", "b"), store.all().map { it.id })
        assertEquals(setOf("OpenAI", "Groq"), store.all().map { it.providerLabel }.toSet())
    }

    @Test
    fun deleteRemovesOnlyThatKey() {
        store.save(key("a", "sk-aaaaaaaaaaaa1111"))
        store.save(key("b", "sk-bbbbbbbbbbbb2222"))
        store.delete("a")
        assertEquals(listOf("b"), store.all().map { it.id })
        assertTrue(store.all().none { it.key == "sk-aaaaaaaaaaaa1111" })
    }

    @Test
    fun statusAndReasonAreSavedForTheNextLaunch() {
        store.save(key("a", "sk-aaaaaaaaaaaa1111"))
        store.setStatus("a", BrainStatus.FAILED, "The key was rejected.")
        val saved = store.all().single()
        assertEquals(BrainStatus.FAILED, saved.status)
        assertEquals("The key was rejected.", saved.reason)
    }

    @Test
    fun theModelCanBeChanged() {
        store.save(key("a", "sk-aaaaaaaaaaaa1111"))
        store.setModel("a", "gpt-4o")
        assertEquals("gpt-4o", store.all().single().model)
        assertEquals("OpenAI", store.all().single().providerLabel)
    }

    @Test
    fun workingKeysComeFirstThenUntestedThenFailed() {
        store.save(key("failed", "sk-ffffffffffff1111", BrainStatus.FAILED))
        store.save(key("working", "sk-wwwwwwwwwwww2222", BrainStatus.WORKING))
        store.save(key("untested", "sk-uuuuuuuuuuuu3333", BrainStatus.UNTESTED))
        assertEquals(listOf("working", "untested", "failed"), store.ordered().map { it.id })
    }

    @Test
    fun anEntryThatCannotBeOpenedIsSkippedAndNeverCrashesTheScreen() {
        kv.put("keys", "[{\"id\":\"x\",\"provider\":\"openai\",\"secret\":\"not-sealed\"}]")
        assertTrue(store.all().isEmpty())
    }

    private class MapKv : BrainStore.Kv {
        private val map = mutableMapOf<String, String>()
        override fun get(key: String): String? = map[key]
        override fun put(key: String, value: String) {
            map[key] = value
        }
    }

    /** Stands in for the Keystore so the test runs without a phone. */
    private object TestBox : SecretBox {
        override fun seal(plain: String): String = "enc:" + plain.reversed()
        override fun open(sealed: String): String {
            require(sealed.startsWith("enc:"))
            return sealed.removePrefix("enc:").reversed()
        }
    }
}
