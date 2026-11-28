# QA de acciones por voz y texto (T7)

Se probó el 28 de noviembre de 2026 en el Galaxy A16. La app era la APK release con R8, firmada con la clave de
debug e instalada con `adb install -r`, sin cerrar la sesión QA. En Supabase estaban activas `parse-movement` v15
e `interpret-action` v1. Las frases se escribieron con `adb input text`, que a veces se come espacios o letras
(«600al es», «unatele»). La IA interpretó bien esas frases deformadas. No se guardó ningún movimiento, meta,
presupuesto ni deuda.

Plan: [T7](../../planificacion/T7-acciones-por-voz-y-texto.md). Contratos:
[movimientos](../../arquitectura/interpretacion-movimientos-ia.md) y
[acciones](../../arquitectura/interpretacion-acciones-ia.md).

| Frase | Resultado | Evidencia |
| --- | --- | --- |
| «gaste 50 soles en una tele JSB» | Primera ronda: **fallo**. Segunda, tras corregir: «Dijiste «JSB». ¿Es JVC?» con el logo; al elegir JVC se ofrece «Recordar «JSB» como JVC» | [01](01-logo-dev-varios-jvc.png), [09](09-jsb-sugiere-jvc.png), [10](10-jvc-aplicado.png) |
| «pase 200 de Cuenta BCP a Yape» | Transferencia resuelta en el teléfono. El formulario manual se abrió con el monto, el origen y el destino | [02](02-transferencia-revision.png), [03](03-transferencia-formulario.png) |
| «quiero ahorrar 3000 para un viaje a Cusco en julio» | Meta resuelta en el teléfono: «Viaje a Cusco», S/ 3 000, 31/07/2027 e icono de viaje | [04](04-meta-revision.png), [05](05-meta-formulario.png) |
| «no quiero gastar mas de 600 al mes en comida» | Presupuesto con IA: S/ 600, mensual, Alimentación | [06](06-presupuesto-formulario.png) |
| «el banco me presto 5000 en 12 cuotas de 480» | Deuda con IA: «Yo debo», préstamo en cuotas, 5000, 12 × 480, mensual, acreedor «Banco». «Guardar» espera la fecha del próximo cobro | [07](07-deuda-formulario.png) |
| «compre una tele en 12 cuotas de 100 con mi tarjeta» | Se registra como gasto con tarjeta, no como deuda | [08](08-compra-en-cuotas-movimiento.png) |

## Defecto corregido

Logo.dev devuelve varias empresas con el nombre «JVC» (jvc.com, jvcmanagement.com, jvc-america.com…).
La verificación de la sugerencia exigía un único resultado con ese nombre, así que descartaba la sugerencia.
Ahora prefiere el dominio con el nombre de la marca y, si no lo hay, el primer resultado de Logo.dev con el mismo nombre.
Hay tres pruebas en `TextMovementViewModelTest` que cubren el dominio de la marca, el primer resultado y la vuelta al
texto literal.

## Ajustes visuales

- La tarjeta de meta dice «Fecha objetivo» en lugar de «Vence».
- En la tarjeta de presupuesto ya no se repite el nombre cuando coincide con la categoría.

## Pendiente

- Prueba con dictado real de voz. Usa el mismo flujo de revisión que el texto.
- Probar en uso real las frases de deuda con fecha («le pago el 15») y las de contraparte («Ana me debe 45»).
