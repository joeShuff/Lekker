import type { LucideIcon } from "lucide-react";
import { BookOpen, Settings } from "lucide-react";

export interface NavItem {
  to: string;
  label: string;
  icon: LucideIcon;
}

/** Bottom navigation, in display order. */
export const navItems: NavItem[] = [
  { to: "/recipes", label: "Recipes", icon: BookOpen },
  { to: "/settings", label: "Household", icon: Settings },
];
