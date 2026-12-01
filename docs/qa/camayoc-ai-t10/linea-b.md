# T10 Línea B — consejos y gráficos de Camayoc AI

Worktree `Lume03/t10-consejos`, base `0101afb1`. Implementación disponible para integrar como cambios locales sin commits. El SDK se configuró con la copia local solicitada.

## Implementación

- Consultas de Room de distribución por categoría y comercio, ahorro, presupuestos sugeridos y ritmo del mes. Usan la proyección de gastos operativos netos de Análisis, los presupuestos activos de Planificación y las recurrencias registradas. PEN y USD se muestran por separado.
- Rutas deterministas con tolerancia a erratas para las cuatro frases típicas. El servidor valida resultados y entrega a Gemini agregados. El texto debe contener cifras literales con su moneda. Se usan acciones de respaldo cuando Gemini tarda, devuelve texto inválido o no responde. Las tarjetas se referencian por el ID de llamada.
- Tarjetas de comparación, tendencia de seis meses, ahorro y presupuestos con la paleta pastel de Kipu. Chips de seguimiento en los cuatro resultados. El modo de ocultar saldos enmascara los montos y oculta las barras.
- Proponer presupuesto crea un borrador persistente en el chat y desplaza la lista hacia él. Editar y Confirmar abren el formulario prefijado con el monto, moneda y categoría exactos, según el flujo T8 de presupuesto. La escritura se hace desde el formulario. Se vuelve a verificar la categoría y cualquier presupuesto activo que cubra su alcance.

## Umbrales y periodos

- Distribución hasta la fecha local frente al mismo día del mes anterior, recortado al último día si el mes es más corto. Hasta seis categorías y seis comercios por moneda. La tendencia abarca el mes actual y los cinco anteriores y muestra sin datos antes del primer gasto observable. Proyección lineal desde el día 7 si ya hay gasto positivo.
- Aumentos entre los dos últimos meses cerrados con base positiva, al menos 20 % y al menos S/ 10 o US$ 3. Ahorro potencial igual al 50 % del aumento.
- Gastos hormiga de una misma categoría en el último mes cerrado, con cuatro o más compras de hasta S/ 15 o US$ 5 cada una y ahorro orientativo del 25 % del gasto neto.
- Recurrencias de gasto activas con monto de referencia convertido a promedio mensual según su frecuencia. Ahorro orientativo del 25 % para pagos fijos. Se muestran hasta dos oportunidades por tipo y moneda, con montos independientes que pueden superponerse.
- Presupuestos con tres meses cerrados de historial por moneda. Los meses sin gastos posteriores al inicio observado entran como cero. El objetivo se redondea hacia arriba al múltiplo de S/ 5 o US$ 5. El cálculo del presupuesto padre incluye sus subcategorías. Se excluyen categorías cubiertas por un presupuesto activo de la misma moneda y se muestran hasta cinco por moneda.

## Archivos e integración

- Nuevos en Supabase: `supabase/functions/kipu-agent/insights.ts` e `insights_test.ts`.
- Nuevos en Android: `data/AssistantInsightData.kt`, `domain/AssistantInsightCalculator.kt`, `domain/AssistantInsightQueries.kt`, `domain/AssistantInsightProposal.kt`, `presentation/AssistantInsightBlocks.kt` y `AssistantInsightCalculatorTest.kt`.
- Supabase compartido: `contract.ts` registra declaraciones, ruta y validación, `index.ts` añade el prompt y la continuación determinista, `blocks.ts` registra tarjetas y reutiliza el filtro numérico para consejos. Conservar los cambios de Línea A sobre propuestas y respuestas.
- Android compartido: `AgentContract.kt` registra tarjetas y el marcador local `CreationPreview.insightBudget`, `AssistantToolExecutor.kt` registra las consultas, `AssistantToolData.kt` conserva tonos solo en local. `AssistantBlocks.kt` enlaza las tarjetas y muestra Editar/Confirmar para el presupuesto sugerido, `AssistantActionExecutor.kt` reutiliza el borrador preciso, `AssistantViewModel.kt` lo adjunta y `AssistantScreen.kt` conecta el botón y desplazamiento. `strings_assistant.xml` añade los textos. Al integrar, conservar ambas ramas en los callbacks del chat y el tratamiento de propuestas.

## Validación ejecutada

- `:app:compileDebugKotlin -Pkotlin.daemon.jvmargs=-Xmx4g`: compilación correcta con el último ajuste de pantalla.
- `:app:testDebugUnitTest --tests 'com.kipu.app.feature.assistant.*' -Pkotlin.daemon.jvmargs=-Xmx4g`: 39 aprobadas, 7 nuevas. Cubre ausencia de datos, un mes, dos monedas, reembolsos, febrero, umbrales, alcance de presupuestos, persistencia y datos visuales locales.
- `deno test --allow-read supabase/functions/kipu-agent`: 65 aprobadas, 6 nuevas. Cubre rutas, erratas, moneda, validación, cuatro tarjetas y continuación con Gemini simulado.
- `git diff --check`: limpio. El alcance no incluyó despliegue, uso del teléfono, TalkBack ni commits.

## Lista para la prueba en A16

1. En una cuenta de prueba, enviar las cuatro preguntas canónicas y variantes con erratas, probar los chips y repetir una pregunta en dólares. Comprobar que Gemini redacta dos o tres acciones acordes con los datos y cita únicamente cifras y monedas de las tarjetas.
2. Contrastar distribución por categoría/comercio y ritmo con Análisis al mismo corte. Incluir devolución, gasto sin comercio, día 31 frente a febrero y meses sin datos. Revisar los seis meses, el mes actual al día y la proyección a partir del día 7.
3. Preparar un pago recurrente fijo y uno de monto aproximado, compras hormiga justo en el umbral y categorías con crecimientos por debajo y por encima del umbral. Verificar PEN/USD separados y que los ahorros se muestran por oportunidad.
4. Probar presupuestos con tres meses cerrados, un solo mes y sin datos, con padre/subcategoría y presupuestos previos en cada moneda. Tocar desde una fila alta de la tarjeta, comprobar el desplazamiento y la persistencia del borrador al reabrir el chat. Salir de Editar sin guardar, volver a confirmar y guardar en el formulario. Verificar moneda, monto, categorías, cuota y que no aparezca una segunda propuesta para la misma fila.
5. Comprobar las tarjetas en claro y oscuro, con texto grande y con la opción de ocultar saldos. Revisar barras, leyendas, montos, tono real de categorías y navegación a Análisis.
