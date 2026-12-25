import { useState } from "react";
import { Link, useNavigate, useParams } from "react-router";
import { CalendarPlus, ChevronRight, Clock, History, Pencil, Plus, ShoppingCart, Users, Utensils } from "lucide-react";
import { useFeatures, useRecipes } from "../api/hooks";
import { useMenuDays, useMenuIngredients, useMenus } from "../api/menus";
import { withRecipe } from "../api/plan";
import type { Menu, MenuDays, RecipeSummary } from "../api/types";
import { AddToListSheet, toListLine } from "../components/AddToListSheet";
import { MenuSheet, PlanMenuSheet } from "../components/MenuSheets";
import { Photo } from "../components/Photo";
import { RecipeTabs } from "../components/RecipeTabs";
import { BackLink, Button, Card, Empty, ErrorText, IconButton, PageHeader, Spinner, cx } from "../components/ui";
import { shortDate } from "../lib/dates";
import { ago, formatMinutes, todayIso } from "../lib/time";

const count = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`;

/** "planned for 2 Jan" when it's coming up, or else "eaten 3 weeks ago". */
function whenText(days: MenuDays | undefined) {
  if (days?.next) return days.next === todayIso() ? "planned for today" : `planned for ${shortDate(days.next)}`;
  return days?.lastEaten ? `eaten ${ago(days.lastEaten)}` : null;
}

/** The dishes' photos side by side. */
function DishStrip({ dishes, className }: { dishes: (RecipeSummary | undefined)[]; className: string }) {
  return (
    <div className="flex gap-0.5 overflow-hidden">
      {dishes.slice(0, 4).map((r, i) => <Photo key={r?.id ?? i} id={r?.coverPhotoId} thumb className={cx("min-w-0 flex-1", className)} />)}
    </div>
  );
}

export function MenusPage() {
  const menus = useMenus();
  const recipes = useRecipes();
  const days = useMenuDays();
  const navigate = useNavigate();
  const [adding, setAdding] = useState(false);
  const [planning, setPlanning] = useState<Menu | null>(null);

  return (
    <>
      <PageHeader title="Recipes" actions={<Button onClick={() => setAdding(true)}><Plus className="size-4" /> New</Button>} />
      <div className="space-y-3 px-4 pb-6">
        <RecipeTabs />
        <ErrorText error={menus.error} />
        {menus.isPending ? <Spinner /> : menus.data?.length === 0 ? (
          <Empty icon={<Utensils className="size-10" />} title="No menus yet">
            <p className="text-sm">Save dishes you cook together, such as a roast or a curry night, and plan them all in one go.</p>
          </Empty>
        ) : (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {menus.data?.map((menu) => (
              <div key={menu.id} className="overflow-hidden rounded-2xl bg-surface shadow-sm ring-1 ring-stone-100">
                <Link to={`/recipes/menus/${menu.id}`} aria-hidden tabIndex={-1}>
                  <DishStrip dishes={menu.dishes.map((d) => recipes.data?.find((r) => r.id === d.recipeId))} className="h-24" />
                </Link>
                <div className="flex items-center gap-3 p-3">
                  <Link to={`/recipes/menus/${menu.id}`} className="min-w-0 flex-1">
                    <span className="block truncate font-semibold">{menu.name}</span>
                    <span className="block text-xs text-stone-500">
                      {[count(menu.dishes.length, "dish", "dishes"), `for ${menu.people}`, whenText(days.data?.get(menu.id))].filter(Boolean).join(" · ")}
                    </span>
                  </Link>
                  <Button variant="secondary" aria-label={`Plan ${menu.name}`} disabled={!menu.dishes.length} onClick={() => setPlanning(menu)}>Plan</Button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
      <MenuSheet open={adding} onClose={() => setAdding(false)} onSaved={(m) => navigate(`/recipes/menus/${m.id}`)} />
      {planning && <PlanMenuSheet open onClose={() => setPlanning(null)} menu={planning} />}
    </>
  );
}

export function MenuPage() {
  const id = Number(useParams().id);
  const menus = useMenus();
  const menu = menus.data?.find((m) => m.id === id);
  if (menus.isPending) return <Spinner />;
  if (!menu) {
    return (
      <>
        <PageHeader title="Menu" back={<BackLink to="/recipes/menus" />} />
        <div className="px-4"><ErrorText error={menus.error ?? "This menu isn't there any more."} /></div>
      </>
    );
  }
  return <MenuView key={id} menu={menu} />;
}

function MenuView({ menu }: { menu: Menu }) {
  const navigate = useNavigate();
  const features = useFeatures();
  const recipes = useRecipes();
  const when = whenText(useMenuDays().data?.get(menu.id));
  const [editing, setEditing] = useState(false);
  const [planning, setPlanning] = useState(false);
  const [shopping, setShopping] = useState(false);
  const [making, setMaking] = useState<Set<number>>(new Set());
  const needed = useMenuIngredients(menu.id, making, shopping);
  const dishes = menu.dishes.map((d) => ({ ...d, recipe: recipes.data?.find((r) => r.id === d.recipeId) }));
  const longest = Math.max(0, ...dishes.map((d) => d.recipe?.totalMinutes ?? 0));

  return (
    <>
      <PageHeader
        title={menu.name}
        back={<BackLink to="/recipes/menus" />}
        actions={<IconButton aria-label="Edit menu" onClick={() => setEditing(true)}><Pencil className="size-5" /></IconButton>}
      />
      <div className="space-y-4 px-4 pb-6">
        {dishes.length > 0 && <div className="overflow-hidden rounded-2xl"><DishStrip dishes={dishes.map((d) => d.recipe)} className="h-32 lg:h-64" /></div>}
        <div className="flex flex-wrap gap-x-4 gap-y-1 text-sm text-stone-600">
          <span className="inline-flex items-center gap-1"><Users className="size-4" /> For {menu.people}</span>
          {longest > 0 && <span className="inline-flex items-center gap-1"><Clock className="size-4" /> Longest dish {formatMinutes(longest)}</span>}
          {when && <span className="inline-flex items-center gap-1"><History className="size-4" /> {when[0].toUpperCase() + when.slice(1)}</span>}
        </div>
        <div className="flex gap-2">
          <Button className="flex-1 lg:flex-none" disabled={!dishes.length} onClick={() => setPlanning(true)}><CalendarPlus className="size-4" /> Plan this menu</Button>
          {features.shopping && (
            <Button variant="secondary" disabled={!dishes.length} onClick={() => { setMaking(new Set()); setShopping(true); }}><ShoppingCart className="size-4" /> Add to list</Button>
          )}
        </div>
        <div className="space-y-2">
          <h2 className="font-semibold">Dishes</h2>
          {dishes.length === 0 && <p className="text-stone-500">Its recipes have been deleted. Edit the menu to add others.</p>}
          {dishes.length > 0 && (
            <Card className="divide-y divide-stone-100 overflow-hidden p-0">
              {dishes.map(({ recipeId, servings, recipe }) => (
                <Link key={recipeId} to={`/recipes/${recipeId}`} className="flex items-center gap-3 px-3 py-2.5 hover:bg-brand-50">
                  <Photo id={recipe?.coverPhotoId} thumb className="size-14 shrink-0 rounded-xl [&_svg]:size-6" />
                  <span className="min-w-0 flex-1">
                    <span className="block leading-snug font-medium">{recipe?.name}</span>
                    <span className="block text-xs text-stone-500">{[recipe?.totalMinutes && formatMinutes(recipe.totalMinutes), count(servings, "serving")].filter(Boolean).join(" · ")}</span>
                  </span>
                  <ChevronRight className="size-5 shrink-0 text-stone-400" />
                </Link>
              ))}
            </Card>
          )}
        </div>
      </div>
      <MenuSheet open={editing} onClose={() => setEditing(false)} menu={menu} onDeleted={() => navigate("/recipes/menus", { replace: true })} />
      <PlanMenuSheet open={planning} onClose={() => setPlanning(false)} menu={menu} />
      <AddToListSheet
        open={shopping}
        onClose={() => setShopping(false)}
        title={`Shopping for ${menu.name}`}
        lines={(needed.data ?? []).map((i) => toListLine(features.freezer ? i : { ...i, inStock: false }, `for ${i.recipes.join(", ")}`))}
        loading={needed.isPending}
        updating={needed.isPlaceholderData}
        error={needed.error}
        onMake={(recipeId, make) => setMaking(withRecipe(making, recipeId, make))}
      />
    </>
  );
}
