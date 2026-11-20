# QA de Registrar movimiento V2

18 de noviembre de 2026 · Samsung Galaxy A16 (SM-A165M) por USB · Android 16 · rama `main`, con los cambios locales del formulario y sus pruebas.

Se usó el ADB del SDK y se limitó Gradle al A16 con `ANDROID_SERIAL`. Gradle instaló ambos APK únicamente en el A16. La sesión de Kipu siguió iniciada. Las pruebas manuales se hicieron desde Movimientos con fuente al 100 % y densidad nativa de 450 dpi. Al terminar se restauraron la fuente a 0.9 y la densidad configurada a 420 dpi. Las tres escalas de animación quedaron en 1.0.

## Pruebas automatizadas

| Prueba | Ejecutadas | Fallidas | Resultado |
| --- | ---: | ---: | --- |
| Unitarias `*QuickMovement*` (`QuickMovementViewModelTest`) | 47 | 0 | `BUILD SUCCESSFUL` |
| `QuickMovementScreenTest` | 7 | 0 | `OK (7 tests)` |
| `QuickMovementRecurrenceOptionTest` | 2 | 0 | `OK (2 tests)` |
| `MovementObligationEntryPointTest` | 3 | 0 | `OK (3 tests)` |
| **Total** | **59** | **0** | **59 aprobadas** |

## Verificación manual

| Punto probado | Resultado | Evidencia |
| --- | --- | --- |
| Gasto · Fecha y hora figura en el formulario principal debajo de Categoría. | OK | [01 – Fecha y opciones plegadas](01-gasto-fecha-y-opciones-plegadas.png) |
| Gasto · «Más opciones» plegado dice «Comercio, nota, vincular, repetir». | OK | [01 – Fecha y opciones plegadas](01-gasto-fecha-y-opciones-plegadas.png) |
| Gasto · Al expandir, el orden es Comercio, Nota, «Pago de deuda (opcional)» y «Repetir este gasto» con su subtítulo. | OK | [02 – Inicio de las opciones](02-gasto-opciones-expandidas.png), [03 – Orden completo](03-gasto-vincular-y-repetir.png) |
| Gasto · Después de escribir «Nota QA» y plegar, aparecen «Nota» y «1 agregado». | OK | [04 – Resumen y contador](04-gasto-nota-y-contador-plegado.png) |
| Gasto · Vincular abre la hoja inferior «Vincular a una deuda», con «No vincular» y dos deudas disponibles. | OK | [05 – Hoja inferior de deudas](05-gasto-hoja-vincular-deuda.png) |
| Gasto · Al elegir una deuda, la fila muestra la selección y se ocultan Categoría, Comercio, Nota y Repetir. | OK | [06 – Deuda vinculada](06-gasto-deuda-vinculada.png) |
| Gasto · Al reabrir la hoja y elegir «No vincular», vuelven Categoría, Comercio, Nota y Repetir. Se conserva «Nota QA». | OK | [07 – Formulario restaurado](07-gasto-sin-vincular-restaurado.png) |
| Gasto · Activar «Repetir este gasto» cambia el botón a «Guardar gasto y configurar repetición». | OK | [08 – Repetición activada](08-gasto-guardar-y-configurar-repeticion.png) |
| Ingreso · Fecha y hora figura en el formulario principal. | OK | [09 – Formulario de ingreso](09-ingreso-fecha-y-opciones-plegadas.png) |
| Ingreso · «Más opciones» plegado dice «Nota, vincular». | OK | [09 – Formulario de ingreso](09-ingreso-fecha-y-opciones-plegadas.png) |
| Ingreso · No aparecen los campos Comercio ni Pagador. | OK | [09 – Formulario de ingreso](09-ingreso-fecha-y-opciones-plegadas.png), [10 – Opciones expandidas](10-ingreso-nota-y-vincular-prestamo.png) |
| Ingreso · La fila «Cobro de préstamo (opcional)» abre «Vincular a un préstamo». | OK | [10 – Fila de vínculo](10-ingreso-nota-y-vincular-prestamo.png), [11 – Hoja inferior de préstamos](11-ingreso-hoja-vincular-prestamo.png) |
| Transferencia · Fecha y hora figura en el formulario principal. | OK | [12 – Formulario de transferencia](12-transferencia-fecha.png) |
| Transferencia · «Más opciones» contiene la fila «Aporte a meta (opcional)». | OK | [13 – Fila de aporte](13-transferencia-aporte-opcional.png) |
| Transferencia · La hoja «Vincular a una meta» muestra el aviso del plan Free. | OK | [14 – Hoja inferior y aviso Free](14-transferencia-hoja-metas-plan-free.png) |
| Transferencia · Una meta bloqueada aparece atenuada con «Sin cupo en el plan Free». | NO PROBADO | La sesión solo mostraba una meta activa. [14 – Metas disponibles](14-transferencia-hoja-metas-plan-free.png) |
| Transferencia · Al elegir la meta activa, «El aporte a la meta se registra con la fecha actual.» reemplaza la fila Fecha y hora. | OK | [15 – Aporte con fecha actual](15-transferencia-meta-activa-fecha-actual.png) |
| General · Con fuente y densidad normales, las etiquetas y los botones se leen completos y sin solapamientos. Las opciones que quedan fuera del área visible se alcanzan desplazando el formulario. | OK | [03 – Gasto desplazado](03-gasto-vincular-y-repetir.png), [08 – Botón de repetición](08-gasto-guardar-y-configurar-repeticion.png), [10 – Ingreso](10-ingreso-nota-y-vincular-prestamo.png), [13 – Transferencia desplazada](13-transferencia-aporte-opcional.png) |
| General · El botón inferior sigue visible al expandir «Más opciones» y al desplazar el formulario. | OK | [02 – Gasto](02-gasto-opciones-expandidas.png), [10 – Ingreso](10-ingreso-nota-y-vincular-prestamo.png), [13 – Transferencia](13-transferencia-aporte-opcional.png) |

**Resultado manual:** 18 OK, 0 FALLA, 1 NO PROBADO. Se descartó el formulario al salir. No se guardaron movimientos, pagos, cobros ni aportes. El cambio de texto al activar la repetición se comprobó sin guardar.

Durante la revisión de gasto, un deslizamiento hacia abajo cerró la hoja y el botón «Registrar movimiento» en Movimientos no volvió a abrirla en dos intentos. Reiniciar el proceso de Kipu conservó la sesión y permitió continuar. No se determinó la causa.
