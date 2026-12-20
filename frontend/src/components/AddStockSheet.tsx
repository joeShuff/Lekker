import { useState } from "react";
import { useRecipes } from "../api/hooks";
import { useAddStock, useStorage } from "../api/stock";
import type { StockItem } from "../api/types";
import { Sheet } from "./Sheet";
import { UnitSelect } from "./UnitSelect";
import { Button, ErrorText, Field, Input, Select } from "./ui";
import { todayIso } from "../lib/time";

/** Put something in the freezer, fridge or cupboard. Pass a recipe to freeze portions of it. */
export function AddStockSheet({ open, onClose, recipe, defaultQuantity = 2, onAdded, mealId }: {
  open: boolean;
  onClose: () => void;
  recipe?: { id: number; name: string };
  defaultQuantity?: number;
  onAdded?: (item: StockItem) => void;
  /** The planned meal these are leftovers of, so its history shows them. */
  mealId?: number;
}) {
  return (
    <Sheet open={open} onClose={onClose} title={recipe ? `Put ${recipe.name} away` : "Add to stock"}>
      {open && <AddStockForm recipe={recipe} mealId={mealId} defaultQuantity={defaultQuantity} onDone={(i) => { onAdded?.(i); onClose(); }} onSkip={onClose} />}
    </Sheet>
  );
}

function AddStockForm({ recipe, mealId, defaultQuantity, onDone, onSkip }: { recipe?: { id: number; name: string }; mealId?: number; defaultQuantity: number; onDone: (i: StockItem) => void; onSkip: () => void }) {
  const storage = useStorage();
  const recipes = useRecipes();
  const add = useAddStock();
  const freezer = storage.data?.find((l) => l.kind === "freezer") ?? storage.data?.[0];
  const [locationId, setLocationId] = useState<number | null>(null);
  const [mode, setMode] = useState<"recipe" | "other">(recipe ? "recipe" : "other");
  const [recipeId, setRecipeId] = useState<number | null>(recipe?.id ?? null);
  const [name, setName] = useState("");
  const [quantity, setQuantity] = useState(String(defaultQuantity));
  const [unit, setUnit] = useState<string | null>(null);
  const [note, setNote] = useState("");
  const [addedAt, setAddedAt] = useState(todayIso());
  const where = locationId ?? freezer?.id;

  return (
    <form
      className="space-y-3"
      onSubmit={(e) => {
        e.preventDefault();
        if (!where) return;
        add.mutate(
          {
            locationId: where,
            recipeId: mode === "recipe" ? recipeId : null,
            name: mode === "other" ? name : null,
            quantity: parseFloat(quantity.replace(",", ".")) || 1,
            unit: mode === "other" ? unit : null,
            note: note || null,
            addedAt,
            mealId: mealId ?? null,
          },
          { onSuccess: onDone },
        );
      }}
    >
      {!recipe && (
        <div className="grid grid-cols-2 gap-1 rounded-xl bg-stone-100 p-1 text-sm">
          <button type="button" className={mode === "recipe" ? "rounded-lg bg-surface py-1.5 shadow-sm" : "py-1.5 text-stone-600"} onClick={() => setMode("recipe")}>A recipe</button>
          <button type="button" className={mode === "other" ? "rounded-lg bg-surface py-1.5 shadow-sm" : "py-1.5 text-stone-600"} onClick={() => setMode("other")}>Something else</button>
        </div>
      )}
      {mode === "recipe" && !recipe && (
        <Field label="Recipe">
          <Select value={recipeId ?? ""} onChange={(e) => setRecipeId(e.target.value ? Number(e.target.value) : null)} required>
            <option value="">Choose…</option>
            {recipes.data?.map((r) => <option key={r.id} value={r.id}>{r.name}</option>)}
          </Select>
        </Field>
      )}
      {mode === "other" && (
        <Field label="What is it?">
          <Input value={name} onChange={(e) => setName(e.target.value)} placeholder="e.g. Leftover curry, peas" required />
        </Field>
      )}
      <div className="flex gap-2">
        <Field label={mode === "recipe" || !unit ? "Portions" : "Amount"}>
          <Input className="w-24" inputMode="decimal" value={quantity} onChange={(e) => setQuantity(e.target.value)} />
        </Field>
        {mode === "other" && (
          <Field label="Unit">
            <UnitSelect value={unit} onChange={setUnit} emptyLabel="portions" />
          </Field>
        )}
      </div>
      <div className="grid grid-cols-2 gap-2">
        <Field label="Where">
          <Select value={where ?? ""} onChange={(e) => setLocationId(Number(e.target.value))}>
            {storage.data?.map((l) => <option key={l.id} value={l.id}>{l.name}</option>)}
          </Select>
        </Field>
        <Field label="Added on">
          <Input type="date" value={addedAt} max={todayIso()} onChange={(e) => setAddedAt(e.target.value)} />
        </Field>
      </div>
      <Field label="Note">
        <Input value={note} onChange={(e) => setNote(e.target.value)} placeholder="e.g. no cheese on top" />
      </Field>
      <ErrorText error={add.error} />
      <div className="flex gap-2">
        {recipe && (
          <Button type="button" variant="secondary" className="flex-1" onClick={onSkip}>
            No leftovers
          </Button>
        )}
        <Button type="submit" className="flex-1" busy={add.isPending} disabled={!where || (mode === "recipe" ? !recipeId : !name.trim())}>
          Put it away
        </Button>
      </div>
    </form>
  );
}
