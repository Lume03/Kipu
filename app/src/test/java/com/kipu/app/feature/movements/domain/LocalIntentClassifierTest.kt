package com.kipu.app.feature.movements.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class LocalIntentClassifierTest(private val phrase: String, private val expected: String) {
    @Test fun classifiesThePhrase() {
        assertEquals(expected, LocalIntentClassifier.classify(phrase).name)
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases() = listOf(
            arrayOf("pasé 200 de BCP a Yape", "TRANSFERENCIA"),
            arrayOf("pagué 800 de mi Visa", "TRANSFERENCIA"),
            arrayOf("pagué mi tarjeta", "TRANSFERENCIA"),
            arrayOf("quiero ahorrar 3000 para un viaje a Cusco en julio", "META"),
            arrayOf("quiero un plan para una laptop de 4500", "META"),
            arrayOf("fondo de emergencia de 5000", "META"),
            arrayOf("no quiero gastar más de 600 al mes en comida", "PRESUPUESTO"),
            arrayOf("presupuesto de 150 a la semana para taxi", "PRESUPUESTO"),
            arrayOf("le debo 500 a Juan, le pago el 15", "DEUDA"),
            arrayOf("el banco me prestó 5000 en 12 cuotas de 480", "DEUDA"),
            arrayOf("saqué un préstamo de 3000 en 6 cuotas", "DEUDA"),
            arrayOf("le presté 200 a Ana", "DEUDA"),
            arrayOf("Ana me debe 45", "DEUDA"),
            arrayOf("me yapearon 50", "MOVIMIENTOS"),
            arrayOf("me plinearon 50", "MOVIMIENTOS"),
            arrayOf("me pagaron 50", "MOVIMIENTOS"),
            arrayOf("pagué la luz con mi tarjeta", "MOVIMIENTOS"),
            arrayOf("compré una tele en 12 cuotas de 100 con mi Visa", "MOVIMIENTOS"),
            arrayOf("compré zapatillas en 3 cuotas", "MOVIMIENTOS"),
            arrayOf("pagué la cuota del préstamo, 480", "MOVIMIENTOS"),
            arrayOf("pagué 300 del préstamo", "MOVIMIENTOS"),
            arrayOf("le pagué 100 a Juan", "MOVIMIENTOS"),
            // Meta Ads is the merchant in an explicit expense.
            arrayOf("gasté 20 en Meta Ads", "MOVIMIENTOS"),
            arrayOf("gasté 20 en taxi y quiero ahorrar para Cusco", "AMBIGUA"),
        )
    }
}
