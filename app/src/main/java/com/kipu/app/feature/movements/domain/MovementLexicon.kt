package com.kipu.app.feature.movements.domain

import com.kipu.app.feature.categories.domain.MerchantAliasRules
import java.time.DayOfWeek

/**
 * Single source of truth for Spanish movement parsing vocabulary:
 * calendar tokens, payment instruments, structural grammar stopwords,
 * non-money numeric identifier prefixes, and category-backed consumption nouns.
 *
 * Every consumption term serves two purposes at once:
 * 1. Categorizes expenses/incomes in [LocalRuleParser].
 * 2. Prevents common nouns (e.g. "ropa", "chifa", "paseo", "turron") from becoming
 *    provisional merchants in [DraftMerchantPhrase] and [DraftProductPhrase],
 *    even when Android voice dictation produces lowercase text.
 */
internal object MovementLexicon {
    data class CategoryEntry(
        val categoryNames: List<String>,
        val keywords: Regex,
        val isIncome: Boolean = false,
        val isFood: Boolean = false,
        val isPet: Boolean = false,
    )

    val months = listOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio",
        "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
    )
    val monthNames: String = months.joinToString("|")

    val weekdays = mapOf(
        "lunes" to DayOfWeek.MONDAY,
        "martes" to DayOfWeek.TUESDAY,
        "miercoles" to DayOfWeek.WEDNESDAY,
        "jueves" to DayOfWeek.THURSDAY,
        "viernes" to DayOfWeek.FRIDAY,
        "sabado" to DayOfWeek.SATURDAY,
        "domingo" to DayOfWeek.SUNDAY,
    )
    val weekdayNames: String = weekdays.keys.joinToString("|")

    val foodCategories = listOf("comida", "alimentacion", "restaurantes")
    val homeCategories = listOf("hogar", "vivienda", "servicios del hogar")
    val numberedGameTitle = word("left 4 dead(?: 2)?|portal 2|half life 2|resident evil [2-8]|counter strike 2")
    val videoGameCue = word("videojuegos?|juegos? (?:de pc|para pc|digitales?)|steam|playstation|nintendo eshop|xbox")
    val foodDeliveryCue = word("delivery|pedido|comida a domicilio")
    val uberFoodBrand = word("uber\\s+(?:eats|eets|its?)")

    val petCue = word("perros?|gatos?|mascotas?|veterinari[oa]s?|croquetas|arena para gatos?")

    val incomeCategoryCue = word(
        "sueldo|salario|quincena|freelance|honorarios|gratificacion|cts|utilidades|cashback|" +
            "dividendos|reembolso|devolucion|aguinaldo|venta|jubilacion|pension|cachuelo",
    )

    /**
     * Ordered category classification rules shared between [LocalRuleParser] and
     * provisional-merchant filtering. More specific domains precede broader ones.
     */
    val categoryRules: List<CategoryEntry> = listOf(
        // Pets (checked before food so "comida para perro" classifies under Mascotas)
        CategoryEntry(
            categoryNames = listOf("mascotas", "veterinaria", "hogar"),
            keywords = petCue,
            isPet = true,
        ),
        // Health & dental
        CategoryEntry(
            categoryNames = listOf("salud", "farmacias y boticas"),
            keywords = word(
                "farmacia|botica|doctor|medico|medicina|medicamentos?|consulta|pastillas?|vitaminas?|" +
                    "dentista|odontolog[oa]|odontologia|ortodoncia|limpieza dental|clinica|hospital|analisis|laboratorio",
            ),
        ),
        // Food & dining
        CategoryEntry(
            categoryNames = foodCategories,
            keywords = word(
                "almuerzo|comida|cena|desayuno|menu|restaurante|cafe|pollo|chifa|cevicheria|polleria|" +
                    "panaderia|turron|tamales?|postre|helado|jugos?|sandwich|brunch",
            ),
            isFood = true,
        ),
        // Transport, parking, tolls & fuel
        CategoryEntry(
            categoryNames = listOf("transporte", "movilidad"),
            keywords = word(
                "taxi|bus|uber|pasaje|pasajes|gasolina|combustible|combi|corredor|metropolitano|" +
                    "mototaxi|peaje|peajes|estacionamiento|cochera|parqueo|parking",
            ),
        ),
        // Supermarkets & groceries (before general Hogar)
        CategoryEntry(
            categoryNames = listOf("supermercados", "supermercado", "hogar"),
            keywords = word("supermercado|mercado|abarrotes|verduras|frutas"),
        ),
        // Education & school supplies
        CategoryEntry(
            categoryNames = listOf("educacion", "colegio", "utiles escolares"),
            keywords = word(
                "colegio|universidad|pension escolar|matricula|utiles|utiles escolares|" +
                    "fotocopias?|copias|impresiones?|diplomado|academia|instituto",
            ),
        ),
        // Taxes, fines & civic paperwork
        CategoryEntry(
            categoryNames = listOf("impuestos y tasas", "impuestos", "servicios", "finanzas y seguros"),
            keywords = word(
                "sunat|predial|arbitrios|impuestos?|multas?|papeletas?|reniec|notaria|tramites?|pasaporte|brevete",
            ),
        ),
        // Donations
        CategoryEntry(
            categoryNames = listOf("donaciones", "otros", "hogar"),
            keywords = word("donacion|donaciones|colecta|diezmo|caridad|limosna"),
        ),
        // Home utilities & household services
        CategoryEntry(
            categoryNames = homeCategories,
            keywords = word("luz|agua|alquiler|renta|internet|gas|lavanderia|ferreteria|gasfitero|electricista|cerrajero"),
        ),
        // Entertainment, events & trips
        CategoryEntry(
            categoryNames = listOf("videojuegos", "ocio", "ocio y entretenimiento"),
            keywords = videoGameCue,
        ),
        CategoryEntry(
            categoryNames = listOf("ocio", "ocio y entretenimiento", "entretenimiento"),
            keywords = word("cine|netflix|spotify|concierto|teatro|estadio|paseo|viaje|vacaciones|excursion"),
        ),
        // Shopping, clothing & gifts
        CategoryEntry(
            categoryNames = listOf("compras", "moda y accesorios", "ropa y accesorios"),
            keywords = word("ropa|calzado|regalos?|flores|juguete|juguetes"),
        ),
        // Digital cloud / storage (prevents "nube" from becoming a fake merchant)
        CategoryEntry(
            categoryNames = listOf("suscripciones", "tecnologia", "servicios"),
            keywords = word("nube|almacenamiento"),
        ),
        // Debt / loan payments (kept tight so "cuota de 30 cada uno" is not misclassified as debt)
        CategoryEntry(
            categoryNames = listOf("pago de deudas", "deudas", "prestamos", "finanzas y seguros", "bancos"),
            keywords = word("prestamos?|deudas?|cuota\\s+\\d+|amortice|amortizacion|letra\\s+\\d+|devolvi"),
        ),
        // Incomes
        CategoryEntry(
            categoryNames = listOf("sueldo", "salario", "ingresos"),
            keywords = word("sueldo|salario|quincena|gratificacion|cts|utilidades|aguinaldo|jubilacion|pension"),
            isIncome = true,
        ),
        CategoryEntry(
            categoryNames = listOf("freelance", "honorarios", "ingresos"),
            keywords = word("freelance|proyecto|honorarios|comision|asesoria|cachuelo"),
            isIncome = true,
        ),
        CategoryEntry(
            categoryNames = listOf("otros ingresos", "ingresos", "ingresos varios", "general", "otros"),
            keywords = word("propina|vendi|venta|cashback|reembolso|reembolsaron|devolucion|dividendos|alquiler|me debia"),
            isIncome = true,
        ),
    )

    /** Payment channels & instruments that can never be merchant names. */
    val paymentInstruments = word(
        "efectivo|sencillo|cash|credito|debito|tarjeta|card|cuotas?|plazos?|billetera|wallet|" +
            "yape|plin|bcp|bbva|interbank|scotiabank|soles?|lucas?|dolares?",
    )

    /**
     * Purely grammatical / structural non-merchants: pronouns, quantifiers,
     * self-correction fillers, delivery modifiers, and verbs.
     */
    val structuralNonMerchants = word(
        "todos|todas|todo|algo|nada|nadie|alguien|otro|otra|otros|otras|mismo|misma|" +
            "digo|perdon|mejor|realidad|verdad|total|resumen|cambio|general|principio|serio|efecto|promedio|fin|" +
            "domicilio|delivery|envio|despacho|reparto|" +
            "costo|salio|vale|fueron|fue|era|eran|son|es|entre|cada|solo|sola",
    )

    /**
     * Prefixes whose immediately following number is a model/identifier/ordinal
     * (never a currency amount): e.g. "combo 2", "mesa 5", "piso 3", "linea 1", "ruta 73".
     */
    val nonMoneyNumberPrefix = Regex(
        """\b(?:playstation|ps|iphone|galaxy|pixel|ipad|xbox|switch|windows|serie|version|cuota|numero|nro|combo|mesa|piso|linea|ruta|sala|asiento|stand|puesto|puerta|bloque|lote|etapa|nivel|recibo|suministro|codigo|boleta|factura|poliza)$""",
    )

    /** Promo ratios like "2x1", "3x2" or unit counts like "3 galones", "2 litros". */
    val promoRatio = Regex("""\b\d+\s*x\s*\d+\b""", RegexOption.IGNORE_CASE)
    val nonMoneyQuantitySuffix = Regex("""^(?:galon(?:es)?|litros?|kilos?|kg|metros?|cm|minutos?|horas?|dias?|semanas?|meses?|anos?|personas?|amigos?|unidades?|paquetes?|cajas?|botellas?|latas?|vasos?|platos?|porciones?)\b""")

    fun isPaymentInstrument(normalized: String): Boolean = paymentInstruments.matches(normalized)

    fun isStructuralNonMerchant(normalized: String): Boolean = structuralNonMerchants.matches(normalized)

    fun isCommonConsumptionTerm(normalized: String): Boolean {
        if (categoryRules.any { it.keywords.matches(normalized) }) return true
        val parts = normalized.split(Regex("\\s+y\\s+"))
        return parts.size > 1 && parts.all { part ->
            categoryRules.any { it.keywords.matches(part) }
        }
    }

    /**
     * General rule replacing ad-hoc `notMerchant` / `unbranded` lists:
     * rejects payment instruments, grammatical/structural tokens, and bare common
     * consumption nouns (including `X y Y` item pairs) from becoming provisional merchants.
     */
    fun isNonMerchantCandidate(raw: String): Boolean {
        val norm = MerchantAliasRules.normalize(raw)
        if (norm.isBlank()) return true
        return isPaymentInstrument(norm) || isStructuralNonMerchant(norm) || isCommonConsumptionTerm(norm)
    }

    fun word(pattern: String): Regex = Regex("(?<![a-z0-9])(?:$pattern)(?![a-z0-9])")
}
