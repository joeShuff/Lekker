import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useRef, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { ImagePlus, X } from "lucide-react";
import { api } from "../api/client";
import { useFeatures } from "../api/hooks";
import type { Meal } from "../api/types";
import { uploadPhoto } from "../pages/RecipeEditPage";
import { AddStockSheet } from "./AddStockSheet";
import { Photo } from "./Photo";
import { Sheet } from "./Sheet";
import { Button, ErrorText, Field, Textarea } from "./ui";

/** "How was it?": a comment and photos for a meal that's been eaten. */
export function MealFeedbackSheet({ meal, open, onClose, skipLabel = t`Cancel` }: { meal: Meal; open: boolean; onClose: () => void; skipLabel?: string }) {
  return (
    <Sheet open={open} onClose={onClose} title={t`How was it?`}>
      {open && <FeedbackForm meal={meal} onDone={onClose} skipLabel={skipLabel} />}
    </Sheet>
  );
}

function FeedbackForm({ meal, onDone, skipLabel }: { meal: Meal; onDone: () => void; skipLabel: string }) {
  const qc = useQueryClient();
  const [comment, setComment] = useState(meal.comment ?? "");
  const [photoIds, setPhotoIds] = useState(meal.photoIds);
  const [uploading, setUploading] = useState(false);
  const [uploadError, setUploadError] = useState<unknown>(null);
  const photoInput = useRef<HTMLInputElement>(null);
  const save = useMutation({
    mutationFn: () => api.patch<Meal>(`/api/meal-plan/${meal.id}`, { comment, photoIds }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["plan"] });
      onDone();
    },
  });
  const addPhotos = async (files: FileList | null) => {
    if (!files?.length) return;
    setUploading(true);
    setUploadError(null);
    try {
      for (const file of Array.from(files)) {
        const p = await uploadPhoto(file);
        setPhotoIds((ids) => [...ids, p.id]);
      }
    } catch (e) {
      setUploadError(e);
    } finally {
      setUploading(false);
    }
  };

  return (
    <div className="space-y-3">
      <p className="text-sm text-stone-600"><Trans>{meal.title}. Anything to remember for next time?</Trans></p>
      <Field label={t`Comment`}>
        <Textarea rows={3} value={comment} onChange={(e) => setComment(e.target.value)} placeholder={t`e.g. Lovely, but halve the chilli`} />
      </Field>
      <div className="flex flex-wrap gap-2">
        {photoIds.map((p) => (
          <div key={p} className="relative">
            <Photo id={p} thumb className="size-20 rounded-xl" />
            <button type="button" aria-label={t`Remove photo`} className="absolute -top-2 -right-2 rounded-full bg-surface p-1 shadow" onClick={() => setPhotoIds((ids) => ids.filter((x) => x !== p))}>
              <X className="size-3" />
            </button>
          </div>
        ))}
        <button type="button" className="flex size-20 flex-col items-center justify-center gap-1 rounded-xl border-2 border-dashed border-stone-300 text-xs text-stone-500" onClick={() => photoInput.current?.click()} disabled={uploading}>
          <ImagePlus className="size-5" />
          {uploading ? t`Uploading…` : t`Add photo`}
        </button>
        <input
          ref={photoInput}
          type="file"
          accept="image/*"
          multiple
          hidden
          onChange={(e) => {
            addPhotos(e.target.files);
            e.target.value = "";
          }}
        />
      </div>
      <ErrorText error={uploadError ?? save.error} />
      <div className="flex gap-2">
        <Button variant="secondary" className="flex-1" onClick={onDone}>{skipLabel}</Button>
        <Button className="flex-1" busy={save.isPending} disabled={uploading} onClick={() => save.mutate()}><Trans>Save</Trans></Button>
      </div>
    </div>
  );
}

/**
 * What follows marking a meal as eaten: "How was it?", then, for a recipe cooked from scratch,
 * putting the leftovers away if the household uses the freezer. Every step can be skipped.
 */
export function AfterEatingSheets({ meal, onClose }: { meal: Meal | null; onClose: () => void }) {
  const features = useFeatures();
  const [step, setStep] = useState<"feedback" | "leftovers">("feedback");
  if (!meal) return null;
  const askLeftovers = features.freezer && !!meal.recipeId && !meal.stockItemId;
  const finish = () => {
    setStep("feedback");
    onClose();
  };
  return (
    <>
      <MealFeedbackSheet meal={meal} open={step === "feedback"} skipLabel={t`Skip`} onClose={() => (askLeftovers ? setStep("leftovers") : finish())} />
      {askLeftovers && (
        <AddStockSheet
          open={step === "leftovers"}
          onClose={finish}
          recipe={{ id: meal.recipeId!, name: meal.title }}
          mealId={meal.id}
          defaultQuantity={2}
        />
      )}
    </>
  );
}
