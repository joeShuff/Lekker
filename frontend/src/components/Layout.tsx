import { NavLink, Outlet } from "react-router";
import { navItems } from "./nav";
import { cx } from "./ui";

export function Layout() {
  return (
    <div className="mx-auto min-h-dvh max-w-2xl pb-safe">
      <Outlet />
      <nav className="fixed inset-x-0 bottom-0 z-20 border-t border-stone-200 bg-surface/95 backdrop-blur pb-[env(safe-area-inset-bottom)]">
        <div className="mx-auto flex max-w-2xl">
          {navItems.map(({ to, label, icon: Icon }) => (
            <NavLink
              key={to}
              to={to}
              className={({ isActive }) =>
                cx(
                  "flex flex-1 flex-col items-center gap-0.5 py-2 text-xs",
                  isActive ? "text-brand-600" : "text-stone-500",
                )
              }
            >
              <Icon className="size-5" />
              {label}
            </NavLink>
          ))}
        </div>
      </nav>
    </div>
  );
}
