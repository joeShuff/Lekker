import { useState } from "react";
import { useNavigate } from "react-router";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { FileArchive, Link2 } from "lucide-react";
import { api } from "../api/client";
import type { Recipe } from "../api/types";
import { BackLink, Button, Card, ErrorText, Field, Input, PageHeader } from "../components/ui";

interface ImportResult {
  imported: string[];
  skipped: string[];
  failed: { name: string; error: string }[];
  unknownUnits: string[];
}

export function ImportPage() {
  const qc = useQueryClient();
  const navigate = useNavigate();
  const [file, setFile] = useState<File | null>(null);
  const [url, setUrl] = useState("");

  const tandoor = useMutation({
    mutationFn: () => {
      const form = new FormData();
      form.append("file", file!);
      return api.upload<ImportResult>("/api/import/tandoor", form);
    },
    onSuccess: () => qc.invalidateQueries(),
  });
  const fromUrl = useMutation({
    mutationFn: () => api.post<Recipe>("/api/import/url", { url }),
    onSuccess: (r) => {
      qc.invalidateQueries({ queryKey: ["recipes"] });
      navigate(`/recipes/${r.id}`);
    },
  });
  const result = tandoor.data;

  return (
    <>
      <PageHeader title="Import recipes" back={<BackLink to="/household" />} />
      <div className="space-y-4 px-4 pb-6">
        <Card className="space-y-3">
          <h2 className="flex items-center gap-2 font-semibold"><Link2 className="size-5 text-brand-600" /> From a website</h2>
          <p className="text-sm text-stone-600">Paste a link to a recipe page. Most recipe sites work (BBC Good Food, Delicious, blogs…).</p>
          <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); fromUrl.mutate(); }}>
            <Input type="url" placeholder="https://…" value={url} onChange={(e) => setUrl(e.target.value)} required />
            <Button type="submit" busy={fromUrl.isPending}>Import</Button>
          </form>
          <ErrorText error={fromUrl.error} />
        </Card>

        <Card className="space-y-3">
          <h2 className="flex items-center gap-2 font-semibold"><FileArchive className="size-5 text-brand-600" /> From Tandoor</h2>
          <p className="text-sm text-stone-600">
            In Tandoor, go to <b>Export</b>, choose <b>Default</b> as the format and export all recipes. Upload the zip it gives you. Recipes you already have (same name) are skipped, so it's safe to run again.
          </p>
          <Field label="Export file">
            <Input type="file" accept=".zip,.json,application/zip" onChange={(e) => { setFile(e.target.files?.[0] ?? null); tandoor.reset(); }} />
          </Field>
          <Button className="w-full" disabled={!file} busy={tandoor.isPending} onClick={() => tandoor.mutate()}>
            {tandoor.isPending ? "Importing… this can take a minute" : "Import"}
          </Button>
          <ErrorText error={tandoor.error} />
          {result && (
            <div className="space-y-2 rounded-xl bg-brand-50 p-3 text-sm">
              <p className="font-medium">
                Imported {result.imported.length} recipe{result.imported.length === 1 ? "" : "s"}
                {result.skipped.length > 0 && `, skipped ${result.skipped.length} you already had`}
                {result.failed.length > 0 && `, ${result.failed.length} failed`}.
              </p>
              {result.unknownUnits.length > 0 && (
                <p>These units weren't recognised, so they're kept in the ingredient notes: {result.unknownUnits.join(", ")}.</p>
              )}
              {result.failed.length > 0 && (
                <ul className="list-disc pl-5 text-red-700">
                  {result.failed.map((f) => <li key={f.name}>{f.name}: {f.error}</li>)}
                </ul>
              )}
              <p>Tip: check Ingredients afterwards and merge any duplicates (e.g. "onion" and "onions").</p>
            </div>
          )}
        </Card>
      </div>
    </>
  );
}
