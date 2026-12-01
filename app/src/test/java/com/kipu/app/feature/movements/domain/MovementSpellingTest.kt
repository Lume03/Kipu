package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class MovementSpellingTest {
    @Test
    fun `corrects the reported typos and preserves the literal note`() {
        val context = MovementDraftContext(
            today = LocalDate.of(2026, 11, 30),
            categories = emptyList(),
            accounts = listOf(DraftAccount("cash", "Efectivo", Currency.PEN)),
            merchantAliases = listOf("KFC", "Starbucks"),
        )
        val examples = mapOf(
            "Fastd 80 soles en kfc com efexgivo" to "gasté 80 soles en kfc con efectivo",
            "Gaste 80nsolss en kfc con efexctivo" to "Gaste 80 soles en kfc con efectivo",
            "Gashe 25 soles en Starbuks con efecitvo" to "gasté 25 soles en Starbucks con efectivo",
        )
        for ((input, corrected) in examples) {
            assertEquals(
                "$corrected nota QA IA Fastd",
                MovementSpelling.normalize("$input nota QA IA Fastd", context, emptySet()),
            )
        }
    }
}
