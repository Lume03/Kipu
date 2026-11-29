# QA — Segunda batería de acciones por texto en Galaxy A16 (T7, 306 frases nuevas)

Fecha: **28 de noviembre de 2026** (Lima).
Dispositivo: **Samsung Galaxy A16** (`RFGL70J9E2T`, Android 16), APK release con R8 firmada con clave debug instalada vía `adb install -r` conservando la sesión QA (`S/ 645.21` antes y después; **0 registros guardados**). Escalas de animación verificadas en `1.0`.

Referencias: [Plan T7](../../planificacion/T7-acciones-por-voz-y-texto.md) · [Batería anterior (94 frases)](../bateria-acciones-2026-11-28/qa-resumen.md) · [Batería detallada R2 (306 frases)](bateria.md).

## Alcance y totales antes y después

- **306 frases nuevas** ejecutadas en el Galaxy A16 con IA real y camino local, con **0 duplicados** verificados programáticamente frente a las 94 frases de la ronda 1 (`docs/qa/bateria-acciones-2026-11-28/bateria.md`) y los 347 casos de `VoiceTextBatteryTest.kt`.
- Cobertura por grupo: Suscripciones y recurrentes (32), Compras en cuotas (32), Transferencias y pagos de tarjeta (32), Metas (32), Presupuestos (32), Deudas y préstamos (24) + falsos positivos de deuda (8), Marcas mal escritas peruanas y globales (44), Frases largas / jerga peruana / números hablados / monedas / dictado (40), y Negativos / trampas / mutación de entidades existentes (30).
- Prellenado verificado en formularios reales («Revisar y crear») para suscripción ([S01](capturas/S01_form.jpg), [S27](capturas/S27_form.jpg), [S29](capturas/S29_form.jpg)), compra en cuotas ([Q01](capturas/Q01_form.jpg)), transferencia y pago de tarjeta ([T01](capturas/T01_form.jpg), [T16](capturas/T16_after_form.jpg)), meta ([M01](capturas/M01_form.jpg)), presupuesto ([P01](capturas/P01_form.jpg)) y deuda ([D01](capturas/D01_after_form.jpg), [D09](capturas/D09_form.jpg)).

| Ronda | OK | Fallos | Conocidas | Total |
| --- | ---: | ---: | ---: | ---: |
| **Antes de arreglos** (`parse-movement` v17 / `interpret-action` v3) | 227 | 58 | 21 | 306 |
| **Después de arreglos** (`parse-movement` v18 / `interpret-action` v4 + APK reinstalada) | **285** (227 + 58 corregidos) | **0** | 21 | 306 |

## Hallazgos, causa raíz y arreglos aplicados

1. **Gasto con fecha futura mostraba mensaje genérico «No pude entender eso» (`ActionProposal.kt`, `MovementInterpretation.kt`, `TextActionCard.kt`, `strings_text_movement.xml`, `LocalRuleParser.kt`) — pendiente de ronda 1 (`N30`):**
   - *Causa raíz:* al detectar una fecha futura en un movimiento, `MovementInterpretation` devolvía una lista vacía de borradores, cayendo en el texto genérico de entrada incomprendida.
   - *Arreglo:* nuevo `UnsupportedActionReason.FUTURE_DATE` y texto `text_action_future_date` (*«La fecha está en el futuro. Registra el gasto cuando ocurra o programa un pago recurrente.»*), activado cuando `parser.hasFutureDate(...) && parser.hasMovementSignal(...)` (charla sin señal de gasto como «creo que voy a gastar mucho mañana» sigue dando `No pude entender eso`). Evidencia: [N30 antes](capturas/N30.jpg) → [N30 después](capturas/N30_after.jpg).

2. **Comercios falsos desde platos culinarios («pollo a la brasa»), adverbios («a domicilio»), franjas horarias y cláusulas con verbos (`DraftMerchantPhrase.kt`, `DraftProductPhrase.kt`, `LocalRuleParser.kt`) — pendiente de ronda 1 (`L38`, `L37`, `L01`, `L10`, `L31`, `L33`):**
   - *Causa raíz:* `DraftMerchantPhrase.payment` y `location` capturaban locuciones culinarias/adverbiales (`a la brasa` → `Brasa` → `¿Es Bata?`; `a domicilio` → `Domicilio`), momentos del día (`en la noche fui al cine...`), frases de transporte (`en taxi al aeropuerto`, `en taxi y pague 14 lucas en`) y tipos de comida genéricos (`chifa` → `¿Es KFC?`).
   - *Arreglo:* exclusión general en `DraftMerchantPhrase` de franjas horarias (`en la mañana/tarde/noche/madrugada`), verbos de gasto/desplazamiento dentro del sintagma, locuciones culinarias y adverbiales (`a la brasa`, `a la plancha`, `a lo pobre`, `a la huancaína`, `a domicilio`, `a cuotas/plazos/crédito`), tipos genéricos (`chifa`, `domicilio`) y limpieza de preposiciones previas al monto (`Sodimac de`, `Hiraoka de`). Evidencia: [L38 antes](capturas/L38.jpg) → [después](capturas/L38_after.jpg), [L37 antes](capturas/L37.jpg) → [después](capturas/L37_after.jpg), [L01 antes](capturas/L01.jpg) → [después](capturas/L01_after.jpg), [L10 antes](capturas/L10.jpg) → [después](capturas/L10_after.jpg), [L31 antes](capturas/L31.jpg) → [después](capturas/L31_after.jpg), [L33 después](capturas/L33_after.jpg).

3. **Céntimos y centenas habladas en español peruano se truncaban silenciosamente (`LocalRuleParser.kt`) — `L09`, `L11`, `L14`, `L15`, `L17`, `P23`:**
   - *Causa raíz:* `joinSpokenNumbers` no componía centenas/decenas habladas (`mil doscientos cincuenta` → `S/ 1,200.00`, `trescientos` quedaba como nombre de presupuesto) ni decimales hablados peruanos (`cuarenta y cinco con noventa` → `45.00`, `45 soles con 50` → `45.00`, `dos lucas cincuenta` → `2.00`, `tres soles cincuenta` → `3.00`).
   - *Arreglo:* normalización general de centenas + decenas + unidades habladas (incluyendo `mil doscientos cincuenta`, `trescientos`, `doscientos cincuenta`, decenas 11–19 y 25) y céntimos hablados (`X con YY`, `X soles con YY`, `X lucas/soles YY`). Evidencia: [L09 antes](capturas/L09.jpg) → [después](capturas/L09_after.jpg), [L11](capturas/L11_after.jpg), [L14](capturas/L14_after.jpg), [L15](capturas/L15_after.jpg), [L17](capturas/L17_after.jpg), [P23](capturas/P23_after.jpg).

4. **Suscripciones e ingresos recurrentes: `bimestral`, `cerca de`, `doy`, verbo `recibo <monto>` y cuenta `en <cuenta>` (`LocalPurchaseAndSubscription.kt`) — `S06`, `S20`, `S25`, `S31`:**
   - *Causa raíz:* faltaban periodicidades `bimestral`/`trimestral`/`semestral`, `cerca de` en montos aproximados, prefijo `doy`, reconocimiento de `recibo <monto>` como ingreso recurrente (sin confundirlo con el sustantivo «recibo de Sedapal») y resolución de cuenta con `en <cuenta>` al final.
   - *Arreglo:* ampliados `cadence`, `approximate`, `income`/`ongoing`/`namePrefix` y resolución de `trailingInAccount`. Evidencia: [S06](capturas/S06_after.jpg), [S20](capturas/S20_after.jpg), [S25](capturas/S25_after.jpg), [S31](capturas/S31_after.jpg).

5. **Compras en cuotas: `sin interes` singular, sufijos en comercios y notas residuales (`LocalPurchaseAndSubscription.kt`, `DraftMerchantPhrase.kt`) — `Q03`, `Q05`, `Q06`, `Q07`, `Q15`, `Q20`, `Q21`, `Q22`, `Q29`:**
   - *Causa raíz:* typo en regex `sin intereses?` (no cubría singular `sin interes`), `DraftMerchantPhrase` incluía `de` ante montos (`Sodimac de`, `Hiraoka de`) y las notas conservaban tokens residuales (`total`, `dividido`, `de`, `con`).
   - *Arreglo:* `sin interes(?:es)?`, limpieza de preposición previa al monto en `DraftMerchantPhrase` y depuración de notas en `LocalPurchaseAndSubscription.purchase`. Evidencia: [Q03](capturas/Q03_after.jpg), [Q05](capturas/Q05_after.jpg), [Q06](capturas/Q06_after.jpg), [Q07](capturas/Q07_after.jpg), [Q15 antes](capturas/Q15.jpg) → [después](capturas/Q15_after.jpg), [Q20](capturas/Q20_after.jpg), [Q21](capturas/Q21_after.jpg), [Q22](capturas/Q22_after.jpg), [Q29](capturas/Q29_after.jpg).

6. **Pagos de tarjeta y transferencias: últimos 4 dígitos tomados como monto (`S/ 4,321.00`), marca de tarjeta, «mínimo» y «en efectivo» (`LocalIntentClassifier.kt`, `LocalActionExtractor.kt`) — `T09`, `T16`, `T18`, `T21`, `T24`, `T31`:**
   - *Causa raíz:* `cardPayment` no contemplaba nombre de producto/banco antes de `Visa` (`Bfree Visa`), ni `el minimo de`, ni `estado de cuenta de la 4321` (haciendo que `4321` se interpretara como gasto de `S/ 4,321.00`); además `splitTransfer` dejaba el monto pegado al destino (`pago de tarjeta 450`) y `cardOrigin` no reconocía `en efectivo`.
   - *Arreglo:* ampliación de `cardPayment` y `transfer` (`movi <monto> a`), normalización de `tarjeta 4321` para que `DraftAccountMatcher` identifique la tarjeta y enmascare los 4 dígitos del monto, separación del monto adherido al destino y soporte de `en efectivo` como origen. Evidencia: [T16 antes](capturas/T16.jpg) → [después](capturas/T16_after.jpg) + [form](capturas/T16_after_form.jpg), [T09](capturas/T09_after.jpg), [T18](capturas/T18_after.jpg), [T21](capturas/T21_after.jpg), [T24](capturas/T24_after.jpg), [T31](capturas/T31_after.jpg).

7. **Metas: número de modelo (`PlayStation 5`) leído como `S/ 5.00`, verbos naturales de ahorro y limpieza de nombre/cuenta (`LocalIntentClassifier.kt`, `LocalActionExtractor.kt`, `LocalRuleParser.kt`) — `M07`, `M15`, `M16`, `M17`, `M21`, `M23`, `M30`:**
   - *Causa raíz:* `LocalRuleParser.amount` leía el `5` de `playstation 5` como monto `S/ 5.00`; `ahorrar 700 para` y `guardar 750 para` sin auxiliar (`quiero`/`voy a`) caían en Gasto; `goalName` arrastraba `por 2200`, `3000 en Cuenta BCP` y `fecha limite 2027-09-30`; y `en <cuenta>` no se resolvía como cuenta de la meta.
   - *Arreglo:* guarda `modelPrefix` en `LocalRuleParser.amount`, expansión de `goal` en `LocalIntentClassifier`, resolución de `trailingIn` y tope limpio en `goalName` (preservando dígitos de modelo de 1 cifra). Evidencia: [M15 antes](capturas/M15.jpg) → [después](capturas/M15_after.jpg), [M07](capturas/M07_after.jpg), [M16](capturas/M16_after.jpg), [M17](capturas/M17_after.jpg), [M21](capturas/M21_after.jpg), [M23](capturas/M23_after.jpg), [M30](capturas/M30_after.jpg).

8. **Presupuestos: soporte completo para `Diario` y `Quincenal` (Android + Edge Function), rango `del 1 al 15` y frases `tope mensual`/`asignar`/`destinar` (`interpret-action/index.ts`, `ActionAiModels.kt`, `LocalIntentClassifier.kt`, `LocalActionExtractor.kt`, `TextActionCard.kt`, `strings_text_movement.xml`) — `P09`, `P10`, `P11`, `P12`, `P15`, `P16`, `P19`, `P23`, `P25`:**
   - *Causa raíz:* `BudgetPeriodType` ya contemplaba `DAILY` y `BIWEEKLY`, pero `interpret-action`, `ActionAiModels`, `LocalActionExtractor` y `TextActionCard` no los mapeaban (degradándolos a `Semanal`); `tope mensual`/`asignar`/`destinar` caían en Suscripción o Gasto; y `del 1 al 15 de diciembre` leía `15 Dic.` en vez del día inicial `1 Dic.`.
   - *Arreglo:* soporte de `diario`/`quincenal` extremo a extremo (prompt + validación de `interpret-action`, `ActionAiModels`, extractor local y UI), patrones `tope <periodo> de`, `asignar`/`destinar <monto> <periodo>` y regla `dayRangeMonth` para fechas de rango. Evidencia: [P09 antes](capturas/P09.jpg) → [después](capturas/P09_after.jpg), [P10](capturas/P10_after.jpg), [P11](capturas/P11_after.jpg), [P12](capturas/P12_after.jpg), [P15](capturas/P15_after.jpg), [P16](capturas/P16_after.jpg), [P19](capturas/P19_after.jpg), [P25](capturas/P25_after.jpg).

9. **Deudas y falsos positivos: «amorticé 500 del préstamo» abría deuda nueva, contraparte sucia (`Mateo y`, `Una chanchita del sabado`) y «me lo debe» (`LocalIntentClassifier.kt`, `LocalActionExtractor.kt`, `interpret-action/index.ts`) — `D01`, `D15`, `D17`, `D18`, `D27`:**
   - *Causa raíz:* `amortice` faltaba en `payment` (y en el prompt de `interpret-action`), por lo que amortizar un préstamo existente proponía una *Nueva deuda*; `counterpartyAfter` no cortaba antes de `y le pago`/`y me paga` ni excluía artículos indefinidos/días de semana; `debtorBefore` capturaba toda la cláusula previa en `puse 140 por Ricardo en la cena y me lo debe`.
   - *Arreglo:* añadidos `amortice`/`cancele`/`liquide`/`adelante` a `payment` + regla en `interpret-action`, `me (lo|la|los|las) debe` en `receivableOpening`, limpieza de `counterpartyAfter` y restricción del prefijo de `debtorBefore`. Evidencia: [D01 antes](capturas/D01.jpg) → [después](capturas/D01_after.jpg) + [form](capturas/D01_after_form.jpg), [D15](capturas/D15_after.jpg), [D17 antes](capturas/D17.jpg) → [después](capturas/D17_after.jpg), [D18](capturas/D18_after.jpg), [D27 antes](capturas/D27.jpg) → [después](capturas/D27_after.jpg).

10. **Preguntas (`cuándo`/`cuál`), gasto negado (`no pagué ni un sol`) y mutaciones sobre entidades existentes (`sube mi presupuesto`, `elimina mi suscripción`, `puse 200 en mi fondo`) (`LocalRuleParser.kt`, `LocalIntentClassifier.kt`, `MovementInterpretation.kt`, `interpret-action/index.ts`) — `N02`, `N04`, `N13`, `N25`, `N27`, `N28`:**
    - *Causa raíz:* consultas que empezaban con `cuándo`/`cuál` y negaciones (`no pagué ni un sol`) creaban borradores parciales o de `S/ 1.00`; las órdenes para modificar/eliminar/abonar entidades existentes proponían crear entidades nuevas o caían en Gasto.
    - *Arreglo:* detección de interrogativas iniciales y `negatedSpend` en `LocalRuleParser`, y guarda `isExistingEntityMutation` en `LocalIntentClassifier` + `MovementInterpretation` (y prompt de `interpret-action`) que responde `No pude identificar una acción` en local sin gastar IA ni proponer altas falsas. Evidencia: [N02 antes](capturas/N02.jpg) → [después](capturas/N02_after.jpg), [N04 antes](capturas/N04.jpg) → [después](capturas/N04_after.jpg), [N13 antes](capturas/N13.jpg) → [después](capturas/N13_after.jpg), [N25](capturas/N25_after.jpg), [N27](capturas/N27_after.jpg), [N28](capturas/N28_after.jpg).

## Limitaciones conocidas (21 casos documentados)

- **Marcas mal escritas (13 de 44; 31 resueltas directo o por sugerencia):**
  - 5 por letra inicial fonética distinta respecto a la marca canónica (regla anti-alucinación documentada): `B17` (`guong`→Wong), `B30` (`ache y eme`→H&M), `B35` (`guaguei`→Huawei), `B39` (`espotifai`→Spotify), `B43` (`eirbienbi`→Airbnb).
  - 7 por diferencia de nombre comercial/longitud respecto al catálogo/Logo.dev (conservan el texto literal o dejan el campo editable sin inventar comercios): `B01` (`saga falavela` vs `Falabella`), `B05` (`oesle`), `B16` (`pardo chiken`), `B18` (`tailoi` vs `Tai Loy SA`), `B21` (`rokis`), `B34` (`apel`), `B38` (`pleisteishon`).
  - 1 ruido corto de dictado: `B42` (`uver` en «taxi de uver»; conserva `Transporte`, `S/ 19.00`, `Taxi`).
- **Ambigüedad natural y diseño conservador (6):**
  - `Q14`: «pasajes aereos» conserva el adjetivo `Aereos` como comercio provisional.
  - `Q23`: «en 3 partes de 140» sin palabra *cuotas*/*meses* cae en gasto único `S/ 420.00` con `Bfree Visa`.
  - `M25`: «sueño con comprarme una cámara...» sin verbo de ahorro cae en borrador de gasto.
  - `L12`: «quinientos y pico» deja el monto en `Falta` por seguridad ante montos vagos.
  - `L19`, `L20`: frases con dos montos sumables («80 más 10 de propina», «cena de 90 y 10 de propina») no hacen aritmética automática (`L19` toma `S/ 80.00`; `L20` separa en 2 movimientos).
- **Moneda USD en cuenta QA solo PEN (2):** `L21` («$35.50 con mi tarjeta») y `L23` («40 dólares... con Cuenta BCP») dejan `Cuenta: Elegir` por diseño porque las cuentas de la cuenta QA están en PEN.

## Consumo de cuota IA

| Alcance | Antes de R2 | Después de R2 (306 + re-pruebas) | Consumido en R2 | Tope |
| --- | ---: | ---: | ---: | ---: |
| **Global diario** (`2026-11-28`, `internal.movement_ai_daily_usage`) | 90 | **279** | **189** | 500 / día (tope suave 450) |
| **Mensual cuenta QA** (`2026-11`, `internal.movement_ai_monthly_usage`) | 166 | **354** | **188** | 1 000 / mes |

## Despliegue, reinstalación y pruebas finales

- **Supabase Edge Functions desplegadas (`--use-api`, `verify_jwt: false`, proyecto `tnvapmertsncbslafoug`):** `parse-movement` **v18** e `interpret-action` **v4** (ambas `ACTIVE`).
- **APK release reinstalada en Galaxy A16:** `:app:assembleRelease` firmada con clave debug, `adb -s RFGL70J9E2T install -r app/build/outputs/apk/release/app-release.apk` y `cmd package compile -m speed-profile -f com.kipu.app`. Sesión QA preservada, saldo intacto (`S/ 645.21`), escalas de animación en `1.0`.
- **Gradle (`./gradlew.bat :app:testDebugUnitTest`):** **2 432 tests** (2 431 aprobados, 1 omisión preexistente en `PdfBoxStatementDocumentReaderTest`, **0 fallos**, 358 suites), incluyendo la nueva suite de regresiones [`VoiceTextBatteryRound2Test.kt`](../../../app/src/test/java/com/kipu/app/feature/movements/domain/VoiceTextBatteryRound2Test.kt) y el nuevo caso en [`MovementInterpretationTest.kt`](../../../app/src/test/java/com/kipu/app/feature/movements/data/MovementInterpretationTest.kt).
- **Deno (`deno test`, `deno check`, `deno lint`, `deno fmt --check`):** **56/56 aprobados** (33 `interpret-action` + 23 `parse-movement`, **0 fallos**).
- **Peso de capturas:** 128 JPG comprimidos en `capturas/` (**4.37 MB**, por debajo del límite de 8 MB), **0 enlaces rotos**.
