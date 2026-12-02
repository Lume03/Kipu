# T14 — Camayoc AI: adjuntos múltiples, PDF y vista previa

Pedido del dueño (2026-12-02). Hoy Camayoc acepta una sola imagen (cámara o galería) por mensaje y genera
una propuesta de gasto. Se amplía a:

1. **PDF**: además de cámara y galería, una opción "Archivo" para subir boletas o facturas digitales en PDF
   (también imágenes elegidas desde el selector de archivos).
2. **Varios adjuntos**: hasta **5** por mensaje, mezclando fotos y PDF.
3. **Vista previa antes de enviar**: cada adjunto aparece como miniatura sobre el campo de texto; al tocarla
   se abre una vista a pantalla completa (imagen con zoom; PDF página a página). Cada miniatura se puede quitar.
4. **Distintos o repetidos**: la respuesta indica cuántos comprobantes son movimientos distintos y cuáles
   están repetidos, tanto entre los adjuntos del mismo envío como contra movimientos ya registrados.

## Decisiones (por defecto, ajustables por el dueño)

- Límite: 5 adjuntos por mensaje. Imagen: se mantiene la compresión actual (JPEG ≤ 2 MB). PDF: ≤ 2 MB y
  máx. 5 páginas; si no cumple, se rechaza en la app con mensaje claro antes de enviar.
- Cuota IA: se mantiene "1 cuota por comprobante" (T9); un envío con 3 adjuntos consume 3. Si la cuota no
  alcanza para todos, la app avisa antes de enviar.
- El modelo lee cada comprobante por separado (misma instrucción y validación que la foto actual);
  el PDF se envía a Gemini como `application/pdf` en `inlineData`.
- Repetido dentro del envío: mismo QR SUNAT (RUC + serie + número) o, sin QR, mismo comercio normalizado +
  total + fecha. Se muestra una sola propuesta y el resto se indica con "La boleta 3 es igual a la boleta 1".
- Repetido contra lo registrado: la app compara cada propuesta con movimientos existentes (mismo monto y
  moneda, misma fecha y mismo comercio o sin comercio) y la marca "Posible duplicado: ya registrado" con
  enlace al movimiento; el usuario igual puede confirmarla.
- Con varios adjuntos, Camayoc resume en lenguaje conversacional cuántos gastos distintos encontró y
  cuántas boletas se repiten. Las propuestas se identifican con "Boleta N de M". Si una boleta no se
  lee, Camayoc indica cuál fue. Con un solo adjunto se conserva la respuesta habitual.
- Al enviar, la tira se limpia y solo se restaura si el envío falla antes de llegar al servidor.
  Durante la sesión, el mensaje enviado abre la vista previa de los adjuntos que sigan en caché.
- El QR SUNAT se sigue leyendo en imágenes; en PDF se intenta sobre la página renderizada.
