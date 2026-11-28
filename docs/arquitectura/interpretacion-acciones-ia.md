# Interpretación de acciones con IA

Android usa la misma revisión para una frase escrita o dictada. Primero clasifica y extrae los datos
que puede obtener en el teléfono. Los gastos e ingresos siguen el flujo de
[interpretación de movimientos](interpretacion-movimientos-ia.md). Para transferencias, metas,
presupuestos y deudas, Android consulta `interpret-action` si el borrador local queda incompleto o
la frase resulta ambigua. La consulta exige conexión, consentimiento vigente y cuota. Android
conserva los datos locales al completar una propuesta con Gemini. Si detecta acciones de distinto
tipo en cláusulas separadas, pide dividir la frase. En la revisión de una transferencia, un pago
de tarjeta, una meta, un presupuesto o una deuda, **Revisar y crear** abre el formulario correspondiente.

## Traspaso al formulario

`ActionDraftHandoff` guarda el borrador en memoria durante diez minutos. La ruta lleva solo un
identificador aleatorio. El formulario consume el borrador una vez para la sesión activa. Al cerrar
sesión o cambiar de usuario se descartan los borradores pendientes del usuario anterior. Si un
borrador de meta, presupuesto o deuda caduca o se pierde antes de abrir el formulario, se usan los valores
iniciales habituales. Después de abrirlo, el estado guardado de Android conserva los campos
editables al rotar. El botón del formulario ejecuta el guardado habitual y aplica los límites del plan.

| Ruta | Campos prellenados |
| --- | --- |
| `movements/new?draft={id}` | Tipo transferencia, monto, moneda, cuenta de origen, destino, fecha y nota. |
| `goals/new?draft={id}` | Nombre, monto objetivo, moneda, fecha límite, cuenta de respaldo e icono de la idea sugerida. |
| `budgets/new?draft={id}` | Nombre, límite, moneda, categoría y periodicidad. Los rangos personalizados también reciben la fecha de inicio y dejan la fecha de fin por completar. |
| `debts/open/{obligationType}?draft={id}` | Tipo, contraparte, principal, moneda, vencimiento, modo de apertura y cuenta explícita. Si se indicó una nota, también se prellena. Para un préstamo por pagar se proponen el número de cuotas, el importe de la cuota, la frecuencia, las cuotas ya pagadas y la TEA indicada. |

Las rutas de meta y presupuesto también admiten el parámetro opcional `idea`. El formulario de
presupuesto admite una categoría. Si se sugieren varias, presenta el selector para que la persona
elija una. Los periodos semanales y mensuales siguen el calendario del formulario recurrente.
La fecha propuesta queda disponible al seleccionar un rango personalizado. Si la frase indica
solo un mes, como «presupuesto de 800 para ocio en diciembre», se propone un rango personalizado
a partir del 1 de diciembre siguiente.
Para una meta, «en julio» usa el último día del próximo julio.

La apertura de deuda usa `PAYABLE` si falta la dirección. El tipo se puede editar en el formulario.
Con una cuenta de desembolso identificada, `DebtOpeningMode.NEW_CASH_FLOW` refleja la entrada o
salida de dinero según el tipo de deuda. Sin cuenta, o si el préstamo ya tiene cuotas pagadas,
se usa `DebtOpeningMode.HISTORICAL` y se registra la obligación sin un nuevo movimiento de saldo.
Si la cuenta propuesta ya no está disponible, el formulario pide elegir una para el desembolso.
Un banco nombrado como acreedor se usa como contraparte. Para vincular una cuenta, la frase debe
indicarla expresamente. La frecuencia inicial de un préstamo es mensual. El formulario pide los
datos de las cuotas que falten y muestra la TEA indicada como referencia. La tasa efectiva del
cronograma se deriva de las condiciones del préstamo con el cálculo vigente. Si se alcanza el
límite Free al guardar, el formulario de apertura muestra `DebtPlanLimitSheet`.

Una compra en cuotas se clasifica como movimiento. Un pago o abono de una deuda existente, como
«Pagué la cuota del préstamo, 480», se registra como gasto. Se puede vincular después a la deuda
desde el flujo existente. En «Le debo 500 a Juan, le pago el 15», la apertura es una deuda y la
fecha corresponde al siguiente día 15.

«Gasté 20 en Meta Ads» se clasifica como gasto. Meta Ads es el comercio de la frase.

## Contrato de `interpret-action`

Usar `/functions/v1/interpret-action` con `Authorization: Bearer <JWT de usuario>`. La función
valida la sesión en Supabase Auth. `OPTIONS` responde sin token y `GET` consulta la disponibilidad
sin enviar la frase ni reservar cuota. Todas las respuestas llevan `Cache-Control: no-store`.

`POST` acepta las cinco claves de `parse-movement` y `cuentas_detalle`.

~~~json
{
  "texto": "Pasé 200 de BCP a Yape",
  "fecha_hoy": "2026-11-28",
  "categorias": ["Alimentación", "Transporte"],
  "cuentas": ["BCP", "Yape"],
  "moneda": "PEN",
  "cuentas_detalle": [
    {"nombre": "BCP", "tipo": "banco"},
    {"nombre": "Yape", "tipo": "billetera"}
  ]
}
~~~

La frase acepta de 1 a 300 caracteres, `fecha_hoy` usa ISO `AAAA-MM-DD` y la moneda es `PEN` o
`USD`. Cada catálogo admite hasta 100 entradas y sus nombres tienen de 1 a 120 caracteres. Cada
entrada de `cuentas_detalle` tiene exactamente `nombre` y `tipo`. El cuerpo JSON está limitado a
64 KiB. Se rechazan identificadores evidentes como correos, UUID y secuencias largas de dígitos.

| Tipo en el contrato | Tipo en Android |
| --- | --- |
| `efectivo` | `AccountType.CASH` |
| `banco` | `AccountType.BANK` o `SAVINGS` |
| `billetera` | `AccountType.DIGITAL_WALLET` |
| `tarjeta_credito` | `AccountType.CREDIT_LIABILITY` o una tarjeta de crédito en el catálogo |
| `otro` | `AccountType.TRANSPORT_CARD` o cuenta sin tipo |

### Respuesta

~~~json
{
  "accion": "transferencia",
  "motivo": null,
  "movimientos": null,
  "transferencia": {
    "monto": 200,
    "cuenta_origen": "BCP",
    "cuenta_destino": "Yape",
    "fecha": null,
    "nota": null,
    "confianza": 0.96
  },
  "meta": null,
  "presupuesto": null,
  "deuda": null,
  "quota": {"code": null, "used": 1, "limit": 20, "reset_on": "2026-12-01"}
}
~~~

Solo el bloque de la acción elegida tiene valor. Para `ninguna`, todos los bloques son `null`
y `motivo` es `mixta`, `sin_accion` u `otra_moneda`. El motivo es `null` para las demás
acciones. Los campos escalares de los borradores admiten `null` cuando faltan datos, salvo
`confianza`, que va de 0 a 1. Los montos positivos usan unidades de la moneda indicada, con
hasta dos decimales y un máximo de 999 999 999,99. Android convierte los montos a unidades
menores y resuelve nombres inequívocos a identificadores del catálogo local.

| Acción | Bloque y validaciones |
| --- | --- |
| `movimientos` | Entre uno y cinco gastos o ingresos. Cada sugerencia usa los campos y la misma validación de catálogo, comercio, producto y marca aproximada que [`parse-movement`](interpretacion-movimientos-ia.md). «Me plinearon 50» es un ingreso. |
| `transferencia` | `monto`, `cuenta_origen`, `cuenta_destino`, `fecha`, `nota` (hasta 300 caracteres) y `confianza`. Las cuentas ajenas a `cuentas_detalle` quedan en `null`. Si coincide con el origen, el destino queda en `null`. En un pago de tarjeta, el destino debe ser `tarjeta_credito`. |
| `meta` | `nombre` (hasta 60 caracteres, con palabras de la frase), `monto_objetivo`, `fecha_limite` posterior a `fecha_hoy`, `idea`, `cuenta` y `confianza`. Las claves de `GoalIdea` son `emergency`, `trip`, `tech` y `other`. «En julio» apunta al próximo julio. |
| `presupuesto` | `nombre` (hasta 60 caracteres), `categorias` (lista que puede estar vacía, filtrada al catálogo), `limite`, `periodo`, `fecha_inicio` y `confianza`. `semanal` y `mensual` mapean a `BudgetPeriodType.WEEKLY` y `MONTHLY`. `personalizado` mapea a `CUSTOM_RANGE`. El formulario completará la fecha final para construir el rango. |
| `deuda` | `direccion` (`debo` → `PAYABLE`, `me_deben` → `RECEIVABLE`), `contraparte` literal de hasta 60 caracteres, `monto`, `fecha_vencimiento`, `cuenta`, `cuotas` y `confianza`. |

Para una meta, si la frase incluye una fecha ISO válida, se toma esa fecha cuando es futura.
Si es hoy o ya pasó, el vencimiento queda vacío. «En julio» sin una fecha explícita se resuelve
al cierre de julio de ese año si aún es futuro, o al cierre de julio del año siguiente.

Si está presente, `cuotas` contiene `numero` (1 a 120), `monto_cuota`, `interes_anual`
(tasa efectiva anual no negativa en porcentaje), `frecuencia` (`mensual`, `quincenal` o
`semanal`) y `cuotas_pagadas` (menor que `numero`). Los cinco campos admiten `null`.
`fecha_vencimiento` indica el próximo pago de un préstamo en cuotas. Si el total de las cuotas
queda por debajo del principal, se descarta la cuota sugerida. El formulario construirá
`FixedInstallmentLoan` con el principal, el importe y número de cuotas, las cuotas pagadas,
la frecuencia y la fecha del próximo pago. El cálculo de la tasa periódica y del cronograma
corresponde a Android a partir de esos datos.

### Errores y cuota

| HTTP | Código | Significado |
| --- | --- | --- |
| 400 | `INVALID_REQUEST` | Entrada fuera del contrato |
| 401 | `UNAUTHENTICATED` | Falta un JWT válido para una cuenta |
| 403 | `AI_DISABLED` | Acceso al proveedor deshabilitado para la cuenta |
| 405 | `METHOD_NOT_ALLOWED` | Método distinto de GET, POST u OPTIONS |
| 429 | `QUOTA_EXHAUSTED`, `DAILY_LIMIT` | Límite mensual de la cuenta o diario global |
| 502 | `INVALID_MODEL_OUTPUT` | Salida fuera de esquema sin reintento disponible o tras repetir |
| 503 | `AUTH_UNAVAILABLE`, `QUOTA_UNAVAILABLE`, `AI_UNAVAILABLE` | Servicio indisponible |

Cada error incluye `code`, `retryable` y, cuando está disponible, `quota`. Los dos endpoints
comparten `movement_ai_quota` y los secretos `GEMINI_*`. Se reserva una unidad mensual por
interpretación admitida. Si una salida incumple el esquema, la función puede reservar un
reintento que cuenta para el límite diario global. Ambas llamadas al proveedor comparten
una ventana de ocho segundos. En el despliegue del lote final, usar la misma configuración
de JWT de `parse-movement` para que la verificación interna conserve los códigos de error.

## Privacidad

El consentimiento se configura por cuenta y dispositivo en **Ajustes → Datos y privacidad**.
Gemini recibe la frase, los nombres de cuentas y categorías, los tipos de cuenta, la moneda y la fecha
de referencia. Los nombres de personas mencionadas como contraparte viajan dentro de la frase.
El cuerpo excluye saldos, historial, identificadores locales y audio. Los eventos de proveedor
registran el intento y su resultado, y para una respuesta válida incluyen la acción y los recuentos.
Las frases y demás campos de los borradores quedan fuera de los eventos. Para QA usar frases
y catálogos inventados, según las [condiciones de operación de movimientos](interpretacion-movimientos-ia.md#operación).
