# T7 — Revisión de código de voz y texto

**29 de noviembre de 2026 · Ronda 6 ·** `git diff e3e36a08..7e4dc4fb` en `main`.

Se revisaron el clasificador y los extractores locales, la interpretación remota, la corrección de
comercios, el traspaso a los formularios y las regresiones de las cinco rondas previas. Los defectos
más graves permitían iniciar el guardado de una revisión con una sesión distinta y proponer S/ 5
como principal de una compra de doce cuotas de S/ 100. También se reprodujo una demora de
aproximadamente 19 segundos en una regla local con una entrada de 300 caracteres.

| Severidad | Corregidos | Propuestos | Total |
| --- | ---: | ---: | ---: |
| Alta | 2 | 0 | 2 |
| Media | 11 | 0 | 11 |
| Baja | 2 | 5 | 7 |
| **Total** | **15** | **5** | **20** |

## Hallazgos

Las líneas corresponden al árbol de trabajo revisado. Las frases de ejemplo son sintéticas.

| ID y severidad | Archivo y línea | Escenario | Estado y arreglo |
| --- | --- | --- | --- |
| H1 · Alta | `TextMovementViewModel.kt:459`, `ActionDraftHandoff.kt:44` | A tiene un borrador listo. La sesión pasa a B y se pulsa Guardar antes de que el observador limpie la pantalla. El guardado toma el propietario actual y los datos anteriores. El traspaso también podía leer de nuevo la sesión después de validar la propuesta. | **Corregido.** La revisión queda vinculada a su propietario y el guardado en curso se cancela al perder acceso. El almacén valida al propietario explícito antes de aceptar el traspaso. |
| H2 · Alta | `LocalPurchaseAndSubscription.kt:173` | «Compré una tele en 12 cuotas de 100 el 5 de noviembre con mi Visa» ofrecía S/ 5 como principal. La fecha compartía el texto que el extractor examinaba para encontrar un total. | **Corregido.** Se reutiliza el analizador de fecha de movimientos y se calcula S/ 1200 a partir de las cuotas cuando falta el total. |
| M1 · Media | `LocalRuleParser.kt:595` | Un monto seguido de muchos espacios obliga al patrón de gasto compartido a repartir esa misma secuencia entre varios cuantificadores antes de descartar el caso. También relee las posiciones intermedias de un número largo. | **Corregido.** Se fija el inicio del número y se consumen los separadores sin retroceder. Una prueba de 300 caracteres verifica que el gasto conserva monto y categoría dentro de cinco segundos. |
| M2 · Media | `LocalPurchaseAndSubscription.kt:115`, `:174`, `LocalActionExtractor.kt:266` | Un pago pasado con fecha futura explícita, como «Pagué 80 de Claude el 3 de diciembre y es mensual» el 28 de noviembre, terminaba prellenado con la fecha actual. La compra en cuotas futura también perdía su fecha. | **Corregido.** El capturador devuelve `FUTURE_DATE` y termina la interpretación local. |
| M3 · Media | `LocalIntentClassifier.kt:19` | «Pagué con tarjeta 50 de gasolina» y «Pagué 50 en tarjeta por gasolina» se clasificaban como pago a la tarjeta porque el patrón podía tratar «con» o «en» como parte de su nombre. | **Corregido.** Las preposiciones de medio de pago quedan fuera del modificador de tarjeta. Sigue disponible el pago explícito a una tarjeta. |
| M4 · Media | `TextMovementViewModel.kt:210`, `:243`, `TextActionCard.kt:174` | Una suscripción podía abrir el formulario mientras se verificaba JVC o cuando aún faltaba elegir la sugerencia. Una coincidencia de Logo.dev sin identificador local se descartaba. | **Corregido.** Se espera el resultado y la elección. Una marca verificada sin ID se puede elegir como nombre provisional del formulario. |
| M5 · Media | `TextMovementStore.kt:155` | El almacén protegía solo `merchantSuggestion`. Una llamada directa con estado `Searching` o `Choices` podía entrar al guardado aunque el comercio todavía requiriera revisión. | **Corregido.** Se valida todo el lote antes de leer el contexto o abrir la transacción de escritura. |
| M6 · Media | `MovementInterpretation.kt:140`, `:192` | El borrador ya tenía una fecha ISO local. Al pedir ayuda por otro campo, Gemini podía reescribir esa fecha porque el guard de combinación reconocía solo fechas relativas. | **Corregido.** La combinación consulta la misma lógica de calendario que el analizador local. |
| M7 · Media | `MovementInterpretation.kt:137` | Si se desactivaba el consentimiento durante un POST de `parse-movement`, la respuesta todavía se aplicaba a la revisión. | **Corregido.** Se comprueban propietario y consentimiento al recibir la respuesta, también en el camino de movimientos. |
| M8 · Media | `interpret-action/index.ts:260`, `:582` | «Recibo 1000 de honorarios cada mes» y «Cobro 1000 de honorarios cada mes» podían regresar como gastos y admitir una tarjeta de crédito. | **Corregido.** Se reconocen los mismos verbos de ingreso recurrente con importe que en Android y se excluyen las tarjetas en ese caso. |
| M9 · Media | `interpret-action/index.ts:521`, `:600` | En «Pago 80 al mes por mi membresía Visa en enero», el nombre del servicio y la preposición de la fecha se combinaban para validar Visa como medio de pago. | **Corregido.** El nombre de la cuenta se exige junto a su indicación en la frase. |
| M10 · Media | `interpret-action/index.ts:235`, `:345` | Si Gemini devolvía Visa como origen y destino para «Pagué 200 de mi Visa», el servidor conservaba el origen inválido y descartaba el destino válido. | **Corregido.** El origen excluye crédito antes de comparar ambos extremos. Los nombres ambiguos de instrumentos se descartan. |
| M11 · Media | `interpret-action/index.ts:620`, `:650` | Un resultado estructurado con `movimientos: []` se trataba como salida inválida y consumía un intento del límite diario. El prompt admite la lista vacía para movimientos futuros. | **Corregido.** Se devuelve `ninguna/sin_accion` sin otro intento, con prioridad para los motivos de rechazo explícitos. |
| L1 · Baja | `ActionDraftHandoff.kt:49` | Un borrador pendiente de una navegación interrumpida quedaba inaccesible a los diez minutos, pero seguía en memoria hasta el siguiente acceso o cambio de sesión. | **Corregido.** Se retira la entrada al vencer además de comprobar la expiración al consumir. |
| L2 · Baja | `interpretacion-movimientos-ia.md:77` | El contrato describía el mismo primer carácter y una diferencia fija de dos. Los algoritmos admiten variantes por longitud, primera letra original, y/j y nombres compuestos. | **Corregido.** Se documentan los umbrales y el criterio de verificación de marcas. |
| L3 · Baja | `LocalIntentClassifier.kt:27`, `LocalActionExtractor.kt:56`, `LocalPurchaseAndSubscription.kt:66`, `MovementLexicon.kt:57` | Una variante de dinero, periodicidad o instrumento puede pasar el clasificador y faltar en el extractor. El inventario de vocabulario convive con variantes repetidas como mensual y quincenal. | **Propuesto.** Compartir los detectores de importe, medio de pago y frecuencia con sus tramos de texto. Introducirlos por tipo de acción. |
| L4 · Baja | `DraftMerchantPhrase.kt:27`, `:42`, `MerchantPhonetics.kt:163` | Un comercio desconocido recorre el catálogo activo y recalcula la clave del mismo fragmento por candidato. Algunas expresiones pequeñas de extracción se compilan en cada llamada. | **Propuesto.** Preparar un índice fonético por catálogo cargado y elevar a constantes los patrones que no dependen de datos. |
| L5 · Baja | `VoiceTextBatteryTest.kt:32`, `:47` | Una prueba de transferencia que solo espera monto y cuentas seguiría pasando con fecha o destino de tarjeta erróneos. `known` decora el nombre del caso pero no refuerza qué debe quedar vacío o editable. | **Propuesto.** Migrar los prefijos posicionales a expectativas por campo e incluir la condición que demuestra cada límite conocido. |
| L6 · Baja | `TextMovementStore.kt:122`, `:161` | Cerca de medianoche con un dispositivo en otra zona, «hoy» se interpreta con el calendario de Lima y la validación de guardado usa la fecha del dispositivo. Un viaje a una zona atrasada puede dejar la fecha pendiente de ajuste. | **Propuesto.** Alinear el reloj de comparación con la zona de negocio cuando se acuerde cómo mostrar y persistir la fecha al viajar. |
| L7 · Baja | `_shared/movement-ai.ts:645` | La validación de comercio directo acepta la corrección de «farmasia» a «Farmacia» aunque el término describa un rubro. La R5 ya documentó ese caso. | **Propuesto.** Filtrar rubros inequívocamente genéricos con pruebas de marcas reales que contienen el término. |

## Seguridad, privacidad y ciclo de vida

- Ambos endpoints conservan la autenticación propia contra Supabase Auth con `verify_jwt=false`.
  `GET` consulta cuota. `POST` valida el esquema y reserva una unidad mensual. Un reintento por
  salida inválida reserva solo un cupo diario, con la misma señal de ocho segundos. La API espera
  un bearer de usuario y los preflights funcionan sin token.
  [Autenticación en Edge Functions de Supabase](https://supabase.com/docs/guides/functions/auth).
- La frase y los catálogos van en el mensaje de datos del usuario. El proveedor carece de
  herramientas de escritura. El servidor valida su salida y Android abre formularios editables.
  Los eventos del proveedor registran el intento, el resultado, los conteos y, cuando aplica, el
  código HTTP o la acción. La validación filtra identificadores evidentes. El consentimiento
  reside en Android por cuenta y dispositivo, tal como indica el contrato.
- La búsqueda de logos sigue como una tarea hija del ViewModel y se cancela al salir de la
  revisión, cambiar de propietario o perder acceso. El almacén de traspaso sincroniza el consumo
  único. Los formularios mantienen el propietario en estado guardado, con datos editables en
  `SavedStateHandle` o `rememberSaveable` según el formulario.

## Rendimiento y refactorizaciones propuestas

- En OpenJDK 17, la regla de gasto compartido tardó unos **19 s** al aislarla sobre una frase de
  300 caracteres con espacios repetidos, antes del cambio. Después, **el parseo completo** de esa
  frase promedió **9,6 ms** en 100 repeticiones tras diez de calentamiento, con un catálogo vacío.
  Con 299 caracteres y un número largo pasó de **335 ms** a **19,4 ms** por parseo. Son mediciones
  de escritorio sobre entradas sintéticas.
- Comparar un nombre dictado con 100 o 1000 candidatos sintéticos tomó aproximadamente **5,8 ms**
  y **29,6 ms** por barrido. Compensa preparar una vez las claves del catálogo y conservar las
  pruebas de paridad fonética. Kotlin y TypeScript tienen las mismas 84 entradas de deletreo y
  las mismas 102 palabras genéricas. Los 73 pares del corpus actual coinciden en ambas suites.
- Para extraer el léxico duplicado, empezar por intervalos y fechas y reutilizar los tramos
  consumidos en el cálculo de importes. Cubrir también las frases mixtas y los verbos que pueden
  describir un movimiento o la apertura de una deuda. Dividir `LocalRuleParser` y
  `_shared/movement-ai.ts` por esa responsabilidad después de fijar los resultados de las
  baterías con expectativas explícitas.

## Verificación

- Deno aprobó **61 de 61** pruebas. `deno check`, `deno lint` y `deno fmt --check` aprobaron
  para ambos endpoints y el módulo compartido.
- Supabase CLI desplegó las dos funciones con `--use-api`. La API de gestión confirmó
  **parse-movement v23** e **interpret-action v9**, ambas `ACTIVE` y con `verify_jwt=false`.
  En ambas funciones, `OPTIONS` devolvió 204 y `GET` sin bearer devolvió 401
  `UNAUTHENTICATED`. Las dos respuestas llevaron `Cache-Control: no-store`.
- `./gradlew.bat :app:testDebugUnitTest :app:assembleDebug` terminó con código 0. De **2526**
  pruebas en 362 suites, **2525 pasaron** y se mantuvo la omisión preexistente de
  `PdfBoxStatementDocumentReaderTest`. Hubo cero fallos y cero errores.
- Las cinco baterías pasaron completas. La primera ejecutó **347** casos y las rondas 2 a 5
  ejecutaron **9**, **11**, **8** y **5** pruebas, respectivamente. La regresión de los 300
  caracteres está en la ronda 4. `MerchantPhoneticsTest` aprobó los **73** pares.
- `assembleDebug` generó `app/build/outputs/apk/debug/app-debug.apk`.

La ronda se ejecutó en la JVM de escritorio y en las pruebas de las Edge Functions. Se conservó
el checkout en `main` sin commits y no se usó el teléfono.
