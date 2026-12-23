import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Check, Copy, Link2, Share2 } from "lucide-react";
import { api } from "../api/client";
import type { Recipe } from "../api/types";
import { sharePath } from "../lib/share";
import { Sheet } from "./Sheet";
import { Button, ErrorText, Input, Spinner } from "./ui";

interface RecipeShare {
  token?: string | null;
}

/** Makes, passes on and ends a recipe's public link. */
export function ShareRecipeSheet({ recipe, onClose }: { recipe: Pick<Recipe, "id" | "name">; onClose: () => void }) {
  const qc = useQueryClient();
  const [copied, setCopied] = useState(false);
  const path = `/api/recipes/${recipe.id}/share`;
  const queryKey = ["recipes", recipe.id, "share"];
  const share = useQuery({ queryKey, queryFn: () => api.get<RecipeShare>(path) });
  const start = useMutation({
    mutationFn: () => api.post<RecipeShare>(path),
    onSuccess: (s) => qc.setQueryData(queryKey, s),
  });
  const stop = useMutation({
    mutationFn: () => api.delete(path),
    onSuccess: () => {
      setCopied(false);
      qc.setQueryData(queryKey, {});
    },
  });

  const token = share.data?.token;
  const url = token ? window.location.origin + sharePath(token) : "";
  return (
    <Sheet open onClose={onClose} title="Share recipe">
      <div className="space-y-3">
        {share.isPending ? (
          <Spinner />
        ) : token ? (
          <>
            <p className="text-sm text-stone-600">Anyone with this link can read the recipe, its notes and its photos. They can't change anything or see the rest of Lekker.</p>
            <Input aria-label="Link" readOnly value={url} onFocus={(e) => e.target.select()} />
            <div className="flex gap-2">
              {/* Browsers only allow copying over https; otherwise the link above can be selected. */}
              {!!navigator.clipboard && (
                <Button
                  variant="secondary"
                  className="flex-1"
                  onClick={() => navigator.clipboard.writeText(url).then(() => setCopied(true), () => {})}
                >
                  {copied ? <Check className="size-4" /> : <Copy className="size-4" />} {copied ? "Copied" : "Copy link"}
                </Button>
              )}
              {!!navigator.share && (
                <Button className="flex-1" onClick={() => navigator.share({ title: recipe.name, url }).catch(() => {})}>
                  <Share2 className="size-4" /> Send
                </Button>
              )}
            </div>
            <Button
              variant="danger"
              className="w-full"
              busy={stop.isPending}
              onClick={() => confirm("Stop sharing? This link will stop working for good.") && stop.mutate()}
            >
              Stop sharing
            </Button>
          </>
        ) : share.data ? (
          <>
            <p className="text-sm text-stone-600">
              Make a link that anyone can open, without a Lekker account. They can read the recipe, its notes and its photos, but not change anything. You can stop sharing at any time.
            </p>
            <Button className="w-full" busy={start.isPending} onClick={() => start.mutate()}>
              <Link2 className="size-4" /> Make a public link
            </Button>
          </>
        ) : null}
        <ErrorText error={share.error ?? start.error ?? stop.error} />
      </div>
    </Sheet>
  );
}
