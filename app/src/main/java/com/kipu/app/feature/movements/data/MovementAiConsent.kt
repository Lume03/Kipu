package com.kipu.app.feature.movements.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

@Singleton
class MovementAiConsent @Inject constructor(@ApplicationContext context: Context) {
    private val preferences = context.getSharedPreferences("movement_ai_consent", Context.MODE_PRIVATE)
    private val changes = MutableStateFlow(0L)

    fun enabled(owner: String): Boolean = preferences.getBoolean(owner, false)

    fun observe(owner: String) = changes.map { enabled(owner) }.distinctUntilChanged()

    fun setEnabled(owner: String, enabled: Boolean) {
        preferences.edit().putBoolean(owner, enabled).apply()
        changes.update { it + 1 }
    }
}
