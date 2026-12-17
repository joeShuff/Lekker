import { useState } from "react";
import { ImageOff, UtensilsCrossed } from "lucide-react";
import { cx } from "./ui";

export function photoSrc(id: number, thumb = false) {
  return `/api/photos/${id}${thumb ? "?size=thumb" : ""}`;
}

/** A photo from the API, or a placeholder when there isn't one. */
export function Photo({ id, thumb, className, alt = "" }: { id?: number | null; thumb?: boolean; className?: string; alt?: string }) {
  const [failed, setFailed] = useState(false);
  if (!id || failed) {
    return (
      <div className={cx("flex items-center justify-center bg-brand-50 text-brand-500/60", className)}>
        {failed ? <ImageOff className="size-8" /> : <UtensilsCrossed className="size-8" />}
      </div>
    );
  }
  return <img src={photoSrc(id, thumb)} alt={alt} loading="lazy" onError={() => setFailed(true)} className={cx("object-cover", className)} />;
}
