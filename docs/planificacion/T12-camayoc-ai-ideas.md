# T12 — Camayoc AI: productos, QR de boletas, avisos, metas y widget

Estado: aprobado por el dueño (2026-12-01). Un solo worker Codex GPT 6.2 Astra effort xhigh, cuenta
luquealonso25, en `main` (checkout actual), sin paralelo. El orquestador revisa, hace commit, despliega
y prueba en el A16. Base: T8–T11. Sin TalkBack. Principios vigentes: nada se escribe sin confirmar, el
modelo no calcula cifras (la app calcula en Room), datos mínimos al servidor.

## Alcance

1. **Preguntas sobre productos** (usa `movement_line_items`): «¿cuánto gasto en gaseosas?», «¿dónde
   compro más barato la leche?», «¿qué compro más en Tambo?». Herramienta local que busca productos
   por texto normalizado (minúsculas, sin tildes, plural simple, sinónimos básicos como gaseosa/bebida
   o marcas conocidas si aparecen en la descripción), agrega por producto y por comercio, y devuelve
   total, cantidad, precio unitario promedio y mínimo por comercio. Tarjeta con tabla compacta, iconos
   y logos. Sin boletas con productos: respuesta amable que invita a adjuntar una.
2. **QR de boleta electrónica SUNAT.** Al adjuntar una foto, leer en el teléfono el QR (ML Kit barcode
   empaquetado, sin red) con el formato `RUC|tipo|serie|número|IGV|total|fecha|tipo doc|nro doc|…`.
   Si se lee, total, fecha, moneda (PEN) y serie-número son autoritativos: se envían al servidor junto
   con la imagen y el servidor los usa en vez de lo leído por la IA (la IA solo aporta comercio,
   productos y medio de pago). Si los productos no cuadran con el total del QR, se usa el del QR y se
   avisa. Guardar serie-número para avisar si la misma boleta ya se registró (posible duplicado).
3. **Dividir una boleta en varias categorías.** En la propuesta de boleta, opción «Separar por
   categoría»: agrupa los productos por la categoría sugerida (el servidor sugiere categoría por ítem
   del catálogo), muestra los grupos editables y genera varios gastos (uno por categoría) con sus
   productos, misma cuenta, comercio y fecha, confirmados juntos con el flujo de propuestas existente.
4. **Avisos proactivos (sin IA ni cuota).** Trabajo periódico local (WorkManager) que calcula en Room
   y notifica: resumen semanal (lunes por la mañana: gasto de la semana vs la anterior y la categoría
   que más subió) y alertas de ritmo (una categoría supera en ≥ 30 % su promedio a la misma fecha, o
   un presupuesto llega al 80 %). Cada aviso abre Camayoc con la pregunta correspondiente. Interruptor
   en Ajustes (activado por defecto, respeta el permiso de notificaciones), máximo 1 alerta por día y
   sin repetir la misma alerta en el mes. Montos ocultos en la notificación si la privacidad de saldos
   está activa.
5. **Simular metas.** «¿Cuándo llego a mi meta si ahorro S/ 200 al mes?», «¿cuánto debo ahorrar para
   llegar a mi meta de viaje en junio?». Herramienta local determinista (saldo actual de la meta,
   objetivo, aporte mensual o fecha objetivo → fecha estimada o aporte necesario) con tarjeta de
   proyección (barra de avance y meses) y botón para aportar a la meta por el flujo existente.
6. **Widget de pantalla de inicio** (Jetpack Glance): botones «Preguntar a Camayoc», «Registrar gasto»
   y «Escanear boleta» (abre Camayoc con el selector de foto), con el logo de Camayoc; opcionalmente
   el disponible en soles con máscara por defecto si la privacidad está activa. Tamaños 2×1 y 4×1,
   claro y oscuro.
