import type { ReactNode } from "react";
import { Link } from "react-router";
import { Clock } from "lucide-react";
import type { RecipeSummary } from "../api/types";
import { formatMinutes } from "../lib/time";
import { Photo } from "./Photo";

/** A recipe in a list, linking to it, with anything worth saying about it underneath its name. */
export function RecipeRow({ recipe, children }: { recipe: RecipeSummary; children?: ReactNode }) {
  return (
    <Link to={`/recipes/${recipe.id}`} className="flex min-h-20 overflow-hidden rounded-2xl bg-surface shadow-sm ring-1 ring-stone-100">
      <Photo id={recipe.coverPhotoId} thumb className="w-24 shrink-0 self-stretch" />
      <div className="min-w-0 flex-1 space-y-1 p-3">
        <div className="flex items-start gap-2">
          <span className="line-clamp-2 flex-1 leading-tight font-medium">{recipe.name}</span>
          {!!recipe.totalMinutes && (
            <span className="flex shrink-0 items-center gap-1 text-xs text-stone-500"><Clock className="size-3" /> {formatMinutes(recipe.totalMinutes)}</span>
          )}
        </div>
        {children}
      </div>
    </Link>
  );
}
