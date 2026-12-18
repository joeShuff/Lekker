import { NavLink, Outlet, useLocation } from "react-router";
import { Logo } from "./Logo";
import { navItems } from "./nav";
import { cx } from "./ui";

/** Pages that use the extra room on a computer. Forms and lists stay at a comfortable reading width. */
const widePages = /^\/(recipes|plan)(\/\d+)?$/;

export function Layout() {
  const wide = widePages.test(useLocation().pathname);
  return (
    <div className="min-h-dvh lg:pl-60">
      <aside className="fixed inset-y-0 left-0 z-20 hidden w-60 flex-col gap-1 border-r border-stone-200 bg-surface px-3 py-5 lg:flex">
        <Logo className="mb-6 px-3" />
        {navItems.map(({ to, label, icon: Icon }) => (
          <NavLink
            key={to}
            to={to}
            className={({ isActive }) =>
              cx(
                "flex items-center gap-3 rounded-xl px-3 py-2.5 font-medium",
                isActive ? "bg-brand-50 text-brand-700" : "text-stone-600 hover:bg-stone-100",
              )
            }
          >
            <Icon className="size-5" />
            {label}
          </NavLink>
        ))}
      </aside>
      <div className={cx("mx-auto pb-safe lg:pt-4", wide ? "max-w-2xl lg:max-w-6xl lg:px-4" : "max-w-2xl lg:max-w-3xl")}>
        <Outlet />
      </div>
      <nav className="fixed inset-x-0 bottom-0 z-20 border-t border-stone-200 bg-surface/95 backdrop-blur pb-[env(safe-area-inset-bottom)] lg:hidden">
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
