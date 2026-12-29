// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

enum class AppLanguage(val code: String, val nativeLabel: String) {
    EN("en", "English"),
    TE("te", "తెలుగు"),
    HI("hi", "हिन्दी");

    companion object {
        fun fromCode(code: String): AppLanguage = entries.firstOrNull { it.code == code } ?: EN
    }
}

data class LemonnStrings(
    val convert: String,
    val tools: String,
    val actions: String,
    val chooseFile: String,
    val chooseAnother: String,
    val cancel: String,
    val circle: String,
    val history: String,
    val settings: String,
    val recentFiles: String,
    val searchTools: String,
    val searchPlaceholder: String,
    val language: String,
    val languageSubtitle: String,
    val savedPresets: String,
    val savedTo: String,
    val sizeLabel: String,
    val savedLabel: String,
    val filesAndStorage: String,
    val preferences: String,
    val notifications: String,
    val helpAndUpdates: String,
    val about: String,
    val replaceOriginal: String,
    val privateVault: String,
    val duplicateFinder: String,
    val keepHistory: String,
    val soundEffects: String,
    val formatGuide: String,
    val updates: String,
    val appTour: String,
    val diagnostics: String,
    val aboutAndIntro: String,
    val privacy: String,
    val openLabel: String,
    val scanLabel: String,
    val clearAll: String,
)

private val EN_STRINGS = LemonnStrings(
    convert = "Convert",
    tools = "Tools",
    actions = "Actions",
    chooseFile = "Choose a file",
    chooseAnother = "Choose another file",
    cancel = "Cancel",
    circle = "Circle",
    history = "History",
    settings = "Settings",
    recentFiles = "Recent",
    searchTools = "Search tools",
    searchPlaceholder = "Search PNG, OCR, QR, PDF, GIF, ZIP…",
    language = "Language",
    languageSubtitle = "App display language",
    savedPresets = "Saved presets",
    savedTo = "Save to",
    sizeLabel = "Size",
    savedLabel = "Saved",
    filesAndStorage = "FILES & STORAGE",
    preferences = "PREFERENCES",
    notifications = "NOTIFICATIONS",
    helpAndUpdates = "HELP & UPDATES",
    about = "ABOUT",
    replaceOriginal = "Replace original",
    privateVault = "Private Vault",
    duplicateFinder = "Duplicate finder",
    keepHistory = "Keep history",
    soundEffects = "Sound effects",
    formatGuide = "Format & tool guide",
    updates = "Updates",
    appTour = "App tour",
    diagnostics = "Diagnostics",
    aboutAndIntro = "About & intro",
    privacy = "Privacy",
    openLabel = "Open",
    scanLabel = "Scan",
    clearAll = "Clear all",
)

private val TE_STRINGS = LemonnStrings(
    convert = "మార్చండి",
    tools = "టూల్స్",
    actions = "యాక్షన్స్",
    chooseFile = "ఫైల్ ఎంచుకోండి",
    chooseAnother = "మరో ఫైల్ ఎంచుకోండి",
    cancel = "రద్దు",
    circle = "సర్కిల్",
    history = "హిస్టరీ",
    settings = "సెట్టింగ్స్",
    recentFiles = "ఇటీవలివి",
    searchTools = "టూల్స్ వెతకండి",
    searchPlaceholder = "PNG, OCR, QR, PDF, GIF వెతకండి…",
    language = "భాష",
    languageSubtitle = "యాప్ భాష",
    savedPresets = "సేవ్ చేసిన ప్రీసెట్స్",
    savedTo = "సేవ్ ఫోల్డర్",
    sizeLabel = "సైజ్",
    savedLabel = "తగ్గింది",
    filesAndStorage = "ఫైల్స్ & స్టోరేజ్",
    preferences = "ప్రాధాన్యతలు",
    notifications = "నోటిఫికేషన్స్",
    helpAndUpdates = "సహాయం & అప్‌డేట్స్",
    about = "గురించి",
    replaceOriginal = "పాత ఫైల్ మార్చండి",
    privateVault = "ప్రైవేట్ వాల్ట్",
    duplicateFinder = "డూప్లికేట్ ఫైండర్",
    keepHistory = "హిస్టరీ సేవ్ చేయండి",
    soundEffects = "సౌండ్ ఎఫెక్ట్స్",
    formatGuide = "ఫార్మాట్ గైడ్",
    updates = "అప్‌డేట్స్",
    appTour = "యాప్ టూర్",
    diagnostics = "డయాగ్నోస్టిక్స్",
    aboutAndIntro = "యాప్ గురించి",
    privacy = "ప్రైవసీ",
    openLabel = "తెరవండి",
    scanLabel = "స్కాన్",
    clearAll = "అన్నీ తొలగించు",
)

private val HI_STRINGS = LemonnStrings(
    convert = "कन्वर्ट",
    tools = "टूल्स",
    actions = "एक्शन्स",
    chooseFile = "फ़ाइल चुनें",
    chooseAnother = "दूसरी फ़ाइल चुनें",
    cancel = "रद्द करें",
    circle = "सर्कल",
    history = "हिस्ट्री",
    settings = "सेटिंग्स",
    recentFiles = "हाल की",
    searchTools = "टूल खोजें",
    searchPlaceholder = "PNG, OCR, QR, PDF, GIF खोजें…",
    language = "भाषा",
    languageSubtitle = "ऐप की भाषा",
    savedPresets = "सेव्ड प्रीसेट",
    savedTo = "सेव फ़ोल्डर",
    sizeLabel = "साइज़",
    savedLabel = "बचत",
    filesAndStorage = "फ़ाइलें और स्टोरेज",
    preferences = "प्राथमिकताएं",
    notifications = "सूचनाएं",
    helpAndUpdates = "मदद और अपडेट",
    about = "परिचय",
    replaceOriginal = "मूल फ़ाइल बदलें",
    privateVault = "प्राइवेट वॉल्ट",
    duplicateFinder = "डुप्लिकेट फ़ाइंडर",
    keepHistory = "हिस्ट्री सहेजें",
    soundEffects = "साउंड इफ़ेक्ट्स",
    formatGuide = "फ़ॉर्मेट गाइड",
    updates = "अपडेट",
    appTour = "ऐप टूर",
    diagnostics = "डायग्नोस्टिक्स",
    aboutAndIntro = "परिचय और जानकारी",
    privacy = "प्राइवेसी",
    openLabel = "खोलें",
    scanLabel = "स्कैन",
    clearAll = "सब हटाएं",
)

fun stringsForLanguage(code: String): LemonnStrings = when (AppLanguage.fromCode(code)) {
    AppLanguage.EN -> EN_STRINGS
    AppLanguage.TE -> TE_STRINGS
    AppLanguage.HI -> HI_STRINGS
}

val LocalLemonnStrings = staticCompositionLocalOf { EN_STRINGS }

@Composable
fun ProvideLemonnStrings(languageCode: String, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalLemonnStrings provides stringsForLanguage(languageCode),
        content = content,
    )
}
