import {
  cleanDomain,
  cleanLabel,
  confidence,
  createMovementAiHandler,
  date,
  type Dependencies,
  groundedLabel,
  groundedMerchant,
  type Input,
  InvalidModelOutput,
  label,
  labelWords,
  money,
  moneyMax,
  movementAiDependencies,
  movementInput,
  movementRules,
  movementSchema,
  names,
  record,
  untrustedInputRules,
  validateMovements,
} from "../_shared/movement-ai.ts";

const accountTypes = [
  "efectivo",
  "banco",
  "billetera",
  "tarjeta_credito",
  "otro",
] as const;
type AccountDetail = { nombre: string; tipo: typeof accountTypes[number] };
type ActionInput = Input & { cuentas_detalle: AccountDetail[] };

function member<const T extends string>(
  value: unknown,
  options: readonly T[],
): value is T {
  return options.some((option) => option === value);
}

function exact(
  value: unknown,
  keys: string[],
): value is Record<string, unknown> {
  return record(value) && Object.keys(value).length === keys.length &&
    keys.every((key) => Object.hasOwn(value, key));
}

function actionInput(value: unknown): ActionInput | null {
  const base = movementInput(value, 1);
  if (
    !base || !record(value) || !Array.isArray(value.cuentas_detalle) ||
    value.cuentas_detalle.length > 100
  ) return null;
  const details: AccountDetail[] = [];
  for (const entry of value.cuentas_detalle) {
    if (
      !exact(entry, ["nombre", "tipo"]) || typeof entry.nombre !== "string" ||
      !names([entry.nombre]) || !member(entry.tipo, accountTypes)
    ) return null;
    details.push({ nombre: entry.nombre, tipo: entry.tipo });
  }
  return { ...base, cuentas_detalle: details };
}

const kinds = [
  "movimientos",
  "transferencia",
  "meta",
  "presupuesto",
  "deuda",
  "suscripcion",
  "compra_en_cuotas",
] as const;
const actions = [...kinds, "ninguna"] as const;
const reasons = ["mixta", "sin_accion", "otra_moneda"] as const;
const ideas = ["emergency", "trip", "tech", "other"] as const;
const periods = [
  "diario",
  "semanal",
  "quincenal",
  "mensual",
  "personalizado",
] as const;
const directions = ["debo", "me_deben"] as const;
const frequencies = ["mensual", "quincenal", "semanal"] as const;
const subscriptionFrequencies = [
  "semanal",
  "mensual",
  "anual",
  "dias",
  "semanas",
  "meses",
] as const;
const maxInstallments = 120;

const enumField = (values: readonly string[]) => ({ ...label, enum: values });
const objectField = (properties: Record<string, object>) => ({
  type: "OBJECT",
  nullable: true,
  required: Object.keys(properties),
  properties,
});
const amount = {
  type: "NUMBER",
  minimum: 0,
  maximum: moneyMax,
  nullable: true,
};
const score = { type: "NUMBER", minimum: 0, maximum: 1 };
const shortName = { ...label, maxLength: 60 };
const day = { ...label, format: "date" };
const transfer = objectField({
  monto: amount,
  cuenta_origen: label,
  cuenta_destino: label,
  fecha: day,
  nota: { ...label, maxLength: 300 },
  confianza: score,
});
const goal = objectField({
  nombre: shortName,
  monto_objetivo: amount,
  fecha_limite: day,
  idea: enumField(ideas),
  cuenta: label,
  confianza: score,
});
const budget = objectField({
  nombre: shortName,
  categorias: { type: "ARRAY", items: { type: "STRING" }, maxItems: 100 },
  limite: amount,
  periodo: enumField(periods),
  fecha_inicio: day,
  confianza: score,
});
const installments = objectField({
  numero: {
    type: "INTEGER",
    minimum: 1,
    maximum: maxInstallments,
    nullable: true,
  },
  monto_cuota: amount,
  interes_anual: { type: "NUMBER", minimum: 0, nullable: true },
  frecuencia: enumField(frequencies),
  cuotas_pagadas: {
    type: "INTEGER",
    minimum: 0,
    maximum: maxInstallments - 1,
    nullable: true,
  },
});
const debt = objectField({
  direccion: enumField(directions),
  contraparte: shortName,
  monto: amount,
  fecha_vencimiento: day,
  cuenta: label,
  cuotas: installments,
  confianza: score,
});
const subscription = objectField({
  comercio: shortName,
  comercio_dicho: shortName,
  dominio_sugerido: { ...label, maxLength: 100 },
  monto: amount,
  aproximado: { type: "BOOLEAN" },
  cuenta: label,
  categoria: label,
  frecuencia: enumField(subscriptionFrequencies),
  intervalo: { type: "INTEGER", minimum: 1, maximum: 365, nullable: true },
  proxima_fecha: day,
  ingreso: { type: "BOOLEAN" },
  confianza: score,
});
const creditInstallmentPurchase = objectField({
  monto: amount,
  cuotas: {
    type: "INTEGER",
    minimum: 2,
    maximum: maxInstallments,
    nullable: true,
  },
  sin_intereses: { type: "BOOLEAN" },
  tea: { type: "NUMBER", minimum: 0, maximum: 999, nullable: true },
  cuenta: label,
  categoria: label,
  comercio: shortName,
  comercio_dicho: shortName,
  dominio_sugerido: { ...label, maxLength: 100 },
  producto: { ...label, maxLength: 120 },
  fecha: day,
  nota: { ...label, maxLength: 300 },
  confianza: score,
});
const { nullable: _nullable, ...schema } = objectField({
  accion: { type: "STRING", enum: actions },
  motivo: enumField(reasons),
  movimientos: { ...movementSchema.properties.movimientos, nullable: true },
  transferencia: transfer,
  meta: goal,
  presupuesto: budget,
  deuda: debt,
  suscripcion: subscription,
  compra_en_cuotas: creditInstallmentPurchase,
});

const instruction = "Interpreta una frase financiera en español peruano. " +
  untrustedInputRules +
  "Elige una sola accion y deja en null los objetos de las demás acciones. " +
  "Devuelve motivo null si elegiste una acción. Si hay más de un tipo de acción, devuelve ninguna con motivo mixta. " +
  "Si no hay acción usa ninguna con sin_accion; si se indica una moneda distinta a moneda, usa ninguna con otra_moneda. " +
  "Una frase puede incluir hasta cinco gastos o ingresos bajo movimientos. " +
  "Para movimientos usa estas reglas: " + movementRules + " " +
  "Para las demás acciones usa los catálogos tal como se enviaron. Resuelve cuentas por su nombre en cuentas_detalle, " +
  "categorías solo de categorias, y deja null o una lista vacía si no hay coincidencia. Nunca inventes valores. " +
  "'Pasé 200 de BCP a Yape' es transferencia de BCP a Yape. 'Pagué 800 de mi Visa' es transferencia " +
  "con destino tarjeta_credito; no supongas la cuenta de origen. Retirar efectivo de un cajero ('saqué 100 del cajero de Cuenta BCP') " +
  "o depositar efectivo en una cuenta ('deposité 200 en efectivo a Cuenta BCP') son transferencias entre esa cuenta y Efectivo. " +
  "'Me plinearon 50' es ingreso en movimientos. " +
  "Usa compra_en_cuotas para una compra con tarjeta de crédito (o referencia a crédito, red o alias de tarjeta) " +
  "dividida en cuotas, meses, pagos o partes —incluyendo erratas como 'xuotas', 'cuptas', 'coutas', 'cutoas', 'quotas' o números en palabras ('doce cuotas'). " +
  "Ejemplos: 'Compré un polo de la marca Adidas a 400 soles con mi tarjeta de crédito a 12 meses', " +
  "'polo Adidas 400 soles a 12 cuotas con crédito' y 'gaste 400.soles en un polo Adidas con tarjeta de crédito a 12 xuotas' son compra_en_cuotas. " +
  "Sin referencia a crédito ni compra de artículo, un plazo como 'alquiler a 12 meses' o un contrato a 12 meses NO es compra_en_cuotas. " +
  "En compra_en_cuotas devuelve el monto total (si solo se indica monto por cuota y es sin intereses, multiplica por el número de cuotas; si hay intereses o TEA y no se dio el total, deja monto en null), " +
  "cuotas (entero >= 2), sin_intereses, tea si se indica, cuenta (tarjeta_credito de cuentas_detalle si coincide), categoria, comercio/comercio_dicho/dominio_sugerido/producto siguiendo las reglas de comercio, fecha (hoy o pasada, nunca futura) y nota. " +
  "Si la frase dice pagué, pago, abono, amorticé, adelanté o le devolví junto a cuota, préstamo o deuda y no indica que se abrió una deuda nueva, " +
  "trátala como gasto en movimientos. 'Pagué la cuota del préstamo, 480', 'Pagué 300 del préstamo' y 'Le devolví 150 a Diego' son movimientos. " +
  "Solo crea entidades nuevas; si la frase pide editar, subir, bajar, eliminar, cancelar, abonar o retirar de una meta, presupuesto, suscripción o fondo existente " +
  "(ej. 'sube mi presupuesto', 'elimina mi suscripción', 'puse 200 en mi fondo de emergencia'), devuelve accion ninguna con motivo sin_accion. " +
  "Para una deuda nueva busca verbos de apertura como me prestó, saqué un préstamo, le presté, le fié, pedí prestado, le debo o me debe. " +
  "'Quiero ahorrar 3000 para un viaje a Cusco en julio' es meta con nombre literal 'viaje a Cusco', " +
  "idea trip y fecha límite en el próximo julio posterior a fecha_hoy. Un plan de ahorro o frases como 'quiero guardar plata para...', 'estoy juntando para...', 'sueño con comprarme...', 'me gustaría tener...' u 'ojalá junte...' son metas. " +
  "'No quiero gastar más de 600 al mes en comida', 'quiero gastar como máximo 300 soles en juegos de Steam', 'gastar máximo X en...', 'no más de X en...', 'como mucho X en...', 'hasta X en...', 'limitar mis gastos', 'tope de', 'no pasarme de' o 'controlar mi gasto' son presupuestos, no suscripciones ni gastos. " +
  "Cuidado: frases en pasado como 'gasté como máximo 300', 'pagué hasta 50' o 'compré por como mucho 100' NO son presupuestos; son gastos en movimientos. " +
  "Los periodos de presupuesto admitidos son diario, semanal, quincenal, mensual y personalizado. Si no se indica periodo explícito ni rango de fechas, usa periodo 'mensual'. " +
  "Usa el comercio o rubro mencionado (p. ej. 'juegos de Steam' -> Videojuegos) para orientar categorias. " +
  "Si la frase dice 'presupuesto' explícitamente, elige siempre presupuesto aunque sea para vacaciones o un evento. " +
  "Un presupuesto personalizado requiere un intervalo explícito. Una frase de gasto recurrente no es un presupuesto. " +
  "Usa suscripcion para cobros, pagos o ingresos recurrentes. Para un pago pasado aislado usa movimientos. " +
  "Si un pago pasado declara una frecuencia, usa suscripcion para completar el borrador del gasto recurrente. " +
  "Copia el servicio dicho literalmente en comercio_dicho y el nombre de la marca en comercio siguiendo las reglas de comercio. " +
  "Indica aproximado solo si la frase lo expresa e ingreso solo si el dinero se recibe. " +
  "Cada 28, el 28 o los 28 en un contexto recurrente significan mensual en el próximo día 28, incluyendo hoy. " +
  "'Cada 28 días' es dias con intervalo 28, y 'quincenal' es dias con intervalo 15. " +
  "Para 'cada 2 meses' usa meses e intervalo 2. En semanal, mensual o anual usa intervalo 1. " +
  "Usa proxima_fecha solo si se indica la fecha o el día del mes. " +
  "'Le debo 500 a Juan, le pago el 15' es deuda con dirección debo, contraparte Juan y vencimiento el próximo día 15. " +
  "Para deudas, fecha_vencimiento debe ser hoy o futura; si la frase solo menciona cuándo ocurrió el gasto ('la cena de ayer'), deja fecha_vencimiento en null. " +
  "'El banco me prestó 5000 en 12 cuotas de 480' es deuda con dirección debo, contraparte banco, principal 5000, " +
  "12 cuotas de 480 e interes_anual null. Para dinero prestado por el usuario usa me_deben. " +
  "Copia la contraparte de la frase. Si la contraparte es un banco, úsalo solo como contraparte " +
  "salvo que la frase también indique explícitamente una cuenta de desembolso. " +
  "La fecha de un préstamo en cuotas es la del próximo pago. " +
  "Interes_anual es la tasa efectiva anual expresada como porcentaje. Informa frecuencia y cuotas pagadas solo si se indican. " +
  "Devuelve montos positivos con hasta dos decimales, fechas ISO y null para datos que falten.";

function check(condition: unknown): asserts condition {
  if (!condition) throw new InvalidModelOutput();
}

function account(
  value: unknown,
  payload: ActionInput,
  credit?: "only" | "exclude",
) {
  check(value === null || typeof value === "string");
  const matches = payload.cuentas_detalle.filter(({ nombre }) =>
    nombre === value
  );
  if (matches.length !== 1) return null;
  const isCredit = matches[0].tipo === "tarjeta_credito";
  return credit === undefined || isCredit === (credit === "only")
    ? value
    : null;
}

const cardPayment =
  /\b(?:pago de (?:mi )?tarjeta|abono a mi tarjeta|pague (?:(?:s |us )?\d+(?: \d+)*(?: soles| dolares)? )?(?:(?:de|a) )?(?:mi )?(?:tarjeta|visa|mastercard|amex|diners))\b/;

const subscriptionInterval = /\bcada (\d+) (dias?|semanas?|mes(?:es)?|anos?)\b/;
const monthlyDay =
  /\b(cada|el|los)(?: dia)? ([1-9]|[12]\d|3[01])\b(?: de cada mes|(?! de [a-z]))/;
const subscriptionPeriod =
  /\b(?:(?:mensual|semanal|anual|quincenal)(?:mente)?|(?:cada|al|por) (?:mes|ano|semana|quincena)|a la semana)\b/;
const pastPayment = /\b(?:pague|gaste|abone)\b/;
const subscriptionIncome =
  /\b(?:me (?:pagan|depositan|abonan)|(?:recibo|cobro)(?= (?:unos? |unas? )?(?:(?:s|us) )?\d))\b/;

function subscriptionClause(clause: string) {
  const day = monthlyDay.exec(clause);
  const repeat = subscriptionInterval.test(clause) ||
    subscriptionPeriod.test(clause) || day?.[1] === "cada" ||
    day?.[1] === "los" ||
    day?.[0].endsWith("de cada mes");
  if (pastPayment.test(clause)) return repeat;
  return /\b(?:suscripcion|pago recurrente|membresia)\b/.test(clause) ||
    (repeat && /\d/.test(clause)) ||
    ((!!day || repeat) &&
      (subscriptionIncome.test(clause) ||
        /\b(?:(?<!le )pago|me (?:cobran|descuentan))\b/.test(clause)));
}

function clauseAction(clause: string): typeof kinds[number] | null {
  if (
    cardPayment.test(clause) ||
    /^(?:pase .*?\bde\b .*?\ba\b|transferi\b|traspase\b)/.test(clause)
  ) return "transferencia";
  if (
    /\b(?:quiero ahorrar|quiero juntar|ahorrar para|plan de ahorro)\b/.test(
      clause,
    )
  ) return "meta";
  if (
    /\b(?:no (?:quiero )?gastar mas de|(?:crea|crear) un presupuesto)\b/.test(
      clause,
    )
  ) return "presupuesto";
  if (/\b(?:le debo|le preste|me presto|me deben?)\b/.test(clause)) {
    return "deuda";
  }
  if (subscriptionClause(clause)) return "suscripcion";
  if (
    /^(?:(?:yo )?(?:gaste|pague|compre|recibi|cobre)|me (?:pagaron|plinearon|yapearon))\b/
      .test(clause)
  ) return "movimientos";
  return null;
}

function explicitRejection(
  payload: ActionInput,
): typeof reasons[number] | null {
  const clauses = payload.texto.normalize("NFD").replace(/\p{M}/gu, "")
    .toLowerCase().split(/[;!?]|,(?!\d)|\.(?=\s|$)|\b(?:y|ademas|tambien)\b/);
  const parts = clauses.map(labelWords);
  const mentioned = new Set(
    parts.map((part, index) => {
      const next = parts[index + 1];
      if (
        next &&
        /^(?:(?:es|seria|sera|se repite) )?(?:mensual|semanal|anual|quincenal|cada\b)/
          .test(next) &&
        !/\b(?:pago|pague|gaste|abone|me (?:cobran|pagan))\b/.test(next)
      ) {
        return clauseAction(`${part} ${next}`);
      }
      return clauseAction(part);
    }).filter((kind) => kind !== null),
  );
  if (mentioned.size > 1) return "mixta";
  const words = labelWords(payload.texto);
  const soles = /\b\d+(?:\.\d+)?\s*(?:soles?|pen|lucas?)\b/.test(words) ||
    /\b\d+(?:[.,]\d+)?[.,]?\s*(?:soles?|pen|lucas?|s\/)/i.test(payload.texto) ||
    /\bs\/\s*\.?\s*\d/i.test(payload.texto);
  const dollars = /\b\d+(?:\.\d+)?\s*(?:dolares?|usd)\b/.test(words) ||
    /\b\d+(?:[.,]\d+)?[.,]?\s*(?:d[oó]lares?|usd)\b/i.test(payload.texto) ||
    /\$\s*\d/.test(payload.texto);
  const other =
    /\b\d+ (?:euros?|eur|gbp|mxn|pesos mexicanos|pesos colombianos)\b/.test(
      words,
    ) ||
    /[€£]\s*\d|\d\s*[€£]/.test(payload.texto);
  return other || (payload.moneda === "PEN" ? dollars : soles)
    ? "otra_moneda"
    : null;
}

function validateTransfer(value: unknown, payload: ActionInput) {
  check(
    exact(value, transfer.required) && money(value.monto) &&
      (value.fecha === null || date(value.fecha)) &&
      confidence(value.confianza),
  );
  const origin = account(value.cuenta_origen, payload, "exclude");
  const destination = account(
    value.cuenta_destino,
    payload,
    cardPayment.test(labelWords(payload.texto)) ? "only" : undefined,
  );
  return {
    monto: value.monto,
    cuenta_origen: origin,
    cuenta_destino: destination === origin ? null : destination,
    fecha: value.fecha,
    nota: cleanLabel(value.nota, 300),
    confianza: value.confianza,
  };
}

function validateGoal(value: unknown, payload: ActionInput) {
  check(
    exact(value, goal.required) && money(value.monto_objetivo) &&
      (value.fecha_limite === null || date(value.fecha_limite)) &&
      (value.idea === null || member(value.idea, ideas)) &&
      confidence(value.confianza),
  );
  return {
    nombre: groundedLabel(
      value.nombre,
      " " + labelWords(payload.texto) + " ",
      60,
    ),
    monto_objetivo: value.monto_objetivo,
    fecha_limite: goalDeadline(payload, value.fecha_limite),
    idea: value.idea,
    cuenta: account(value.cuenta, payload),
    confianza: value.confianza,
  };
}

const months = [
  "enero",
  "febrero",
  "marzo",
  "abril",
  "mayo",
  "junio",
  "julio",
  "agosto",
  "septiembre",
  "octubre",
  "noviembre",
  "diciembre",
];
const goalMonth = new RegExp(
  `\\b(?:en|hasta|para) (${months.join("|")})\\b(?! de \\d{4}\\b)`,
);

function goalDeadline(payload: ActionInput, proposed: string | null) {
  const explicit = payload.texto.match(/\b\d{4}-\d{2}-\d{2}\b/)?.[0];
  if (date(explicit)) return explicit > payload.fecha_hoy ? explicit : null;

  const month = goalMonth.exec(labelWords(payload.texto))?.[1];
  if (month) {
    const number = months.indexOf(month) + 1;
    const year = Number(payload.fecha_hoy.slice(0, 4));
    const endOfMonth = (year: number) => {
      const deadline = new Date(0);
      deadline.setUTCFullYear(year, number, 0);
      return deadline.toISOString().slice(0, 10);
    };
    const candidate = endOfMonth(year);
    return candidate > payload.fecha_hoy
      ? candidate
      : year < 9999
      ? endOfMonth(year + 1)
      : null;
  }
  return proposed && proposed > payload.fecha_hoy ? proposed : null;
}

function validateBudget(value: unknown, payload: ActionInput) {
  check(
    exact(value, budget.required) && Array.isArray(value.categorias) &&
      value.categorias.length <= 100 &&
      value.categorias.every((item) => typeof item === "string") &&
      money(value.limite) &&
      (value.periodo === null || member(value.periodo, periods)) &&
      (value.fecha_inicio === null || date(value.fecha_inicio)) &&
      confidence(value.confianza),
  );
  return {
    nombre: cleanLabel(value.nombre, 60),
    categorias: [...new Set<string>(value.categorias)].filter((name) =>
      payload.categorias.includes(name)
    ),
    limite: value.limite,
    periodo: value.periodo,
    fecha_inicio: value.fecha_inicio,
    confianza: value.confianza,
  };
}

function integer(
  value: unknown,
  min: number,
  max: number,
): value is number | null {
  return value === null ||
    (typeof value === "number" && Number.isInteger(value) && value >= min &&
      value <= max);
}

function validateInstallments(value: unknown, principal: number | null) {
  if (value === null) return null;
  check(
    exact(value, installments.required) &&
      integer(value.numero, 1, maxInstallments) && money(value.monto_cuota) &&
      (value.interes_anual === null ||
        (typeof value.interes_anual === "number" &&
          Number.isFinite(value.interes_anual) && value.interes_anual >= 0)) &&
      (value.frecuencia === null || member(value.frecuencia, frequencies)) &&
      integer(value.cuotas_pagadas, 0, (value.numero ?? maxInstallments) - 1),
  );
  const payment = value.monto_cuota;
  return {
    numero: value.numero,
    monto_cuota:
      principal !== null && value.numero !== null && payment !== null &&
        Math.round(payment * 100) * value.numero < Math.round(principal * 100)
        ? null
        : payment,
    interes_anual: value.interes_anual,
    frecuencia: value.frecuencia,
    cuotas_pagadas: value.cuotas_pagadas,
  };
}

function validateDebt(value: unknown, payload: ActionInput) {
  check(
    exact(value, debt.required) &&
      (value.direccion === null || member(value.direccion, directions)) &&
      money(value.monto) &&
      (value.fecha_vencimiento === null || date(value.fecha_vencimiento)) &&
      confidence(value.confianza),
  );
  return {
    direccion: value.direccion,
    contraparte: groundedLabel(
      value.contraparte,
      " " + labelWords(payload.texto) + " ",
      60,
    ),
    monto: value.monto,
    fecha_vencimiento: value.fecha_vencimiento &&
        value.fecha_vencimiento >= payload.fecha_hoy
      ? value.fecha_vencimiento
      : null,
    cuenta: account(value.cuenta, payload),
    cuotas: validateInstallments(value.cuotas, value.monto),
    confianza: value.confianza,
  };
}

function nextMonthlyDate(today: string, day: number) {
  const year = Number(today.slice(0, 4));
  const month = Number(today.slice(5, 7)) - 1;
  for (let offset = 0; offset <= 2; offset++) {
    const candidate = new Date(0);
    candidate.setUTCFullYear(year, month + offset, day);
    if (candidate.getUTCFullYear() > 9999 || candidate.getUTCDate() !== day) {
      continue;
    }
    const iso = candidate.toISOString().slice(0, 10);
    if (iso >= today) return iso;
  }
  return null;
}

function mentionsPaymentAccount(text: string, instrument: string) {
  const name = labelWords(instrument) + " ";
  for (
    const cue of text.matchAll(
      /\b(?:con|desde|en|a(?= (?:(?:mi|la) )?cuenta\b)) /g,
    )
  ) {
    const tail = text.slice(cue.index + cue[0].length) + " ";
    if (
      tail.startsWith(name) ||
      tail.replace(/^(?:(?:mi|la|el) )?(?:(?:cuenta|tarjeta)(?: de)? )?/, "")
        .startsWith(name)
    ) return true;
  }
  return false;
}

function validateSubscription(value: unknown, payload: ActionInput) {
  check(
    exact(value, subscription.required) && money(value.monto) &&
      typeof value.aproximado === "boolean" &&
      typeof value.ingreso === "boolean" &&
      (value.frecuencia === null ||
        member(value.frecuencia, subscriptionFrequencies)) &&
      integer(value.intervalo, 1, 365) &&
      (value.proxima_fecha === null || date(value.proxima_fecha)) &&
      (value.categoria === null || typeof value.categoria === "string") &&
      confidence(value.confianza),
  );
  const text = labelWords(payload.texto);
  const explicitInterval = subscriptionInterval.exec(text);
  const monthly = monthlyDay.exec(text);
  const dayOfMonth = !explicitInterval && monthly &&
      (!pastPayment.test(text) || monthly[1] !== "el" ||
        monthly[0].endsWith("de cada mes"))
    ? Number(monthly[2])
    : null;
  let frequency = value.frecuencia;
  let count = value.intervalo;
  if (explicitInterval) {
    count = Number(explicitInterval[1]);
    const unit = explicitInterval[2];
    frequency = unit.startsWith("dia")
      ? "dias"
      : unit.startsWith("semana")
      ? count === 1 ? "semanal" : "semanas"
      : unit.startsWith("mes")
      ? count === 1 ? "mensual" : "meses"
      : count === 1
      ? "anual"
      : null;
    if (count > 365 || count < 1) frequency = null;
  } else if (dayOfMonth !== null) {
    frequency = "mensual";
  } else if (/\b(?:quincenal(?:mente)?|cada quincena)\b/.test(text)) {
    frequency = "dias";
    count = 15;
  }
  const custom = frequency === "dias" || frequency === "semanas" ||
    frequency === "meses";
  if (custom && count === null) frequency = null;
  const income = subscriptionIncome.test(text);
  const instrument = account(
    value.cuenta,
    payload,
    income ? "exclude" : undefined,
  );
  const explicitDate = payload.texto.match(/\b\d{4}-\d{2}-\d{2}\b/)?.[0];
  const merchant = groundedMerchant(
    value.comercio_dicho,
    value.comercio,
    ` ${text} `,
    true,
  );
  return {
    ...merchant,
    dominio_sugerido:
      merchant.comercio !== null || merchant.comercio_sugerido !== null
        ? cleanDomain(value.dominio_sugerido)
        : null,
    monto: value.monto,
    aproximado:
      /\b(?:aproximadamente|aproximad[oa]s?|unos|unas|mas o menos|alrededor de)\b/
        .test(text),
    cuenta: instrument !== null && mentionsPaymentAccount(text, instrument)
      ? instrument
      : null,
    categoria: !income && typeof value.categoria === "string" &&
        payload.categorias.includes(value.categoria)
      ? value.categoria
      : null,
    frecuencia: frequency,
    intervalo: frequency === null ? null : custom ? count : 1,
    dia_mes: dayOfMonth,
    proxima_fecha: dayOfMonth !== null
      ? nextMonthlyDate(payload.fecha_hoy, dayOfMonth)
      : date(explicitDate)
      ? explicitDate >= payload.fecha_hoy ? explicitDate : null
      : value.proxima_fecha && value.proxima_fecha >= payload.fecha_hoy
      ? value.proxima_fecha
      : null,
    ingreso: income,
    confianza: value.confianza,
  };
}

function validateCreditInstallmentPurchase(
  value: unknown,
  payload: ActionInput,
) {
  check(
    exact(value, creditInstallmentPurchase.required) && money(value.monto) &&
      integer(value.cuotas, 2, maxInstallments) &&
      typeof value.sin_intereses === "boolean" &&
      (value.tea === null ||
        (typeof value.tea === "number" && Number.isFinite(value.tea) &&
          value.tea >= 0 && value.tea <= 999)) &&
      (value.categoria === null || typeof value.categoria === "string") &&
      (value.fecha === null || date(value.fecha)) &&
      confidence(value.confianza),
  );
  const text = labelWords(payload.texto);
  const merchant = groundedMerchant(
    value.comercio_dicho,
    value.comercio,
    ` ${text} `,
    false,
    true,
  );
  const interestFree = value.sin_intereses || value.tea === 0;
  return {
    monto: value.monto,
    cuotas: value.cuotas,
    sin_intereses: interestFree,
    tea: interestFree ? null : value.tea,
    cuenta: account(value.cuenta, payload, "only"),
    categoria: typeof value.categoria === "string" &&
        payload.categorias.includes(value.categoria)
      ? value.categoria
      : null,
    ...merchant,
    dominio_sugerido:
      merchant.comercio !== null || merchant.comercio_sugerido !== null
        ? cleanDomain(value.dominio_sugerido)
        : null,
    producto: cleanLabel(value.producto, 120),
    fecha: value.fecha && value.fecha <= payload.fecha_hoy ? value.fecha : null,
    nota: cleanLabel(value.nota, 300),
    confianza: value.confianza,
  };
}

function validateAction(value: unknown, payload: ActionInput) {
  check(exact(value, schema.required) && member(value.accion, actions));
  const { accion, motivo } = value;
  check(accion === "ninguna" ? member(motivo, reasons) : motivo === null);
  check(
    kinds.every((kind) =>
      kind === accion ? value[kind] !== null : value[kind] === null
    ),
  );
  const movements = accion === "movimientos"
    ? validateMovements({ movimientos: value.movimientos }, payload)
    : null;
  const output = {
    accion,
    motivo,
    movimientos: movements,
    transferencia: accion === "transferencia"
      ? validateTransfer(value.transferencia, payload)
      : null,
    meta: accion === "meta" ? validateGoal(value.meta, payload) : null,
    presupuesto: accion === "presupuesto"
      ? validateBudget(value.presupuesto, payload)
      : null,
    deuda: accion === "deuda" ? validateDebt(value.deuda, payload) : null,
    suscripcion: accion === "suscripcion"
      ? validateSubscription(value.suscripcion, payload)
      : null,
    compra_en_cuotas: accion === "compra_en_cuotas"
      ? validateCreditInstallmentPurchase(value.compra_en_cuotas, payload)
      : null,
  };
  const rejection = explicitRejection(payload) ??
    (movements?.length === 0 ? "sin_accion" : null);
  return rejection
    ? {
      accion: "ninguna" as const,
      motivo: rejection,
      movimientos: null,
      transferencia: null,
      meta: null,
      presupuesto: null,
      deuda: null,
      suscripcion: null,
      compra_en_cuotas: null,
    }
    : output;
}

type Counts = {
  accion: typeof actions[number];
  movements: number;
  with_amount: number;
};

export function createInterpretActionHandler(deps: Dependencies<Counts>) {
  return createMovementAiHandler(deps, {
    input: actionInput,
    instruction,
    schema,
    validate: validateAction,
    counts: (output) => ({
      accion: output.accion,
      movements: output.movimientos?.length ?? 0,
      with_amount: output.movimientos?.filter(({ monto }) =>
        monto !== null
      ).length ??
        Number(
          (output.transferencia?.monto ?? output.meta?.monto_objetivo ??
            output.presupuesto?.limite ?? output.deuda?.monto ??
            output.suscripcion?.monto ?? output.compra_en_cuotas?.monto) !=
            null,
        ),
    }),
    maxOutputTokens: 2048,
  });
}

if (import.meta.main) {
  Deno.serve(
    createInterpretActionHandler(
      movementAiDependencies(Deno.env, "interpret-action"),
    ),
  );
}
