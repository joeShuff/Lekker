import { i18n } from "@lingui/core";
import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useEffect, useRef, useState } from "react";
import { NavLink, Outlet, useLocation } from "react-router";
import { Home, UserRound, UserRoundCog } from "lucide-react";
import { useFeatures, useMe } from "../api/hooks";
import { ErrorBoundary } from "./ErrorBoundary";
import { Logo } from "./Logo";
import { shownNavItems } from "./nav";
import { TimerBar } from "./TimerBar";
import { cx } from "./ui";

/** Pages that use the extra room on a computer. Forms and lists stay at a comfortable reading width. */
const widePages = /^\/(recipes|plan)(\/\d+)?$/;

export function Layout() {
  const navItems = shownNavItems(useFeatures());
  const { pathname } = useLocation();
  const wide = widePages.test(pathname);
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
            {i18n._(label)}
          </NavLink>
        ))}
        <UserMenu
          className="mt-auto"
          buttonClass="flex w-full items-center gap-3 rounded-xl px-3 py-2.5 font-medium"
          menuClass="bottom-full left-0 mb-2 w-full"
          showName
        />
      </aside>
      <div className={cx("mx-auto pb-safe lg:pt-4", wide ? "max-w-2xl lg:max-w-6xl lg:px-4" : "max-w-2xl lg:max-w-3xl")}>
        <ErrorBoundary resetKey={pathname}>
          <Outlet />
        </ErrorBoundary>
        <TimerBar />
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
              {i18n._(label)}
            </NavLink>
          ))}
          <UserMenu
            className="flex flex-1"
            buttonClass="flex flex-1 flex-col items-center gap-0.5 py-2 text-xs"
            menuClass="bottom-full right-2 mb-2 w-60"
          />
        </div>
      </nav>
    </div>
  );
}

const userPages = ["/account", "/household"];

/** The user icon: opens account and household settings. At the bottom of the sidebar, and the last tab on phones. */
function UserMenu({ className, buttonClass, menuClass, showName }: { className?: string; buttonClass: string; menuClass: string; showName?: boolean }) {
  const me = useMe().data;
  const { pathname } = useLocation();
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);
  const active = userPages.some((p) => pathname.startsWith(p));

  useEffect(() => setOpen(false), [pathname]);
  useEffect(() => {
    if (!open) return;
    const close = (e: PointerEvent) => {
      if (!ref.current?.contains(e.target as Node)) setOpen(false);
    };
    const escape = (e: KeyboardEvent) => e.key === "Escape" && setOpen(false);
    document.addEventListener("pointerdown", close);
    document.addEventListener("keydown", escape);
    return () => {
      document.removeEventListener("pointerdown", close);
      document.removeEventListener("keydown", escape);
    };
  }, [open]);

  const item = ({ isActive }: { isActive: boolean }) =>
    cx("flex items-center gap-3 rounded-lg px-3 py-2.5 text-sm font-medium", isActive ? "bg-brand-50 text-brand-700" : "text-stone-700 hover:bg-stone-100");

  return (
    <div ref={ref} className={cx("relative", className)}>
      {open && (
        <div role="menu" className={cx("absolute z-30 space-y-0.5 rounded-xl bg-surface p-1.5 shadow-lg ring-1 ring-stone-200", menuClass)}>
          <NavLink role="menuitem" to="/account" className={item}>
            <UserRoundCog className="size-5" /> <Trans>Account settings</Trans>
          </NavLink>
          <NavLink role="menuitem" to="/household" className={item}>
            <Home className="size-5" /> <Trans>Household settings</Trans>
          </NavLink>
        </div>
      )}
      <button
        type="button"
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={() => setOpen((o) => !o)}
        className={cx(buttonClass, active || open ? "text-brand-600" : "text-stone-500 lg:text-stone-600", showName && !(active || open) && "hover:bg-stone-100", showName && (active || open) && "bg-brand-50 text-brand-700")}
      >
        <UserRound className="size-5" />
        <span className={showName ? "min-w-0 truncate" : undefined}>{showName ? (me?.displayName ?? t`You`) : t`You`}</span>
      </button>
    </div>
  );
}
