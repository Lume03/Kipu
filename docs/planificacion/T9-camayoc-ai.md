# T9 — Camayoc AI: correcciones del chat, diseño y registro desde boleta

Estado: pedido por el dueño (2026-11-30) tras probar Kipu IA en el A16. Mismo proceso que T8: workers
de Orca secuenciales en `main`, sin Spec Kit, sin commits de los workers (el orquestador revisa y
hace commit al cierre de cada worker). Los workers de implementación solo compilan; las pruebas van
juntas al final.

Base: `docs/planificacion/T8-agente-conversacional.md` y sus principios (nada cambia sin confirmar, el
modelo no calcula cifras, sin rutas de escritura nuevas, datos mínimos al servidor).

## Problemas reportados (con captura del dueño)

| # | Problema | Esperado |
| --- | --- | --- |
| P1 | «Quiero los 3 comercios donde más gasté» responde «El gasto total fue de S/ 1,323.67» (total del mes). | Si se pide un top N, el titular y el texto citan la **suma de las N filas mostradas** («Tus 3 comercios con más gasto suman S/ 335.57»). El total del mes puede ir como dato secundario. Una moneda sin filas no muestra la sección «No hay datos para mostrar». |
| P2 | Sin número explícito, los rankings listan todo. | Sin número: **máximo 6 filas** (el resto agrupado en «Otros» cuando aplique). Con «todos/todas» (comercios, categorías, etc.): lista completa (tope técnico 20). Con número: ese número. |
| P3 | El teclado queda abierto al enviar. | Al enviar se oculta el teclado y la lista baja a la respuesta en curso. |
| P4 | «¿Qué cuentas tengo?» responde con el patrimonio neto y una tarjeta sin jerarquía ni iconos. «¿Qué tarjetas tengo?» dice «La deuda de la primera tarjeta es…». | El texto responde a la pregunta (cuántas cuentas/tarjetas tiene). Tarjeta de saldos con jerarquía clara: disponible total arriba, secciones Cuentas y Tarjetas con icono por tipo (efectivo, banco, tarjeta) o logo del banco cuando exista, patrimonio como dato secundario. |
| P5 | «Fastd 80 soles en kfc com efexgivo» → «No pude preparar la propuesta». | Tolerar errores de tipeo comunes (como ya hace con «Gaste 80nsolss en kfc con efexctivo»). |
| P6 | La propuesta «gasté 80 soles en KFC con efectivo» no trae la cuenta y al Editar el formulario no tiene cuenta ni comercio. | La cuenta mencionada («efectivo», «BCP», «Visa»…) se resuelve contra el catálogo de cuentas y llega a la propuesta y al formulario. El comercio (con logo) llega al formulario y **se guarda** con el movimiento. Verificar con varios comercios (KFC, Tambo, Plaza Vea, Starbucks, un chifa sin logo). |
| P7 | Editar/Confirmar abre «Registrar movimiento» sobre una pantalla blanca. | El formulario se abre sobre el chat (scrim normal de hoja), nunca sobre un fondo blanco vacío. |
| P8 | En el formulario, los avisos «Este gasto te pasa del presupuesto» son enormes, uno por presupuesto, y tapan el formulario. | Aviso compacto: una sola fila/chip que resume («Supera 2 presupuestos») y se expande al tocar. Aplica al formulario en general, no solo desde el chat. |
| P9 | Gráficos con colores saturados e iconos que no corresponden a la categoría (Hogar con cubiertos). | Paleta pastel/clara y cálida en los gráficos del chat; cada fila usa el icono y color reales de su categoría. |
| P10 | Pedir «categorías y subcategorías» no devuelve subcategorías. | Ranking por categoría con subcategorías desplegables (fila de categoría que se expande para ver sus subcategorías con montos). |
| P11 | La respuesta aparece sin transición. | Indicador de «pensando» con mensajes rotativos y animación de entrada de la respuesta. |

## Nuevas funciones

### F1 — Nombre y logo: **Camayoc AI**

- Renombrar «Kipu IA» a **Camayoc AI** en toda la UI, ayudas, textos del servidor y sugerencias
  (el nombre interno de código puede quedar `assistant`/`kipu-agent`).
- Logo: un robot pequeño y amable inspirado en el *kipucamayoc* (guardián de los quipus): cabeza
  redondeada con antena que termina en un nudo de quipu, o cuerdas con nudos colgando como detalle.
  Vector drawable propio, legible a 24 dp y a 48 dp, en claro y oscuro, con la paleta de Kipu.

### F2 — Registrar desde una foto de boleta

- Botón adjuntar en el campo del chat: cámara o galería.
- La imagen se reduce en el teléfono (lado mayor ~1600 px, JPEG) y va a `kipu-agent`, que usa Gemini
  con visión para extraer: comercio (por nombre/logo impreso), fecha, moneda, total, ítems (descripción,
  cantidad, importe) y, si aparece, medio de pago.
- Resultado: **una propuesta de gasto** (no se guarda solo — principio 1) con el total, el comercio
  resuelto contra el catálogo de comercios (logo incluido), categoría sugerida y la **lista de lo
  comprado en la nota**. El servidor valida cifras: la suma de ítems se contrasta con el total y, si no
  cuadra, se usa el total impreso y se avisa.
- Cada imagen consume una unidad de la cuota de IA compartida, igual que un mensaje. La imagen no se
  guarda en el servidor ni en el historial (el historial guarda una miniatura local o solo el texto
  «Boleta de Tambo»).
- Si la foto no es una boleta o no se lee, respuesta amable pidiendo otra foto.

## Workers (secuenciales)

| Worker | Alcance | Modelo |
| --- | --- | --- |
| W1 | P1, P2, P4 (texto), P5, P6, P9 (iconos correctos), P10 (datos): servidor `kipu-agent` + datos/dominio Android | Codex GPT 6.2 Sol medium |
| W2 | F2 completo (servidor + Android, UI funcional mínima del adjunto) | Codex GPT 6.2 Sol medium |
| W3 | P3, P4 (tarjeta), P7, P8, P9 (paleta), P10 (desplegable), P11, F1 y pulido visual del adjunto | Claude Opus 5.5 medium |
| Revisión | Revisión de código del conjunto | Orquestador |
| W4 | Pruebas unitarias/Deno, despliegue de `kipu-agent`, pruebas en el A16 con la cuenta QA | Codex GPT 6.2 Sol medium |
