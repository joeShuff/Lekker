import type { LucideIcon } from "lucide-react";
import type { Feature, Features } from "../api/types";
import { BookOpen, CalendarDays, ShoppingCart, Snowflake } from "lucide-react";

export interface NavItem {
  to: string;
  label: string;
  icon: LucideIcon;
  /** Hidden when the household has this turned off. */
  feature?: Feature;
}

/** Main navigation, in display order: bottom tabs on phones, sidebar on wide screens. The user menu follows them. */
export const navItems: NavItem[] = [
  { to: "/plan", label: "Plan", icon: CalendarDays, feature: "plan" },
  { to: "/recipes", label: "Recipes", icon: BookOpen },
  { to: "/shopping", label: "Shopping", icon: ShoppingCart, feature: "shopping" },
  { to: "/stock", label: "Freezer", icon: Snowflake, feature: "freezer" },
];

export const shownNavItems = (features: Features) => navItems.filter((i) => !i.feature || features[i.feature]);

