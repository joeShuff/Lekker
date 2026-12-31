import type { ImportField } from "../api/imports";
import { cx, Field, Input, Select } from "./ui";
import { serverText } from "../lib/serverText";

export type FieldValue = string | boolean | File | null;

/** What a field starts as before the user changes it. */
export function initialValue(f: ImportField): FieldValue {
  switch (f.type) {
    case "checkbox":
      return f.default ?? false;
    case "radio":
      return f.default ?? f.options[0]?.value ?? "";
    case "dropdown":
      return f.default ?? "";
    case "date":
      return f.default ?? "";
    case "number":
      return f.default != null ? String(f.default) : "";
    case "file":
      return null;
    default:
      return "";
  }
}

/** Whether a field shows, given the other fields' values (fields can depend on a checkbox or choice). */
export function isShown(f: ImportField, fields: ImportField[], values: Record<string, FieldValue>): boolean {
  if (!f.showWhen) return true;
  const other = fields.find((o) => o.id === f.showWhen!.field);
  if (!other || !isShown(other, fields, values)) return false;
  return String(values[other.id] ?? "") === f.showWhen.equals;
}

/** The form as the server expects it: one part per shown field. */
export function toFormData(fields: ImportField[], values: Record<string, FieldValue>): FormData {
  const form = new FormData();
  for (const f of fields) {
    if (!isShown(f, fields, values)) continue;
    const v = values[f.id];
    if (v instanceof File) form.append(f.id, v);
    else if (typeof v === "boolean") form.append(f.id, String(v));
    else if (v != null && v !== "") form.append(f.id, v);
  }
  return form;
}

/** One control for one field, chosen by its type. */
export function ImportFieldInput({
  field: f,
  value,
  onChange,
}: {
  field: ImportField;
  value: FieldValue;
  onChange: (v: FieldValue) => void;
}) {
  const hint = f.help ? serverText(f.help) : undefined;
  switch (f.type) {
    case "checkbox":
      return (
        <label className="flex items-start gap-3 py-1">
          <input
            type="checkbox"
            className="mt-0.5 size-5 shrink-0 accent-brand-600"
            checked={value === true}
            onChange={(e) => onChange(e.target.checked)}
          />
          <span>
            <span className="block text-sm font-medium text-stone-700">{serverText(f.label)}</span>
            {hint && <span className="block text-xs text-stone-500">{hint}</span>}
          </span>
        </label>
      );
    case "radio":
      return (
        <fieldset className="space-y-1">
          <legend className="text-sm font-medium text-stone-700">{serverText(f.label)}</legend>
          {f.options.map((o) => (
            <label key={o.value} className="flex items-center gap-3 py-1 text-sm">
              <input
                type="radio"
                name={f.id}
                className="size-4 accent-brand-600"
                checked={value === o.value}
                onChange={() => onChange(o.value)}
              />
              {serverText(o.label)}
            </label>
          ))}
          {hint && <span className="block text-xs text-stone-500">{hint}</span>}
        </fieldset>
      );
    case "dropdown":
      return (
        <Field label={serverText(f.label)} hint={hint}>
          <Select value={String(value ?? "")} required={f.required} onChange={(e) => onChange(e.target.value)}>
            {!f.required && <option value="">—</option>}
            {f.options.map((o) => (
              <option key={o.value} value={o.value}>{serverText(o.label)}</option>
            ))}
          </Select>
        </Field>
      );
    case "file":
      return (
        <Field label={serverText(f.label)} hint={hint}>
          <Input
            type="file"
            accept={f.accept?.join(",")}
            required={f.required}
            onChange={(e) => onChange(e.target.files?.[0] ?? null)}
          />
        </Field>
      );
    case "date":
      return (
        <Field label={serverText(f.label)} hint={hint}>
          <Input type="date" value={String(value ?? "")} required={f.required} onChange={(e) => onChange(e.target.value)} />
        </Field>
      );
    case "number":
      return (
        <Field label={serverText(f.label)} hint={hint}>
          <Input
            type="number"
            inputMode="numeric"
            min={f.min ?? undefined}
            max={f.max ?? undefined}
            value={String(value ?? "")}
            required={f.required}
            onChange={(e) => onChange(e.target.value)}
          />
        </Field>
      );
    default:
      return (
        <Field label={serverText(f.label)} hint={hint}>
          <Input
            type={f.kind === "url" ? "url" : f.kind === "password" ? "password" : "text"}
            autoComplete={f.kind === "password" ? "off" : undefined}
            placeholder={f.placeholder ?? undefined}
            value={String(value ?? "")}
            required={f.required}
            className={cx(f.kind === "password" && "font-mono")}
            onChange={(e) => onChange(e.target.value)}
          />
        </Field>
      );
  }
}
