import { useState } from "react";
import { Check, Copy } from "lucide-react";
import { Button } from "./ui";

/** Copies `text`, then shows a tick. */
export function CopyButton({ text, label }: { text: string; label: string }) {
  const [copied, setCopied] = useState(false);
  return (
    <Button
      variant="secondary"
      className="w-full"
      onClick={async () => {
        await navigator.clipboard?.writeText(text);
        setCopied(true);
      }}
    >
      {copied ? <Check className="size-4" /> : <Copy className="size-4" />} {label}
    </Button>
  );
}
