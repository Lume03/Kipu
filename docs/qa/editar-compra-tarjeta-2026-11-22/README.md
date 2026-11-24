# Edición de compras con tarjeta de crédito

La edición general trataba las compras con tarjeta y cuotas como movimientos especializados. El detalle deshabilitaba Editar, el planificador local rechazaba la revisión y la RPC desplegada respondía `OPERATION_SPECIALIZED`. La revisión genérica también esperaba un efecto de cuenta ordinario, mientras que la compra usa un asiento de pasivo de tarjeta.

La edición de compras sincronizadas permite corregir categoría, comercio y nota. El selector existente admite comercios del catálogo con logo y permite crear comercios privados. El comprobante usa el mismo flujo de PDF del detalle y se almacena en el dispositivo. Monto, tarjeta, cuotas y fecha se muestran en solo lectura. La fecha interviene en el cálculo del cierre y los vencimientos de la compra.

La revisión conserva el estado financiero, registra la auditoría y publica el cambio para sincronización. Conserva los asientos, la tarjeta y el cronograma. Al contener solo cambios descriptivos, la RPC evita el disparador de recálculo de cuotas. El flujo de liquidación de deudas conserva sus reglas.

## Verificación en Samsung A16

Se instaló el APK de depuración sobre la app existente y se conservó la sesión. Se registraron dos compras de prueba en Bfree Visa. Ambas revisiones quedaron en versión 2, con el estado «Sincronizado» en la app.

| Compra | Validación | Evidencia |
| --- | --- | --- |
| Contado · S/ 12.31 | Supermercados pasó a Fast food. Se seleccionó Bembos desde el catálogo y se guardó una nota. La deuda siguió en S/ 37.31 al editar. | [Detalle inicial](02-detalle-antes.png), [editor](03-editor-campos-bloqueados.png), [búsqueda con logo](05-busqueda-comercio-con-logo.png), [cambios](06-cambios-descriptivos.png), [Movimientos](07-movimientos-contado-despues.png), [detalle sincronizado](08-detalle-contado-sincronizado.png), [deuda antes](01-deuda-contado-antes.png), [deuda después](09-deuda-contado-despues.png) |
| Comprobante de la compra de contado | Se adjuntó un PDF de prueba desde el editor. El detalle volvió a mostrarlo como adjunto. | [Adjunto en el editor](04-editor-comprobante-adjunto.png), [adjunto en el detalle](08-detalle-contado-sincronizado.png) |
| Tres cuotas sin intereses · S/ 18.64 | Taxi y movilidad por aplicativo pasó a Peajes. Se creó y seleccionó el comercio privado Kipu QA Cuotas. La deuda siguió en S/ 55.95 y los registros de cuotas y ledger coincidieron antes y después en Supabase. | [Cronograma](10-cronograma-tres-cuotas.png), [editor](12-editor-tres-cuotas.png), [comercio privado](13-comercio-privado.png), [cambios](14-cambios-cuotas.png), [Movimientos](15-movimientos-cuotas-despues.png), [detalle sincronizado](16-detalle-cuotas-sincronizado.png), [deuda antes](11-deuda-cuotas-antes.png), [deuda después](17-deuda-cuotas-despues.png) |

La revisión en cuotas pasó por `WAITING_FOR_AUTH` durante la prueba. Se reinició la app conservando la sesión y el mismo comando se sincronizó. Supabase confirmó el comercio privado del propietario y la auditoría de ambas revisiones.

## Pruebas y despliegue

- PostgreSQL local pasó 88 aserciones pgTAP en tres archivos. La cobertura incluye alta con la RPC real, categorías propias y ajenas, inmutabilidad de la compra, idempotencia, auditoría, feed, deuda, ledger y cronograma.
- Después de pgTAP se aplicó `20261123012039_card_purchase_description_revision` al Supabase de Kipu. La versión se confirmó con `list_migrations` y se cotejó la huella del cuerpo instalado con el archivo local.
- `compileDebugKotlin`, `testDebugUnitTest` focalizado, `compileDebugAndroidTestKotlin` e `installDebug` terminaron con código 0. Pasaron 77 pruebas JVM. La corrida posterior de `CreditPurchaseContractRoomTest` pasó sus 10 pruebas con la comprobación adicional de Análisis.
- La prueba Room verifica que el consumo del presupuesto migra a la categoría nueva y que la consulta de Análisis lee esa misma categoría para ambas modalidades. La compra recién creada debe terminar su primera sincronización antes de que se abra la edición.

## Filas de solo lectura y sincronización en segundo plano

- Fecha, Tarjeta de crédito y Cuotas se muestran sin chevron ni respuesta al toque. El lector de pantalla recibe el estado «No editable» sin el rol de botón. Monto conserva la etiqueta «Original» y las filas editables conservan su aspecto. En el A16 se tocaron las tres filas bloqueadas y luego se abrió Nota. [Editor en el A16](18-editor-filas-solo-lectura.png)
- En la prueba anterior, WorkManager ejecutó `SyncMovementsWorker` y recibió `SUCCESS`. El comando `REVISE_TRANSACTION` de la revisión 2 tenía estado `WAITING_FOR_AUTH`, cero intentos y ningún código de error. Ese estado correspondía a la comprobación previa al RPC. El worker dependía de la sesión publicada por el coordinador y terminaba con éxito si no estaba vigente. La reanudación reactivó la sincronización en ese caso. El registro anterior no conserva el estado de autenticación preciso ni la fecha de expiración del token. Una sesión que pierde vigencia en segundo plano podía producir la misma espera. [Logcat filtrado y estados](21-sincronizacion-segundo-plano.txt)
- El worker ahora puede recuperar la sesión del propietario con el proveedor de autenticación existente. Si la recuperación falla temporalmente, WorkManager reintenta con su backoff. Si el proveedor indica que hace falta volver a iniciar sesión, el comando permanece en espera. Los JVM cubren la recuperación con una sesión expirada y la diferencia entre un fallo transitorio y la necesidad de iniciar sesión.
- En el A16 se guardó una nota nueva en la compra de tres cuotas sin conexión, se pulsó Inicio y se restauró la red. Room confirmó que la revisión 3 y su comando pasaron de `PENDING` a `SYNCED` en un intento, sin error, con el lanzador aún en primer plano. Al volver a Kipu, el detalle mostró «Sincronizado», S/ 18.64 y la nota nueva. La prueba física ejercitó la reconexión en segundo plano. La expiración se verificó en JVM. [Estados antes y después](21-sincronizacion-segundo-plano.txt), [detalle sincronizado](19-revision-sincronizada.png)
- `compileDebugKotlin`, 29 pruebas JVM focalizadas, `compileDebugAndroidTestKotlin` e `installDebug` terminaron con código 0. Se instaló sobre la app existente y se conservó la sesión. No hubo migraciones.
