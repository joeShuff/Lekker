import { NavLink } from "react-router";
import { useFeatures } from "../api/hooks";
import { cx } from "./ui";

/** Switches the Recipes page between single recipes and menus. Menus are for the plan, so they go when it's turned off. */
export function RecipeTabs() {
  if (!useFeatures().plan) return null;
  return (
    <nav aria-label="Recipes and menus" className="grid grid-cols-2 gap-1 rounded-xl bg-stone-100 p-1 text-center text-sm font-medium lg:max-w-sm">
      {[["/recipes", "Recipes"], ["/recipes/menus", "Menus"]].map(([to, label]) => (
        <NavLink key={to} to={to} end replace className={({ isActive }) => cx("rounded-lg py-2", isActive ? "bg-surface shadow-sm" : "text-stone-600")}>{label}</NavLink>
      ))}
    </nav>
  );
}
