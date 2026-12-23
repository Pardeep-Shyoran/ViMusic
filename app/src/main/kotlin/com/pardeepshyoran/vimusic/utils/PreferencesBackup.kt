package com.pardeepshyoran.vimusic.utils

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

object PreferencesBackup {
    private const val MAX_JSON_BYTES = 1_048_576 // 1 MiB safety limit
    private const val KEY_VERSION = "version"
    private const val KEY_ENTRIES = "entries"
    private const val CURRENT_VERSION = 1

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    private val EXCLUDED_KEYS = setOf(
        notificationPermissionRequestedKey,
    )

    fun serialize(allEntries: Map<String, *>): String {
        val root = buildJsonObject {
            put(KEY_VERSION, CURRENT_VERSION)
            put(
                KEY_ENTRIES,
                buildJsonObject {
                    allEntries.toSortedMap().forEach { (key, value) ->
                        if (key in EXCLUDED_KEYS || value == null) return@forEach
                        val typed = when (value) {
                            is Boolean -> buildJsonObject { put("t", "b"); put("v", value) }
                            is Int -> buildJsonObject { put("t", "i"); put("v", value) }
                            is Long -> buildJsonObject { put("t", "l"); put("v", value) }
                            is Float -> if (value.isFinite()) {
                                buildJsonObject { put("t", "f"); put("v", value.toDouble()) }
                            } else {
                                null
                            }
                            is String -> buildJsonObject { put("t", "s"); put("v", value) }
                            else -> null
                        }
                        if (typed != null) {
                            put(key, typed)
                        }
                    }
                }
            )
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    fun deserialize(jsonText: String): Map<String, Any> {
        require(jsonText.toByteArray(Charsets.UTF_8).size <= MAX_JSON_BYTES) {
            "Preferences file is too large"
        }
        val root = json.parseToJsonElement(jsonText) as? JsonObject
            ?: error("Preferences backup must be a JSON object")
        val versionPrimitive = root[KEY_VERSION] as? JsonPrimitive
        val version = versionPrimitive?.takeIf { !it.isString }?.intOrNull ?: -1
        require(version == CURRENT_VERSION) {
            "Unsupported preferences backup version: $version"
        }
        val entriesObj = root[KEY_ENTRIES] as? JsonObject
            ?: error("Preferences backup is missing entries")

        val result = linkedMapOf<String, Any>()
        entriesObj.forEach { (key, rawItem) ->
            if (key.isBlank() || key in EXCLUDED_KEYS) return@forEach
            val item = rawItem as? JsonObject ?: return@forEach
            val type = (item["t"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@forEach
            val primitive = item["v"] as? JsonPrimitive ?: return@forEach
            val value: Any? = when (type) {
                "b" -> if (!primitive.isString) primitive.booleanOrNull else null
                "i" -> if (!primitive.isString) primitive.intOrNull else null
                "l" -> if (!primitive.isString) primitive.longOrNull else null
                "f" -> if (!primitive.isString) {
                    primitive.doubleOrNull?.toFloat()?.takeIf { it.isFinite() }
                } else {
                    null
                }
                "s" -> if (primitive.isString) primitive.content else null
                else -> null
            }
            if (value != null) {
                result[key] = value
            }
        }
        return result
    }

    fun exportToJson(preferences: SharedPreferences): String = serialize(preferences.all)

    fun importFromJson(preferences: SharedPreferences, jsonText: String): Int {
        val entries = deserialize(jsonText)
        preferences.edit {
            entries.forEach { (key, value) ->
                when (value) {
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                    is String -> putString(key, value)
                }
            }
        }
        return entries.size
    }
}
