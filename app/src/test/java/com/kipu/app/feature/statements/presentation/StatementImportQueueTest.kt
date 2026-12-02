package com.kipu.app.feature.statements.presentation

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.statements.domain.StatementImport
import com.kipu.app.feature.statements.domain.StatementImportResult
import com.kipu.app.feature.statements.domain.StatementImportSummary
import com.kipu.app.feature.statements.storedStatement
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class StatementImportQueueTest {
    @Test fun `review order follows the cycle instead of selection order`() = runTest {
        val june = statement("june", 6)
        val april = statement("april", 4)
        val may = statement("may", 5)
        val queue = StatementImportQueue(3).read(june).read(april).read(may)

        assertEquals(listOf("april", "may", "june"), queue.statements.map { it.id })
        assertEquals(april, queue.current)
        assertEquals(may, queue.advance(completed = true, summary = null).current)
    }

    @Test fun `completed and repeated entries are skipped while a pending draft can be resumed`() = runTest {
        val april = statement("april", 4)
        val may = statement("may", 5)
        val queue = StatementImportQueue(4)
            .read("old.pdf", import = { StatementImportResult.AlreadyImported("old", completed = true) },
                lookup = { error("Completed PDF must not be loaded") })
            .read("pending.pdf", import = { StatementImportResult.AlreadyImported(april.id, completed = false) },
                lookup = { april })
            .read("repeat.pdf", import = { StatementImportResult.AlreadyImported(april.id, completed = false) },
                lookup = { error("Repeated draft must not be loaded twice") })
            .read(may)

        assertEquals(listOf(april, may), queue.statements)
        assertEquals(listOf("old.pdf", "repeat.pdf"), queue.issues.map { it.substringBefore(" · ") })
    }

    @Test fun `a failed PDF does not block later statements`() = runTest {
        val may = statement("may", 5)
        val queue = StatementImportQueue(3)
            .read("bad.pdf", import = { error("Read failed") }, lookup = { null })
            .read("scan.pdf", import = { StatementImportResult.NoExtractableText }, lookup = { null })
            .read(may)

        assertEquals(may, queue.current)
        assertEquals(listOf("bad.pdf", "scan.pdf"), queue.issues.map { it.substringBefore(" · ") })
        assertNull(queue.advance(completed = false, summary = null).current)
    }

    @Test fun `final counts add each review while debt comparisons use that cycle and currency`() = runTest {
        val first = StatementImportSummary(1, 2, 3, 4, 5, 6,
            mapOf(Currency.PEN to 3250L, Currency.USD to 750L), mapOf(Currency.PEN to 3000L))
        val second = first.copy(newCount = 0, bankTotals = mapOf(Currency.PEN to 3000L))
        val queue = StatementImportQueue(2).read(statement("may", 5)).read(statement("june", 6))
            .advance(completed = true, summary = first).advance(completed = true, summary = second)

        assertEquals(listOf(1, 4, 6, 8, 10, 12), queue.summaries.statementCounts().map { it.second })
        assertEquals(2, queue.confirmed)
        assertNull(queue.current)
        assertEquals(BigDecimal("2.50"), first.debtDifference(Currency.PEN))
        assertNull(first.debtDifference(Currency.USD))
        assertEquals(BigDecimal("0.00"), second.debtDifference(Currency.PEN))
    }

    private fun statement(id: String, month: Int) = storedStatement().copy(id = id,
        cycleStart = LocalDate.of(2026, month, 1), cycleEnd = LocalDate.of(2026, month, 25))

    private suspend fun StatementImportQueue.read(statement: StatementImport) =
        read("${statement.id}.pdf", import = { StatementImportResult.Imported(statement.id) }, lookup = { statement })
}
