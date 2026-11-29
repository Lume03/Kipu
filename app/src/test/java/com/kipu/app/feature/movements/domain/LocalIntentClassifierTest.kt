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
            arrayOf("pagué con tarjeta 50 de gasolina", "MOVIMIENTOS"),
            arrayOf("pagué 50 en tarjeta por gasolina", "MOVIMIENTOS"),
            arrayOf("compré una tele en 12 cuotas de 100 con mi Visa", "COMPRA_EN_CUOTAS"),
            arrayOf("compré zapatillas en 3 cuotas", "COMPRA_EN_CUOTAS"),
            arrayOf("compré una laptop de 3600 en 6 cuotas sin intereses", "COMPRA_EN_CUOTAS"),
            arrayOf("compré zapatillas en 3 cuotas con mi Visa por 300", "COMPRA_EN_CUOTAS"),
            arrayOf("compré una tele de 1200 en 12 cuotas con mi BCP", "COMPRA_EN_CUOTAS"),
            arrayOf("pagué mi Visa en 3 cuotas", "MOVIMIENTOS"),
            arrayOf("pagué la tele con mi Visa en 12 cuotas", "COMPRA_EN_CUOTAS"),
            arrayOf("tengo Claude y pago 80 soles aproximadamente, sería cada 28", "SUSCRIPCION"),
            arrayOf("tengo Claude y pago 80 soles cada 28", "SUSCRIPCION"),
            arrayOf("pago Netflix 45 cada mes", "SUSCRIPCION"),
            arrayOf("mi suscripción de Spotify es 22 al mes", "SUSCRIPCION"),
            arrayOf("me cobran 80 de ChatGPT cada 28 días", "SUSCRIPCION"),
            arrayOf("el gimnasio 120 mensual", "SUSCRIPCION"),
            arrayOf("pago el alquiler 1500 el 5 de cada mes", "SUSCRIPCION"),
            arrayOf("cada semana pago 30 de limpieza", "SUSCRIPCION"),
            arrayOf("pago anual de Amazon Prime 150", "SUSCRIPCION"),
            arrayOf("me pagan 3000 de sueldo cada 30", "SUSCRIPCION"),
            arrayOf("pagué 80 de Claude hoy y es mensual", "SUSCRIPCION"),
            arrayOf("pagué 80 de Claude el 15 y es mensual", "SUSCRIPCION"),
            arrayOf("pago Netflix 45 cada 2 meses", "SUSCRIPCION"),
            arrayOf("pago Netflix 45 quincenal", "SUSCRIPCION"),
            arrayOf("pago Netflix 45 cada 15 días", "SUSCRIPCION"),
            arrayOf("pago Netflix 45 los 28", "SUSCRIPCION"),
            arrayOf("pago Netflix 45 el 28", "SUSCRIPCION"),
            arrayOf("quiero registrar una suscripción a Netflix", "SUSCRIPCION"),
            arrayOf("gasté 45 en Netflix", "MOVIMIENTOS"),
            arrayOf("pagué 80 de Claude hoy", "MOVIMIENTOS"),
            arrayOf("pagué 80 de Claude el 28", "MOVIMIENTOS"),
            arrayOf("gasté 20 en taxi y pago Netflix 45 cada mes", "AMBIGUA"),
            arrayOf("pagué la cuota del préstamo, 480", "MOVIMIENTOS"),
            arrayOf("pagué 300 del préstamo", "MOVIMIENTOS"),
            arrayOf("le pagué 100 a Juan", "MOVIMIENTOS"),
            // Meta Ads is the merchant in an explicit expense.
            arrayOf("gasté 20 en Meta Ads", "MOVIMIENTOS"),
            arrayOf("gasté 20 en taxi y quiero ahorrar para Cusco", "AMBIGUA"),
        )
    }
}
