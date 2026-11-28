import {
  createMovementAiHandler,
  type Dependencies,
  movementAiDependencies,
  movementInput,
  movementRules,
  movementSchema,
  untrustedInputRules,
  validateMovements,
} from "../_shared/movement-ai.ts";

const instruction = "Extrae movimientos financieros de una frase en español. " +
  untrustedInputRules + "Devuelve movimientos vacíos si no hay movimiento. " +
  "Usa solo la moneda indicada; si la frase dice otra moneda, devuelve una lista vacía. " +
  movementRules;

export function createParseMovementHandler(deps: Dependencies) {
  return createMovementAiHandler(deps, {
    input: movementInput,
    instruction,
    schema: movementSchema,
    validate: (value, payload) => ({
      movimientos: validateMovements(value, payload),
    }),
    counts: ({ movimientos }) => ({
      movements: movimientos.length,
      with_amount: movimientos.filter((movement) =>
        movement.monto !== null
      ).length,
    }),
    maxOutputTokens: 1024,
  });
}

if (import.meta.main) {
  Deno.serve(
    createParseMovementHandler(
      movementAiDependencies(Deno.env, "parse-movement"),
    ),
  );
}
