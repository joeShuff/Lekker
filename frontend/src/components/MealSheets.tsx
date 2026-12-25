import { useRef, useState, type ReactNode } from "react";
import { Link } from "react-router";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { BookOpen, Clock, History, MessageSquare, Search, Snowflake, Users, Utensils } from "lucide-react";
import { api } from "../api/client";
import { useFeatures, useRecipes, useUnitSystem } from "../api/hooks";
import { useMenus } from "../api/menus";
import { isEaten, useAddMeal, useLastEaten } from "../api/plan";
import { useStock } from "../api/stock";
import type { Meal, RecipeSummary, Slot } from "../api/types";
import { ago, formatMinutes, todayIso } from "../lib/time";
import { PlanMenuForm } from "./MenuSheets";
import { AfterEatingSheets, MealFeedbackSheet } from "./MealFeedback";
import { Photo } from "./Photo";
import { Sheet } from "./Sheet";
import { Button, ErrorText, Field, Input, Select, Spinner, cx } from "./ui";
import { quantityLabel } from "../lib/stock";
import { shortDate } from "../lib/dates";

export const slotLabels: Record<Slot, string> = { breakfast: "Breakfast", lunch: "Lunch", dinner: "Dinner", snack: "Snack" };

export function SlotSelect({ value, onChange }: { value: Slot; onChange: (slot: Slot) => void }) {
  return (
    <Select value={value} onChange={(e) => onChange(e.target.value as Slot)}>
      {Object.entries(slotLabels).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
    </Select>
  );
}

type Source = "recipe" | "menu" | "freezer" | "other";

const sourceLabels: Record<Source, string> = { recipe: "Recipe", menu: "Menu", freezer: "Freezer", other: "Other" };

/** Plan a meal. Pass a recipe or a freezer batch to plan that; otherwise you pick. */
export function AddMealSheet({ open, onClose, date, recipe, stockItem }: {
  open: boolean;
  onClose: () => void;
  date?: string;
  recipe?: { id: number; name: string; servings: number };
  stockItem?: { id: number; name: string };
}) {
  return (
    <Sheet open={open} onClose={onClose} tall={!recipe && !stockItem} title={recipe ? `Plan ${recipe.name}` : stockItem ? `Plan ${stockItem.name}` : `Plan a meal${date ? ` for ${shortDate(date)}` : ""}`}>
      {open && <AddMealForm date={date} recipe={recipe} stockItem={stockItem} onDone={onClose} />}
    </Sheet>
  );
}

function AddMealForm({ date: initialDate, recipe, stockItem, onDone }: {
  date?: string;
  recipe?: { id: number; name: string; servings: number };
  stockItem?: { id: number; name: string };
  onDone: () => void;
}) {
  const features = useFeatures();
  const recipes = useRecipes();
  const menus = useMenus();
  const stock = useStock();
  const system = useUnitSystem();
  const add = useAddMeal();
  const fixed = !!recipe || !!stockItem;
  const [source, setSource] = useState<Source>(stockItem ? "freezer" : "recipe");
  const [date, setDate] = useState(initialDate ?? todayIso());
  const [slot, setSlot] = useState<Slot>("dinner");
  const [recipeId, setRecipeId] = useState<number | null>(recipe?.id ?? null);
  const [stockId, setStockId] = useState<number | null>(stockItem?.id ?? null);
  const [menuId, setMenuId] = useState<number | null>(null);
  const [title, setTitle] = useState("");
  const [servings, setServings] = useState(stockItem ? "2" : String(recipe?.servings ?? ""));
  const portionsInStock = (stock.data ?? []).filter((s) => !s.unit);

  const chosenRecipe = recipes.data?.find((r) => r.id === recipeId);
  const chosenMenu = menus.data?.find((m) => m.id === menuId);
  const chosenStock = portionsInStock.find((s) => s.id === stockId);

  const submit = () =>
    add.mutate(
      {
        date,
        slot,
        recipeId: source === "recipe" ? recipeId : null,
        stockItemId: source === "freezer" ? stockId : null,
        title: source === "other" ? title : null,
        servings: parseInt(servings) || null,
      },
      { onSuccess: onDone },
    );

  const chooseSource = (s: Source) => {
    setSource(s);
    setRecipeId(null);
    setStockId(null);
    setMenuId(null);
  };
  // Menus only show up here once there are some.
  const hasMenus = menus.data?.some((m) => m.dishes.length);
  const sources = (Object.keys(sourceLabels) as Source[]).filter((s) => (s !== "menu" || hasMenus) && (s !== "freezer" || features.freezer));

  const ready = source === "recipe" ? !!recipeId : source === "freezer" ? !!stockId : source === "other" && !!title.trim();

  return (
    <div className={cx("flex flex-col gap-3", !fixed && "min-h-0 flex-1")}>
      {!fixed && (
        <div className="grid shrink-0 auto-cols-fr grid-flow-col gap-1 rounded-xl bg-stone-100 p-1 text-sm">
          {sources.map((s) => (
            <button key={s} type="button" onClick={() => chooseSource(s)} className={cx("rounded-lg py-1.5", source === s ? "bg-surface shadow-sm" : "text-stone-600")}>
              {sourceLabels[s]}
            </button>
          ))}
        </div>
      )}

      {/* Pick first; the day, meal and servings follow once something is chosen. */}
      {!fixed && source === "recipe" && (
        chosenRecipe ? (
          <Chosen onChange={() => setRecipeId(null)}><RecipeRow recipe={chosenRecipe} /></Chosen>
        ) : (
          <RecipePicker onPick={(r) => { setRecipeId(r.id); setServings(String(r.servings)); }} />
        )
      )}

      {!fixed && source === "menu" && (
        chosenMenu ? (
          <div className="min-h-0 flex-1 space-y-3 overflow-y-auto">
            <Chosen onChange={() => setMenuId(null)}>
              <PickRow image={<MenuIcon />} name={chosenMenu.name} details={`For ${chosenMenu.people}`} />
            </Chosen>
            <PlanMenuForm key={chosenMenu.id} menu={chosenMenu} date={initialDate} onDone={onDone} />
          </div>
        ) : (
          <ul className={listClass}>
            {menus.data?.filter((m) => m.dishes.length).map((m) => (
              <li key={m.id}>
                <button type="button" className={rowButtonClass} onClick={() => setMenuId(m.id)}>
                  <PickRow image={<MenuIcon />} name={m.name} details={m.dishes.map((d) => recipes.data?.find((r) => r.id === d.recipeId)?.name).filter(Boolean).join(", ")} />
                </button>
              </li>
            ))}
          </ul>
        )
      )}

      {!fixed && source === "freezer" && (
        chosenStock ? (
          <Chosen onChange={() => setStockId(null)}>
            <PickRow image={<FreezerIcon />} name={chosenStock.name} details={`${quantityLabel(chosenStock, system)} · frozen ${shortDate(chosenStock.addedAt.slice(0, 10))}`} />
          </Chosen>
        ) : (
          <ul className={listClass}>
            {portionsInStock.map((s) => (
              <li key={s.id}>
                <button type="button" className={rowButtonClass} onClick={() => { setStockId(s.id); setServings("2"); }}>
                  <PickRow image={<FreezerIcon />} name={s.name} details={`${quantityLabel(s, system)} · frozen ${shortDate(s.addedAt.slice(0, 10))}`} />
                </button>
              </li>
            ))}
            {portionsInStock.length === 0 && <li className="px-3 py-4 text-stone-500">Nothing in the freezer yet.</li>}
          </ul>
        )
      )}

      {(fixed || source === "other" || ready) && (
        <>
          {source === "other" && (
            <Field label="What's on?">
              <Input value={title} onChange={(e) => setTitle(e.target.value)} placeholder="e.g. Takeaway, Out at Mum's" autoFocus />
            </Field>
          )}
    
          <div className="grid grid-cols-[4fr_3fr_2fr] gap-2">
            <Field label="Day">
              <Input type="date" value={date} onChange={(e) => setDate(e.target.value)} />
            </Field>
            <Field label="Meal">
              <SlotSelect value={slot} onChange={setSlot} />
            </Field>
            {source !== "other" && (
              <Field label={source === "freezer" ? "Portions" : "Servings"}>
                <Input inputMode="numeric" value={servings} onChange={(e) => setServings(e.target.value)} />
              </Field>
            )}
          </div>
          {source === "recipe" && chosenRecipe && servings && Number(servings) !== chosenRecipe.servings && (
            <p className="text-xs text-stone-500">The recipe serves {chosenRecipe.servings}. Shopping amounts will be scaled.</p>
          )}
          <ErrorText error={add.error} />
          <Button className="w-full" busy={add.isPending} disabled={!ready} onClick={submit}>Add to plan</Button>
        </>
      )}
    </div>
  );
}

const listClass = "min-h-40 flex-1 divide-y divide-stone-100 overflow-y-auto overscroll-contain rounded-xl bg-surface ring-1 ring-stone-100";
const rowButtonClass = "block w-full p-2 text-left hover:bg-brand-50";

/** Search and pick a recipe, other than those in [exclude]. The list fills the space it's given, so filtering never moves the search box. */
export function RecipePicker({ onPick, exclude = [] }: { onPick: (recipe: RecipeSummary) => void; exclude?: number[] }) {
  const recipes = useRecipes();
  const [query, setQuery] = useState("");
  const search = useRef<HTMLInputElement>(null);
  const list = useRef<HTMLUListElement>(null);
  const q = query.trim().toLowerCase();
  const matches = (recipes.data ?? []).filter((r) => !exclude.includes(r.id) && r.name.toLowerCase().includes(q));

  return (
    <>
      <div className="relative shrink-0">
        <Search className="pointer-events-none absolute top-3 left-3 size-5 text-stone-400" />
        <Input
          ref={search}
          className="pl-10"
          placeholder="Search recipes"
          aria-label="Search recipes"
          value={query}
          onChange={(e) => {
            setQuery(e.target.value);
            if (list.current) list.current.scrollTop = 0;
          }}
        />
      </div>
      <ErrorText error={recipes.error} />
      {/* Dragging the list puts the phone's keyboard away, as it covers the end of the list. */}
      <ul ref={list} className={listClass} onTouchMove={() => search.current?.blur()}>
        {recipes.isPending && <li><Spinner /></li>}
        {matches.map((r) => (
          <li key={r.id}>
            <button type="button" className={rowButtonClass} onClick={() => onPick(r)}><RecipeRow recipe={r} /></button>
          </li>
        ))}
        {recipes.data && matches.length === 0 && <li className="px-3 py-4 text-stone-500">No recipes match.</li>}
      </ul>
    </>
  );
}

function RecipeRow({ recipe }: { recipe: RecipeSummary }) {
  const eaten = useLastEaten().data?.get(recipe.id);
  return (
    <PickRow
      image={recipe.coverPhotoId ? <Photo id={recipe.coverPhotoId} thumb className="size-14 shrink-0 rounded-lg" /> : null}
      name={recipe.name}
      details={(!!recipe.totalMinutes || eaten) && (
        <>
          {!!recipe.totalMinutes && <span className="flex items-center gap-1"><Clock className="size-3.5" /> {formatMinutes(recipe.totalMinutes)}</span>}
          {eaten && <span className="flex items-center gap-1"><History className="size-3.5" /> Eaten {ago(eaten)}</span>}
        </>
      )}
    />
  );
}

function MenuIcon() {
  return <span className="flex size-14 shrink-0 items-center justify-center rounded-lg bg-brand-50 text-brand-600"><Utensils className="size-6" /></span>;
}

function FreezerIcon() {
  return <span className="flex size-14 shrink-0 items-center justify-center rounded-lg bg-sky-50 text-sky-600"><Snowflake className="size-6" /></span>;
}

function PickRow({ image, name, details }: { image: ReactNode; name: string; details?: ReactNode }) {
  return (
    <span className="flex items-center gap-3">
      {image}
      <span className="min-w-0 flex-1">
        <span className="line-clamp-3 leading-snug font-medium">{name}</span>
        {details && <span className="mt-0.5 flex flex-wrap gap-x-3 text-sm text-stone-500">{details}</span>}
      </span>
    </span>
  );
}

/** The picked recipe or freezer batch, with a way back to the list. */
function Chosen({ onChange, children }: { onChange: () => void; children: ReactNode }) {
  return (
    <div className="flex shrink-0 items-center gap-2 rounded-xl bg-surface p-2 ring-1 ring-stone-100">
      <div className="min-w-0 flex-1">{children}</div>
      <Button variant="ghost" className="px-3" onClick={onChange}>Change</Button>
    </div>
  );
}

export function MealSheet({ meal, onClose }: { meal: Meal | null; onClose: () => void }) {
  return (
    <Sheet open={!!meal} onClose={onClose} title={meal?.title ?? ""}>
      {meal && <MealForm key={meal.id} meal={meal} onClose={onClose} />}
    </Sheet>
  );
}

function MealForm({ meal, onClose }: { meal: Meal; onClose: () => void }) {
  const qc = useQueryClient();
  const [date, setDate] = useState(meal.date);
  const [slot, setSlot] = useState<Slot>(meal.slot);
  const [servings, setServings] = useState(meal.servings?.toString() ?? "");
  const [note, setNote] = useState(meal.note ?? "");
  // After marking it eaten: "How was it?", then the leftovers.
  const [after, setAfter] = useState<Meal | null>(null);
  const [feedbackOpen, setFeedbackOpen] = useState(false);
  const eaten = isEaten(meal);
  const refresh = () => {
    qc.invalidateQueries({ queryKey: ["plan"] });
    qc.invalidateQueries({ queryKey: ["stock"] });
  };
  const save = useMutation({
    mutationFn: () => api.patch(`/api/meal-plan/${meal.id}`, { date, slot, servings: parseInt(servings) || null, note }),
    onSuccess: () => { refresh(); onClose(); },
  });
  const done = useMutation({
    mutationFn: (d: boolean) => api.post<Meal>(`/api/meal-plan/${meal.id}/done`, { done: d }),
    onSuccess: (m) => {
      refresh();
      if (m.done) setAfter(m);
      else onClose();
    },
  });
  const remove = useMutation({ mutationFn: () => api.delete(`/api/meal-plan/${meal.id}`), onSuccess: () => { refresh(); onClose(); } });
  // A past meal is part of the recipe's history, so removing it removes that too.
  const confirmRemove = () =>
    meal.date >= todayIso() ||
    confirm(`Remove ${meal.title} from ${shortDate(meal.date)}? It counts as eaten, so this also removes it from the recipe's history${meal.comment || meal.photoIds.length ? ", with its comment and photos" : ""}.`);

  return (
    <div className="space-y-3">
      {meal.recipeId && (
        <Link to={`/recipes/${meal.recipeId}`} className="flex items-center gap-2 text-brand-700 underline">
          <BookOpen className="size-4" /> Open recipe
        </Link>
      )}
      {meal.stockItemId && (
        <p className="flex items-center gap-2 text-sm text-sky-800">
          <Snowflake className="size-4" />
          {meal.stockGone ? "That freezer batch has been used up." : `From the freezer: ${meal.servings ?? 1} portion(s) come out when you mark it eaten.`}
        </p>
      )}
      <div className="grid grid-cols-3 gap-2">
        <Field label="Day"><Input type="date" value={date} onChange={(e) => setDate(e.target.value)} /></Field>
        <Field label="Meal">
          <SlotSelect value={slot} onChange={setSlot} />
        </Field>
        {meal.recipeId && (
          <Field label={meal.stockItemId ? "Portions" : "Servings"}>
            <div className="relative">
              <Users className="pointer-events-none absolute top-3 left-2 size-4 text-stone-400" />
              <Input className="pl-7" inputMode="numeric" value={servings} onChange={(e) => setServings(e.target.value)} />
            </div>
          </Field>
        )}
      </div>
      <Field label="Note"><Input value={note} onChange={(e) => setNote(e.target.value)} /></Field>
      {eaten && (
        <button type="button" className="flex w-full items-start gap-2 rounded-xl bg-surface p-3 text-left text-sm ring-1 ring-stone-200" onClick={() => setFeedbackOpen(true)}>
          <MessageSquare className="mt-0.5 size-4 shrink-0 text-brand-600" />
          <span className="flex-1">
            {meal.comment ? <span className="text-stone-700">{meal.comment}</span> : <span className="text-brand-700">How was it? Add a comment or photo</span>}
            {meal.photoIds.length > 0 && (
              <span className="mt-2 flex gap-1">
                {meal.photoIds.map((p) => <Photo key={p} id={p} thumb className="size-12 rounded-lg" />)}
              </span>
            )}
          </span>
        </button>
      )}
      <ErrorText error={save.error ?? done.error ?? remove.error} />
      <Button variant={meal.done ? "secondary" : "primary"} className="w-full" busy={done.isPending} onClick={() => done.mutate(!meal.done)}>
        {meal.done ? "Not eaten yet" : "Mark as eaten"}
      </Button>
      <div className="flex gap-2">
        <Button variant="danger" onClick={() => confirmRemove() && remove.mutate()} busy={remove.isPending}>Remove</Button>
        <Button variant="secondary" className="flex-1" onClick={() => save.mutate()} busy={save.isPending}>Save changes</Button>
      </div>
      <AfterEatingSheets meal={after} onClose={() => { setAfter(null); onClose(); }} />
      <MealFeedbackSheet meal={meal} open={feedbackOpen} onClose={() => setFeedbackOpen(false)} />
    </div>
  );
}
