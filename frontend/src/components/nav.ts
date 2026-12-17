import type { LucideIcon } from "lucide-react";
import { BookOpen, CalendarDays, Settings, ShoppingCart, Snowflake } from "lucide-react";

export interface NavItem {
  to: string;
  label: string;
  icon: LucideIcon;
}

/** Bottom navigation, in display order. */
export const navItems: NavItem[] = [
  { to: "/plan", label: "Plan", icon: CalendarDays },
  { to: "/recipes", label: "Recipes", icon: BookOpen },
  { to: "/shopping", label: "Shopping", icon: ShoppingCart },
  { to: "/stock", label: "Freezer", icon: Snowflake },
  { to: "/settings", label: "Household", icon: Settings },
];
