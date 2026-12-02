package com.kipu.app.feature.statements.data.local

import com.kipu.app.feature.statements.domain.StatementDuplicateDecision
import com.kipu.app.feature.statements.domain.StatementImportLine
import com.kipu.app.feature.statements.domain.StatementImportLineStatus
import com.kipu.app.feature.statements.domain.StatementMovementMatch

internal data class StatementInstallmentMatch(
    val match: StatementMovementMatch?,
    val candidates: List<StatementMovementMatch>,
)

internal fun assignInstallmentMatches(
    lines: List<StatementImportLine>,
    candidates: Map<String, List<StatementMovementMatch>>,
): Map<String, StatementInstallmentMatch> = buildMap {
    for ((_, cycleRows) in lines.filter { it.installmentNumber != null }.groupBy { it.installmentNumber }) {
        val pending = cycleRows.filter { it.status == StatementImportLineStatus.PENDING }.sortedBy { it.position }
        val reserved = mutableMapOf<String, String>()
        for (row in cycleRows.filter { it.status == StatementImportLineStatus.REGISTERED }) {
            row.registeredMovementId?.let { reserved.putIfAbsent(it, row.id) }
        }
        for (row in pending.filter { it.duplicateDecision == StatementDuplicateDecision.LINK }) {
            row.duplicateTargetId?.let { reserved.putIfAbsent(it, row.id) }
        }
        val available = pending.associate { row ->
            row.id to candidates.getValue(row.id).filter { reserved[it.id]?.let { holder -> holder == row.id } != false }
        }
        val undecided = pending.filter { it.duplicateDecision == null }
        val groups = undecided.groupBy { row -> available.getValue(row.id).map { it.id } }
        for ((ids, group) in groups) {
            val unambiguous = group.size == ids.size &&
                groups.keys.none { other -> other != ids && other.any { it in ids } }
            for ((index, row) in group.withIndex()) {
                val options = available.getValue(row.id)
                val match = if (unambiguous) options[index] else
                    candidates.getValue(row.id).firstOrNull()?.copy(ambiguous = true)
                put(row.id, StatementInstallmentMatch(match, options))
            }
        }
        for (row in pending - undecided.toSet()) {
            val options = available.getValue(row.id)
            val match = options.singleOrNull { it.id == row.duplicateTargetId }
            put(row.id, StatementInstallmentMatch(match, options))
        }
    }
}
