import { useState } from "react";
import { Plus, Utensils, X } from "lucide-react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { api } from "../api/client";
import { useRecipes } from "../api/hooks";
import { useDeleteMenu, usePlanMenu, useSaveMenu } from "../api/menus";
import { isEaten } from "../api/plan";
import type { Meal, Menu, MenuDish, Slot } from "../api/types";
import { shortDate } from "../lib/dates";
import { scaleServings, type PlanEntry } from "../lib/menus";
import { todayIso } from "../lib/time";
import { RecipePicker, SlotSelect } from "./MealSheets";
import { Photo } from "./Photo";
import { Sheet } from "./Sheet";
import { UsesUp } from "./UseSoon";
import { Button, ErrorText, Field, IconButton, Input, TickBox, cx } from "./ui";

/** What a new menu starts with, when it's made from meals on the plan. */
export interface MenuDraft {
  name: string;
  people: number;
  dishes: MenuDish[];
  fromMeals: number[];
}

/** Make a menu, or change one. */
export function MenuSheet({ open, onClose, menu, draft, onSaved, onDeleted }: {
  open: boolean;
  onClose: () => void;
  /** The menu to change. Without it, a new one is made. */
  menu?: Menu;
  draft?: MenuDraft;
  onSaved?: (menu: Menu) => void;
  onDeleted?: () => void;
}) {
  const [picking, setPicking] = useState(false);
  const close = () => {
    setPicking(false);
    onClose();
  };
  return (
    <Sheet open={open} onClose={picking ? () => setPicking(false) : close} tall={picking} title={picking ? "Add a dish" : menu ? "Edit menu" : draft ? "Save as a menu" : "New menu"}>
      {open && <MenuForm menu={menu} draft={draft} picking={picking} setPicking={setPicking} onSaved={(m) => { onSaved?.(m); close(); }} onDeleted={onDeleted} />}
    </Sheet>
  );
}

function MenuForm({ menu, draft, picking, setPicking, onSaved, onDeleted }: {
  menu?: Menu;
  draft?: MenuDraft;
  picking: boolean;
  setPicking: (picking: boolean) => void;
  onSaved: (menu: Menu) => void;
  onDeleted?: () => void;
}) {
  const recipes = useRecipes();
  const save = useSaveMenu(menu?.id);
  const remove = useDeleteMenu();
  const from = menu ?? draft;
  const [name, setName] = useState(from?.name ?? "");
  const [people, setPeople] = useState(String(from?.people ?? 4));
  const [dishes, setDishes] = useState(() => (from?.dishes ?? []).map((d) => ({ recipeId: d.recipeId, servings: String(d.servings) })));

  if (picking) {
    return (
      <div className="flex min-h-0 flex-1 flex-col gap-3">
        <RecipePicker
          exclude={dishes.map((d) => d.recipeId)}
          onPick={(r) => {
            setDishes([...dishes, { recipeId: r.id, servings: String(Math.min(100, r.servings)) }]);
            setPicking(false);
          }}
        />
      </div>
    );
  }

  const submit = () =>
    save.mutate(
      {
        name,
        people: parseInt(people) || 0,
        dishes: dishes.map((d) => ({ recipeId: d.recipeId, servings: parseInt(d.servings) || 0 })),
        // Only the dishes that are staying become the menu on the plan.
        fromMeals: draft?.fromMeals.filter((_, i) => dishes.some((d) => d.recipeId === draft.dishes[i].recipeId)),
      },
      { onSuccess: onSaved },
    );

  return (
    <div className="space-y-3">
      <div className="grid grid-cols-[1fr_7rem] gap-2">
        <Field label="Name"><Input value={name} onChange={(e) => setName(e.target.value)} placeholder="e.g. Curry night" /></Field>
        <Field label="For how many"><Input inputMode="numeric" value={people} onChange={(e) => setPeople(e.target.value)} /></Field>
      </div>
      <div className="flex items-end text-sm font-medium text-stone-700">
        <span className="flex-1">Dishes</span>
        {dishes.length > 0 && <span className="pr-13">Servings</span>}
      </div>
      {dishes.length > 0 && (
        <ul className="divide-y divide-stone-100 rounded-2xl bg-surface ring-1 ring-stone-100">
          {dishes.map((d) => {
            const recipe = recipes.data?.find((r) => r.id === d.recipeId);
            const title = recipe?.name ?? "";
            return (
              <li key={d.recipeId} className="flex items-center gap-3 py-2 pr-1 pl-3">
                <Photo id={recipe?.coverPhotoId} thumb className="size-11 shrink-0 rounded-lg [&_svg]:size-5" />
                <span className="line-clamp-2 min-w-0 flex-1 leading-snug font-medium">{title}</span>
                <Input
                  className="w-14 px-2 text-center"
                  inputMode="numeric"
                  aria-label={`Servings of ${title}`}
                  value={d.servings}
                  onChange={(e) => setDishes(dishes.map((o) => (o === d ? { ...d, servings: e.target.value } : o)))}
                />
                <IconButton aria-label={`Remove ${title}`} onClick={() => setDishes(dishes.filter((o) => o !== d))}><X className="size-4" /></IconButton>
              </li>
            );
          })}
        </ul>
      )}
      <Button variant="ghost" className="px-2" onClick={() => setPicking(true)}><Plus className="size-4" /> Add a dish</Button>
      {dishes.length > 1 && <p className="text-xs text-stone-500">Set how much of each dish you make for that many people. Planning it for more or fewer scales them all.</p>}
      <ErrorText error={save.error ?? remove.error} />
      <div className="flex gap-2">
        {menu && (
          <Button
            variant="danger"
            busy={remove.isPending}
            onClick={() => confirm(`Delete ${menu.name}? Its recipes stay.`) && remove.mutate(menu.id, { onSuccess: onDeleted })}
          >
            Delete
          </Button>
        )}
        <Button className="flex-1" busy={save.isPending} disabled={!name.trim() || dishes.length === 0} onClick={submit}>Save menu</Button>
      </div>
    </div>
  );
}

/** Put a menu on the plan. */
export function PlanMenuSheet({ open, onClose, menu }: { open: boolean; onClose: () => void; menu: Menu }) {
  return (
    <Sheet open={open} onClose={onClose} title={`Plan ${menu.name}`}>
      {open && <PlanMenuForm menu={menu} onDone={onClose} />}
    </Sheet>
  );
}

export function PlanMenuForm({ menu, date: initialDate, onDone }: { menu: Menu; date?: string; onDone: () => void }) {
  const recipes = useRecipes();
  const plan = usePlanMenu(menu.id);
  const [date, setDate] = useState(initialDate ?? todayIso());
  const [slot, setSlot] = useState<Slot>("dinner");
  const [people, setPeople] = useState(String(menu.people));
  const [skipped, setSkipped] = useState<Set<number>>(new Set());
  const n = parseInt(people) || menu.people;
  const toggle = (id: number) => {
    const next = new Set(skipped);
    if (!next.delete(id)) next.add(id);
    setSkipped(next);
  };

  return (
    <div className="space-y-3">
      <div className="grid grid-cols-[4fr_3fr_2fr] gap-2">
        <Field label="Day"><Input type="date" value={date} onChange={(e) => setDate(e.target.value)} /></Field>
        <Field label="Meal"><SlotSelect value={slot} onChange={setSlot} /></Field>
        <Field label="People"><Input inputMode="numeric" value={people} onChange={(e) => setPeople(e.target.value)} /></Field>
      </div>
      {n !== menu.people && (
        <p className="text-xs text-stone-500">This menu is for {menu.people}, so every dish and its shopping is scaled for {n}.</p>
      )}
      <ul className="divide-y divide-stone-100 rounded-2xl bg-surface ring-1 ring-stone-100">
        {menu.dishes.map((d) => {
          const recipe = recipes.data?.find((r) => r.id === d.recipeId);
          const on = !skipped.has(d.recipeId);
          const servings = scaleServings(d.servings, menu.people, n);
          return (
            <li key={d.recipeId}>
              <button type="button" role="checkbox" aria-checked={on} className="flex w-full items-center gap-3 px-3 py-2 text-left" onClick={() => toggle(d.recipeId)}>
                <TickBox on={on} />
                <Photo id={recipe?.coverPhotoId} thumb className={cx("size-11 shrink-0 rounded-lg [&_svg]:size-5", !on && "opacity-50")} />
                <span className={cx("min-w-0 flex-1", !on && "text-stone-400")}>
                  <span className="block leading-snug font-medium">{recipe?.name}</span>
                  <span className="block text-xs text-stone-500">
                    {servings} {servings === 1 ? "serving" : "servings"}{servings !== d.servings && `, ${servings > d.servings ? "up" : "down"} from ${d.servings}`}
                  </span>
                </span>
              </button>
            </li>
          );
        })}
      </ul>
      <p className="text-xs text-stone-500">Untick a dish to leave it out this time. The saved menu stays the same.</p>
      <ErrorText error={plan.error} />
      <Button
        className="w-full"
        busy={plan.isPending}
        disabled={!date || skipped.size >= menu.dishes.length}
        onClick={() => plan.mutate({ date, slot, people: n, skipRecipes: [...skipped] }, { onSuccess: onDone })}
      >
        Add to plan
      </Button>
    </div>
  );
}

/** A menu on the plan: change it as a whole, or open one of its dishes. */
export function PlannedMenuSheet({ entry, onClose, onOpenDish }: { entry: PlanEntry | null; onClose: () => void; onOpenDish: (meal: Meal) => void }) {
  return (
    <Sheet open={!!entry?.menu} onClose={onClose} title={entry?.title ?? ""}>
      {entry?.menu && <PlannedMenuForm key={entry.key} entry={entry} menu={entry.menu} onClose={onClose} onOpenDish={onOpenDish} />}
    </Sheet>
  );
}

function PlannedMenuForm({ entry, menu, onClose, onOpenDish }: { entry: PlanEntry; menu: NonNullable<Meal["menu"]>; onClose: () => void; onOpenDish: (meal: Meal) => void }) {
  const qc = useQueryClient();
  const [date, setDate] = useState(entry.date);
  const [slot, setSlot] = useState<Slot>(entry.slot);
  const [people, setPeople] = useState(String(menu.people));
  const path = `/api/meal-plan/menus/${menu.id}`;
  const onSuccess = () => {
    qc.invalidateQueries({ queryKey: ["plan"] });
    qc.invalidateQueries({ queryKey: ["stock"] });
    onClose();
  };
  const save = useMutation({ mutationFn: () => api.patch(path, { date, slot, people: parseInt(people) || null }), onSuccess });
  const done = useMutation({ mutationFn: (d: boolean) => api.post(`${path}/done`, { done: d }), onSuccess });
  const remove = useMutation({ mutationFn: () => api.delete(path), onSuccess });
  const allDone = entry.meals.every((m) => m.done);
  // Past meals are their recipes' history, so removing them removes that too.
  const confirmRemove = () =>
    !entry.meals.some((m) => isEaten(m)) ||
    confirm(`Remove ${entry.title} from ${shortDate(entry.date)}? It counts as eaten, so this also removes it from its recipes' history, with any comments and photos.`);

  return (
    <div className="space-y-3">
      <ul className="divide-y divide-stone-100 overflow-hidden rounded-2xl bg-surface ring-1 ring-stone-100">
        {entry.meals.map((m) => (
          <li key={m.id}>
            <button type="button" className="flex w-full items-center gap-3 px-3 py-2 text-left hover:bg-brand-50" onClick={() => onOpenDish(m)}>
              <DishRow meal={m} />
            </button>
          </li>
        ))}
      </ul>
      <div className="grid grid-cols-[4fr_3fr_2fr] gap-2">
        <Field label="Day"><Input type="date" value={date} onChange={(e) => setDate(e.target.value)} /></Field>
        <Field label="Meal"><SlotSelect value={slot} onChange={setSlot} /></Field>
        <Field label="People"><Input inputMode="numeric" value={people} onChange={(e) => setPeople(e.target.value)} /></Field>
      </div>
      <ErrorText error={save.error ?? done.error ?? remove.error} />
      <Button variant={allDone ? "secondary" : "primary"} className="w-full" busy={done.isPending} onClick={() => done.mutate(!allDone)}>
        {allDone ? "Not eaten yet" : "Mark all as eaten"}
      </Button>
      <div className="flex gap-2">
        <Button variant="danger" busy={remove.isPending} onClick={() => confirmRemove() && remove.mutate()}>Remove</Button>
        <Button variant="secondary" className="flex-1" busy={save.isPending} disabled={!date} onClick={() => save.mutate()}>Save changes</Button>
      </div>
    </div>
  );
}

/** A dish in a planned menu. Set compact on the plan, whose days are narrow columns on a computer. */
function DishRow({ meal: m, compact }: { meal: Meal; compact?: boolean }) {
  return (
    <>
      <Photo id={m.coverPhotoId} thumb className={cx("size-9 shrink-0 rounded-lg [&_svg]:size-4", compact && "lg:size-6 lg:rounded-md")} />
      <span className={cx("line-clamp-2 min-w-0 flex-1 text-sm leading-snug", compact && "lg:line-clamp-3 lg:text-xs lg:wrap-anywhere", m.done && "text-stone-400 line-through")}>{m.title}</span>
      {m.servings && <span className={cx("shrink-0 text-xs text-stone-500", compact && "lg:hidden")}>{m.servings} {m.servings === 1 ? "serving" : "servings"}</span>}
    </>
  );
}

/** A menu's card on the plan, with its dishes and the food to use soon that they need. */
export function PlannedMenuCard({ entry, usesUp }: { entry: PlanEntry; usesUp: string[] }) {
  return (
    <div className="w-full rounded-xl bg-brand-50 p-3 lg:p-2">
      <div className="flex items-center gap-2 lg:flex-wrap lg:gap-x-1.5 lg:gap-y-0">
        <Utensils className="size-4 shrink-0 text-brand-700 lg:hidden" />
        <span className="min-w-0 flex-1 truncate font-semibold lg:basis-full lg:text-sm lg:whitespace-normal">{entry.title}</span>
        <span className="shrink-0 text-xs text-stone-600">for {entry.menu?.people}</span>
      </div>
      <ul className="mt-2 space-y-2">
        {entry.meals.map((m) => <li key={m.id} className="flex items-center gap-2.5 lg:gap-1.5"><DishRow meal={m} compact /></li>)}
      </ul>
      {usesUp.length > 0 && <div className="mt-2"><UsesUp names={usesUp} /></div>}
    </div>
  );
}
