import { useState } from "react";
import { Link } from "react-router";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { BookOpen, MessageSquare, Snowflake, Users } from "lucide-react";
import { api } from "../api/client";
import { useRecipes, useUnitSystem } from "../api/hooks";
import { isEaten, useAddMeal } from "../api/plan";
import { useStock } from "../api/stock";
import type { Meal, Slot } from "../api/types";
import { changed } from "../lib/changed";
import { todayIso } from "../lib/time";
import { AfterEatingSheets, MealFeedbackSheet } from "./MealFeedback";
import { Photo } from "./Photo";
import { Sheet } from "./Sheet";
import { Button, ErrorText, Field, Input, Select, cx } from "./ui";
import { quantityLabel } from "../lib/stock";
import { shortDate } from "../lib/dates";

export const slotLabels: Record<Slot, string> = { breakfast: "Breakfast", lunch: "Lunch", dinner: "Dinner", snack: "Snack" };

type Source = "recipe" | "freezer" | "other";

/** Plan a meal. Pass a recipe or a freezer batch to plan that; otherwise you pick. */
export function AddMealSheet({ open, onClose, date, recipe, stockItem }: {
  open: boolean;
  onClose: () => void;
  date?: string;
  recipe?: { id: number; name: string; servings: number };
  stockItem?: { id: number; name: string };
}) {
  return (
    <Sheet open={open} onClose={onClose} title={recipe ? `Plan ${recipe.name}` : stockItem ? `Plan ${stockItem.name}` : `Plan a meal${date ? ` for ${shortDate(date)}` : ""}`}>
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
  const recipes = useRecipes();
  const stock = useStock();
  const system = useUnitSystem();
  const add = useAddMeal();
  const fixed = !!recipe || !!stockItem;
  const [source, setSource] = useState<Source>(stockItem ? "freezer" : "recipe");
  const [date, setDate] = useState(initialDate ?? todayIso());
  const [slot, setSlot] = useState<Slot>("dinner");
  const [recipeId, setRecipeId] = useState<number | null>(recipe?.id ?? null);
  const [stockId, setStockId] = useState<number | null>(stockItem?.id ?? null);
  const [title, setTitle] = useState("");
  const [servings, setServings] = useState(stockItem ? "2" : String(recipe?.servings ?? ""));
  const [query, setQuery] = useState("");
  const portionsInStock = (stock.data ?? []).filter((s) => !s.unit);

  const chosenRecipe = recipes.data?.find((r) => r.id === recipeId);
  const filteredRecipes = (recipes.data ?? []).filter((r) => !query || r.name.toLowerCase().includes(query.toLowerCase()));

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

  const ready = source === "recipe" ? !!recipeId : source === "freezer" ? !!stockId : !!title.trim();

  return (
    <div className="space-y-3">
      {!fixed && (
        <div className="grid grid-cols-3 gap-1 rounded-xl bg-stone-100 p-1 text-sm">
          {(["recipe", "freezer", "other"] as Source[]).map((s) => (
            <button key={s} type="button" onClick={() => { setSource(s); if (s === "freezer") setServings("2"); }} className={cx("rounded-lg py-1.5", source === s ? "bg-surface shadow-sm" : "text-stone-600")}>
              {s === "recipe" ? "Recipe" : s === "freezer" ? "From freezer" : "Other"}
            </button>
          ))}
        </div>
      )}

      {source === "recipe" && !fixed && (
        <div className="space-y-2">
          <Input placeholder="Search recipes" value={query} onChange={(e) => setQuery(e.target.value)} />
          <ul className="max-h-56 divide-y divide-stone-100 overflow-y-auto rounded-xl bg-surface ring-1 ring-stone-100">
            {filteredRecipes.map((r) => (
              <li key={r.id}>
                <button type="button" className={cx("flex w-full items-center gap-2 px-3 py-2 text-left", recipeId === r.id && "bg-brand-50 font-medium")} onClick={() => { setRecipeId(r.id); setServings(String(r.servings)); }}>
                  <BookOpen className="size-4 text-brand-600" /> {r.name}
                </button>
              </li>
            ))}
            {filteredRecipes.length === 0 && <li className="px-3 py-2 text-sm text-stone-500">No recipes match.</li>}
          </ul>
        </div>
      )}

      {source === "freezer" && !fixed && (
        <ul className="max-h-56 divide-y divide-stone-100 overflow-y-auto rounded-xl bg-surface ring-1 ring-stone-100">
          {portionsInStock.map((s) => (
            <li key={s.id}>
              <button type="button" className={cx("flex w-full items-center gap-2 px-3 py-2 text-left", stockId === s.id && "bg-sky-50 font-medium")} onClick={() => setStockId(s.id)}>
                <Snowflake className="size-4 text-sky-600" />
                <span className="flex-1">{s.name}</span>
                <span className="text-xs text-stone-500">{quantityLabel(s, system)} · {shortDate(s.addedAt.slice(0, 10))}</span>
              </button>
            </li>
          ))}
          {portionsInStock.length === 0 && <li className="px-3 py-2 text-sm text-stone-500">Nothing in the freezer yet.</li>}
        </ul>
      )}

      {source === "other" && (
        <Field label="What's on?">
          <Input value={title} onChange={(e) => setTitle(e.target.value)} placeholder="e.g. Takeaway, Out at Mum's" autoFocus />
        </Field>
      )}

      <div className="grid grid-cols-3 gap-2">
        <Field label="Day">
          <Input type="date" value={date} onChange={(e) => setDate(e.target.value)} />
        </Field>
        <Field label="Meal">
          <Select value={slot} onChange={(e) => setSlot(e.target.value as Slot)}>
            {Object.entries(slotLabels).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </Select>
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
    mutationFn: () =>
      api.patch(
        `/api/meal-plan/${meal.id}`,
        changed({ date: meal.date, slot: meal.slot, servings: meal.servings ?? null, note: meal.note ?? "" }, { date, slot, servings: parseInt(servings) || null, note }),
      ),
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
          <Select value={slot} onChange={(e) => setSlot(e.target.value as Slot)}>
            {Object.entries(slotLabels).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </Select>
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
