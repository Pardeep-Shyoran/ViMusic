package com.pardeepshyoran.vimusic.utils

import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PreferencesBackupTest {

    @Test
    fun `serialize and deserialize round-trip preserves primitive types and skips excluded keys`() {
        val source = mapOf(
            "boolKey" to true,
            "intKey" to 42,
            "longKey" to 999_999_999_999L,
            "floatKey" to 1.25f,
            "stringKey" to "Dynamic",
            notificationPermissionRequestedKey to true,
        )

        val json = PreferencesBackup.serialize(source)
        val restored = PreferencesBackup.deserialize(json)

        assertEquals(true, restored["boolKey"])
        assertEquals(42, restored["intKey"])
        assertEquals(999_999_999_999L, restored["longKey"])
        assertEquals(1.25f, restored["floatKey"])
        assertEquals("Dynamic", restored["stringKey"])
        assertFalse(restored.containsKey(notificationPermissionRequestedKey))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `deserialize rejects unsupported version`() {
        PreferencesBackup.deserialize("""{"version": 99, "entries": {}}""")
    }

    @Test(expected = SerializationException::class)
    fun `deserialize rejects malformed json`() {
        PreferencesBackup.deserialize("{not valid json")
    }

    @Test
    fun `deserialize skips malformed typed entries instead of coercing`() {
        val json = """
            {
              "version": 1,
              "entries": {
                "badInt": {"t": "i", "v": "not-a-number"},
                "stringInt": {"t": "i", "v": "42"},
                "badBool": {"t": "b", "v": "true"},
                "badLong": {"t": "l", "v": "999"},
                "badFloat": {"t": "f", "v": "1.5"},
                "badString": {"t": "s", "v": 123},
                "nullVal": {"t": "s", "v": null},
                "validInt": {"t": "i", "v": 7}
              }
            }
        """.trimIndent()

        val restored = PreferencesBackup.deserialize(json)

        assertEquals(mapOf("validInt" to 7), restored)
    }
}
