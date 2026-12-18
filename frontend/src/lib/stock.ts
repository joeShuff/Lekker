import type { StockItem, UnitSystem } from "../api/types";
import { formatNumber, formatQuantity } from "./units";

/** "2 portions" or "500g". */
export function quantityLabel(item: Pick<StockItem, "quantity" | "unit">, system: UnitSystem) {
  if (item.unit) return formatQuantity(item.quantity, item.unit, system);
  return `${formatNumber(item.quantity, true)} ${item.quantity === 1 ? "portion" : "portions"}`;
}
