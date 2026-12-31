import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { BookOpen } from "lucide-react";
import { useParams } from "react-router";
import { useIngredients, useRecipes, useRecipeUses } from "../api/hooks";
import { RecipeRow } from "../components/RecipeRow";
import { BackLink, Empty, ErrorText, PageHeader, Spinner } from "../components/ui";

/** The recipes with this ingredient in them. They're the ones the ingredient list counts, so a recipe that only uses it through another isn't here. */
export function IngredientRecipesPage() {
  const id = Number(useParams().id);
  const ingredients = useIngredients();
  const recipes = useRecipes();
  const uses = useRecipeUses();
  const ingredient = ingredients.data?.find((i) => i.id === id);

  const inRecipe = new Map(uses.data?.map((u) => [u.recipeId, u]));
  const found = (recipes.data ?? []).flatMap((recipe) => {
    const u = inRecipe.get(recipe.id);
    if (u?.needed.includes(id)) return [{ recipe, optional: false }];
    return u?.optional.includes(id) && !u.forMaking?.includes(id) ? [{ recipe, optional: true }] : [];
  });
  const error = ingredients.error ?? recipes.error ?? uses.error;

  return (
    <>
      <PageHeader title={ingredient ? t`Recipes with ${ingredient.name}` : t`Recipes`} back={<BackLink to="/ingredients" />} />
      <div className="space-y-3 px-4 pb-4">
        <ErrorText error={error} />
        {ingredients.isPending || recipes.isPending || uses.isPending ? !error && <Spinner /> : found.length === 0 ? (
          <Empty icon={<BookOpen className="size-10" />} title={ingredient ? t`No recipes use this` : t`Ingredient not found`} />
        ) : (
          <ul className="space-y-2">
            {found.map(({ recipe, optional }) => (
              <li key={recipe.id}>
                <RecipeRow recipe={recipe}>{optional && <p className="text-sm text-stone-500"><Trans>Optional</Trans></p>}</RecipeRow>
              </li>
            ))}
          </ul>
        )}
      </div>
    </>
  );
}
