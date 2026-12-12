package com.kipu.app.feature.receipts.domain

/** How many images the gallery picker lets the person read at once. */
const val RECEIPT_BATCH_MAX = 5

/** What happened to one image of a multi-image upload. */
sealed interface ReceiptBatchOutcome {
    data class Added(val candidate: ReceiptCandidate) : ReceiptBatchOutcome
    /** The same receipt was already waiting in the inbox; it joins the review queue without a copy. */
    data class AlreadyPending(val candidate: ReceiptCandidate) : ReceiptBatchOutcome
    /** The person had discarded this receipt; it can be recovered from the batch screen. */
    data class Discarded(val candidate: ReceiptCandidate, val recovered: Boolean = false) : ReceiptBatchOutcome
    /** Already registered as a movement; it is never added again. */
    data class Registered(val candidate: ReceiptCandidate, val movementId: String?) : ReceiptBatchOutcome
    /** Duplicate of something Kipu has but can no longer show (for example a merged capture). */
    data object AlreadyInKipu : ReceiptBatchOutcome
    data object NotYape : ReceiptBatchOutcome
    data object Unreadable : ReceiptBatchOutcome
    data object Unsupported : ReceiptBatchOutcome
    data object Failed : ReceiptBatchOutcome
}

data class ReceiptBatchItem(val uri: String, val outcome: ReceiptBatchOutcome? = null)

enum class ReceiptBatchChipTone { Neutral, Warning, Discarded, Registered }

data class ReceiptBatchChip(val label: String, val tone: ReceiptBatchChipTone)

/**
 * Images picked together; each one is read in order and gets its outcome as soon as it is known.
 * [recovered] keeps the order in which discarded receipts were brought back, so they join the cord last.
 */
data class ReceiptBatch(val items: List<ReceiptBatchItem>, val recovered: List<String> = emptyList()) {
    val finished: Boolean get() = items.all { it.outcome != null }

    /** Receipts that will be reviewed: new and already pending in reading order, then the recovered ones. */
    val inQueue: List<ReceiptCandidate>
        get() = (items.mapNotNull {
            when (val o = it.outcome) {
                is ReceiptBatchOutcome.Added -> o.candidate
                is ReceiptBatchOutcome.AlreadyPending -> o.candidate
                else -> null
            }
        } + recovered.mapNotNull { id ->
            items.firstNotNullOfOrNull { (it.outcome as? ReceiptBatchOutcome.Discarded)?.candidate?.takeIf { c -> c.id == id } }
        }).distinctBy { it.id }

    val discardedLeft: List<ReceiptCandidate>
        get() = items.mapNotNull { (it.outcome as? ReceiptBatchOutcome.Discarded)?.takeIf { d -> !d.recovered }?.candidate }
            .distinctBy { it.id }

    val registered: List<ReceiptBatchOutcome.Registered>
        get() = items.mapNotNull { it.outcome as? ReceiptBatchOutcome.Registered }
            .distinctBy { it.candidate.id }

    /** Images that were already in Kipu and may need a decision (recover or look at the movement). */
    val hasDecisions: Boolean
        get() = items.any { it.outcome is ReceiptBatchOutcome.Discarded || it.outcome is ReceiptBatchOutcome.Registered }

    fun withOutcome(index: Int, outcome: ReceiptBatchOutcome): ReceiptBatch =
        copy(items = items.mapIndexed { i, item -> if (i == index) item.copy(outcome = outcome) else item })

    fun withRecovered(candidateId: String): ReceiptBatch = copy(
        items = items.map { item ->
            val o = item.outcome
            if (o is ReceiptBatchOutcome.Discarded && o.candidate.id == candidateId) item.copy(outcome = o.copy(recovered = true)) else item
        },
        recovered = if (candidateId in recovered) recovered else recovered + candidateId,
    )

    companion object {
        fun of(uris: List<String>): ReceiptBatch = ReceiptBatch(uris.distinct().take(RECEIPT_BATCH_MAX).map(::ReceiptBatchItem))
    }
}

/** Outcome of a result that needs no lookup; duplicates are resolved by the caller from the stored candidate. */
fun ReceiptImportResult.toBatchOutcome(): ReceiptBatchOutcome = when (this) {
    is ReceiptImportResult.CandidateCreated -> ReceiptBatchOutcome.Added(candidate)
    is ReceiptImportResult.Duplicate -> ReceiptBatchOutcome.AlreadyInKipu
    ReceiptImportResult.NotYape -> ReceiptBatchOutcome.NotYape
    ReceiptImportResult.Unreadable -> ReceiptBatchOutcome.Unreadable
    ReceiptImportResult.UnsupportedFormat -> ReceiptBatchOutcome.Unsupported
    ReceiptImportResult.AccessDenied, ReceiptImportResult.ConsentRequired -> ReceiptBatchOutcome.Failed
}

fun duplicateBatchOutcome(existing: ReceiptCandidate?, movementId: String?): ReceiptBatchOutcome = when (existing?.status) {
    ReceiptCandidateStatus.PENDING -> ReceiptBatchOutcome.AlreadyPending(existing)
    ReceiptCandidateStatus.DISCARDED -> ReceiptBatchOutcome.Discarded(existing)
    ReceiptCandidateStatus.CONFIRMED -> ReceiptBatchOutcome.Registered(existing, movementId)
    null -> ReceiptBatchOutcome.AlreadyInKipu
}

/** Summary chips shown when the reading ends, e.g. «2 gastos», «1 imagen no era de Yape», «2 descartados antes». */
fun ReceiptBatch.summaryChips(): List<ReceiptBatchChip> {
    val outcomes = items.mapNotNull { it.outcome }
    fun count(pick: (ReceiptBatchOutcome) -> Boolean) = outcomes.count(pick)
    fun plural(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"
    val queue = inQueue
    val incomes = queue.count { it.isIncome == true }
    val expenses = queue.size - incomes
    val chips = mutableListOf<ReceiptBatchChip>()
    if (expenses > 0) chips += ReceiptBatchChip(plural(expenses, "gasto", "gastos"), ReceiptBatchChipTone.Neutral)
    if (incomes > 0) chips += ReceiptBatchChip(plural(incomes, "ingreso", "ingresos"), ReceiptBatchChipTone.Neutral)
    count { it == ReceiptBatchOutcome.NotYape }.takeIf { it > 0 }?.let {
        chips += ReceiptBatchChip(plural(it, "imagen no era de Yape", "imágenes no eran de Yape"), ReceiptBatchChipTone.Warning)
    }
    discardedLeft.size.takeIf { it > 0 }?.let {
        chips += ReceiptBatchChip(plural(it, "descartado antes", "descartados antes"), ReceiptBatchChipTone.Discarded)
    }
    registered.size.takeIf { it > 0 }?.let {
        chips += ReceiptBatchChip(plural(it, "ya registrado", "ya registrados"), ReceiptBatchChipTone.Registered)
    }
    count { it == ReceiptBatchOutcome.AlreadyInKipu }.takeIf { it > 0 }?.let {
        chips += ReceiptBatchChip(if (it == 1) "1 ya estaba en Kipu" else "$it ya estaban en Kipu", ReceiptBatchChipTone.Warning)
    }
    count { it == ReceiptBatchOutcome.Unreadable }.takeIf { it > 0 }?.let {
        chips += ReceiptBatchChip(if (it == 1) "1 no se pudo leer" else "$it no se pudieron leer", ReceiptBatchChipTone.Warning)
    }
    count { it == ReceiptBatchOutcome.Unsupported || it == ReceiptBatchOutcome.Failed }.takeIf { it > 0 }?.let {
        chips += ReceiptBatchChip(if (it == 1) "1 no se pudo abrir" else "$it no se pudieron abrir", ReceiptBatchChipTone.Warning)
    }
    return chips
}
