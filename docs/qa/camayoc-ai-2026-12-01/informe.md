# T9 W4 · Camayoc AI

Galaxy A16 `RFGL70J9E2T`, cuenta existente de QA, rama `main` sobre `d43557b0`. El teléfono mostró el 30 de noviembre de 2026 durante la validación. Las boletas sintéticas llevan esa fecha.

## Pruebas y despliegue

| Verificación | Resultado |
| --- | --- |
| `deno test --allow-read --allow-env supabase/functions/kipu-agent supabase/functions/_shared` | 59 pasaron. `_shared` queda cubierto por importación. `deno lint` pasó en ambos directorios. |
| `:app:testDebugUnitTest --tests 'com.kipu.app.feature.assistant.*' --tests 'com.kipu.app.feature.movements.*'` | 1.040 pasaron. Asistente 32, movimientos 1.008. |
| Release R8 firmada con debug | `:app:assembleRelease -I <scratchpad>/t9-release.gradle -x :app:lintVitalRelease`. Se mantuvo la exclusión de Lint usada en la QA anterior. |
| Instalación | `adb -s RFGL70J9E2T install -r` y compilación `speed-profile` exitosas. La sesión QA siguió activa. |
| Supabase producción | `kipu-agent` v20 activa en `tnvapmertsncbslafoug`. CLI con `--use-api`, JWT validado dentro de la función, 401 `UNAUTHENTICATED` en el smoke sin sesión. |

APK SHA-256 `b36dc924857138d3c75b315a6e7e392619762123fa348042438bde1c0e77dee0`.

## Casos del A16

| Caso | Resultado | Evidencia |
| --- | --- | --- |
| P1 · Top 3 con «gashe» | Pasa. Plaza Vea S/ 228.96, Starbucks S/ 61.41 y Tambo S/ 45.20 suman S/ 335.57. S/ 1,323.67 queda como total del periodo. | [Top 3](capturas/p1-top3.png) |
| P2 · Límites | «Top comercios» muestra seis filas y Otros. «Top 2 cuentas» suma S/ 911.57. Después de corregir la ruta, «Todas las categorías» abre el ranking completo disponible. | [Seis y Otros](capturas/p2-comercios.png) · [Cuentas](capturas/p2-cuentas.png) · [Antes](capturas/p2-todas.png) · [Corregido](capturas/p2-todas-corregido.png) |
| P3 · Teclado | Se cerró al enviar el top 3. | [Antes](capturas/p1-top3-teclado.png) · [Enviado](capturas/p1-top3-enviado.png) |
| P4 · Inventario | Con las dos frases con typos, el A16 mostró seis cuentas y dos tarjetas, respectivamente. En cuentas, disponible arriba y patrimonio como dato secundario. En tarjetas, deuda total y línea disponible. | [Cuentas antes](capturas/p4-cuentas.png) · [Tarjetas antes](capturas/p4-tarjetas.png) · [Cuentas corregido](capturas/p4-cuentas-corregido.png) · [Tarjetas corregido](capturas/p4-tarjetas-corregido.png) |
| P5 · Tipeo | Las tres frases solicitadas resolvieron KFC S/ 80, KFC S/ 80 y Starbucks S/ 25, siempre con Efectivo. | [Fastd](capturas/p5-fastd.png) · [80nsolss](capturas/p5-80nsolss.png) · [Starbuks](capturas/p5-starbuks.png) |
| P6 · Cuenta y comercio | KFC y Plaza Vea confirmados desde texto, Starbucks editado y guardado desde texto, Tambo confirmado y chifa editado desde boleta. Los cinco quedaron en Efectivo. Las marcas conocidas muestran su logo y el chifa conserva el nombre sin logo. | [KFC y Tambo](capturas/p6-starbucks-guardado.png) · [Plaza Vea](capturas/p6-plaza-movimientos.png) · [Starbucks](capturas/p6-starbucks-movimientos.png) · [Chifa](capturas/f2-chifa-movimientos.png) |
| P7 · Hoja sobre el chat | «Editar» abrió la hoja sobre el chat. Guardar abrió Movimientos. «Confirmar» la boleta completa de Tambo registró el gasto en el chat. La hoja manual abrió desde Mi dinero y Movimientos. Atrás cerró primero el teclado y luego la hoja. El monto de prueba se conservó al girar. | [Chat](capturas/p7-editar-boleta.png) · [Mi dinero](capturas/p7-manual-dinero.png) · [Movimientos](capturas/p7-manual-movimientos.png) · [Teclado](capturas/p7-manual-teclado.png) · [Rotación](capturas/p7-manual-horizontal.png) |
| P8 · Presupuestos | Apareció una fila «Supera 2 presupuestos» al editar la boleta Chifa. Al tocarla se expandió. | [Plegado](capturas/p7-editar-boleta.png) · [Expandido](capturas/p8-presupuestos.png) |
| P9 · Paleta e iconos | Ranking con tonos pastel y metadatos del catálogo. Hogar aún muestra cubiertos porque la presentación de esa categoría en QA tiene `icon = restaurant`. La consulta «hoy» dio S/ 1,025.07, frente a S/ 1,495.67 del mes en el mismo conjunto de datos. | [Categorías](capturas/p9-categorias.png) · [Hoy](capturas/p9-hoy.png) |
| P10 · Subcategorías | Pasó tras la corrección. Alimentación se despliega y muestra importes y porcentajes por subcategoría. | [Antes](capturas/p10-subcategorias.png) · [Expandido](capturas/p10-expandido.png) |
| P11 · Respuesta | Secuencia grabada con frases de espera, desplazamiento y entrada de la respuesta. Al adjuntar una boleta apareció «Leyendo tu boleta…». | [Secuencia](capturas/p11-secuencia.png) · [Boleta](capturas/f2-leyendo.png) |
| F1 · Nombre y logo | Camayoc AI en barra, tarjeta de Mi dinero, botones de acceso y avatar. La silueta y el visor se distinguen a 24 dp en claro y oscuro. | [Mi dinero](capturas/f1-mi-dinero.png) · [Chat](capturas/f1-chat.png) · [Avatar](capturas/p1-top3.png) · [Planificación](capturas/f1-planificacion.png) · [Análisis](capturas/f1-analisis.png) |
| F2 · Boletas | Se abrió la cámara de Samsung. En Galería, Tambo mostró 5 productos y se confirmó. El chifa mostró 3 productos y se guardó al editar. Plaza Vea mostró 15 productos, el total impreso S/ 105.60 y el aviso de descuadre. El contador mensual QA pasó de 1715 a 1716 al enviar solo esa foto. La borrosa y el paisaje pidieron otra foto. El historial reabrió la boleta bajo «Boleta adjunta». | [Cámara](capturas/f2-camara.png) · [Adjunto](capturas/f2-chip.png) · [Tambo](capturas/f2-tambo-productos.png) · [Confirmación](capturas/f2-tambo-confirmar.png) · [Chifa](capturas/f2-chifa.png) · [Nota](capturas/f2-chifa-nota.png) · [Plaza Vea](capturas/f2-plaza-corregido.png) · [Borrosa](capturas/f2-borrosa.png) · [Paisaje](capturas/f2-paisaje.png) · [Historial](capturas/f2-historial.png) |

## Comprobaciones visuales de W3

| Nº | Resultado | Evidencia |
| --- | --- | --- |
| 1 | Logo en barra, botón y estado vacío en claro y oscuro. A 24 dp la cara se distingue. | [Claro](capturas/f1-mi-dinero.png) · [Oscuro](capturas/w3-oscuro-dinero.png) · [Estado vacío](capturas/w3-oscuro-camayoc.png) |
| 2 | El envío oculta el teclado. La grabación mostró cambios en el texto de espera y la llegada de la respuesta. Reabrir la boleta mostró la conversación ya cargada. | [Teclado](capturas/p1-top3-teclado.png) · [Secuencia](capturas/p11-secuencia.png) · [Historial abierto](capturas/f2-historial-abierto.png) |
| 3 | Con las tres escalas en 0, se observó el estado de espera y la respuesta en su posición final. Queda por verificar la trayectoria de cada transición en ese modo. | [Espera](capturas/w3-movimiento-reducido-espera.png) · [Respuesta](capturas/w3-movimiento-reducido-respuesta.png) |
| 4 | Saldos y jerarquía verificados con inventario corregido. | [Cuentas](capturas/p4-cuentas-corregido.png) · [Tarjetas](capturas/p4-tarjetas-corregido.png) |
| 5 | Tonos pastel, subcategorías desplegables y suma de filas en el top 3. El icono guardado de Hogar conserva los cubiertos. | [Subcategorías](capturas/p10-expandido.png) · [Top 3](capturas/p1-top3.png) |
| 6 | El formulario de edición abre sobre el chat. Se comprobó la hoja manual y la apertura desde captura por texto. Por voz se abrió la captura, con el dictado y guardado pendientes. | [Chat](capturas/p7-editar-boleta.png) · [Hoja desde texto](capturas/w3-hoja-desde-texto.png) · [Voz](capturas/w3-captura-voz.png) |
| 7 | Aviso de dos presupuestos plegado y desplegado. | [Plegado](capturas/p7-editar-boleta.png) · [Expandido](capturas/p8-presupuestos.png) |
| 8 | Adjunto, estado de lectura, fechas, logos y lista de más de cuatro productos verificados. | [Menú](capturas/f2-menu.png) · [Leyendo](capturas/f2-leyendo.png) · [Productos](capturas/f2-tambo-productos.png) |
| 9 | Tema oscuro comprobado en el chat, ranking, boleta y hoja con el aviso ámbar. | [Ranking](capturas/w3-oscuro-ranking.png) · [Boleta](capturas/w3-oscuro-boleta-real.png) · [Hoja](capturas/w3-oscuro-hoja.png) |
| 10 | Fuente 1,3 y 2,0. El monto de la boleta baja de línea y la lista queda disponible desplazando el chat. En 2,0 se abrevia el título de la barra. | [1,3](capturas/w3-fuente-130.png) · [2,0](capturas/w3-fuente-200.png) · [Productos](capturas/w3-fuente-200-productos.png) |
| 11 | Estado vacío compacto, indicador de espera y hoja sobre el chat en horizontal. La hoja manual conservó el valor al volver a vertical. | [Estado vacío](capturas/w3-horizontal-camayoc.png) · [Espera](capturas/w3-horizontal-espera.png) · [Hoja](capturas/w3-horizontal-hoja.png) · [Vuelta a vertical](capturas/p7-manual-restaurado.png) |
| 12 | TalkBack estuvo activo con Kipu al frente. El botón se expone con la etiqueta «Camayoc AI». Queda pendiente verificar por audio el anuncio de cada fila, el estado de las subcategorías y la frase del aviso de presupuesto. | [TalkBack en Kipu](capturas/w3-talkback-camayoc.png) |

## Correcciones

- El gasto por categoría y subcategoría entra por la ruta de datos cuando coincide con la consulta de ranking. Las preguntas explícitas de configuración siguen usando la ayuda.
- Las dos consultas de inventario con typos toman el camino determinista de saldos. Se prueba el filtro de tarjetas en Deno.
- La extracción de boleta reconcilia espacios y puntuación si hay una sola coincidencia en el catálogo. Antes, el logotipo «plazavea» se convertía en comercio libre. La v20 devuelve «Plaza Vea» y el A16 muestra su logo. [Antes](capturas/f2-plaza-descuadre.png) · [Después](capturas/f2-plaza-corregido.png)
- El corrector de dictado aplica candidatos por posición en la frase. Las sustituciones globales cambiaban palabras con significado propio y alteraban la categoría de «chifa», el monto compartido con «solo» y el sentido de un ingreso narrado. Se habilitó «Fastd» y se verificó que la nota literal se preserve.
- Se adaptaron los tests de sesión a `onProgress` tras añadir la imagen y las expectativas de las tarjetas a los campos de W1. Se añadieron pruebas de ranking 6/20/3 y de guardado de un borrador de boleta editado.

## Pendientes y preguntas de producto

- P7 pide hoja desde Confirmar. La boleta completa de Tambo se guardó en el chat mediante el flujo de confirmación existente, y Editar sí abrió la hoja. Confirmar con campos pendientes requiere una comprobación aparte. ¿La hoja debe ser obligatoria incluso si la propuesta está completa?
- La nota de un movimiento admite 300 caracteres. La extracción de boletas largas recorta los productos para cumplir ese límite. ¿La propuesta debe conservar todos los ítems en un campo separado?
- Hogar tiene cubiertos en su presentación guardada en QA. ¿Se quiere corregir esa presentación o mantener el icono configurado?
- Al reabrir el chat del chifa después de guardarlo por Editar, la propuesta conservó los botones activos, igual que el pendiente de la QA anterior. Queda por vincular el guardado del formulario con el estado persistido de la propuesta. [Evidencia](capturas/p5-fastd.png)

El Galaxy A16 quedó con la sesión QA abierta en Mi dinero, tema claro, fuente 0,9, rotación vertical y las tres escalas de animación en 1,0. [Estado final](capturas/estado-final-mi-dinero.png)
