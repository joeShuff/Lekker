import type { MessageDescriptor } from "@lingui/core";
import { msg } from "@lingui/core/macro";
import type { LucideIcon } from "lucide-react";
import type { Feature, Features } from "../api/types";
import { BookOpen, CalendarDays, ShoppingCart, Snowflake } from "lucide-react";

export interface NavItem {
  to: string;
  label: MessageDescriptor;
  icon: LucideIcon;
  /** Hidden when the household has this turned off. */
  feature?: Feature;
}

/** Main navigation, in display order: bottom tabs on phones, sidebar on wide screens. The user menu follows them. */
export const navItems: NavItem[] = [
  { to: "/plan", label: msg`Plan`, icon: CalendarDays, feature: "plan" },
  { to: "/recipes", label: msg`Recipes`, icon: BookOpen },
  { to: "/shopping", label: msg`Shopping`, icon: ShoppingCart, feature: "shopping" },
  { to: "/stock", label: msg`Freezer`, icon: Snowflake, feature: "freezer" },
];

export const shownNavItems = (features: Features) => navItems.filter((i) => !i.feature || features[i.feature]);

