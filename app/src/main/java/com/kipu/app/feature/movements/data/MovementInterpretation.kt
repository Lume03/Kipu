package com.kipu.app.feature.movements.data

import com.kipu.app.feature.auth.data.AuthSessionVerifier
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.movements.domain.DraftField
import com.kipu.app.feature.movements.domain.DraftMerchantSuggestion
import com.kipu.app.feature.movements.domain.DraftStatus
import com.kipu.app.feature.movements.domain.LocalActionExtractor
import com.kipu.app.feature.movements.domain.LocalIntent
import com.kipu.app.feature.movements.domain.LocalIntentClassifier
import com.kipu.app.feature.movements.domain.LocalRuleParser
import com.kipu.app.feature.movements.domain.MovementDraft
import com.kipu.app.feature.movements.domain.MovementAmountReview
import com.kipu.app.feature.movements.domain.MovementDraftContext
import com.kipu.app.feature.movements.domain.MovementLexicon
import com.kipu.app.feature.movements.domain.UnsupportedActionReason
import com.kipu.app.feature.movements.domain.model.MovementType
import java.time.LocalDate
import javax.inject.Inject
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class InterpretationStatus { LOCAL, AI, OFFLINE, QUOTA, DAILY_LIMIT, CONSENT_OFF, DISABLED, UNAVAILABLE }

internal data class MovementInterpretationResult(
    val proposal: ActionProposal,
    val status: InterpretationStatus = InterpretationStatus.LOCAL,
    val quota: MovementAiQuota? = null,
) {
    constructor(
        drafts: List<MovementDraft>,
        status: InterpretationStatus = InterpretationStatus.LOCAL,
        quota: MovementAiQuota? = null,
    ) : this(ActionProposal.Movements(drafts), status, quota)

    val drafts: List<MovementDraft> get() = (proposal as? ActionProposal.Movements)?.drafts.orEmpty()
}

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
        val joinedPhrase = parser.joinSpokenNumbers(phrase)
        if (LocalIntentClassifier.isExistingEntityMutation(joinedPhrase)) {
            return MovementInterpretationResult(ActionProposal.Unsupported(UnsupportedActionReason.NO_ACTION))
        }
        val intent = LocalIntentClassifier.classify(joinedPhrase, context.accounts)
        val isMovement = intent == LocalIntent.MOVIMIENTOS
        if (isMovement && LocalActionExtractor.hasOtherCurrency(joinedPhrase)) {
            return MovementInterpretationResult(ActionProposal.Unsupported(UnsupportedActionReason.OTHER_CURRENCY))
        }
        if (isMovement && parser.hasFutureDate(joinedPhrase, context.today)) {
            val futureProposal = if (parser.hasMovementSignal(joinedPhrase)) {
                ActionProposal.Unsupported(UnsupportedActionReason.FUTURE_DATE)
            } else {
                ActionProposal.Movements(emptyList())
            }
            return MovementInterpretationResult(futureProposal)
        }
        val proposal = withContext(Dispatchers.Default) {
            if (isMovement) ActionProposal.Movements(parser.parse(phrase, context))
            else LocalActionExtractor.extract(intent, phrase, context, parser, LocalActionExtractor.currency(phrase, context, parser))
        }
        val result = MovementInterpretationResult(proposal)
        val local = result.drafts
        if (isMovement) {
            if (local.isNotEmpty() && local.none { draft ->
                aiFields.any { draft.status(it) == DraftStatus.MISSING } ||
                    (local.size == 1 && MovementAmountReview.needsAi(phrase, draft, context, parser)) ||
                    (draft.merchantId == null && draft.merchantProvisionalText != null &&
                        draft.merchantSuggestion == null && draft.categoryAlternatives.isEmpty() &&
                        draft.note.isNotBlank() && !draft.note.equals(draft.merchantProvisionalText, ignoreCase = true))
            }) return result
        } else {
            if (intent == LocalIntent.AMBIGUA && LocalIntentClassifier.hasMixedClauses(joinedPhrase, context.accounts)) return result
            if (LocalActionExtractor.isComplete(proposal, phrase)) return result
        }
        if (!isCurrentOwner()) return result
        if (!network.isOnline()) return result.copy(status = InterpretationStatus.OFFLINE)
        if (!consent.enabled(owner)) return result.copy(status = InterpretationStatus.CONSENT_OFF)
        if (phrase.codePointCount(0, phrase.length) > 300) return result
        val useActionEndpoint = !isMovement || local.isEmpty() ||
            local.none { it.typeIdentified || it.categoryId != null || it.categoryAlternatives.isNotEmpty() } ||
            LocalIntentClassifier.mayNeedActionEndpoint(joinedPhrase, context.accounts)
        val currency = (proposal as? ActionProposal.Draft)?.currency
            ?: parser.explicitCurrency(phrase)
            ?: local.mapNotNull { it.currency }.distinct().singleOrNull()
            ?: LocalActionExtractor.currency(phrase, context, parser)
        val accounts = context.accounts.filter { it.currency == currency }
        val accountNames = accounts.map { it.name }.toCatalog()
        val singleKnownType = local.singleOrNull()?.takeIf { isMovement && it.typeIdentified }?.type
        val request = MovementAiRequest(
            texto = phrase.trim(),
            fecha_hoy = context.today.toString(),
            categorias = context.categories.filter {
                when {
                    intent == LocalIntent.PRESUPUESTO -> it.type == null || it.type == MovementType.EXPENSE
                    singleKnownType == MovementType.INCOME -> it.type == null || it.type == MovementType.INCOME
                    else -> true
                }
            }.map { it.name }.toCatalog(),
            cuentas = accountNames,
            moneda = currency.name,
            cuentas_detalle = if (!useActionEndpoint) null else accounts.map { it.toActionAiAccount() }
                .filter { it.nombre in accountNames }.distinct().take(100),
        )
        try {
            onRequestingAi()
            val status = if (!useActionEndpoint) api.quota(owner) else api.actionQuota(owner)
            status?.code.blockedStatus()?.let { return result.copy(status = it) }
            val quota = status?.quota ?: return result.copy(status = InterpretationStatus.UNAVAILABLE)
            if (quota.used >= quota.limit) return result.copy(status = InterpretationStatus.QUOTA)
            if (!isCurrentOwner() || !consent.enabled(owner)) return result
            if (!network.isOnline()) return result.copy(status = InterpretationStatus.OFFLINE)
            val response = if (!useActionEndpoint) api.parse(owner, request) else {
                val action = api.interpretAction(owner, request) ?: return result.copy(status = InterpretationStatus.UNAVAILABLE)
                action.code.blockedStatus()?.let { return result.copy(status = it) }
                val actionQuota = action.quota ?: return result.copy(status = InterpretationStatus.UNAVAILABLE)
                if (!isCurrentOwner() || !consent.enabled(owner)) return result
                val completed = action.toProposal(proposal, context, accounts, currency, joinedPhrase)
                if (completed != null) return MovementInterpretationResult(completed, InterpretationStatus.AI, actionQuota)
                if ((intent != LocalIntent.AMBIGUA && !isMovement) || action.accion != "movimientos") {
                    return result.copy(status = InterpretationStatus.UNAVAILABLE)
                }
                MovementAiResponse(action.movimientos.orEmpty(), actionQuota)
            } ?: return result.copy(status = InterpretationStatus.UNAVAILABLE)
            if (!isCurrentOwner() || !consent.enabled(owner)) return result
            response.code.blockedStatus()?.let { return result.copy(status = it) }
            if (response.quota == null) return result.copy(status = InterpretationStatus.UNAVAILABLE)
            val drafts = mergeMovementSuggestions(phrase, joinedPhrase, context, accounts, currency, local, response.movimientos)
            val completed = drafts.ifEmpty { local }
            val hadMissingAiField = local.isEmpty() || local.any { draft -> aiFields.any { draft.status(it) == DraftStatus.MISSING } }
            if (completed == local && hadMissingAiField) return result.copy(status = InterpretationStatus.UNAVAILABLE)
            return MovementInterpretationResult(completed, InterpretationStatus.AI, response.quota)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return result.copy(status = if (network.isOnline()) InterpretationStatus.UNAVAILABLE else InterpretationStatus.OFFLINE)
        }
    }

    internal fun mergeMovementSuggestions(
        phrase: String,
        joinedPhrase: String,
        context: MovementDraftContext,
        accounts: List<com.kipu.app.feature.movements.domain.DraftAccount>,
        currency: com.kipu.app.core.finance.domain.model.Currency,
        local: List<MovementDraft>,
        suggestions: List<MovementAiSuggestion>,
        keepIncomplete: Boolean = false,
    ): List<MovementDraft> {
        val explicitDate = parser.movementDateIn(MerchantAliasRules.normalize(joinedPhrase), context.today).date
        return if (local.isEmpty() || local.size == suggestions.size) {
            suggestions.mapIndexed { index, suggestion ->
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
                val explicitNote = suggestion.nota?.takeIf { note ->
                    note.isNotBlank() && Regex(
                        """\bnota\s*:?\s+["«]?${Regex.escape(note)}(?![\p{L}\p{N}])""",
                        RegexOption.IGNORE_CASE,
                    ).containsMatchIn(phrase)
                }
                val useAiMerchant = type == MovementType.EXPENSE && base.merchantId == null
                val merchantName = suggestion.comercio?.takeIf { useAiMerchant }
                val canonical = suggestion.comercio_sugerido
                val resolvedMerchant = merchantName?.let { name ->
                    context.resolveMerchant(name, type)?.takeUnless { match ->
                        val matched = MerchantAliasRules.normalize(match.name)
                        val requested = MerchantAliasRules.normalize(name)
                        (matched == "uber" && MovementLexicon.uberFoodBrand.matches(requested)) ||
                            (canonical != null && matched != requested &&
                                matched != MerchantAliasRules.normalize(canonical))
                    }
                }
                val merchantId = base.merchantId ?: resolvedMerchant?.id
                val merchantSuggestion = if (merchantId == null && useAiMerchant) {
                    val spoken = suggestion.comercio_dicho
                    if (spoken != null && canonical != null) DraftMerchantSuggestion(spoken, canonical)
                    else base.merchantSuggestion?.takeIf {
                        merchantName == null || MerchantAliasRules.normalize(merchantName) == MerchantAliasRules.normalize(it.spoken)
                    }
                } else null
                val merchantCategory = resolvedMerchant?.categoryId?.let { id ->
                    context.categories.singleOrNull { it.id == id && (it.type == null || it.type == type) }
                }
                val provisional = merchantName ?: base.merchantProvisionalText?.takeUnless { prev ->
                    (product != null && MerchantAliasRules.normalize(prev) == MerchantAliasRules.normalize(product)) ||
                        (suggestion.comercio == null && suggestion.comercio_dicho == null &&
                            base.merchantSuggestion == null &&
                            (category != null || product != null) &&
                            !phrase.contains(prev))
                }
                base.copy(
                    type = type,
                    typeIdentified = base.typeIdentified || suggestedType != null,
                    amountMinor = base.amountMinor ?: suggestedAmount,
                    amountAlternativeMinor = suggestion.monto_alternativo
                        ?.takeIf { it.isFinite() && it > 0 && it <= 999_999_999.99 }
                        ?.let { (it * 100).roundToLong() }
                        ?.takeIf { it > 0 && suggestedAmount != null && it != suggestedAmount &&
                            (base.amountMinor == null || base.amountMinor == suggestedAmount) },
                    categoryId = base.categoryId ?: (merchantCategory ?: category)?.id
                        .takeIf { base.categoryAlternatives.isEmpty() },
                    accountId = base.accountId ?: account?.id.takeIf { base.accountAlternatives.isEmpty() },
                    currency = base.currency ?: account?.currency ?: currency.takeIf { known == null },
                    date = if (known != null && (local.size > 1 || explicitDate != null)) known.date
                        else explicitDate.takeIf { suggestions.size == 1 } ?: suggestion.fecha?.let(LocalDate::parse) ?: base.date,
                    note = explicitNote ?: product?.replaceFirstChar(Char::uppercaseChar)
                        ?: base.note.ifBlank { suggestion.nota.orEmpty() },
                    merchantId = merchantId,
                    merchantProvisionalText = (merchantSuggestion?.spoken ?: provisional).takeIf { merchantId == null },
                    merchantSuggestion = merchantSuggestion,
                    merchantSuggestedDomain = suggestion.dominio_sugerido.takeIf { merchantId == null && useAiMerchant },
                )
            }.filter { keepIncomplete || it.amountMinor != null || it.categoryId != null || it.categoryAlternatives.isNotEmpty() ||
                it.accountId != null || it.accountAlternatives.isNotEmpty() }
        } else local
    }

    private fun String?.blockedStatus(): InterpretationStatus? = when (this) {
        "QUOTA_EXHAUSTED" -> InterpretationStatus.QUOTA
        "DAILY_LIMIT" -> InterpretationStatus.DAILY_LIMIT
        "AI_DISABLED" -> InterpretationStatus.DISABLED
        null -> null
        else -> InterpretationStatus.UNAVAILABLE
    }

    private fun List<String>.toCatalog(): List<String> =
        map(String::trim).filter { it.isNotEmpty() && it.length <= 120 }.distinct().take(100)
}
