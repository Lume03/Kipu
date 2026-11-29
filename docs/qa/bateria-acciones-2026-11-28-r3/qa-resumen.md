# QA — Tercera batería de acciones por texto en Galaxy A16 (T7, marcas dictadas + 315 frases nuevas)

Fecha: **28–29 de noviembre de 2026** (Lima).
Dispositivo: **Samsung Galaxy A16** (`RFGL70J9E2T`, Android 16), APK release con R8 firmada con clave debug instalada vía `adb install -r` conservando la sesión QA (`S/ 645.21` antes y después; **0 registros guardados**). Escalas de animación verificadas en `1.0`.

Referencias: [Plan T7](../../planificacion/T7-acciones-por-voz-y-texto.md) · [Ronda 1 (94 frases)](../bateria-acciones-2026-11-28/qa-resumen.md) · [Ronda 2 (306 frases)](../bateria-acciones-2026-11-28-r2/qa-resumen.md) · [Batería detallada R3 (315 frases)](bateria.md).

## Alcance y totales antes y después

- **315 frases nuevas** ejecutadas en el Galaxy A16 con IA real y camino local, con **0 duplicados** verificados programáticamente frente a las rondas 1 y 2 (`94 + 306 = 400` frases), `VoiceTextBatteryTest.kt` (`347`) y `VoiceTextBatteryRound2Test.kt`.
- Cobertura por bloque: Marcas dictadas en español (84, incluyendo las 12 marcas prioritarias que fallaron en R2), Voz Android con muletillas y números hablados (15), Correcciones dentro de la frase (10), Fechas con hora / fines de semana / feriados peruanos (13), Ingresos variados (12), Cuentas mencionadas de muchas formas (10), Dólares y conversiones USD→PEN (8), Robustez 250–300 caracteres y puntuación (7), Suscripciones / recurrentes / mixtas (26), Compras en cuotas (26), Transferencias y pagos de tarjeta (26), Metas con deseos y aporte inicial (26), Presupuestos (26), Deudas y falsos positivos (26). *(Emojis Unicode reales `🍔`, `💸`, `🎯`, `✈️` verificados en `VoiceTextBatteryRound3Test.kt` por limitación ASCII de `adb shell input text`.)*
- Prellenado verificado en formularios reales («Revisar y crear») para suscripción ([S01](capturas/S01_form.jpg), [S20](capturas/S20_form.jpg)), compra en cuotas ([Q01](capturas/Q01_form.jpg)), transferencia y pago de tarjeta ([T01](capturas/T01_form.jpg), [T12](capturas/T12_form.jpg)), meta ([G01](capturas/G01_after_form.jpg)), presupuesto ([P01](capturas/P01_form.jpg)) y deuda ([D01](capturas/D01_form.jpg), [D09](capturas/D09_form.jpg)).

| Fase | OK | Fallos | Conocidas | Total |
| --- | ---: | ---: | ---: | ---: |
| **Antes de arreglos de ronda 3** (tras desplegar fonética inicial v19/v5 y arreglos de R2) | 247 | 52 | 16 | 315 |
| **Después de arreglos** (`parse-movement` v20 / `interpret-action` v6 + APK reinstalada) | **299** (247 + 52 corregidos) | **0** | 16 | 315 |

## Tabla de marcas dictadas (84 frases: 82/84 resueltas · 97.6%)

Las **12 marcas prioritarias de la ronda 2** (`guong`, `guaguei`, `espotifai`, `eirbienbi`, `ache y eme`, `pleisteishon`, `apel`, `saga falavela`, `tailoi`, `rokis`, `oesle`, `pardo chiken`) pasaron de **0/12 en R2 a 12/12 (100%) en R3**:

| Resolución | Cantidad | % | Ejemplos verificados en Galaxy A16 |
| --- | ---: | ---: | --- |
| **Resueltas en local — directas** | 14 | 16.7% | `estarbucks→Starbucks` ([M13](capturas/M13.jpg)), `canba→Canva`, `bemboss→Bembos`, `cineplaneta→Cineplanet`, `teletiket→Teleticket`, `mettro→Metro`, `tamvo→Tambo`, `inkafrma→Inkafarma`, `mifrma→Mifarma` ([M46](capturas/M46_after.jpg)), `pedidosya→PedidosYa`, `calida→Cálidda` |
| **Resueltas en local — con sugerencia verificada** | 10 | 11.9% | `pisa jat→Pizza Hut` ([M32](capturas/M32.jpg)), `popais→Popeyes` ([M33](capturas/M33.jpg)), `sinemark→Cinemark` ([M38](capturas/M38.jpg)), `yoinus→Joinnus` ([M40](capturas/M40_after.jpg)), `totuss→Tottus`, `adydas→adidas`, `cretiere→Crepier`, `rapy→Rappi`, `latam erlains→LATAM Airlines` ([M76](capturas/M76.jpg)), `primaks→Primax` ([M77](capturas/M77.jpg)) |
| **Resueltas con IA — directas** | 23 | 27.4% | `pardo chiken→Pardos Chicken` ([M12](capturas/M12.jpg)), `decatlon→Decathlon` ([M19](capturas/M19.jpg)), `netflis→Netflix`, `disnei plas→Disney+`, `plasa bea→Plaza Vea`, `promar→Promart`, `sodimak→Sodimac`, `iraoka→Hiraoka`, `sara→Zara`, `norkis→Norkys` ([M80](capturas/M80_after.jpg)), `amaszon→Amazon`, `merkado libre→Mercado Libre` |
| **Resueltas con IA — con sugerencia verificada** | 35 | 41.7% | `guong→Wong` ([M01](capturas/M01.jpg)), `guaguei→Huawei` ([M02](capturas/M02.jpg)), `espotifai→Spotify` ([M03](capturas/M03.jpg)), `eirbienbi→Airbnb` ([M04](capturas/M04.jpg)), `ache y eme→H&M` ([M05](capturas/M05.jpg)), `pleisteishon→PlayStation` ([M06](capturas/M06.jpg)), `apel→Apple` ([M07](capturas/M07.jpg)), `saga falavela→Falabella` ([M08](capturas/M08.jpg)), `tailoi→Tai Loy SA` ([M09](capturas/M09.jpg)), `rokis→Grupo Roky's` ([M10](capturas/M10_after.jpg)), `oesle→Oechsle` ([M11](capturas/M11.jpg)), `el yi→LG` ([M15](capturas/M15_after.jpg)), `ele ge→LG`, `ka efe ce→KFC` ([M17](capturas/M17.jpg)), `ache pe→HP` ([M18](capturas/M18.jpg)), `okso→Oxxo` ([M21](capturas/M21.jpg)), `guendis→Wendy's` ([M22](capturas/M22.jpg)), `eksboks→Xbox` ([M23](capturas/M23.jpg)), `riplai→Ripley` ([M50](capturas/M50_after.jpg)), `ribok→Reebok` ([M55](capturas/M55_after.jpg)), `konvers→Converse` ([M56](capturas/M56_after.jpg)), `filips→Philips` ([M61](capturas/M61_after.jpg)), `lojitek→Logitech` ([M62](capturas/M62_after.jpg)), `dominoz→Domino's Pizza` ([M82](capturas/M82_after.jpg)) |
| **No resueltas (conservan literal/editable)** | 2 | 2.4% | `chatyepete` (`M27`, conserva categoría IA) y `cranchirol` (`M31`) |
| **Total marcas dictadas** | **84** | **100%** | **24 locales + 58 con IA = 82 resueltas (97.6%) · 2 no resueltas** |

## Hallazgos, causa raíz y arreglos aplicados

### A. Mejoras iniciales de prioridad (fonética unificada + 4 limitaciones de R2)

1. **Clave fonética unificada Kotlin + TypeScript y verificación multimarca (`MerchantPhonetics.kt`, `_shared/movement-ai.ts`, `DraftMerchantPhrase.kt`, `TextMovementViewModel.kt`):**
   - *Causa raíz:* la clave fonética anterior no normalizaba inicio `gu`/`hu`+vocal→`w`, `e` inicial ante `s`+consonante, diptongos (`ei`≈`ai`≈`ey`, `ou`≈`o`, `oy`≈`oi`), consonantes (`sh`/`ch`→`s`, `th`→`t`, `ck`→`k`, `x`→`ks`/`s`, `y` final→`i`), deletreo español/inglés con conector `y` (`ache y eme`, `el yi`), ni comparación por palabra distintiva o sin razón social (`Tai Loy SA`, `Saga Falabella`, `Grupo Roky's`). Además, `DraftMerchantPhrase.suggest` anulaba coincidencias duplicadas del catálogo (`Starbucks` y `Starbucks Coffee`) y `TextMovementViewModel.verifyMerchantSuggestion` exigía igualdad exacta de cadena con Logo.dev.
   - *Arreglo:* implementación idéntica en `MerchantPhonetics.kt` y `_shared/movement-ai.ts` verificada con **71 pares compartidos** (39 positivos + 32 negativos) en Kotlin y Deno; deduplicación por marca en `DraftMerchantPhrase.suggest`; y `matchesVerifiedBrand` en `verifyMerchantSuggestion`.
2. **Limitaciones de R2 corregidas de forma general:**
   - **Cuotas en «partes» / «pagos» (`LocalPurchaseAndSubscription.kt`) — `Q02`, `Q03`, `Q19` (ex `Q23`):** ampliado `installments` con `partes` y `pagos` ante monto o `sin interes`.
   - **Consumo + propina en un solo movimiento (`LocalRuleParser.kt`, `_shared/movement-ai.ts`) — `V15`, `V70` (ex `L19`/`L20`):** `combineTipAmount` suma monto + propina (o usa el total explícito si se indica) antes de dividir por `y`.
   - **Adjetivos de producto sin comercio falso (`DraftProductPhrase.kt`) — `Q04`, `Q05` (ex `Q14`):** ampliado `detail` con adjetivos comunes (`aéreos`, `interprovinciales`, `bluetooth`, `inalámbricos`, `deportivas`, `eléctrica`, `profesional`, etc.).
   - **Deseos de ahorro como meta (`LocalIntentClassifier.kt`, `LocalActionExtractor.kt`, `interpret-action/index.ts`) — `G03`, `G04`, `G05`, `G15`, `G16`, `G17` (ex `M25`):** soporte para `sueño con comprarme/viajar…`, `me gustaría tener/comprarme…` y `ojalá junte/ahorre…`.

### B. Hallazgos descubiertos durante las 315 frases de la ronda 3 y corregidos

3. **Falsos positivos fonéticos en palabras cortas de 4 letras, `Coolbox→Xbox` y frases de 3–4 palabras (`MerchantPhonetics.kt`, `_shared/movement-ai.ts`, `DraftMerchantPhrase.kt`) — `V22`, `V24`, `V66`, `S07`, `S18`, `Q21`:**
   - *Causa raíz:* distancia `<= 2` en claves de 4 letras aceptaba 50% de diferencias (`ropa`→`Rappi`, `digo`→`DiDi`, `nube`→`Nike`); mapear `^x` inicial a `ks` hacía colisionar `Coolbox` (`kolboks`) con `Xbox` (`ksboks`); y la coincidencia por palabra en `spoken` de 3–4 palabras emparejaba `todos`→`Tottus` (`Seguro de vida todos`) y `comida`→`Cálidda` (`Comida para gato`).
   - *Arreglo:* umbral estricto `maxDist = 1` para claves de 4 letras (con regla general `i<C>e$`→`ai<C>` para `Nike`/`inDrive`), preservar `^x` inicial como `x` (nunca `k`), restringir coincidencia de palabra a `spokenWords.size == 2` con `maxDist = 1`, ampliar `genericBrandWords` y `notMerchant`, y añadir los 6 nuevos negativos a los 71 pares compartidos en Kotlin y Deno. Evidencia: [V22](capturas/V22_after.jpg), [V24](capturas/V24_after.jpg), [V66](capturas/V66_after.jpg), [S07](capturas/S07_after.jpg), [S18](capturas/S18_after.jpg), [Q21](capturas/Q21_after.jpg).
4. **«de la mañana» / «por la mañana» disparaban erróneamente `FUTURE_DATE` y las horas colisionaban con montos (`LocalRuleParser.kt`) — `V27`, `V37`, `V73`:**
   - *Causa raíz:* `futureRelative` usaba `(?<!esta )\bmanana\b`, por lo que «a las 7 y media de la mañana» y «hoy por la mañana» se bloqueaban como gastos futuros.
   - *Arreglo:* negativo `(?<!(?:esta|la) )\bmanana\b` y limpieza de expresiones horarias `clockTime` (`a las 7 y media de la mañana`) antes de extraer el monto. Evidencia: [V27 antes](capturas/V27.jpg) → [después](capturas/V27_after.jpg), [V37](capturas/V37_after.jpg), [V73](capturas/V73_after.jpg).
5. **«ciento <decena>» truncado (`ciento veinte` → `S/ 20`, `ciento cincuenta` → `S/ 50`), céntimos con 11–29 y propinas habladas (`LocalRuleParser.kt`) — `V04`, `V06`, `V08`, `V15`, `T25`:**
   - *Causa raíz:* `spokenHundreds` comenzaba en `doscientos` (omitiendo `ciento`), `spokenDecimalCurrency` omitía `once..veintinueve` y `combineTipAmount` solo operaba tras dígitos.
   - *Arreglo:* añadidos `ciento` (con decena/unidad obligatoria), `once..veintinueve` en `spoken`/`spokenDecimalCurrency` y conversión `spokenBeforeUnit` previa a `combineTipAmount`. Evidencia: [V04 antes](capturas/V04.jpg) → [después](capturas/V04_after.jpg), [V06](capturas/V06_after.jpg), [V08 antes](capturas/V08.jpg) → [después](capturas/V08_after.jpg), [V15 antes](capturas/V15.jpg) → [después](capturas/V15_after.jpg), [T25](capturas/T25_after.jpg).
6. **Autocorrecciones dentro de la frase (`no`, `no mejor`, `digo`, `perdón`) (`LocalRuleParser.kt`) — `V20`, `V22`, `V23`, `V24`:**
   - *Causa raíz:* el parser tomaba el primer día (`el lunes no el martes` → lunes) o la primera cuenta (`con mi visa digo con cuenta bcp` → Bfree Visa).
   - *Arreglo:* `resolveSelfCorrections` colapsa autocorrecciones de monto, fecha, cuenta y rubro al valor corregido antes de dividir y extraer. Evidencia: [V20 antes](capturas/V20.jpg) → [después](capturas/V20_after.jpg), [V23](capturas/V23_after.jpg).
7. **Conversiones explícitas USD→PEN rechazadas como moneda mixta (`LocalRuleParser.kt`) — `V61`, `V62`, `V63`, `V64`:**
   - *Causa raíz:* «pagué 20 dólares que son como 75 soles» contenía dos monedas y caía en «Indica el monto en soles o dólares».
   - *Arreglo:* `resolveCurrencyConversion` detecta equivalencias explícitas (`que son como`, `al cambio`, `equivalente a`, `que salieron`) y conserva el monto en soles indicado por el usuario. Evidencia: [V61 antes](capturas/V61.jpg) → [después](capturas/V61_after.jpg), [V62 antes](capturas/V62.jpg) → [después](capturas/V62_after.jpg), [V63 antes](capturas/V63.jpg) → [después](capturas/V63_after.jpg), [V64](capturas/V64_after.jpg).
8. **Historia larga con «pasé por la farmacia…» clasificada como Transferencia y depósito en efectivo sin destino (`LocalIntentClassifier.kt`, `LocalActionExtractor.kt`) — `V69`, `T10`:**
   - *Causa raíz:* `transfer` usaba `pase(?= (?:.+? )?(?:de|desde) .+? a )` sin límite de distancia ni exclusión de `pase por`; además `splitTransfer` no separaba `deposite <monto> en efectivo en <cuenta>`.
   - *Arreglo:* `pase(?! por\b)` con ventana acotada de tokens y soporte explícito de `en efectivo (?:en|a) <destino>` en `splitTransfer`. Evidencia: [V69 antes](capturas/V69.jpg) → [después](capturas/V69_after.jpg), [T10](capturas/T10_after.jpg).
9. **Comercios falsos con `en` final (`en efectivo`) y fechas/feriados en la frase (`DraftMerchantPhrase.kt`) — `M46`, `V30`, `V33`, `V34`, `V35`, `V36`:**
   - *Causa raíz:* `stop` quitaba `efectivo` pero dejaba el `en` anterior (`mifrma en`, `Paseo por fiestas patrias en`) y `clauseVerbOrTransport` no filtraba `almuerzo el fin de semana` / `paseo por...` / `viaje de...`.
   - *Arreglo:* `(?:en\s+)?(?:efectivo|cash|sencillo)`, detención en `el fin de semana`/`el día de` y exclusión de sustantivos de actividad (`paseo`, `viaje`, `turrón`). Evidencia: [M46](capturas/M46_after.jpg), [V30 antes](capturas/V30.jpg) → [después](capturas/V30_after.jpg), [V33](capturas/V33_after.jpg), [V34](capturas/V34_after.jpg), [V35](capturas/V35_after.jpg), [V36](capturas/V36_after.jpg).
10. **Metas con aporte inicial (`ya tengo 300`, `ya junté 1200`, `empiezo con 250`), `iPhone 16` y cuenta repetida en el nombre (`LocalActionExtractor.kt`, `LocalIntentClassifier.kt`) — `G01`, `G02`, `G06`, `G11`, `G14`, `G18`, `G25`:**
    - *Causa raíz:* las cláusulas de aporte inicial ensuciaban el nombre de la meta o disparaban `AMBIGUA`; el tope `\d{2,}` recortaba `16` en `iPhone 16`; y `en <cuenta>` quedaba pegado al nombre.
    - *Arreglo:* recorte limpio `goalInitialClause` en nombre y ámbito de monto, exclusión de dígitos tras marcas de modelo (`iphone|galaxy|pixel|...`) y limpieza del sufijo `en <cuenta>` resuelta. Evidencia: [G01 antes](capturas/G01.jpg) → [después](capturas/G01_after.jpg) + [form](capturas/G01_after_form.jpg), [G02 antes](capturas/G02.jpg) → [después](capturas/G02_after.jpg), [G06 antes](capturas/G06.jpg) → [después](capturas/G06_after.jpg), [G11](capturas/G11_after.jpg), [G14 antes](capturas/G14.jpg) → [después](capturas/G14_after.jpg), [G18](capturas/G18_after.jpg), [G25](capturas/G25_after.jpg).
11. **Presupuestos (`límite de 30 diarios`), suscripciones (`cuesta`, `todos los 25`) y deudas (`al odontólogo`, `me quedó debiendo`, `pagué… y me lo debe`, `le devolví`) (`LocalIntentClassifier.kt`, `LocalActionExtractor.kt`, `LocalPurchaseAndSubscription.kt`, `LocalRuleParser.kt`, `interpret-action/index.ts`) — `P06`, `S04`, `S07`, `D07`, `D08`, `D17`, `D20`, `D22`:**
    - *Causa raíz:* `diarios` faltaba en `limite de`, `cuesta` y `todos` quedaban en nombres de suscripción, `counterpartyAfter` omitía `al` y meses (`Diciembre`), `debtorBefore` omitía `quedó debiendo`, `isMixed` separaba `pagué… y me lo debe` y `le devolví` se clasificaba como deuda nueva.
    - *Arreglo:* ajustes generales en cada extractor/clasificador y regla explícita en `interpret-action` para `le devolví`. Evidencia: [P06](capturas/P06_after.jpg), [S04](capturas/S04_after.jpg), [S07](capturas/S07_after.jpg), [D07](capturas/D07_after.jpg), [D08](capturas/D08_after.jpg), [D17 antes](capturas/D17.jpg) → [después](capturas/D17_after.jpg), [D20](capturas/D20_after.jpg), [D22](capturas/D22_after.jpg).
12. **Marcas `el yi` (`M15`), `rokis` (`M10`) y `yoinus` (`M40`) (`DraftMerchantPhrase.kt`, `MerchantPhonetics.kt`, `_shared/movement-ai.ts`):**
    - *Causa raíz:* `article` recortaba `el` de `el yi` dejándolo en `Yi`; `y` vs `j` inicial impedía sugerir `Joinnus` desde `yoinus`; y `movementRules` no ejemplificaba `el yi` / `rokis`.
    - *Arreglo:* `el(?!\s+yi\b)` en `DraftMerchantPhrase`, equivalencia inicial `y`/`j` en `MerchantPhonetics` y `movement-ai.ts`, y ejemplos en `movementRules`. Evidencia: [M10 antes](capturas/M10.jpg) → [después](capturas/M10_after.jpg), [M15 antes](capturas/M15.jpg) → [después](capturas/M15_after.jpg), [M40 antes](capturas/M40.jpg) → [después](capturas/M40_after.jpg).

## Limitaciones que siguen abiertas (16 casos)

- **Marcas muy alejadas fonéticamente (2 de 84):** `M27` (`chatyepete` → ChatGPT, deletreo en 4 sílabas de la sigla `GPT`) y `M31` (`cranchirol` → Crunchyroll, sin palabra de contexto).
- **Categorías de ingreso inexistentes en catálogo QA (6):** `V42` (propina recibida), `V43`/`V50` (ventas usadas), `V45` (cashback), `V46` (reembolso), `V49` (dividendos) — monto y cuenta se extraen bien, y la categoría queda editable por diseño al no existir en el catálogo QA.
- **Alias de cuentas no configurados / ambiguos en la cuenta QA (5):** `V51` («mi cuenta sueldo»), `V52` («la de ahorros», hay dos cuentas de ahorro en QA), `V55` («mi cuenta principal»), `V56` («mi billetera digital»), `Q26` («mi tarjeta negra») — dejan la cuenta por elegir en vez de adivinar.
- **Categoría de pago de deuda / abono (3):** `D21` («cuota 5 del préstamo»), `D24` («cancelé mi deuda con Martín»), `D25` («Sofía me pagó 100 de lo que me debía») — ya no abren deuda nueva y extraen monto/cuenta correctamente, dejando categoría editable.
- **Nota adicional en historias narrativas >250 caracteres (`V69`, `V73`):** ambas ya se clasifican correctamente como Gasto con monto exacto (`S/ 47.50` y `S/ 21.50`), categoría y cuenta, pero conservan la cola narrativa larga en comercio provisional editable.

## Consumo de cuota IA

| Alcance | Antes de R3 | Después de R3 (315 + 52 re-pruebas) | Consumido en R3 | Tope |
| --- | ---: | ---: | ---: | ---: |
| **Global diario `2026-11-28`** (`internal.movement_ai_daily_usage`) | 279 | **443** *(pico antes de medianoche)* | 164 | 500 / día (tope suave 450) |
| **Global diario `2026-11-29`** *(tras reinicio 00:00 Lima)* | 0 | **13** | 13 | 500 / día |
| **Mensual cuenta QA `2026-11`** (`internal.movement_ai_monthly_usage`) | 354 | **531** | **177** | 1 000 / mes (tope duro 950) |

## Despliegue, reinstalación y pruebas finales

- **Supabase Edge Functions desplegadas (`--use-api`, `verify_jwt: false`, proyecto `tnvapmertsncbslafoug`):** `parse-movement` **v20** e `interpret-action` **v6** (ambas `ACTIVE`).
- **APK release reinstalada en Galaxy A16:** `:app:assembleRelease` firmada con clave debug, `adb -s RFGL70J9E2T install -r app/build/outputs/apk/release/app-release.apk` y `cmd package compile -m speed-profile -f com.kipu.app`. Sesión QA preservada, saldo intacto (`S/ 645.21`, 0 registros guardados), escalas de animación en `1.0`.
- **Gradle (`./gradlew.bat :app:testDebugUnitTest`):** **2 502 tests** (2 501 aprobados, 1 omisión preexistente en `PdfBoxStatementDocumentReaderTest`, **0 fallos**, 359 suites), incluyendo **71 pares fonéticos** en [`MerchantPhoneticsTest.kt`](../../../app/src/test/java/com/kipu/app/feature/movements/domain/MerchantPhoneticsTest.kt) y las regresiones de ronda 3 + emojis en [`VoiceTextBatteryRound3Test.kt`](../../../app/src/test/java/com/kipu/app/feature/movements/domain/VoiceTextBatteryRound3Test.kt).
- **Deno (`deno test`, `deno check`, `deno lint`, `deno fmt --check`):** **56/56 aprobados** (33 `interpret-action` + 23 `parse-movement`, **0 fallos**), verificando exactamente los mismos **71 pares fonéticos** que Kotlin.
- **Peso de capturas:** 168 JPG comprimidos en `capturas/` (**5.26 MB**, dentro del límite de 6 MB), **0 enlaces rotos**.
