# T10 — Camayoc AI: propuestas guiadas, boletas detalladas y consejos

Estado: **aprobado por el dueño** (2026-12-01). Base: T8 (`T8-agente-conversacional.md`), T9
(`T9-camayoc-ai.md`) y el informe `docs/qa/camayoc-ai-2026-12-01/informe.md`.

Proceso de esta ronda (pedido del dueño): dos líneas en **worktrees separados**, cada una con un worker
Codex GPT 6.2 Sol **high** en una cuenta distinta (A: luquealonso25, B: naggelly2019), en paralelo.
Los workers no hacen commits. El orquestador revisa, integra en `main` (A y luego B) y recién después
se corren las pruebas completas, se aplica la migración remota, se despliega y se prueba en el A16.
Fuera de alcance: TalkBack (decisión del dueño) y el icono de Hogar en los datos QA.

Principios T8 vigentes: nada se escribe sin confirmar, el modelo no calcula cifras, sin rutas de
escritura nuevas salvo la de ítems de boleta definida aquí, datos mínimos al servidor.

## Línea A — propuestas, preguntas de seguimiento y boletas detalladas

1. **Duplicado.** Al guardar desde Editar, la propuesta del chat queda «Registrado» (enlace al
   movimiento) y no puede volver a usarse; si se cierra el formulario sin guardar, sigue activa. Lo
   mismo al confirmar desde el chat. Persistir ese estado en el historial local.
2. **Botones.** Una propuesta completa muestra siempre **Editar** y **Confirmar** lado a lado.
3. **Preguntas de seguimiento.** Si falta un dato obligatorio, Camayoc pregunta solo ese dato con
   respuestas rápidas: medio de pago → chips con las cuentas que aceptan el movimiento («gasté 30 en
   Tambo» → «¿Con qué pagaste?»); comercio no reconocido → «¿Dónde fue?» (texto libre). Máximo una
   pregunta por mensaje y dos por propuesta; al completar, resumen con Editar y Confirmar. Las
   respuestas a chips no consumen cuota extra si se resuelven localmente.
4. **Ítems de boleta.** Producto, cantidad e importe se guardan como datos estructurados, no en la
   nota (que queda para el usuario). Se muestran como tabla en la propuesta, en el detalle del
   movimiento («5 productos», desplegable) y son editables en el formulario. Genérico para cualquier
   comercio.
5. **Boleta incompleta.** Sin comercio legible o sin medio de pago: misma pregunta de seguimiento;
   también editable desde Editar.

### Decisión de datos (orquestador, delegada por el dueño)

Tabla nueva `public.movement_line_items` (id uuid, owner_id, transaction_id → public.transactions,
position, description, quantity numeric, amount_minor bigint, currency, created_at), RLS solo del
dueño, índice por transaction_id. `public.transactions` contiene los movimientos y las compras con
tarjeta que registra Camayoc. Escritura por un RPC propio idempotente
`replace_movement_line_items(p_movement_id, p_items jsonb, p_request_id)` que valida propiedad,
máximo 100 ítems y textos acotados. Room: tabla `movement_line_items` + comando de sincronización
propio que se envía después de que el movimiento existe en remoto. Motivo: no reemplazar el RPC
central de creación de movimientos (alto riesgo), los ítems son detalle opcional, y quedan
consultables para análisis futuros (p. ej. «¿cuánto gasto en gaseosas?»). Movimiento anulado: los
ítems se conservan con él.

## Línea B — consejos y gráficos

Nuevas herramientas de consulta ejecutadas en el teléfono (cifras deterministas):

| Pregunta | Herramienta / contenido |
| --- | --- |
| «¿En qué se va mi dinero?» | distribución por categoría y comercio + variación frente al mes anterior |
| «¿Cómo puedo ahorrar más?» | suscripciones y gastos recurrentes, categorías que crecieron, gastos hormiga (frecuentes y pequeños), ahorro mensual estimado si se reducen |
| «¿Qué presupuestos me recomiendas?» | monto sugerido por categoría con el promedio de 3 meses; botón que crea el presupuesto por el flujo de propuesta existente |
| «¿Cómo voy este mes?» | gastado a la fecha frente al mismo día del mes anterior y proyección al cierre |

Bloques nuevos en tonos pastel: tendencia mensual (barras por mes), comparación mes vs mes por
categoría, oportunidades de ahorro, presupuesto sugerido. Texto cálido y concreto con 2–3 acciones,
sin asesoría de inversión ni productos externos. Sugerencias rápidas de seguimiento («¿Cómo ahorro
más?», «Recomiéndame presupuestos»). Código nuevo en archivos propios (`insights.ts`,
`AssistantInsight*.kt`) para minimizar conflictos con la línea A.

## Integración y pruebas

1. Revisión de cada línea; integración en `main` (A, luego B) resolviendo conflictos.
2. Pruebas Deno, JVM y pgTAP/SQL de la migración en local; aplicar la migración remota conservando
   su versión; desplegar `kipu-agent`.
3. Worker Codex Sol en el A16: duplicado, botones, preguntas de seguimiento, boletas de varios
   comercios con su tabla, consejos y gráficos. Informe en `docs/qa/camayoc-ai-t10/`.
