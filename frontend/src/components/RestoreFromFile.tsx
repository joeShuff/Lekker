import { t } from "@lingui/core/macro";
import { useRef } from "react";
import { Upload } from "lucide-react";
import { useRestore } from "../api/backups";
import { Button, ErrorText } from "./ui";

/** Chooses a backup file and makes a new household from it, which becomes the current one. */
export function RestoreFromFile({ onDone }: { onDone?: () => void }) {
  const input = useRef<HTMLInputElement>(null);
  const restore = useRestore();
  return (
    <>
      <input
        ref={input}
        type="file"
        accept=".zip,application/zip"
        aria-label={t`Backup file`}
        className="hidden"
        onChange={(e) => {
          const file = e.target.files?.[0];
          e.target.value = ""; // so the same file can be chosen again
          if (file) restore.mutate(file, { onSuccess: () => onDone?.() });
        }}
      />
      <ErrorText error={restore.error} />
      <Button variant="secondary" className="w-full" busy={restore.isPending} onClick={() => input.current?.click()}>
        {!restore.isPending && <Upload className="size-4" />} {restore.isPending ? t`Restoring…` : t`Restore from a file`}
      </Button>
    </>
  );
}
