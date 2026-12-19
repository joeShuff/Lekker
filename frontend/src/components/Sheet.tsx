import { useEffect, type ReactNode } from "react";
import { X } from "lucide-react";
import { useCloseOnBack } from "../lib/closeOnBack";
import { IconButton } from "./ui";

/** A panel that slides up from the bottom on phones and sits centred on wider screens. */
export function Sheet({ open, onClose, title, children }: { open: boolean; onClose: () => void; title: string; children: ReactNode }) {
  useCloseOnBack(open, onClose);
  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && onClose();
    document.addEventListener("keydown", onKey);
    document.body.style.overflow = "hidden";
    return () => {
      document.removeEventListener("keydown", onKey);
      document.body.style.overflow = "";
    };
  }, [open, onClose]);

  if (!open) return null;
  return (
    <div className="fixed inset-0 z-40 flex items-end justify-center sm:items-center" role="dialog" aria-modal="true" aria-label={title}>
      <div className="absolute inset-0 bg-black/30" onClick={onClose} />
      <div className="relative max-h-[90dvh] w-full max-w-lg overflow-y-auto rounded-t-3xl bg-cream p-4 pb-[calc(env(safe-area-inset-bottom)+1rem)] shadow-xl sm:rounded-3xl">
        <div className="mb-3 flex items-center">
          <h2 className="flex-1 text-lg font-semibold">{title}</h2>
          <IconButton aria-label="Close" onClick={onClose}>
            <X className="size-5" />
          </IconButton>
        </div>
        {children}
      </div>
    </div>
  );
}
