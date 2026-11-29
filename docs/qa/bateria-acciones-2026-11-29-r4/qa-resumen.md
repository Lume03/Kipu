# Resumen QA — Ronda 4 (Galaxy A16, 2026-11-29)

Validación integral en dispositivo real (**Samsung Galaxy A16**, `RFGL70J9E2T`, cuenta QA con saldo intacto **`S/ 645.21`**, **0 registros guardados**) sobre **316 frases nuevas e inéditas** (0 duplicados contra R1, R2, R3 y pruebas Kotlin), cubriendo las mejoras generales a las limitaciones de R3, los **7 flujos completos de extremo a extremo** y **9 zonas nuevas**.

## 1. Totales Globales (Antes vs. Después)

| Métrica | Antes (inicio R4) | Después (cierre R4) |
|---|---:|---:|
| Frases nuevas evaluadas en Galaxy A16 | 316 | 316 (57 re-verificadas en `--after`) |
| Resultados correctos (`PASS` + `FIXED`) | **255/316 (80.7%)** | **309/316 (97.8%)** |
| Corregidos en vivo en Ronda 4 (`FIXED`) | — | **54** |
| Limitaciones documentadas (`LIMIT`) | 7 | **7** |
| Duplicados contra R1/R2/R3/tests Kotlin | 0 | 0 |
| Llamadas a IA consumidas en R4 (cuota elevada `10000`) | inicio `531/10000` mes (`13/10000` día) | cierre **`709/10000` mes (`191/10000` día)** = **178 llamadas** |
| Saldo QA al cierre en Inicio (`Mi dinero`) | `S/ 645.21` | **`S/ 645.21`** (0 registros guardados) |
| Capturas comprimidas adjuntas | — | **147 JPG (3.92 MB)** |

### Desglose por Bloque y Zona

| Bloque / Zona | Frases | Antes | Después | Corregidas | Limitaciones |
|---|---:|---:|---:|---:|---:|
| Sección 1 — Fixes R3 en vivo (cuentas, deudas, ingresos, historias, siglas) | 25 | 19/25 | 20/25 | 1 | 5 |
| Sección 2.1 — Corrección del borrador (`Corrige:` × 36 + 1 inválida) | 36 | 33/36 | 36/36 | 3 | 0 |
| Sección 2.2 — Flujo «Editar» y re-interpretar | 10 | 10/10 | 10/10 | 0 | 0 |
| Sección 2.3 — Varios movimientos (2 a 5 por frase) | 15 | 15/15 | 15/15 | 0 | 0 |
| Sección 2.4 — Prellenado de los 6 formularios (6×6 acciones) | 36 | 29/36 | 36/36 | 7 | 0 |
| Sección 2.5 — Rotación (revisión, múltiple, acción, formulario) | 4 | 4/4 | 4/4 | 0 | 0 |
| Sección 2.6 — Sin conexión (modo avión: 10 locales + 10 IA) | 20 | 20/20 | 20/20 | 0 | 0 |
| Sección 2.7 — Consentimiento de IA desactivado (Ajustes → Datos y privacidad) | 10 | 10/10 | 10/10 | 0 | 0 |
| Sección 3.1 — Comercios de barrio sin marca | 20 | 19/20 | 20/20 | 1 | 0 |
| Sección 3.2 — Delivery con propina y costo de envío | 18 | 6/18 | 18/18 | 12 | 0 |
| Sección 3.3 — Compras en el extranjero (USD y otras monedas) | 18 | 15/18 | 18/18 | 3 | 0 |
| Sección 3.4 — Gastos compartidos | 18 | 7/18 | 16/18 | 9 | 2 |
| Sección 3.5 — Servicios con número de recibo/suministro | 18 | 18/18 | 18/18 | 0 | 0 |
| Sección 3.6 — Montos con IGV | 16 | 9/16 | 16/16 | 7 | 0 |
| Sección 3.7 — Descuentos y cupones | 16 | 9/16 | 16/16 | 7 | 0 |
| Sección 3.8 — Spanglish | 18 | 16/18 | 18/18 | 2 | 0 |
| Sección 3.9 — Dos acciones de tipos distintos (aviso separar) | 18 | 16/18 | 18/18 | 2 | 0 |

Detalle fila por fila en [bateria.md](bateria.md).

## 2. Verificación de los 5 Fixes de Sección 1 (Limitaciones de R3)

1. **Alias de cuentas (`DraftAccountMatcher.kt` + `_shared/movement-ai.ts`):** `mi cuenta sueldo` (`S1_01`), `la de ahorros` (`S1_02`) y `mi cuenta principal` (`S1_03`) ya no adivinan a ciegas y ofrecen explícitamente el selector de alternativas (`BCP QA Ajuste · PEN` / `Cuenta BCP · PEN`); `mi billetera digital` (`S1_04`) resuelve directo a `Yape QA Ajuste`; `mi tarjeta negra` (`S1_05`) resuelve directo a `Bfree Visa`; tarjetas/bancos ajenos (`Mastercard` `S1_06`, `Interbank` `S1_07`) se dejan vacíos (`Elegir · Falta`). En el lado IA se agregó guardia `accountMatchesBrandConstraint` para descartar cuentas incompatibles con bancos/redes foráneas. Capturas: [S1_01](capturas/S1_01.jpg) · [S1_04](capturas/S1_04.jpg) · [S1_05](capturas/S1_05.jpg) · [S1_06](capturas/S1_06.jpg).
2. **Pagos de deuda y cuotas (`LocalRuleParser.kt` + `_shared/movement-ai.ts`):** `cuota 5 del prestamo` (`S1_09`), `cancele mi deuda con Martin` (`S1_10`) y `amortice 260 de mi prestamo` (`S1_12`) siguen siendo movimientos y resuelven localmente a **`Finanzas y seguros`**. Capturas: [S1_09](capturas/S1_09.jpg) · [S1_10](capturas/S1_10.jpg).
3. **Ingresos sin categoría específica (`LocalRuleParser.kt` + `MovementInterpretation.kt` + `_shared/movement-ai.ts`):** `gratificacion` (`S1_19` → `Sueldo`) y `comision` (`S1_20` → `Freelance`) resuelven localmente; `propina`, `venta`, `cashback`, `reembolso`, `dividendos` y `me debia` mapean a la categoría general de ingresos disponible (`Otros ingresos`/`Ingresos`/`General`, validado en `VoiceTextBatteryRound4Test`). En la cuenta QA real solo existen `Sueldo` y `Freelance` como categorías `INCOME`, por lo que `S1_11/16/17/18` dejan categoría en `Elegir · Falta` sin forzar `Sueldo`, y el filtro de `MovementInterpretation` evita enviar las ~80 categorías `EXPENSE` a Gemini cuando el tipo ya es `INCOME`.
4. **Historias largas (`DraftMerchantPhrase.kt` + `_shared/movement-ai.ts`):** Se limitan comercios provisionales a `<= 4` palabras, se cortan cláusulas narrativas (`porque`, `antes de`, `despues de`, `cuando`, `mientras`, `pagando`) y se rechazan listas de artículos del diccionario (`vitaminas y pastillas`). `S1_21`, `S1_22` y `S1_23` (tras el fix de `en efectivo` con `con unos amigos`) resolvieron localmente con `Comercio: Elegir` y montos exactos (`52.40`, `19.80`, `34.00`). Capturas: [S1_21](capturas/S1_21.jpg) · [S1_22](capturas/S1_22.jpg).
5. **Siglas dictadas (`MerchantPhonetics.kt` + `_shared/movement-ai.ts`):** Regla general `inlineSpelledSuffix` (colapsa sufijos de sílabas deletreadas de 2 letras en palabras largas, idéntica en Kotlin y TypeScript, 73 pares compartidos): **`chatyepete` (`S1_24`) ahora sugiere `¿Es ChatGPT?` con categoría `Inteligencia artificial`** ([S1_24](capturas/S1_24.jpg)). `cranchirol` (`S1_25`) sin contexto de anime/streaming permanece como limitación del modelo ([S1_25](capturas/S1_25.jpg)).

## 3. Resultados de los 7 Flujos End-to-End (Sección 2)

1. **Corrección del borrador (`C01`–`C36`, 36 correcciones + 1 corrección inválida):**
   - Probado el campo `Corrige: “fueron 45”, “con Visa”, “ayer”` + botón `Aplicar corrección` sobre **monto (6)**, **cuenta (6)**, **fecha (6)**, **categoría (6)**, **comercio (6)** y **tipo (6)**, además de una corrección inválida (`hola`) rechazada sin alterar el borrador.
   - **33/36** pasaron al primer intento y los **3 hallazgos** (`C04` comercio espurio `Realidad fueron`, `C21` `en supermercado` cayendo en `Hogar`, `C34` `fue una venta` sin cambiar a `Ingreso`) se corrigieron y pasaron **36/36** en `--after`. Capturas: [C01](capturas/C01_corr.jpg) · [C07](capturas/C07_corr.jpg) · [C13](capturas/C13_corr.jpg) · [C19](capturas/C19_corr.jpg) · [C25](capturas/C25_corr.jpg) · [C31](capturas/C31_corr.jpg).
2. **Flujo «Editar» (`E01`–`E10`, 10/10 PASS):**
   - Al pulsar `Editar`, la app regresó en **10/10** casos a `¿Qué quieres hacer?` preservando exactamente la frase original (`preserved=True`), permitió editarla y re-interpretar tanto movimientos como acciones (Transferencia, Meta, Deuda). Capturas: [E01](capturas/E01_edit.jpg) · [E05](capturas/E05_edit.jpg) · [E08](capturas/E08_edit.jpg).
3. **Varios movimientos (`MM01`–`MM15`, 15/15 PASS):**
   - Probadas frases de **2, 3, 4 y 5 movimientos** con cuentas, fechas y comercios distintos (incluyendo mezcla de ingreso + gastos en `MM07`). Todas mostraron el encabezado `Revisa los N movimientos`, las `N` tarjetas `MOVIMIENTO 1 DE N`…`MOVIMIENTO N DE N` y el botón `Guardar N` (`Guardar 2` a `Guardar 5`, o `Elige la cuenta` en `MM08` cuando faltaba cuenta), **sin tocar Guardar**. Capturas: [MM01 (2)](capturas/MM01.jpg) · [MM04 (3)](capturas/MM04.jpg) · [MM09 (4)](capturas/MM09.jpg) · [MM13 (5)](capturas/MM13.jpg).
4. **Prellenado de todos los formularios (`PF01`–`PF36`, 6 por cada una de las 6 acciones):**
   - Se abrió `Revisar y crear` en los **36 casos** (Transferencia 6, Compras en cuotas 6, Suscripción 6, Meta 6, Presupuesto 6, Deuda 6), auditando campo por campo y confirmando al volver atrás que la pantalla de captura quedó **limpia (`clean=True`, 0 residuales, 0 registros creados)**.
   - Se detectaron y corrigieron 4 bugs reales de prellenado (`PF08` falsa mixta con `y ya pague 2`, `PF27` `limite quincenal` clasificado como suscripción, `PF14/15/18` limpieza de nombre y fecha `el 15 de enero` en suscripciones, y `PF07/12` comercio perdido tras `con mi Visa en Hiraoka/Coolbox`), logrando **36/36** limpios en `--after`. Capturas: [PF01 Transferencia](capturas/PF01_transferencia_form.jpg) · [PF04 Pago tarjeta](capturas/PF04_transferencia_form.jpg) · [PF08 Cuotas después](capturas/after_PF08_cuotas_form.jpg) · [PF14 Suscripción después](capturas/after_PF14_suscripcion_form.jpg) · [PF19 Meta](capturas/PF19_meta_form.jpg) · [PF27 Presupuesto después](capturas/after_PF27_presupuesto_form.jpg) · [PF31 Deuda](capturas/PF31_deuda_form.jpg).
5. **Rotación (`R01`–`R04`, 4/4 PASS):**
   - Probada rotación Portrait → Landscape (`user_rotation 1`) → Portrait (`user_rotation 0`) en revisión individual (`R01`), múltiple (`R02`), tarjeta de acción (`R03`) y dentro del formulario prellenado (`R04`). En los 4 casos se conservó intacto todo el estado sin pérdida ni doble consumo, restaurando `accelerometer_rotation = 1`. Capturas: [R01 landscape](capturas/R01_landscape.jpg) · [R02 landscape](capturas/R02_landscape.jpg) · [R04 form landscape](capturas/R04_landscape.jpg).
6. **Sin conexión (`OF01`–`OF20`, 20/20 PASS):**
   - Con modo avión activado (`airplane_mode_on = 1`), las 10 frases locales (`OF01`–`OF10`: movimientos y las 5 acciones locales) resolvieron en el teléfono sin demoras ni errores; las frases que requerían IA (`OF11`–`OF19`) mostraron limpiamente `Sin conexión. Puedes completar el borrador en tu teléfono.` sin crashes ni errores crudos (`OF20` resolvió localmente como suscripción aproximada). Conexión restaurada (`airplane_mode_on = 0`). Capturas: [OF01 local](capturas/OF01.jpg) · [OF11 offline](capturas/OF11.jpg) · [OF19 offline](capturas/OF19.jpg).
7. **Consentimiento de IA desactivado (`AI01`–`AI10`, 10/10 PASS):**
   - Desde `Ajustes → Datos y privacidad` se apagó el interruptor `Interpretar frases con IA` (`checked=False`, [switch OFF](capturas/consent_switch_off.jpg)). Todas las frases que requerían IA mostraron `Puedes activar la ayuda de IA en Ajustes → Datos y privacidad.` sin consumir cuota (`AI01`–`AI08`, `AI10`; `AI09` permaneció sin envío a IA en entrada). Al finalizar se volvió a activar (`checked=True`, [switch ON](capturas/consent_switch_on.jpg)). Capturas: [AI01](capturas/AI01.jpg) · [AI05](capturas/AI05.jpg).

## 4. Hallazgos de Ronda 4 (Causa Raíz y Fix General)

| # | Hallazgo (casos) | Causa raíz | Fix general implementado |
|---|---|---|---|
| 1 | `en efectivo` ignorado cuando aparece antes un `con ...` social (`S1_23`) y Spanglish `con mi card` (`Z126`, `Z142`) | `DraftAccountMatcher.payment` capturaba el último `con`/`desde` (`con unos amigos`) descartando `en efectivo`; `card` no era sinónimo de tarjeta | Fallback explícito `\ben\s+(?:efectivo|cash|sencillo)\b` sobre el texto completo si el segmento `con` no matchea cuenta; `card` añadido a `DraftAccountMatcher.card` |
| 2 | IA podía sugerir cuenta de tarjeta distinta ante banco/red foránea o categoría `Bancos`/`Finanzas` por solo mencionar la cuenta (`S1_08`, `C20/21/24/31/34`) | `validateMovements` no comprobaba marca de banco/red mencionada en la frase contra el nombre de cuenta; prompt no prohibía inferir categoría financiera desde el medio de pago | Guardia `accountMatchesBrandConstraint` en `_shared/movement-ai.ts` + regla explícita en `movementRules` (y filtro de categorías `INCOME` en `MovementInterpretation.kt`) |
| 3 | Correcciones del borrador: `en realidad fueron 112` generaba comercio `Realidad fueron` (`C04`); `en supermercado` elegía `Hogar` (`C21`); `fue una venta` no cambiaba a Ingreso (`C34`) | `DraftMerchantPhrase` no filtraba locuciones adverbiales ni verbos copulativos; `supermercado` estaba dentro de `home` después de `hogar`; `venta` faltaba en `incomeCategory` | Rechazo de adverbiales/verbos (`realidad`, `verdad`, `fueron`, `salio`, `costo`) y cláusulas narrativas en `DraftMerchantPhrase.kt`; `supermercados` separado antes de `hogar` y `venta` añadido a `incomeCategory` en `LocalRuleParser.kt` |
| 4 | Falsa alerta mixta en compras en cuotas con `y ya pague N` (`PF08`) | `LocalIntentClassifier.priorInstallments` exigía la palabra `cuotas` y solo aplicaba a `DEUDA`, no a `COMPRA_EN_CUOTAS` | Ampliado `priorInstallments` a `ya (pague|abone|llevo|van) N (cuotas)?` y habilitado para `DEUDA` y `COMPRA_EN_CUOTAS` |
| 5 | `limite quincenal de 350` clasificado como Suscripción (`PF27`) y 2 acciones mixtas con `mensuales`/`suscribeme` no detectadas (`Z144`, `Z154`) | `budget` no cubría `limite <periodo> de`; `LocalPurchaseAndSubscription` no reconocía plurales (`mensuales`, `anuales`, `semanales`, `quincenales`) ni `suscribeme` | Añadido `limite <periodo> de` a `LocalIntentClassifier.budget`; plurales de cadencia y `suscribeme|suscribirme` añadidos a `LocalPurchaseAndSubscription` |
| 6 | Suscripciones arrastraban cadencia/fecha al nombre (`PF14/15/18`) y no parseaban `el 15 de enero` (`PF14`); cuotas perdían comercio tras `con mi Visa en Hiraoka/Coolbox` (`PF07/12`) | `subscription()` no limpiaba cadencias extra ni `dayMonth` y no parseaba `el <d> de <mes>`; `accountCue` en `purchase()` consumía `en <Comercio>` hasta el fin de línea | Parseo de `dayMonth` (con avance de año si ya pasó) y limpieza de `extraCadence` en `LocalPurchaseAndSubscription.kt`; corte de `accountCue` antes de `en <comercio>` |
| 7 | Delivery con envío + propina dejaba monto base o dividía en 2 movimientos (`Z021`–`Z038`, 12 casos) | `combineTipAmount` solo sumaba `+ propina` y no `+ envío/delivery (+ propina)` antes de dividir por `y` | Generalizado `deliveryAndTipAddition` en `LocalRuleParser.kt` sumando base + envío/delivery + propina (o tomando `total` explícito) antes de separar |
| 8 | Monedas extranjeras no soportadas (`pesos chilenos`, `yenes`, `reales`) entraban como PEN (`Z049`, `Z053`, `Z054`) | `LocalActionExtractor.otherCurrency` solo cubría `EUR`, `GBP`, `MXN`, `COP` | Ampliado `otherCurrency` a `CLP`, `pesos chilenos`, `ARS`, `JPY`, `yenes`, `BRL`, `reales`, `BOB`, `CHF`, `CAD`, `AUD`, `¥` |
| 9 | Gastos compartidos dividían en 2 movimientos o tomaban el total grupal (`Z057`–`Z073`, 11 casos) y `cuota de 30 cada uno` caía en `Finanzas` (`Z071`) | Sin preprocesamiento de parte propia (`mi parte fue`, `me toco`, `mitad y mitad`, `dividimos X entre N`, `X de los Y`); `cuotas?` en diccionario de deuda era demasiado amplio | Añadido `resolveSharedExpense` en `LocalRuleParser.kt` antes de separar; regla de deuda acotada a `cuota \d+` / `letra \d+` / `prestamo` / `deuda` |
| 10 | Montos `+ IGV` dejaban el subtotal (`Z093`–`Z108`, 7 casos); descuentos producían `80.10` (`Z111`) o tomaban el cupón en vez del total (`Z109`–`Z122`, 7 casos) | `spokenDecimalCurrency` convertía `80 soles con 10%` en `80.10` por `` tras `%`; no existía cálculo de `+ IGV` ni descuentos | Lookahead `(?!\s*(?:%|(?:por ciento|de descuento|off)\b))` + `resolveTaxAmount` (+18% IGV) y `resolveDiscountAmount` (% off / monto menos / cupón) en `LocalRuleParser.kt` |
| 11 | `botica del mercado` clasificaba en `Hogar` (`Z015`) | `botica` no estaba en el diccionario `salud` y `mercado` disparaba `Hogar` | Añadido `botica` a `salud` y prioridad de `salud` antes de `supermercados`/`hogar` |

## 5. Limitaciones Remanentes Documentadas

- **Catálogo `INCOME` de la cuenta QA (`S1_11`, `S1_16`, `S1_17`, `S1_18`):** La cuenta QA solo posee las categorías de ingreso `Sueldo` y `Freelance` (sin una categoría de sistema `Otros ingresos`/`General`). Para `propina`, `cashback`, `reembolso`, `dividendos` o `me debia`, Kipu deja la categoría por elegir (`Elegir · Falta`) cuando no existe categoría general en lugar de forzar `Sueldo`; para usuarios que sí tienen `Otros ingresos`/`Ingresos`/`General`, resuelve localmente (verificado en `VoiceTextBatteryRound4Test`).
- **Ambigüedad fonética sin contexto (`S1_25` `pague 25 de cranchirol`):** Aunque `MerchantPhonetics.plausible("cranchirol", "Crunchyroll")` es `true`, sin una pista de streaming/anime Gemini interpreta `cranchirol` como comida (`Alimentación`). Con pista contextual o en el catálogo local de comercios sí sugiere `Crunchyroll`.
- **Verbo inmediatamente después del producto sin puntuación (`Z062` `la pizza costo 96...`, `Z068` `el regalo salio 160...`):** El monto final (`24.00` y `80.00`) y la categoría son exactos, pero `DraftProductPhrase` aún puede retener la palabra verbal (`Costo`/`Salio`) como comercio provisional cuando falta puntuación.
- **Tarjeta QA `Bfree Visa` (`S1_08`):** En la cuenta QA de Kipu, `Bfree Visa` es emitida por BBVA, por lo que `mi tarjeta bbva` resuelve correctamente a `Bfree Visa`; tarjetas/bancos realmente ajenos (`Mastercard`, `Interbank`) sí se rechazan tanto localmente como en la Edge Function.

## 6. Versiones Desplegadas, Pruebas y Estado Final del Dispositivo

- **Edge Functions activas (`tnvapmertsncbslafoug`):**
  - `parse-movement`: **v22** (`ACTIVE`, `verify_jwt: false`)
  - `interpret-action`: **v8** (`ACTIVE`, `verify_jwt: false`)
- **Pruebas automatizadas:**
  - **Android Gradle (`./gradlew.bat :app:testDebugUnitTest`):** **`2,511` tests, `0` fallos, `0` errores** (`1` omitida preexistente), incluyendo `VoiceTextBatteryRound4Test` y `MerchantPhoneticsTest` (73 pares fonéticos).
  - **Deno (`deno test`, `deno check`, `deno lint`, `deno fmt --check`):** **`57/57` pasadas, `0` fallos** (`33` en `interpret-action` + `24` en `parse-movement`).
- **Estado verificado del Galaxy A16 al cierre:**
  - Saldo en Inicio: **`S/ 645.21`** (`S/ 625.56` bancos + `S/ 19.65` efectivo) — **0 registros creados**.
  - Modo avión: **`0` (OFF, conectado)**.
  - Consentimiento IA (`Interpretar frases con IA`): **`ON` (`checked=True`)**.
  - Rotación automática (`accelerometer_rotation`): **`1` (restaurada)**.
  - Escalas de animación: **`1.0 / 1.0 / 1.0` (restauradas)**.
