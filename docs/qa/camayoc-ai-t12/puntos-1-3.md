# T12 · Camayoc AI · Puntos 1–3

1. **Productos.** Camayoc detecta preguntas de gasto, precio y comercio. Room agrupa las líneas de boleta por producto y comercio y calcula cantidad, total, precio unitario promedio ponderado y mínimo por moneda. La tarjeta usa los iconos y logos de Kipu.
2. **QR SUNAT.** ML Kit Barcode Scanning empaquetado lee el QR en el teléfono. La función valida el RUC y los campos de la boleta y usa fecha, total y PEN del QR. Se avisa si las líneas difieren o si ya existe un comprobante del mismo RUC y serie-número. La identidad usa Room 47→48 y la tabla pública con acceso por propietario de la migración `20261201202711_movement_receipt_keys.sql`. La confirmación guarda la identidad mediante el outbox y el RPC de productos existentes.
3. **Separación.** La boleta ofrece separar cuando hay al menos dos grupos con subtotal positivo y el comercio está resuelto. La revisión existente muestra los productos, permite cambiar la categoría de cada grupo y comparte la selección de cuenta. El ajuste de descuadre mantiene el total del comprobante y aparece junto al grupo afectado. Confirmar registra el lote completo en Room.

## Archivos y dependencias

- Asistente Android: `AgentContract.kt`, `AssistantReceiptImage.kt`, `AssistantToolData.kt`, `SunatQr.kt`, `AssistantToolExecutor.kt`, `ProductReport.kt`, `ReceiptSplit.kt`, `AssistantActionExecutor.kt`, `AssistantViewModel.kt`, `AssistantScreen.kt` y `AssistantBlocks.kt`.
- Movimientos: `MovementLineItemDao.kt`, `MovementLineItemStore.kt`, `MovementApi.kt`, `MovementDraft.kt`, `QuickMovementViewModel.kt`, `TextMovementStore.kt`, `TextMovementViewModel.kt`, `TextMovementScreen.kt` y `TextMovementDraftCard.kt`.
- Room: `KipuDatabase.kt`, `RoomMigrations.kt`, `CoreModule.kt` y el esquema exportado `48.json`. Recursos en `strings.xml` y dependencia `com.google.mlkit:barcode-scanning:17.3.0` en el catálogo Gradle y el módulo app.
- Función: `contract.ts`, `blocks.ts`, `index.ts`, `receipt.ts` e `index_test.ts`. SQL: migración `20261201202711_movement_receipt_keys.sql` y `movement_receipt_keys.test.sql`.
- JVM: prueba nueva `AssistantReceiptAndProductsTest.kt` y actualización de fixtures en `AssistantActionExecutorTest.kt`, `AssistantToolExecutorTest.kt` y `SharedChangeFeedRoomTest.kt`.

## Verificación previa a integración

- Android: compileDebugKotlin agotó el heap de Kotlin con 4 GiB y, tras el cambio de instrucción, con 2 GiB y un máximo de 2 workers. KSP y la generación del esquema 48 se completaron. La compilación completa queda pendiente en la integración secuencial.

- Deno: 69 pruebas pasaron antes del cambio de instrucción sobre uso de recursos. `deno check` pasó en el handler y ambos archivos de pruebas.
- Supabase local: migración aplicada al stack local y 27 comprobaciones pgTAP de identidad y líneas pasaron. La migración remota queda a cargo del orquestador.
- La suite JVM completa y la ejecución de pruebas tras integrar los tres workers siguientes quedan a cargo del orquestador.

## Matriz del Galaxy A16

1. **Generar una boleta QA con QR legible.** En un entorno Python con `qrcode[pil]`, generar un QR sintético con la fecha actual de Lima. Elegir un correlativo sin uso en la cuenta QA y conservarlo para la prueba de duplicado.

   ```python
   from datetime import date
   import qrcode

   payload = f"20131312955|03|B001|71485123|3.82|25.00|{date.today():%d/%m/%Y}|0|-|QA"
   qrcode.make(payload).save("t12-qr.png")
   ```

   Pegar el cuadrado con margen blanco en una boleta sintética PNG de alto contraste, con título «BOLETA ELECTRÓNICA QA», comercio Tambo, «Pago efectivo», dos productos de categorías distintas (por ejemplo Leche entera ×2 S/ 8, Jabón de tocador ×1 S/ 16), y total impreso **S/ 24**. Usar una fecha impresa que difiera del QR. El RUC pasa el dígito verificador y el QR sirve como fixture local, sin emitir un comprobante tributario.
2. **Autoridad y fallback.** Adjuntar desde galería y luego desde cámara. Verificar PEN, fecha del QR, total S/ 25 y aviso de descuadre. Repetir con un QR cuyo dígito verificador se cambió a 6 y comprobar que se usa OCR, con S/ 24 y fecha impresa.
3. **Separar.** En la propuesta válida pulsar «Separar por categoría», cambiar una categoría y elegir una cuenta PEN. Verificar dos grupos, sus líneas y las cuentas compartidas. Cancelar una vez y verificar que no aparecen gastos nuevos. Reabrir y confirmar, comprobar dos gastos con suma S/ 25, igual comercio, fecha y cuenta, y las líneas correctas. Pulsar otra vez desde historial y verificar que el lote se consumió una sola vez.
4. **Duplicado.** Volver a adjuntar el mismo QR antes de sincronizar y después de reiniciar la app. Tras sincronizar, volver a escanear en una instalación con sesión QA y sin el historial local anterior. Verificar «Posible duplicado» y que el mismo correlativo con otro RUC válido no activa el aviso.
5. **Productos.** Registrar una segunda boleta QA de otro comercio con leche a un precio unitario menor y una bebida en alguna boleta. Preguntar «¿cuánto gasto en gaseosas?», «¿dónde compor más barato la leche?» y «¿qué compro más en Tambo?». Contrastar cantidad, total, promedio y mínimo con las líneas de los movimientos. Consultar un producto ausente y verificar la invitación a adjuntar una boleta. Revisar iconos, logos y precios en claro, oscuro y con privacidad de montos activa.
