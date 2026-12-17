import type { LucideIcon } from "lucide-react";
import { Settings } from "lucide-react";

export interface NavItem {
  to: string;
  label: string;
  icon: LucideIcon;
}

/** Bottom navigation, in display order. */
export const navItems: NavItem[] = [{ to: "/settings", label: "Household", icon: Settings }];
