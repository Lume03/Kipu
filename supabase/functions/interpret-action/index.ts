import {
  actionInput,
  actionInstruction,
  actionSchema,
  validateAction,
} from "../_shared/action-ai.ts";
import {
  createMovementAiHandler,
  type Dependencies,
  movementAiDependencies,
} from "../_shared/movement-ai.ts";

type Counts = {
  accion: ReturnType<typeof validateAction>["accion"];
  movements: number;
  with_amount: number;
};

export function createInterpretActionHandler(deps: Dependencies<Counts>) {
  return createMovementAiHandler(deps, {
    input: actionInput,
    instruction: actionInstruction,
    schema: actionSchema,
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
