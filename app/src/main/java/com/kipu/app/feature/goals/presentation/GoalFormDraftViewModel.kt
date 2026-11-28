package com.kipu.app.feature.goals.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.navigation.ActionDraftHandoff
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.movements.domain.ActionProposal
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
internal class GoalFormDraftViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val session: SessionCoordinator,
    handoff: ActionDraftHandoff,
) : ViewModel() {
    data class Draft(val owner: String, val proposal: ActionProposal.Goal?)

    private val _draft = MutableStateFlow<Draft?>(null)
    val draft = _draft.asStateFlow()
    val access = session.localAccess

    init {
        viewModelScope.launch {
            access.collect { access ->
                val owner = (access as? LocalAccess.Available)?.userId ?: return@collect
                if (_draft.value != null) return@collect
                val restoredOwner = savedStateHandle.get<String>(DRAFT_OWNER)
                val proposal = if (restoredOwner == null) {
                    savedStateHandle[DRAFT_OWNER] = owner
                    savedStateHandle.get<String>("draft")?.let { handoff.take(it, owner) } as? ActionProposal.Goal
                } else null
                _draft.value = Draft(restoredOwner ?: owner, proposal)
            }
        }
    }

    fun isCurrentOwner(owner: String?): Boolean =
        owner != null && (access.value as? LocalAccess.Available)?.userId == owner

    private companion object {
        const val DRAFT_OWNER = "goal.actionDraftOwner"
    }
}
