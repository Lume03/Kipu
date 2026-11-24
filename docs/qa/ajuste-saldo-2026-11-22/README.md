# Ajuste de saldo actual en el Samsung A16

Se instaló el APK de depuración sobre la app existente y se conservó la sesión. La prueba usó una cuenta nueva `BCP QA Ajuste` con tarjeta de débito terminada en 2211 y una billetera nueva `Yape QA Ajuste` afiliada a esa cuenta. Las capturas del dashboard se recortaron para mostrar únicamente los datos de la prueba.

| Escenario | Resultado | Capturas |
| --- | --- | --- |
| Alta y saldo de partida | El formulario mostró «Saldo actual» y el detalle de BCP mostró S/ 532.19. | [Alta](01-alta-saldo-actual.png), [detalle inicial](02-bcp-antes.png) |
| Aumentar S/ 12.00 | La hoja calculó +S/ 12.00. El detalle y la fila de BCP en el dashboard mostraron S/ 544.19. | [Hoja](03-ajuste-mas-12.png), [dashboard](04-dashboard-mas-12.png), [detalle](05-bcp-mas-12.png) |
| Reducir S/ 8.00 | La hoja calculó −S/ 8.00. El detalle y la fila de BCP mostraron S/ 536.19. El historial mostró ambas diferencias junto con sus registros auditados. | [Hoja](06-ajuste-menos-8.png), [dashboard](07-dashboard-menos-8.png), [detalle](08-bcp-menos-8.png), [historial](09-historial-diferencias.png) |
| Ajustar desde Yape | Yape indicaba qué cuenta compartía el saldo. La hoja identificó a BCP y calculó +S/ 3.00. Los detalles de BCP y Yape, y la fila de BCP en el dashboard, reflejaron S/ 539.19. El historial de BCP mostró +S/ 3.00. | [Yape antes](10-yape-compartido-antes.png), [hoja](11-yape-ajuste-padre.png), [dashboard](12-dashboard-yape.png), [Yape después](13-yape-compartido-despues.png), [BCP después](14-bcp-compartido-despues.png), [historial](16-historial-ajuste-desde-yape.png) |
| Límite de apertura negativa | La hoja explicó que el saldo indicado era demasiado bajo. El saldo siguió en S/ 539.19 y la cola conservó tres ajustes. | [Validación](15-limite-apertura-negativa.png) |

La cola de la cuenta BCP mostró los tres comandos `RECORD_OPENING_ADJUSTMENT` en `SYNCED`. El worker usa ese estado cuando la RPC confirma `APPLIED` o `DUPLICATE`. La billetera de prueba conservó saldo propio cero y su cola solo registró el alta.

## Decisiones y alcance

- El detalle activo prioriza el saldo disponible y la acción «Ajustar saldo actual». El saldo inicial permanece en el historial y se conserva el regreso al dashboard con «Saldo actualizado» al confirmar.
- El ajuste sigue registrando un reverso y una apertura corregida. El historial muestra la diferencia neta junto al ajuste y conserva los importes de auditoría.
- Un ajuste antiguo sobre una billetera afiliada puede persistir en su registro propio. El dashboard excluye esa billetera de su suma, Patrimonio toma los totales del dashboard y Análisis excluye las billeteras afiliadas de la lista de dinero propio.
- La app y la RPC versionada validan que la apertura corregida sea no negativa. La comprobación remota se limitó a la aceptación de los tres ajustes de prueba.
- La cuenta de débito vinculada al detalle de tarjeta se cubrió en JVM. La prueba manual en el A16 usó las pantallas de la cuenta bancaria y de Yape.

## Resultado de Gradle

`compileDebugKotlin`, `testDebugUnitTest --tests "*Opening*" --tests "*AccountDetail*"`, `compileDebugAndroidTestKotlin` e `installDebug` terminaron con código 0. Se ejecutaron 18 pruebas JVM con cero fallos. La escala de animación del Samsung A16 quedó en 1.0.

## Seguimiento del dueño

Tras reinstalar con `installDebug` sobre la app existente, la cuenta **BCP QA Ajuste** conservó **S/ 540.00**. La cola ya tenía cuatro ajustes sincronizados al iniciar esta revisión, uno más que en la prueba inicial. Los cuatro siguen en la base y quedaron fuera de las pantallas de Movimientos. El historial también oculta la apertura original. Los reversos de compras siguen visibles.

| Verificación en A16 | Resultado | Captura |
| --- | --- | --- |
| Detalle de BCP | Muestra S/ 540.00. | [Saldo conservado](17-bcp-saldo-conservado.png) |
| Historial de BCP | Desde «Ver movimientos» se obtiene «Sin resultados». La etiqueta del filtro usa su fallback «Cuenta histórica» cuando no tiene filas de las que leer el alias. | [Historial de BCP](18-bcp-historial-sin-ajustes.png) |
| Hoja de registro | Hablar, Escribir una frase y Llenar el formulario usan el mismo fondo y borde. | [Opciones de registro](19-registro-tres-opciones-neutras.png) |
| Historial general | Los movimientos reales siguen visibles. Buscar «BCP QA Ajuste» devuelve «Sin resultados». | [Búsqueda general](20-historial-general-busqueda.png) |
| Calendario financiero | El 22 de noviembre muestra «No hay eventos realizados para este día». | [Calendario](21-calendario-sin-ajustes.png) |

Las pruebas JVM comprobaron que la consulta excluye las correcciones antes de aplicar filtros de cuenta, tipo, rango, importe y búsqueda por alias. La exclusión se aplica también al conteo, al flujo neto y a la cuenta más usada. Se comprobó que la apertura y sus correcciones permanecen en el ledger, incluso cuando la apertura corregida llega a cero, y que un reverso de compra sigue visible aunque comparta operación con un ajuste de compra.

`compileDebugKotlin`, `testDebugUnitTest`, `compileDebugAndroidTestKotlin` e `installDebug` terminaron con código 0 en la corrida final. Se ejecutaron 119 pruebas JVM con cero fallos. La primera corrida detectó que al caso de prueba del filtro por importe le faltaba la moneda requerida. Se completó el dato de prueba y se volvió a ejecutar la verificación.

## Estabilidad de hojas inferiores

Registrar movimiento y Elegir categoría usaban directamente `ModalBottomSheet`. Ambas configuraciones, y la anterior de `KipuBottomSheet`, dejaban el inset superior en el contenido. En Material 3 1.4.0, la hoja consume parte de ese inset según su posición actual y calcula el anclaje expandido con la altura del contenido, incluido el inset restante. Cerca de la barra de estado, la posición podía así cambiar la propia medida que determinaba el anclaje. Las utilidades de barras de Kipu solo configuran la apariencia del sistema.

Las dos pantallas pasan ahora por `KipuBottomSheet`, que reserva el margen superior fuera de la superficie arrastrable. El contenedor de Material gestiona el teclado y el contenido de la hoja reserva el margen inferior restante. El selector mantiene su altura del 88 % del espacio disponible por encima del teclado y por debajo de la barra de estado.

| Hoja | Resultado en el Samsung A16 | Evidencia |
| --- | --- | --- |
| Registrar movimiento | Arrastré hacia arriba y solté con y sin teclado. En el tramo final del vídeo el tirador mantuvo la misma posición. El monto de prueba y Guardar gasto quedaron visibles, con 11 píxeles entre el botón y el teclado. | [Antes](22-registro-antes.mp4), [después](24-registro-despues.mp4), [monto y botón](25-registro-monto-y-guardar.png) |
| Elegir categoría | Arrastré hacia arriba y solté con y sin teclado. El tirador se mantuvo en su posición final. La búsqueda «taxi» mostró un resultado con el teclado abierto. | [Antes](23-categorias-antes.mp4), [después](26-categorias-despues.mp4), [búsqueda](27-categorias-busqueda-con-teclado.png) |
| Ajustar saldo actual | BCP QA Ajuste abrió con S/ 540.00. El campo y Aplicar ajuste quedaron visibles al abrir el teclado. | [Sin teclado](28-ajuste-saldo-hoja.png), [con teclado](29-ajuste-saldo-con-teclado.png) |

La grabación previa en el A16 también se estabilizó tras los gestos, así que no se reprodujo la oscilación continua que reportó el dueño. Los vídeos de después documentan el comportamiento estable con el margen superior y el teclado visibles. Durante la prueba se usaron montos de formulario sin guardar operaciones y la escala de animación quedó en 1.0.

`compileDebugKotlin`, `compileDebugAndroidTestKotlin`, las 67 pruebas JVM focalizadas e `installDebug` terminaron con código 0. La instalación conservó la sesión existente.
