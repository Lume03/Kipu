package com.kipu.app.feature.portability

import com.kipu.app.feature.movements.data.local.TransactionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MovementExportTest {
    private val movement = TransactionEntity(id = "id-1", userId = "owner", type = "EXPENSE", amountMinor = 12345, currencyCode = "PEN", sourceAccountId = "account-1", categoryId = "category-1", occurredAt = 1700000000000, note = "Comida, \"bien\"\nmañana")

    @Test fun csvUsesMinorUnitsAndEscapesFieldsAndFiltersOwner() {
        val csv = MovementExport.csv("owner", listOf(movement, movement.copy(id = "other-id", userId = "other")))
        assertTrue(csv.startsWith("id,type,amount_minor,currency_code,occurred_at,note,source_account_id,destination_account_id,card_id,category_id,merchant_id,status\r\n"))
        assertTrue(csv.contains("id-1,EXPENSE,12345,PEN,2023-11-14T17:13:20,\"Comida, \"\"bien\"\"\nmañana\""))
        assertFalse(csv.contains("other-id"))
    }

    @Test fun csvNeutralizesSpreadsheetFormulaPrefixes() {
        listOf("=1+1", "+cmd", "-2", "@SUM(A1)").forEach { value ->
            val csv = MovementExport.csv("owner", listOf(movement.copy(note = value)))
            assertTrue(csv.contains("'" + value))
        }
    }

    @Test fun csvRoundTripsFormulaNoteWithCommaQuotesAndNewlineAsSingleRecordWithTwelveColumns() {
        val formulaNote = "=SUM(1,2), \"quoted\"\nsecond line"
        val csv = MovementExport.csv("owner", listOf(movement.copy(note = formulaNote)))
        val rows = parseRfc4180Csv(csv)

        assertEquals(2, rows.size)
        assertEquals(12, rows[0].size)
        val dataRows = rows.drop(1)
        assertEquals(1, dataRows.size)
        assertEquals(12, dataRows.single().size)
        assertEquals("'$formulaNote", dataRows.single()[5])
    }

    @Test fun emptyCsvContainsStableHeader() {
        assertEquals("id,type,amount_minor,currency_code,occurred_at,note,source_account_id,destination_account_id,card_id,category_id,merchant_id,status\r\n", MovementExport.csv("owner", emptyList()))
    }

    @Test fun csvKeepsVoidedAndFailedMovementsAndUsesLimaAcrossMidnight() {
        val beforeMidnight = java.time.Instant.parse("2026-12-16T04:59:59.123Z").toEpochMilli()
        val rows = parseRfc4180Csv(MovementExport.csv("owner", listOf(
            movement.copy(id = "a", status = "VOIDED", occurredAt = beforeMidnight),
            movement.copy(id = "b", status = "FAILED", occurredAt = beforeMidnight + 877),
        )))

        assertEquals(listOf("status", "VOIDED", "FAILED"), rows.map { it.last() })
        assertEquals("2026-12-15T23:59:59.123", rows[1][4])
        assertEquals("2026-12-16T00:00:00", rows[2][4])
    }

    private fun parseRfc4180Csv(input: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var fieldStarted = false
        var index = 0
        while (index < input.length) {
            val ch = input[index]
            if (inQuotes) {
                if (ch == '"') {
                    if (index + 1 < input.length && input[index + 1] == '"') {
                        field.append('"')
                        index++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> {
                        if (!fieldStarted && field.isEmpty()) {
                            inQuotes = true
                        } else {
                            field.append(ch)
                        }
                        fieldStarted = true
                    }
                    ',' -> {
                        currentRow += field.toString()
                        field.setLength(0)
                        fieldStarted = false
                    }
                    '\r', '\n' -> {
                        if (ch == '\r' && index + 1 < input.length && input[index + 1] == '\n') index++
                        currentRow += field.toString()
                        field.setLength(0)
                        fieldStarted = false
                        rows += currentRow.toList()
                        currentRow.clear()
                    }
                    else -> {
                        field.append(ch)
                        fieldStarted = true
                    }
                }
            }
            index++
        }
        check(!inQuotes) { "Unterminated quoted CSV field" }
        if (fieldStarted || currentRow.isNotEmpty()) {
            currentRow += field.toString()
            rows += currentRow.toList()
        }
        return rows
    }
}
