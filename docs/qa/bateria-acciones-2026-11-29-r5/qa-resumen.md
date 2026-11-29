# Resumen QA — Ronda 5: Consolidación de Reglas y 312 Pruebas Nuevas (Galaxy A16, 2026-11-29)

Quinta ronda sobre **Samsung Galaxy A16** (`RFGL70J9E2T`, cuenta QA con saldo intacto **`S/ 645.21`**, **0 registros guardados**): refactorización estructural de las listas ad hoc hacia un léxico de dominio unificado (`MovementLexicon.kt`) y validación en vivo de **312 frases nuevas e inéditas** (0 duplicados contra R1–R4 y pruebas Kotlin).

## 1. Totales Globales (Antes vs. Después)

| Métrica | Antes (inicio R5) | Después (cierre R5) |
|---|---:|---:|
| Frases nuevas evaluadas en Galaxy A16 | 312 | 312 (26 re-verificadas en `--after`) |
| Resultados correctos (`PASS` + `FIXED`) | **277/312 (88.8%)** | **302/312 (96.8%)** |
| Corregidos en vivo en Ronda 5 (`FIXED`) | — | **25** |
| Limitaciones documentadas (`LIMIT`) | 10 | **10** |
| Duplicados contra R1/R2/R3/R4/tests Kotlin | 0 | 0 |
| Llamadas a IA consumidas en R5 | inicio `709/10000` mes (`191/10000` día) | cierre **`873/10000` mes (`355/10000` día)** = **164 llamadas** |
| Saldo QA al cierre en Inicio (`Mi dinero`) | `S/ 645.21` | **`S/ 645.21`** (0 registros guardados) |
| Capturas comprimidas adjuntas | — | **119 JPG (3.17 MB)** |

### Desglose por Zona

| Zona / Perfil | Frases | Antes | Después | Corregidas | Limitaciones |
|---|---:|---:|---:|---:|---:|
| Perfiles reales — Estudiante | 12 | 10/12 | 12/12 | 2 | 0 |
| Perfiles reales — Taxista | 12 | 11/12 | 11/12 | 0 | 1 |
| Perfiles reales — Bodeguero | 12 | 12/12 | 12/12 | 0 | 0 |
| Perfiles reales — Oficinista | 12 | 10/12 | 11/12 | 1 | 1 |
| Perfiles reales — Mamá con hijos | 12 | 10/12 | 12/12 | 2 | 0 |
| Perfiles reales — Freelancer | 12 | 9/12 | 11/12 | 2 | 1 |
| Perfiles reales — Jubilado | 12 | 10/12 | 12/12 | 2 | 0 |
| Comercios nuevos fuera del catálogo QA (Logo.dev / privado) | 36 | 32/36 | 36/36 | 4 | 0 |
| Categorías de nicho (mascotas, dental, colegio, regalos, donaciones, multas, impuestos, trámites, vial, gasolina) | 48 | 43/48 | 48/48 | 5 | 0 |
| Fechas y periodos de calendario peruano | 30 | 30/30 | 30/30 | 0 | 0 |
| Frases con números ambiguos (2x1, combo, mesa, piso, línea 1, ruta, galones) | 32 | 31/32 | 32/32 | 1 | 0 |
| Ingresos y gastos en la misma frase | 28 | 22/28 | 22/28 | 0 | 6 |
| Repeticiones y redundancias | 24 | 24/24 | 24/24 | 0 | 0 |
| Faltas de ortografía comunes y abreviaturas | 30 | 23/30 | 29/30 | 6 | 1 |

Detalle fila por fila en [bateria.md](bateria.md).

## 2. Refactorización de Reglas: Qué se Reemplazó y Por Qué

Se creó una fuente única de verdad en `app/src/main/java/com/kipu/app/feature/movements/domain/MovementLexicon.kt` para eliminar parches palabra por palabra y listas duplicadas en 6 archivos:

| Lista ad hoc / duplicada reemplazada | Ubicación anterior | Nuevo mecanismo unificado en `MovementLexicon.kt` | Propósito y beneficio |
|---|---|---|---|
| `notMerchant = setOf("efectivo", "sencillo", "cash", ..., "ropa", "digo", "nube", "todos", "paseo", "viaje", "turron", "chifa", "domicilio")` | `DraftMerchantPhrase.kt` | `MovementLexicon.isNonMerchantCandidate()` = `paymentInstruments` ∪ `structuralNonMerchants` ∪ `categoryRules` | Elimina por completo la lista ad hoc; los sustantivos comunes de consumo (`ropa`, `chifa`, `turron`, `paseo`, `viaje`, `nube`, `regalos`, etc.) alimentan simultáneamente la clasificación de categorías y se bloquean como comercios provisionales, incluso en voz Android en minúsculas |
| `unbranded = Regex("efectivo|soles|...|teatro|estadio|concierto|domicilio")` | `DraftProductPhrase.kt` | `MovementLexicon.isNonMerchantCandidate()` + rechazo de gerundios/descriptores | Evita parches duplicados entre `DraftMerchantPhrase` y `DraftProductPhrase`, y corrige fugas como `Costo`, `Salio`, `Cuadriculado`, `Trabajando fuera` |
| `dictionary`, `petWord`, `incomeCategory`, `modelPrefix` | `LocalRuleParser.kt` | `MovementLexicon.categoryRules` (separado por `isIncome`, `isFood`, `isPet`), `nonMoneyNumberPrefix`, `promoRatio`, `nonMoneyQuantitySuffix` | Una sola tabla categórica cubre nichos reales (mascotas, dental, colegio/útiles, impuestos/SUNAT/RENIEC/multas, donaciones, peajes/estacionamiento) e ignora números no monetarios (`2x1`, `combo 2`, `mesa 5`, `piso 3`, `linea 1`, `ruta 73`, `4 galones`) |
| Listas duplicadas de `months` (`enero`..`diciembre`) y `weekdays` (`lunes`..`domingo`) | `LocalRuleParser.kt`, `LocalActionExtractor.kt`, `LocalPurchaseAndSubscription.kt`, `DraftAccountMatcher.kt`, `DraftMerchantPhrase.kt`, `DraftProductPhrase.kt` | `MovementLexicon.months`, `monthNames`, `weekdays`, `weekdayNames` | Elimina 6 copias dispersas del calendario en español |
| Reducción de tartamudeo / repeticiones y abreviaturas | `LocalRuleParser.kt`, `LocalIntentClassifier.kt` | `collapseWordStutters()` (`\b([\p{L}]{2,})\s+\1\b`) y `tmb` en `LocalIntentClassifier.clause` | Resuelve de forma general `taxi taxi 12`, `gaste gaste 20`, `soles soles`, `en en Tambo` y `y tmb 7 en taxi` (24/24 en `repeticiones`) |

## 3. Hallazgos Detectados en los 312 Casos y Fixes Generales

| # | Hallazgo (casos) | Causa raíz | Fix general implementado |
|---|---|---|---|
| 1 | Pagos pasados con adjetivo periódico (`mercado semanal`, `arbitrios trimestrales`, `declaracion mensual SUNAT`, `movilidad escolar mensual`, `licencia mensual de Adobe`) clasificados como Suscripción (`P52`, `P71`, `P79`, `C35`, `C36`) | `LocalPurchaseAndSubscription.isSubscription` convertía cualquier frase con `pague`/`gaste` + cadencia en suscripción, sin distinguir un adjetivo atributivo de una recurrencia explícita | Regla `paidRecurrence`: con verbo en pasado (`pague`/`gaste`/`abone`), solo se clasifica como `SUSCRIPCION` si hay marcador explícito de repetición (`y es mensual`, `se repite`, `cada mes/semana`, `todos los`, `suscripcion`), preservando los tests previos (`pagué 80 de Claude hoy y es mensual`) |
| 2 | `pague 1.50 en la linea 1 del metro` resolvía a `Supermercados / Metro` (`A06`) | `resolveMerchant` hacía match literal con el supermercado `Metro` dentro de expresiones de transporte público | Guardia `transitMetro` (`linea N del metro`, `estacion del metro`, `tren del metro`, `pasaje del metro`) en `LocalRuleParser.kt` para clasificar en `Transporte` |
| 3 | `DraftProductPhrase` capturaba adjetivos, gerundios y segundos artículos como comercio (`Cuadriculado` `P09`, `Americano a media tarde` `P38`, `Y buzo escolar` `P57`, `Trabajando fuera` `P64`, `Cumpleanos` `C19`) | `DraftProductPhrase.end` no cortaba ante `y`/`e`/`o`, gerundios ni ocasiones, y `detail` no cubría descriptores comunes | Corte en `end`, descriptores en `detail` y rechazo de gerundios (`-ando`/`-iendo`) en `DraftProductPhrase.kt` |
| 4 | Preposiciones `por`/`para`/`q`/`que` y destinos (`de regreso a casa`) filtraban texto al comercio o contraparte (`P10`, `C07`, `C20`, `O25`, `O27`, `O29`); `taxi al seguro medico` priorizaba `Salud` sobre `Transporte` (`P83`) | `DraftMerchantPhrase.stop` no cortaba en `por`/`para`/`q`/`que`; `payment()` aceptaba destinos (`a casa`); `LocalActionExtractor.counterpartyAfter` no cortaba en `xq`/`porque`; `LocalRuleParser` elegía por orden fijo en vez de posición | Añadidos `por|para|q|que` y `destinationPhrase` en `DraftMerchantPhrase.kt`, `xq|porque` en `LocalActionExtractor.kt`, y selección de categoría por primera coincidencia en texto (manteniendo prioridad de mascotas sobre comida) en `LocalRuleParser.kt` |
| 5 | Comercios nuevos completos mostraban `La IA no completó el borrador` (`N15`, `N33`, `N34`, `N36`) y errores ortográficos en minúsculas (`almuerso` `O15`, `taksi` `O19`) quedaban como comercio provisional aunque la IA devolviera `comercio: null` | `MovementInterpretation.kt` devolvía `UNAVAILABLE` cuando la IA confirmaba un borrador ya completo (`completed == local`), y retenía siempre `base.merchantProvisionalText` en minúsculas aunque la IA lo descartara | En `MovementInterpretation.kt`: devolver `AI` cuando no había campos faltantes y la IA confirmó el borrador, y descartar un comercio provisional local no capitalizado cuando la IA responde `comercio: null` y aporta categoría/producto (conservando nombres capitalizados como `Yopo`) |
| 6 | `ise una transferencia de 140 de Cuenta BCP a Yape` dejaba destino `Por elegir` (`O17`) | `LocalIntentClassifier.transfer` solo cubría `transferi`, no `hice/ise una transferencia` | Añadido `(?:hacer|hice|ise) (?:una )?transferencia` en `LocalIntentClassifier.kt` (ahora resuelve localmente con origen y destino) |

### Capturas representativas por zona
- **Perfiles reales:** [P01 estudiante](capturas/P01.jpg) · [P13 taxista](capturas/P13.jpg) · [P25 bodeguero](capturas/P25.jpg) · [P37 oficinista](capturas/P37.jpg) · [P51 mamá](capturas/P51.jpg) · [P61 freelancer](capturas/P61.jpg) · [P73 jubilado](capturas/P73.jpg)
- **Comercios nuevos (Logo.dev / privado sin guardar):** [N01 La Lucha](capturas/N01.jpg) · [N08 Juan Valdez](capturas/N08.jpg) · [N18 Decathlon](capturas/N18.jpg) · [N20 Clínica Internacional](capturas/N20.jpg) · [N31 Don Lucho](capturas/N31.jpg) · [N34 Mi Barrunto después](capturas/after_N34.jpg)
- **Nichos y calendario peruano:** [C01 mascotas](capturas/C01.jpg) · [C07 dental después](capturas/after_C07.jpg) · [C33 SUNAT](capturas/C33.jpg) · [C37 RENIEC](capturas/C37.jpg) · [C45 galones](capturas/C45.jpg) · [F03 Navidad](capturas/F03.jpg) · [F04 Fiestas Patrias](capturas/F04.jpg)
- **Ambiguos, mixtos, repeticiones y ortografía:** [A01 2x1](capturas/A01.jpg) · [A03 combo 2](capturas/A03.jpg) · [A06 línea 1 después](capturas/after_A06.jpg) · [M01 ingreso+gasto](capturas/M01.jpg) · [R01 taxi taxi](capturas/R01.jpg) · [O07 tmb](capturas/O07.jpg) · [O17 transferencia después](capturas/after_O17.jpg) · [O29 deuda después](capturas/after_O29.jpg)

## 4. Limitaciones Documentadas

- **Catálogo `INCOME` de la cuenta QA (`P21`, `M07`, `M09`, `M12`, `M20`, `M22`, `M27`):** Como en R4, la cuenta QA solo tiene `Sueldo` y `Freelance` en `INCOME`; ingresos genéricos (`propina`, `reembolso`, `cashback`, `me yapearon`) dejan categoría `Elegir · Falta` de forma conservadora (mientras que usuarios con `Otros ingresos`/`General` clasifican localmente).
- **Cuentas de gasto genéricas sin rubro claro (`P42` torta cumpleaños jefe, `P68` diseñador colaborador):** Cuando la IA no encuentra una categoría suficientemente segura en el catálogo, deja `Elegir` para revisión manual.
- **Error ortográfico donde la propia IA devuelve el sustantivo genérico como comercio (`O16` `pague 19 en farmasia`):** La IA corrigió `farmasia` → `Farmacia` en el campo `comercio` (además de asignar categoría `Farmacias y boticas`). Como mejora futura, la Edge Function puede filtrar sustantivos genéricos de rubro en `comercio`.
- **Línea 1 del Metro vía IA (`A06`):** Localmente ya clasifica en `Transporte` sin confundir con Supermercado Metro; cuando la frase pasa a IA, el modelo aún sugiere `Metro` como nombre de comercio sobre categoría `Transporte`.

## 5. Versiones Desplegadas, Pruebas y Estado Final del Dispositivo

- **Edge Functions activas (`tnvapmertsncbslafoug`, sin cambios de servidor en R5):**
  - `parse-movement`: **v22** (`ACTIVE`, `verify_jwt: false`)
  - `interpret-action`: **v8** (`ACTIVE`, `verify_jwt: false`)
- **Pruebas automatizadas:**
  - **Android Gradle (`./gradlew.bat :app:testDebugUnitTest`):** **`2,516` tests, `0` fallos, `0` errores** (`1` omitida preexistente), incluyendo `VoiceTextBatteryTest`, `VoiceTextBatteryRound2Test`, `VoiceTextBatteryRound3Test`, `VoiceTextBatteryRound4Test` y `VoiceTextBatteryRound5Test`.
  - **Deno (`deno test`, `deno check`, `deno lint`, `deno fmt --check`):** **`57/57` pasadas, `0` fallos** (`33` en `interpret-action` + `24` en `parse-movement`).
- **Estado verificado del Galaxy A16 al cierre:**
  - Saldo en Inicio: **`S/ 645.21`** (`S/ 625.56` bancos + `S/ 19.65` efectivo) — **0 registros creados**.
  - Modo avión: **`0` (OFF)** · Rotación automática: **`1`** · Animaciones: **`1.0 / 1.0 / 1.0`**.
