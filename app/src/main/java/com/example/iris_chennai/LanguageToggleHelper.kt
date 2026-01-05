package com.example.iris_chennai

import android.view.View
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup

/**
 * ═══════════════════════════════════════════════════════════════
 * 🔘 LANGUAGE TOGGLE HELPER
 * 
 * Integrates language toggle UI with Brain 2 controller
 * ═══════════════════════════════════════════════════════════════
 */
class LanguageToggleHelper(
    private val toggleGroup: MaterialButtonToggleGroup,
    private val btnEnglish: MaterialButton,
    private val btnTamil: MaterialButton,
    private val brain2Controller: Brain2Controller
) {
    
    init {
        setupToggle()
    }
    
    private fun setupToggle() {
        // Set initial state based on saved preference
        val currentLang = brain2Controller.languageManager.currentLanguage
        if (currentLang == LanguageManager.TAMIL) {
            toggleGroup.check(btnTamil.id)
        } else {
            toggleGroup.check(btnEnglish.id)
        }
        
        // Setup listener
        toggleGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) {
                when (checkedId) {
                    btnEnglish.id -> {
                        brain2Controller.languageManager.setLanguage(LanguageManager.ENGLISH)
                        brain2Controller.speak(
                            brain2Controller.languageManager.getString("language_changed")
                        )
                    }
                    btnTamil.id -> {
                        brain2Controller.languageManager.setLanguage(LanguageManager.TAMIL)
                        brain2Controller.speak(
                            brain2Controller.languageManager.getString("language_changed")
                        )
                    }
                }
            }
        }
        
        // Accessibility
        btnEnglish.contentDescription = "Switch to English language"
        btnTamil.contentDescription = "Switch to Tamil language"
    }
    
    /**
     * Update UI to reflect current language (call after external changes)
     */
    fun syncWithController() {
        val currentLang = brain2Controller.languageManager.currentLanguage
        if (currentLang == LanguageManager.TAMIL) {
            toggleGroup.check(btnTamil.id)
        } else {
            toggleGroup.check(btnEnglish.id)
        }
    }
}
