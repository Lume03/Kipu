export const routes = [
  "accounts/dashboard",
  "movements/history",
  "analysis",
  "analytics",
  "planning",
  "goals",
  "goals/new",
  "budgets",
  "budgets/new",
  "debts",
  "debts/upcoming-dues",
  "recurrences",
  "recurrences/new",
  "accounts/create",
  "cards/register",
  "movements/new",
  "settings/profile",
  "settings/permissions",
  "settings/categories",
  "settings/merchant-alias-rules",
  "settings/merchant-category-preferences",
  "settings/data-privacy",
  "settings/plan-preference",
  "billing/purchase",
  "notifications/center",
  "calendar",
  "import",
] as const;

export function allowedRoute(value: unknown): value is typeof routes[number] {
  return typeof value === "string" &&
    (routes as readonly string[]).includes(value);
}
