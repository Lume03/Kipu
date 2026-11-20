package com.kipu.app.feature.auth.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.navigation.AUTH_LOGIN_ROUTE
import com.kipu.app.navigation.DeepLinkResult
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AuthCallbackState(val handledCallback: Boolean = false, val targetRoute: String? = null)

@HiltViewModel
class AuthCallbackViewModel @Inject constructor() : ViewModel() {
    private val _state = MutableStateFlow(AuthCallbackState())
    val state = _state.asStateFlow()
    private var installation: Job? = null
    fun handle(link: DeepLinkResult?, restoration: Job?) {
        if (link != DeepLinkResult.ConfirmEmail || installation?.isActive == true) return
        _state.value = AuthCallbackState(handledCallback = true)
        installation = viewModelScope.launch {
            restoration?.cancelAndJoin()
            _state.value = AuthCallbackState(handledCallback = true, targetRoute = AUTH_LOGIN_ROUTE)
        }
    }

    fun consumeNavigation() {
        _state.value = _state.value.copy(targetRoute = null)
    }
}
