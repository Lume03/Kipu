# T13 W1 · Importación histórica de estados de cuenta

Veredicto de la verificación local de W1 **APPROVED**

## Investigación y decisión

- Una compra con tarjeta se guarda como un gasto en `transactions`, un asiento de pasivo y un registro de dominio financiero. `credit_installments` guarda cada cuota con principal, interés, fecha, TEA y condiciones del plan. El estado de la cuota se deriva de asignaciones de pagos y devoluciones. El modelo previo no distinguía una cuota facturada de una pagada.
- Las cuentas incluyen el asiento de apertura en su proyección y suman los demás asientos vigentes. La deuda de tarjeta se obtiene de principal e interés de cuotas pendientes. Una compra o un pago registrados por la ruta ordinaria afectan sus proyecciones aun si su fecha precede a la apertura. Para las líneas del PDF se compara la fecha civil de Lima con la fecha de creación de la tarjeta. El alta vigente crea el pasivo con saldo inicial cero. La importación preserva lo que Kipu ya muestra y deja visible cualquier diferencia contra el saldo del banco.
- Los gastos históricos se conservan en `transactions` con una marca explícita. El historial y Análisis siguen leyendo el gasto, mientras el comando omite asientos y las cuotas de ese gasto se excluyen de deuda y asignaciones de pagos. Las cuotas históricas quedan disponibles para calendario. Los pagos históricos se enlazan si hay un movimiento coincidente y se omiten en los demás casos.
- El registro histórico conserva también líneas en la otra moneda del PDF. Los movimientos posteriores a la apertura conservan la validación vigente de moneda de la tarjeta.
- La facturación se registra aparte del estado de pago. Los montos detallados por el banco prevalecen cuando se conoce la cuota. El resto del cronograma se estima hasta disponer del detalle correspondiente, conservando el principal total de la compra. La confirmación serializa cada línea y persiste su resolución junto con la compra, actualización de cuota o enlace. La cola conserva identificadores estables para sincronizar y reintentar sin conexiones activas.

## Implementación

- El parser conserva todas las filas del detalle de cuotas, separa principal, interés, importe y TEA en puntos básicos, y lee «Saldo Total» por moneda. «Cuota del mes» se usa para reconciliar el subtotal del PDF.
- Room cruza las compras con la tarjeta, moneda, monto y comercio. Para compras simples, la ventana incluye desde dos días antes hasta tres días después de la fecha de consumo. Para cuotas, la compra se identifica por la fecha original, el principal, el comercio y el número total de cuotas. La coincidencia debe ser inequívoca para un enlace automático.
- Un plan que aparece por primera vez en `03/06` marca tres cuotas facturadas y agenda las otras tres. Solo el importe de la tercera está verificado en ese momento. Las cuotas pendientes de compras históricas aparecen en el calendario y quedan fuera de la deuda y de la asignación de pagos. Se rechaza un dato que contradice una cuota ya verificada o dejaría una asignación de pago por encima del importe corregido.
- La cuenta origen propuesta se obtiene de los pagos registrados para la tarjeta. También se puede enlazar un débito de ahorros si su descripción identifica que es un pago de tarjeta de crédito y contiene los últimos cuatro dígitos de la tarjeta elegida. Ese enlace conserva el efecto previo del débito en la cuenta de ahorros. Los pagos históricos sin coincidencia se omiten.
- El flujo de devoluciones históricas enlaza una compra histórica coincidente. El caso de uso ordinario y las restricciones en SQL protegen ese vínculo de operaciones con asientos. Una devolución sin compra identificable queda pendiente de revisión.
- La migración Room `48 → 49` añade los datos de revisión, historial y facturación. El esquema exportado está en [49.json](../../../app/schemas/com.kipu.app.core.database.KipuDatabase/49.json). La [migración SQL](../../../supabase/migrations/20261201214500_historical_credit_statements.sql) conserva el RPC `register_transaction_v1`, incorpora el contrato de créditos v3 para importaciones y transporta las marcas en el feed. Un servidor anterior rechaza la versión y la app conserva el comando en cola. La autenticación, la propiedad, la moneda, las fechas, la idempotencia y los montos se verifican en el servidor.

## Contrato para W2

- `StatementImportLine.historical` indica el modo histórico de la línea. `installmentNumber`, `installmentCount`, `installmentTeaBps`, `installmentPrincipalMinor`, `installmentInterestMinor` e `installmentBilledMinor` permiten mostrar el detalle y distinguir la primera cuota de una compra en curso.
- `matchedMovement` incluye el identificador, la descripción, la fecha, la moneda y el importe. Con `setDuplicateDecision` se guardan `LINK`, `IMPORT_ANYWAY` y `SKIP`. Una coincidencia ambigua requiere revisión. `suggestedSourceAccountId` permite mostrar la cuenta propuesta y `sourceAccountId` guarda una elección manual.
- `ConfirmStatementResult.summary` devuelve nuevos, históricos, enlazados, cuotas marcadas, cuotas agendadas y omitidos. `kipuDebt` y `bankTotals` están expresados por moneda en unidades menores. `ConfirmStatementImport.summary` permite recargar el resumen de un borrador confirmado.

## Verificación local

- `compileDebugKotlin`, 143 pruebas de `feature.statements` y 10 de `CreditPurchaseContractRoomTest` terminaron en verde. Los casos sintéticos incluyen seis estados sucesivos, entrada en la tercera cuota, TEA de 91.89 %, pagos repetidos y comercios distintos con el mismo importe.
- El parser procesó los siete PDFs privados desde su ubicación original. Todos reconciliaron en PEN y USD y contenían el saldo total esperado por el formato. La prueba comprueba que las cuotas detectadas tengan tasa, principal, interés e importe. Los datos de los PDFs permanecieron fuera de los fixtures.
- La migración de PostgreSQL 17 y las [33 comprobaciones pgTAP](../../../supabase/tests/database/historical_credit_statements.test.sql) pasaron en Docker local. Se verificaron propiedad, idempotencia, rechazo en un servidor anterior, cronograma, deuda, asientos y datos del feed. Se contrastaron las cuatro tablas modificadas en Room con el esquema 49 y se preservaron registros sintéticos de la versión 48.
- W2 conecta el selector múltiple, las decisiones de revisión y la comparación de saldos. La migración remota y el QA en teléfono corresponden a la etapa siguiente.
