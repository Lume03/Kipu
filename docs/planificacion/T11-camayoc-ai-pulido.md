# T11 — Camayoc AI y pantallas: claridad de consejos y pulido visual

Estado: pedido por el dueño (2026-12-01) tras revisar T10 en el A16, con capturas. Mismo proceso que
T10: dos worktrees en paralelo con Codex GPT 6.2 Sol high en dos cuentas (A: luquealonso25,
B: naggelly2019); el orquestador revisa, integra en `main` y luego se prueba en el A16.
Fuera de alcance: TalkBack.

## Línea A — tarjetas del chat (consejos, ritmo, presupuestos)

| # | Problema | Esperado |
| --- | --- | --- |
| A1 | «Oportunidades de ahorro»: no se entiende de dónde sale el «posible ahorro mensual»; sin iconos. | Cada oportunidad lleva el icono de su categoría (o uno de pago recurrente) a la izquierda del título y una línea que explica el cálculo en lenguaje simple: recurrente «Si lo cancelas o cambias a un plan más barato (estimado: 25 % de S/ 99.00)»; gastos hormiga «Si reduces 1 de cada 4 de estas compras pequeñas (hasta S/ 15 c/u)»; categoría que creció «Si vuelves a tu gasto habitual (mitad del aumento)». Nombres de recurrencias limpios (sin «Registra una recurrencia…»). Se quita la sección «PEN» cuando solo hay una moneda. |
| A2 | «¿Cómo voy este mes?» muestra la tendencia de 6 meses y la sección USD vacía. | Solo el mes actual frente al mes anterior al mismo día (si el mes anterior tiene movimientos), variación con flecha y color, proyección al cierre (o «disponible desde el día 7»). La tendencia de 6 meses solo cuando se pide («tendencia», «últimos meses»). Monedas sin gasto en ninguno de los dos meses no se muestran. |
| A3 | «¿En qué se va tu dinero?» tiene poca jerarquía, sin iconos, y «Principales categorías / comercios» no se entiende. | Titular con el total del mes y la variación. Secciones «Por categoría» y «Por comercio» con fila compacta: icono de categoría o logo de comercio, nombre, monto, % del total y un chip de variación frente al mes anterior (↑/↓ con color) en vez de tres líneas. Monedas vacías ocultas. |
| A4 | Presupuestos sugeridos sin icono. | Icono de la categoría a la izquierda del nombre. |
| A5 | «Proponer presupuesto» genera un segundo mensaje con otra tarjeta de propuesta (dos respuestas). | El botón convierte esa misma sugerencia en propuesta dentro de la tarjeta (Editar y Confirmar en línea), sin mensaje nuevo; al crear pasa a «Creado · Ver presupuesto» y no puede repetirse, también tras reabrir el historial. Se quita el texto deshabilitado «Borrador en el chat». |
| A6 | Pendiente de T10: comercios sin catálogo se agrupan en «Sin comercio identificado». | Agrupar por el nombre libre normalizado (Chifa, Bodega…) en rankings de Camayoc y en Análisis si comparten la consulta; solo lo que no tiene ningún nombre queda como «Sin comercio». |

## Línea B — pantallas de la app

| # | Problema | Esperado |
| --- | --- | --- |
| B1 | Mi dinero: el hero «Dinero real disponible» deja mucho espacio y no tiene jerarquía clara. | Reordenar el hero aprovechando el ancho: monedas lado a lado (PEN principal, USD secundaria si existe), desglose banco / efectivo claro, sin huecos. Respetar docs/DESIGN.md (color de marca, contraste). |
| B2 | Mi dinero: quitar la tarjeta «Pregúntale a Camayoc AI» y el enlace «1 pago recurrente pendiente». | Se quitan (el acceso a Camayoc queda en el botón de la barra; el pendiente sigue en notificaciones y calendario). |
| B3 | Calendario: con «Previstos» solo se ve el día seleccionado («Sin eventos»). | Con «Previstos» (y «Realizados»), la lista bajo el calendario muestra todos los eventos del mes agrupados por día, con total del mes; tocar un día filtra a ese día y se puede volver a «Todo el mes». |
| B4 | Al editar un movimiento y volver a Movimientos, la barra aparece sin el botón de Camayoc AI («versión anterior»). | Investigar qué pantalla/ruta se abre ahí; la pestaña Movimientos siempre muestra su barra completa con el botón de Camayoc AI. |
| B5 | «Editar movimiento» (detalle → Editar) no muestra los productos de la boleta. | Fila «Productos (N)» en el editor que abre la edición de productos y los guarda como revisión, con el mismo aviso de descuadre. |
| B6 | Editor de productos en «Registrar movimiento»: bloques grises grandes por producto, feo y ruidoso. | Lista compacta tipo tabla (producto · cant. · importe en una fila), toque para editar una fila en una hoja o inline compacto, botón «Agregar producto», total y aviso de descuadre discretos; superficie blanca con divisores, sin fondos grises gruesos. |

## Respuesta al dueño sobre el ahorro estimado (A1)

- Pago recurrente: 25 % de su costo mensual (cambiar de plan o cancelar). S/ 99.00 → S/ 24.75.
- Gastos hormiga: compras de hasta S/ 15 (US$ 5) de una categoría, 4 o más en el último mes cerrado;
  ahorro = 25 % de su total. 4 compras de Transporte por S/ 35.09 → S/ 8.77.
- Categoría que creció ≥ 20 % y ≥ S/ 10 frente al mes anterior: ahorro = la mitad del aumento.
- Las estimaciones no se suman entre sí porque pueden cubrir los mismos gastos.
