package com.kipu.app.feature.statements.presentation

import com.kipu.app.feature.statements.domain.StatementImport
import com.kipu.app.feature.statements.domain.StatementImportResult
import com.kipu.app.feature.statements.domain.StatementImportSummary
import kotlinx.coroutines.CancellationException

data class StatementImportQueue(
    val total: Int,
    val statements: List<StatementImport> = emptyList(),
    val issues: List<String> = emptyList(),
    val position: Int = 0,
    val confirmed: Int = 0,
    val summaries: List<StatementImportSummary> = emptyList(),
    val lastSummaryImportId: String? = null,
) {
    val current: StatementImport? get() = statements.getOrNull(position)
    val hasNext: Boolean get() = position < statements.lastIndex

    internal suspend fun read(
        name: String,
        import: suspend () -> StatementImportResult,
        lookup: suspend (String) -> StatementImport?,
    ): StatementImportQueue = try {
        when (val result = import()) {
            is StatementImportResult.Imported -> add(name, lookup(result.importId))
            is StatementImportResult.AlreadyImported -> if (result.completed || statements.any { it.id == result.importId }) {
                skip(name, "Ya importado o incluido en esta selección")
            } else add(name, lookup(result.importId))
            StatementImportResult.PasswordRequired, StatementImportResult.WrongPassword -> this
            StatementImportResult.NoExtractableText -> skip(name, "PDF sin texto legible")
            StatementImportResult.Unsupported -> skip(name, "Formato de estado de cuenta no admitido")
            StatementImportResult.PremiumRequired -> skip(name, "Se necesita Premium para importar")
            else -> skip(name, "No pudimos leer el estado de cuenta")
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        skip(name, "No pudimos leer el estado de cuenta")
    }

    private fun add(name: String, statement: StatementImport?): StatementImportQueue =
        if (statement == null) skip(name, "El borrador no está disponible")
        else copy(statements = (statements + statement).sortedBy { it.cycleEnd })

    internal fun skip(name: String, reason: String) = copy(issues = issues + "$name · $reason")

    internal fun advance(completed: Boolean, summary: StatementImportSummary?): StatementImportQueue {
        val statement = current ?: return this
        return copy(
            position = position + 1,
            confirmed = confirmed + if (completed) 1 else 0,
            summaries = summaries + listOfNotNull(summary),
            lastSummaryImportId = if (summary != null) statement.id else lastSummaryImportId,
            issues = if (completed) issues else issues + "${statement.cycleEnd.statementMonth()} · Revisión sin confirmar",
        )
    }
}

internal fun Iterable<StatementImportSummary>.statementCounts(): List<Pair<String, Int>> = listOf(
    "Nuevos" to sumOf { it.newCount },
    "Históricos" to sumOf { it.historicalCount },
    "Enlazados" to sumOf { it.linkedCount },
    "Cuotas marcadas" to sumOf { it.installmentsMarked },
    "Cuotas agendadas" to sumOf { it.installmentsScheduled },
    "Omitidos" to sumOf { it.skippedCount },
)
