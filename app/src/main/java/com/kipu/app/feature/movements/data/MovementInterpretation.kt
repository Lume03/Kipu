package com.kipu.app.feature.movements.data

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.auth.data.AuthSessionVerifier
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.movements.domain.LocalRuleParser
import com.kipu.app.feature.movements.domain.DraftField
import com.kipu.app.feature.movements.domain.DraftMerchantSuggestion
import com.kipu.app.feature.movements.domain.DraftStatus
import com.kipu.app.feature.movements.domain.MovementDraft
import com.kipu.app.feature.movements.domain.MovementDraftContext
import com.kipu.app.feature.movements.domain.model.MovementType
import java.time.LocalDate
import javax.inject.Inject
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class InterpretationStatus { LOCAL, AI, OFFLINE, QUOTA, DAILY_LIMIT, CONSENT_OFF, DISABLED, UNAVAILABLE }

internal data class MovementInterpretationResult(
    val drafts: List<MovementDraft>,
    val status: InterpretationStatus = InterpretationStatus.LOCAL,
    val quota: MovementAiQuota? = null,
)

private val aiFields = listOf(DraftField.AMOUNT, DraftField.TYPE, DraftField.CATEGORY)

class MovementInterpretation @Inject constructor(
    private val parser: LocalRuleParser,
    private val consent: MovementAiConsent,
    private val network: AuthSessionVerifier,
    private val api: MovementAiApi,
) {
    internal suspend fun interpret(
        owner: String,
        phrase: String,
        context: MovementDraftContext,
        onRequestingAi: () -> Unit = {},
        isCurrentOwner: () -> Boolean,
    ): MovementInterpretationResult {
        val local = withContext(Dispatchers.Default) { parser.parse(phrase, context) }
        val result = MovementInterpretationResult(local)
        if (local.isNotEmpty() && local.none { draft ->
            aiFields.any { draft.status(it) == DraftStatus.MISSING }
        }) return result
        if (!parser.supports(phrase) || !isCurrentOwner()) return result
        if (!network.isOnline()) return result.copy(status = InterpretationStatus.OFFLINE)
        if (!consent.enabled(owner)) return result.copy(status = InterpretationStatus.CONSENT_OFF)
        if (phrase.codePointCount(0, phrase.length) > 300) return result
        val currency = parser.explicitCurrency(phrase)
            ?: local.mapNotNull { it.currency }.distinct().singleOrNull()
            ?: context.accounts.map { it.currency }.distinct().singleOrNull()
            ?: Currency.PEN
        val accounts = context.accounts.filter { it.currency == currency }
        val request = MovementAiRequest(
            texto = phrase.trim(),
            fecha_hoy = context.today.toString(),
            categorias = context.categories.map { it.name }.toCatalog(),
            cuentas = accounts.map { it.name }.toCatalog(),
            moneda = currency.name,
        )
        try {
            onRequestingAi()
            val status = api.quota(owner)
            status?.blockedStatus()?.let { return result.copy(status = it) }
            val quota = status?.quota ?: return result.copy(status = InterpretationStatus.UNAVAILABLE)
            if (quota.used >= quota.limit) return result.copy(status = InterpretationStatus.QUOTA)
            if (!isCurrentOwner() || !consent.enabled(owner)) return result
            if (!network.isOnline()) return result.copy(status = InterpretationStatus.OFFLINE)
            val response = api.parse(owner, request) ?: return result.copy(status = InterpretationStatus.UNAVAILABLE)
            response.blockedStatus()?.let { return result.copy(status = it) }
            if (response.quota == null) return result.copy(status = InterpretationStatus.UNAVAILABLE)
            val drafts = if (local.isEmpty() || local.size == response.movimientos.size) {
                response.movimientos.mapIndexed { index, suggestion ->
                    val known = local.getOrNull(index)
                    val suggestedAmount = suggestion.monto?.let { (it * 100).roundToLong() }
                    if (local.size > 1 && (known?.amountMinor == null || known.amountMinor != suggestedAmount ||
                        local.count { it.amountMinor == suggestedAmount } != 1)) return@mapIndexed requireNotNull(known)
                    val suggestedType = when (suggestion.tipo) {
                        "ingreso" -> MovementType.INCOME
                        "gasto" -> MovementType.EXPENSE
                        else -> null
                    }
                    val type = known?.type?.takeIf { known.typeIdentified }
                        ?: suggestedType ?: known?.type ?: MovementType.EXPENSE
                    val category = context.categories.singleOrNull {
                        it.name.trim() == suggestion.categoria && (it.type == null || it.type == type)
                    }
                    val account = accounts.singleOrNull {
                        it.name.trim() == suggestion.cuenta && (!it.isCredit || type == MovementType.EXPENSE)
                    }
                    val base = known ?: MovementDraft(type = type, date = context.today, typeIdentified = false)
                    val product = suggestion.producto?.takeIf { type == MovementType.EXPENSE }
                    val useAiMerchant = type == MovementType.EXPENSE && base.merchantId == null
                    val merchantName = suggestion.comercio?.takeIf { useAiMerchant }
                    val resolvedMerchant = merchantName?.let { context.resolveMerchant(it, type) }
                    val merchantId = base.merchantId ?: resolvedMerchant?.id
                    val merchantSuggestion = if (merchantId == null && useAiMerchant) {
                        val spoken = suggestion.comercio_dicho
                        val canonical = suggestion.comercio_sugerido
                        if (spoken != null && canonical != null) DraftMerchantSuggestion(spoken, canonical)
                        else base.merchantSuggestion?.takeIf {
                            merchantName == null || MerchantAliasRules.normalize(merchantName) == MerchantAliasRules.normalize(it.spoken)
                        }
                    } else null
                    val merchantCategory = resolvedMerchant?.categoryId?.let { id ->
                        context.categories.singleOrNull { it.id == id && (it.type == null || it.type == type) }
                    }
                    val provisional = merchantName ?: base.merchantProvisionalText?.takeUnless {
                        product != null && MerchantAliasRules.normalize(it) == MerchantAliasRules.normalize(product)
                    }
                    base.copy(
                        type = type,
                        typeIdentified = base.typeIdentified || suggestedType != null,
                        amountMinor = base.amountMinor ?: suggestedAmount,
                        categoryId = base.categoryId ?: (merchantCategory ?: category)?.id
                            .takeIf { base.categoryAlternatives.isEmpty() },
                        accountId = base.accountId ?: account?.id.takeIf { base.accountAlternatives.isEmpty() },
                        currency = base.currency ?: account?.currency ?: currency.takeIf { known == null },
                        date = if (known != null && (local.size > 1 || parser.explicitDate(phrase, context.today) != null)) known.date
                            else suggestion.fecha?.let(LocalDate::parse) ?: base.date,
                        note = product?.replaceFirstChar(Char::uppercaseChar) ?: base.note.ifBlank { suggestion.nota.orEmpty() },
                        merchantId = merchantId,
                        merchantProvisionalText = (merchantSuggestion?.spoken ?: provisional).takeIf { merchantId == null },
                        merchantSuggestion = merchantSuggestion,
                    )
                }.filter { it.amountMinor != null || it.categoryId != null || it.categoryAlternatives.isNotEmpty() ||
                    it.accountId != null || it.accountAlternatives.isNotEmpty() }
            } else local
            val completed = drafts.ifEmpty { local }
            if (completed == local) return result.copy(status = InterpretationStatus.UNAVAILABLE)
            return MovementInterpretationResult(completed, InterpretationStatus.AI, response.quota)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return result.copy(status = if (network.isOnline()) InterpretationStatus.UNAVAILABLE else InterpretationStatus.OFFLINE)
        }
    }

    private fun MovementAiResponse.blockedStatus(): InterpretationStatus? = when (code) {
        "QUOTA_EXHAUSTED" -> InterpretationStatus.QUOTA
        "DAILY_LIMIT" -> InterpretationStatus.DAILY_LIMIT
        "AI_DISABLED" -> InterpretationStatus.DISABLED
        null -> null
        else -> InterpretationStatus.UNAVAILABLE
    }

    private fun List<String>.toCatalog(): List<String> =
        map(String::trim).filter { it.isNotEmpty() && it.length <= 120 }.distinct().take(100)
}
