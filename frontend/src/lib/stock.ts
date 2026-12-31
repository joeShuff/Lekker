import { t } from "@lingui/core/macro";
import type { StockItem, UnitSystem } from "../api/types";
import { formatNumber, formatQuantity } from "./units";

/** "2 portions" or "500g". */
export function quantityLabel(item: Pick<StockItem, "quantity" | "unit">, system: UnitSystem) {
  if (item.unit) return formatQuantity(item.quantity, item.unit, system);
  const count = formatNumber(item.quantity, true);
  return item.quantity === 1 ? t`${count} portion` : t`${count} portions`;
}
