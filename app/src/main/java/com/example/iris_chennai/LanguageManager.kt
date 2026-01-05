package com.example.iris_chennai

import android.content.Context
import android.content.SharedPreferences

/**
 * 🌐 LANGUAGE MANAGER - Tamil ↔ English
 */
class LanguageManager(context: Context) {
    
    companion object {
        private const val PREFS_NAME = "iris_language_prefs"
        private const val KEY_LANGUAGE = "selected_language"
        const val ENGLISH = "EN"
        const val TAMIL = "TA"
    }
    
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var _currentLanguage: String = prefs.getString(KEY_LANGUAGE, ENGLISH) ?: ENGLISH
    
    val currentLanguage: String get() = _currentLanguage
    val isEnglish: Boolean get() = _currentLanguage == ENGLISH
    val isTamil: Boolean get() = _currentLanguage == TAMIL
    
    /**
     * Toggle between English and Tamil
     */
    fun toggle(): String {
        _currentLanguage = if (_currentLanguage == ENGLISH) TAMIL else ENGLISH
        prefs.edit().putString(KEY_LANGUAGE, _currentLanguage).apply()
        return _currentLanguage
    }
    
    /**
     * Set specific language
     */
    fun setLanguage(langCode: String) {
        _currentLanguage = if (langCode.uppercase() == TAMIL || langCode.uppercase() == "TAMIL") TAMIL else ENGLISH
        prefs.edit().putString(KEY_LANGUAGE, _currentLanguage).apply()
    }
    
    /**
     * Get localized string for common phrases
     */
    fun getString(key: String): String {
        return if (_currentLanguage == TAMIL) {
            tamilStrings[key] ?: englishStrings[key] ?: key
        } else {
            englishStrings[key] ?: key
        }
    }
    
    private val englishStrings = mapOf(
        "welcome" to "IRIS ready.",
        "language_changed" to "Language changed to English.",
        "stop" to "Stop.",
        "clear" to "Path is clear.",
        "caution" to "Caution.",
        "obstacle_ahead" to "Obstacle ahead.",
        "slow_down" to "Slow down.",
        "error" to "Error. Try again."
    )
    
    private val tamilStrings = mapOf(
        "welcome" to "ஐரிஸ் தயார்.",
        "language_changed" to "மொழி தமிழுக்கு மாற்றப்பட்டது.",
        "stop" to "நில்.",
        "clear" to "பாதை தெளிவாக உள்ளது.",
        "caution" to "எச்சரிக்கை.",
        "obstacle_ahead" to "முன்னால் தடை.",
        "slow_down" to "மெதுவாக.",
        "error" to "பிழை. மீண்டும் முயற்சிக்கவும்."
    )
}
