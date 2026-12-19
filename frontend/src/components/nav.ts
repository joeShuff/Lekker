import type { LucideIcon } from "lucide-react";
import { BookOpen, CalendarDays, ShoppingCart, Snowflake } from "lucide-react";

export interface NavItem {
  to: string;
  label: string;
  icon: LucideIcon;
}

/** Main navigation, in display order: bottom tabs on phones, sidebar on wide screens. The user menu follows them. */
export const navItems: NavItem[] = [
  { to: "/plan", label: "Plan", icon: CalendarDays },
  { to: "/recipes", label: "Recipes", icon: BookOpen },
  { to: "/shopping", label: "Shopping", icon: ShoppingCart },
  { to: "/stock", label: "Freezer", icon: Snowflake },
];
