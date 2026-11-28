import {
  cleanLabel,
  confidence,
  createMovementAiHandler,
  date,
  type Dependencies,
  groundedLabel,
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
] as const;
const actions = [...kinds, "ninguna"] as const;
const reasons = ["mixta", "sin_accion", "otra_moneda"] as const;
const ideas = ["emergency", "trip", "tech", "other"] as const;
const periods = ["semanal", "mensual", "personalizado"] as const;
const directions = ["debo", "me_deben"] as const;
const frequencies = ["mensual", "quincenal", "semanal"] as const;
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
const { nullable: _nullable, ...schema } = objectField({
  accion: { type: "STRING", enum: actions },
  motivo: enumField(reasons),
  movimientos: { ...movementSchema.properties.movimientos, nullable: true },
  transferencia: transfer,
  meta: goal,
  presupuesto: budget,
  deuda: debt,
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
  "con destino tarjeta_credito; no supongas la cuenta de origen. 'Me plinearon 50' es ingreso en movimientos. " +
  "Una compra en cuotas sigue siendo un gasto en movimientos, incluso si dice 'pagué ... en cuotas'. " +
  "Ejemplo: 'Compré una tele en 12 cuotas de 100 con mi Visa' es movimientos. " +
  "Si la frase dice pagué, pago o abono junto a cuota o préstamo y no indica que se abrió una deuda, " +
  "trátala como gasto en movimientos. 'Pagué la cuota del préstamo, 480' y 'Pagué 300 del préstamo' son movimientos. " +
  "Para una deuda nueva busca verbos de apertura como me prestó, saqué un préstamo, le presté, le debo o me debe. " +
  "'Quiero ahorrar 3000 para un viaje a Cusco en julio' es meta con nombre literal 'viaje a Cusco', " +
  "idea trip y fecha límite en el próximo julio posterior a fecha_hoy. Un plan de ahorro es meta. " +
  "'No quiero gastar más de 600 al mes en comida' es presupuesto mensual con límite 600. " +
  "Un presupuesto personalizado requiere un intervalo explícito. Una frase de gasto recurrente no es un presupuesto. " +
  "'Le debo 500 a Juan, le pago el 15' es deuda con dirección debo, contraparte Juan y vencimiento el próximo día 15. " +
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

function account(value: unknown, payload: ActionInput, creditOnly = false) {
  check(value === null || typeof value === "string");
  return payload.cuentas_detalle.some(({ nombre, tipo }) =>
      nombre === value && (!creditOnly || tipo === "tarjeta_credito")
    )
    ? value
    : null;
}

const cardPayment =
  /\b(?:pago de (?:mi )?tarjeta|abono a mi tarjeta|pague (?:(?:s |us )?\d+(?: \d+)*(?: soles| dolares)? )?(?:(?:de|a) )?(?:mi )?(?:tarjeta|visa|mastercard|amex|diners))\b/;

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
  const mentioned = new Set(
    clauses.map(labelWords).map(clauseAction).filter((kind) => kind !== null),
  );
  if (mentioned.size > 1) return "mixta";
  const words = labelWords(payload.texto);
  const soles = /\b\d+ (?:soles?|pen|lucas?)\b/.test(words) ||
    /\bs\/\s*\d/i.test(payload.texto);
  const dollars = /\b\d+ (?:dolares?|usd)\b/.test(words) ||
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
  const origin = account(value.cuenta_origen, payload);
  const destination = account(
    value.cuenta_destino,
    payload,
    cardPayment.test(labelWords(payload.texto)),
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
    fecha_vencimiento: value.fecha_vencimiento,
    cuenta: account(value.cuenta, payload),
    cuotas: validateInstallments(value.cuotas, value.monto),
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
  check(movements === null || movements.length > 0);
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
  };
  const rejection = explicitRejection(payload);
  return rejection
    ? {
      accion: "ninguna" as const,
      motivo: rejection,
      movimientos: null,
      transferencia: null,
      meta: null,
      presupuesto: null,
      deuda: null,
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
            output.presupuesto?.limite ?? output.deuda?.monto) != null,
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
