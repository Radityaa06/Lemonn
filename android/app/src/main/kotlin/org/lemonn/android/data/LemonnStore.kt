// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.lemonn.android.model.HistoryEntry
import org.lemonn.android.model.LemonnPreset
import org.lemonn.android.model.LemonnSettings
import org.lemonn.android.model.PresetDefaults

class LemonnStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSettings(): LemonnSettings = LemonnSettings(
        hasCompletedIntro = prefs.getBoolean(KEY_COMPLETED_INTRO, false),
        hasCompletedTour = prefs.getBoolean(KEY_COMPLETED_TOUR, false),
        hasSentWelcomeNotification = prefs.getBoolean(KEY_SENT_WELCOME_NOTIFICATION, false),
        lastSeenVersionCode = prefs.getLong(KEY_LAST_VERSION_CODE, -1L),
        lastSeenUpdateTimeMs = prefs.getLong(KEY_LAST_UPDATE_TIME_MS, 0L),
        outputTreeUri = prefs.getString(KEY_OUTPUT_TREE_URI, null),
        outputFolderLabel = prefs.getString(KEY_OUTPUT_FOLDER_LABEL, DEFAULT_FOLDER_LABEL) ?: DEFAULT_FOLDER_LABEL,
        replaceOriginal = prefs.getBoolean(KEY_REPLACE_ORIGINAL, false),
        keepHistory = prefs.getBoolean(KEY_KEEP_HISTORY, true),
        soundEffectsEnabled = prefs.getBoolean(KEY_SOUND_EFFECTS, true),
        languageCode = prefs.getString(KEY_LANGUAGE_CODE, "en") ?: "en",
    )

    fun saveSettings(settings: LemonnSettings) {
        prefs.edit()
            .putBoolean(KEY_COMPLETED_INTRO, settings.hasCompletedIntro)
            .putBoolean(KEY_COMPLETED_TOUR, settings.hasCompletedTour)
            .putBoolean(KEY_SENT_WELCOME_NOTIFICATION, settings.hasSentWelcomeNotification)
            .putLong(KEY_LAST_VERSION_CODE, settings.lastSeenVersionCode)
            .putLong(KEY_LAST_UPDATE_TIME_MS, settings.lastSeenUpdateTimeMs)
            .putString(KEY_OUTPUT_TREE_URI, settings.outputTreeUri)
            .putString(KEY_OUTPUT_FOLDER_LABEL, settings.outputFolderLabel)
            .putBoolean(KEY_REPLACE_ORIGINAL, settings.replaceOriginal)
            .putBoolean(KEY_KEEP_HISTORY, settings.keepHistory)
            .putBoolean(KEY_SOUND_EFFECTS, settings.soundEffectsEnabled)
            .putString(KEY_LANGUAGE_CODE, settings.languageCode)
            .apply()
    }

    fun loadHistory(): List<HistoryEntry> {
        val raw = prefs.getString(KEY_HISTORY_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        HistoryEntry(
                            id = o.getString("id"),
                            outputName = o.getString("outputName"),
                            summary = o.getString("summary"),
                            timestampMillis = o.optLong("timestampMillis", 0L),
                            outputUriString = o.optString("outputUriString").takeIf { it.isNotEmpty() },
                            outputMimeType = o.optString("outputMimeType").takeIf { it.isNotEmpty() },
                            sizeBytes = o.optLong("sizeBytes", 0L),
                            checkPassed = o.optBoolean("checkPassed", true),
                            savedLocation = o.optString("savedLocation", DEFAULT_FOLDER_LABEL).ifEmpty { DEFAULT_FOLDER_LABEL },
                            actionName = o.optString("actionName").takeIf { it.isNotEmpty() },
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveHistory(entries: List<HistoryEntry>) {
        val arr = JSONArray()
        entries.take(MAX_HISTORY_ITEMS).forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("outputName", e.outputName)
                    put("summary", e.summary)
                    put("timestampMillis", e.timestampMillis)
                    put("outputUriString", e.outputUriString ?: "")
                    put("outputMimeType", e.outputMimeType ?: "")
                    put("sizeBytes", e.sizeBytes)
                    put("checkPassed", e.checkPassed)
                    put("savedLocation", e.savedLocation)
                    put("actionName", e.actionName ?: "")
                },
            )
        }
        prefs.edit().putString(KEY_HISTORY_JSON, arr.toString()).apply()
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY_JSON).apply()
    }

    fun loadPresets(): List<LemonnPreset> {
        val raw = prefs.getString(KEY_PRESETS_JSON, null) ?: return PresetDefaults.initial
        return runCatching {
            val arr = JSONArray(raw)
            if (arr.length() == 0) return emptyList()
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val target = if (o.has("targetBytes") && !o.isNull("targetBytes")) {
                        o.getLong("targetBytes").takeIf { it > 0L }
                    } else null
                    add(
                        LemonnPreset(
                            id = o.getString("id"),
                            label = o.getString("label"),
                            actionName = o.getString("actionName"),
                            targetBytes = target,
                        ),
                    )
                }
            }
        }.getOrDefault(PresetDefaults.initial)
    }

    fun savePresets(presets: List<LemonnPreset>) {
        val arr = JSONArray()
        presets.take(12).forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("label", p.label)
                    put("actionName", p.actionName)
                    if (p.targetBytes != null && p.targetBytes > 0L) {
                        put("targetBytes", p.targetBytes)
                    } else {
                        put("targetBytes", JSONObject.NULL)
                    }
                },
            )
        }
        prefs.edit().putString(KEY_PRESETS_JSON, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "lemonn_prefs"
        private const val KEY_COMPLETED_INTRO = "completed_intro"
        private const val KEY_COMPLETED_TOUR = "completed_tour"
        private const val KEY_SENT_WELCOME_NOTIFICATION = "sent_welcome_notification"
        private const val KEY_LAST_VERSION_CODE = "last_seen_version_code"
        private const val KEY_LAST_UPDATE_TIME_MS = "last_seen_update_time_ms"
        private const val KEY_OUTPUT_TREE_URI = "output_tree_uri"
        private const val KEY_OUTPUT_FOLDER_LABEL = "output_folder_label"
        private const val KEY_REPLACE_ORIGINAL = "replace_original"
        private const val KEY_KEEP_HISTORY = "keep_history"
        private const val KEY_SOUND_EFFECTS = "sound_effects"
        private const val KEY_LANGUAGE_CODE = "language_code"
        private const val KEY_HISTORY_JSON = "history_json"
        private const val KEY_PRESETS_JSON = "presets_json"
        private const val DEFAULT_FOLDER_LABEL = "Downloads/Lemonn"
        private const val MAX_HISTORY_ITEMS = 100
    }
}
