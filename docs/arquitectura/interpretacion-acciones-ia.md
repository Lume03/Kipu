# Interpretación de acciones con IA

Android usa la misma revisión para una frase escrita o dictada. Primero clasifica y extrae los datos
que puede obtener en el teléfono. Los gastos e ingresos siguen el flujo de
[interpretación de movimientos](interpretacion-movimientos-ia.md). Para transferencias, metas,
presupuestos, deudas y suscripciones, Android consulta `interpret-action` si el borrador local queda incompleto o
la frase resulta ambigua. La consulta exige conexión, consentimiento vigente y cuota. Android
conserva los datos locales al completar una propuesta con Gemini. Si detecta acciones de distinto
tipo en cláusulas separadas, pide dividir la frase. En la revisión de una transferencia, un pago
de tarjeta, una meta, un presupuesto, una deuda, una suscripción o una compra en cuotas,
**Revisar y crear** abre el formulario correspondiente.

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
| `movements/new?draft={id}` (gasto recurrente pagado) | Tipo gasto, monto, moneda, origen, comercio, categoría, fecha y opción de repetir. |
| `movements/new?draft={id}` (compra en cuotas) | Tipo gasto, principal, moneda, tarjeta de crédito, número de cuotas, financiación, TEA, comercio, categoría, fecha y nota. |
| `recurrences/new?draft={id}` | Servicio o concepto, importe fijo o aproximado, moneda, cuenta o tarjeta, categoría de gasto, frecuencia, intervalo y próxima fecha. |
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

Un pago o abono de una deuda existente, como
«Pagué la cuota del préstamo, 480», se registra como gasto. Se puede vincular después a la deuda
desde el flujo existente. En «Le debo 500 a Juan, le pago el 15», la apertura es una deuda y la
fecha corresponde al siguiente día 15.

«Gasté 20 en Meta Ads» se clasifica como gasto. Meta Ads es el comercio de la frase.

Para suscripciones, «cada 28», «el 28», «los 28» y «el 28 de cada mes» sugieren frecuencia
mensual cuando la persona describe un cobro periódico. El día 28 más próximo incluye hoy.
Cuando se pide un día 29, 30 o 31, la primera fecha se ancla en el primer mes que lo contiene y
el calendario de la regla ajusta los meses cortos posteriores. «Cada 28 días» usa `CUSTOM/DAY`
con 28 y «quincenal» usa 15. La frecuencia manual `BIWEEKLY` mantiene sus 14 días. «Cada 2 meses»
usa `CUSTOM/MONTH` con 2. `WEEKLY`, `MONTHLY` y `ANNUALLY` mantienen intervalo 1. El formulario
permite editar la próxima fecha y el aviso, que empieza en dos días. Los intervalos de años
superiores a uno quedan por completar en el formulario.

«Aproximadamente», «unos» y «más o menos» proponen `APPROXIMATE`. El formulario toma el importe
como estimado para confirmar cada pago. El catálogo resuelve servicios como Claude, Netflix y
Spotify con su logo y categoría cuando están disponibles. Una coincidencia fonética se propone
como sugerencia y requiere una elección para usarla. «Me pagan 3000 de sueldo cada 30» propone un
ingreso con cuenta líquida y sin categoría en la plantilla, según el contrato de recurrencias.
«Pagué 80 de Claude hoy» queda como gasto aislado. Si también se indica una frecuencia, el
formulario de gasto muestra **Repetir este gasto** para una cuenta líquida. Esta opción deja una
regla después de guardar el movimiento.

La compra en cuotas se interpreta localmente. Si la frase trae un total, el monto del formulario
es ese total. Si solo dice «en 12 cuotas de 100», se propone 1200 y se deja al formulario calcular
el cronograma. Si además se indican intereses, se pide el principal explícito. «Sin intereses»
preselecciona `INTEREST_FREE`. Una TEA explícita preselecciona financiación con interés y se
conserva al elegir la primera tarjeta. Si falta la condición de financiación, el formulario
permite confirmarla usando sus opciones vigentes. Sin tarjeta elegible, el origen queda por
elegir y el selector pide una tarjeta de crédito.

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
  "suscripcion": null,
  "quota": {"code": null, "used": 1, "limit": 20, "reset_on": "2026-12-01"}
}
~~~

Solo el bloque de la acción elegida tiene valor. Para `ninguna`, todos los bloques son `null`
y `motivo` es `mixta`, `sin_accion` u `otra_moneda`. El motivo es `null` para las demás
acciones. Los campos escalares de los borradores admiten `null` cuando faltan datos, salvo
`confianza`, que va de 0 a 1, y los indicadores booleanos de suscripción. Los montos positivos usan unidades de la moneda indicada, con
hasta dos decimales y un máximo de 999 999 999,99. Android convierte los montos a unidades
menores y resuelve nombres inequívocos a identificadores del catálogo local.

| Acción | Bloque y validaciones |
| --- | --- |
| `movimientos` | Entre uno y cinco gastos o ingresos. Cada sugerencia usa los campos y la misma validación de catálogo, comercio, producto y marca aproximada que [`parse-movement`](interpretacion-movimientos-ia.md). «Me plinearon 50» es un ingreso. |
| `transferencia` | `monto`, `cuenta_origen`, `cuenta_destino`, `fecha`, `nota` (hasta 300 caracteres) y `confianza`. Las cuentas ajenas a `cuentas_detalle` y los nombres ambiguos quedan en `null`. El origen excluye las tarjetas de crédito. Si el destino coincide con el origen, queda en `null`. En un pago de tarjeta, el destino debe ser `tarjeta_credito`. |
| `meta` | `nombre` (hasta 60 caracteres, con palabras de la frase), `monto_objetivo`, `fecha_limite` posterior a `fecha_hoy`, `idea`, `cuenta` y `confianza`. Las claves de `GoalIdea` son `emergency`, `trip`, `tech` y `other`. «En julio» apunta al próximo julio. |
| `presupuesto` | `nombre` (hasta 60 caracteres), `categorias` (lista que puede estar vacía, filtrada al catálogo), `limite`, `periodo`, `fecha_inicio` y `confianza`. `semanal` y `mensual` mapean a `BudgetPeriodType.WEEKLY` y `MONTHLY`. `personalizado` mapea a `CUSTOM_RANGE`. El formulario completará la fecha final para construir el rango. |
| `deuda` | `direccion` (`debo` → `PAYABLE`, `me_deben` → `RECEIVABLE`), `contraparte` literal de hasta 60 caracteres, `monto`, `fecha_vencimiento`, `cuenta`, `cuotas` y `confianza`. |
| `suscripcion` | `comercio_dicho` literal, `comercio`, `comercio_sugerido`, `monto`, `aproximado`, `cuenta`, `categoria`, `frecuencia`, `intervalo` entero de 1 a 365, `dia_mes`, `proxima_fecha` ISO y `ingreso`. La moneda es la del contexto. `frecuencia` admite `semanal`, `mensual`, `anual`, `dias`, `semanas` y `meses`. |

En una suscripción, la cuenta propuesta debe aparecer junto a la indicación del medio de pago.
Los cobros recurrentes expresados como «recibo» o «cobro» se proponen como ingresos.
Una lista vacía de movimientos se traduce en `ninguna` con motivo `sin_accion`, salvo si la
frase indica una acción mixta u otra moneda.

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
