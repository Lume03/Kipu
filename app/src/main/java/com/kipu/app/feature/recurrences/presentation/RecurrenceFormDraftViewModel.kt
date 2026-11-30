package com.kipu.app.feature.recurrences.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import com.kipu.app.core.navigation.ActionDraftHandoff
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.recurrences.domain.RecurrenceDraft
import com.kipu.app.feature.recurrences.domain.buildRecurrenceDraft
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
internal class RecurrenceFormDraftViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    session: SessionCoordinator,
    handoff: ActionDraftHandoff,
) : ViewModel() {
    data class Prefill(val owner: String, val draft: RecurrenceDraft?)

    private val _prefill = MutableStateFlow<Prefill?>(null)
    val prefill = _prefill.asStateFlow()
    val access = session.localAccess

    init {
        viewModelScope.launch {
            access.collect { current ->
                val owner = (current as? LocalAccess.Available)?.userId ?: return@collect
                if (_prefill.value != null) return@collect
                val restoredOwner = savedStateHandle.get<String>("recurrence.actionDraftOwner")
                val proposal = if (restoredOwner == null) {
                    savedStateHandle["recurrence.actionDraftOwner"] = owner
                    val id = savedStateHandle.get<String>("recurrenceDraftId")
                    id?.let { handoff.take(it, owner) } as? ActionProposal.Subscription
                } else null
                _prefill.value = Prefill(restoredOwner ?: owner, proposal?.toRecurrenceDraft())
            }
        }
    }
}

private fun ActionProposal.Subscription.toRecurrenceDraft(): RecurrenceDraft {
    val date = nextDueDate ?: LocalDate.now(LIMA_BUSINESS_ZONE)
    val customConcept = concept?.takeUnless { it.equals(merchant?.name, ignoreCase = true) }
    return buildRecurrenceDraft(
        concept = concept ?: merchant?.name.orEmpty(),
        type = if (income) "INCOME" else "EXPENSE",
        amountMinor = amountMinor ?: 0L,
        currency = currency.name,
        sourceAccountId = accountId,
        destinationAccountId = null,
        categoryId = categoryId.takeUnless { income },
        merchantId = merchant?.id.takeIf { customConcept == null },
        merchantProvisionalText = if (income) null else customConcept ?: merchant?.takeIf { it.id == null }?.name,
        amountMode = if (approximate) "APPROXIMATE" else "FIXED",
        frequency = cadence?.frequency?.formValue ?: "MONTHLY",
        customInterval = cadence?.interval?.toLong() ?: 1L,
        customUnit = cadence?.customUnit.orEmpty(),
        startDate = date,
        nextDueDate = date,
        reminderLeadDays = 2,
    )
}
