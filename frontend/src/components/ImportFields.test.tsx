import { afterEach, describe, expect, it } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { useState } from "react";
import type { ImportField } from "../api/imports";
import { ImportFieldInput, initialValue, isShown, toFormData } from "./ImportFields";
import type { FieldValue } from "./ImportFields";

const fields: ImportField[] = [
  { id: "url", label: "Tandoor URL", type: "text", kind: "url", required: true },
  { id: "key", label: "API key", type: "text", kind: "password" },
  { id: "meals", label: "Import meal plan history", type: "checkbox", default: true },
  { id: "from", label: "From date", type: "date", showWhen: { field: "meals", equals: "true" } },
  { id: "existing", label: "Existing", type: "radio", options: [{ value: "skip", label: "Leave" }, { value: "update", label: "Replace" }], default: "skip" },
  { id: "slot", label: "Slot", type: "dropdown", options: [{ value: "dinner", label: "Dinner" }, { value: "lunch", label: "Lunch" }], default: "dinner", required: true },
  { id: "limit", label: "Limit", type: "number", min: 1 },
];

function Form() {
  const [values, setValues] = useState<Record<string, FieldValue>>(() => Object.fromEntries(fields.map((f) => [f.id, initialValue(f)])));
  return (
    <form data-testid="form" data-values={JSON.stringify(Object.fromEntries(toFormData(fields, values)))}>
      {fields.filter((f) => isShown(f, fields, values)).map((f) => (
        <ImportFieldInput key={f.id} field={f} value={values[f.id]} onChange={(v) => setValues((o) => ({ ...o, [f.id]: v }))} />
      ))}
    </form>
  );
}

const posted = () => JSON.parse(screen.getByTestId("form").dataset.values!) as Record<string, string>;

describe("ImportFieldInput", () => {
  afterEach(cleanup);

  it("draws a control for each field type and posts what's chosen", () => {
    render(<Form />);
    expect((screen.getByLabelText("API key") as HTMLInputElement).type).toBe("password");
    fireEvent.change(screen.getByLabelText("Tandoor URL"), { target: { value: "http://tandoor:8080" } });
    fireEvent.click(screen.getByLabelText("Replace"));
    fireEvent.change(screen.getByLabelText("Slot"), { target: { value: "lunch" } });
    fireEvent.change(screen.getByLabelText("From date"), { target: { value: "2024-01-01" } });
    expect(posted()).toEqual({ url: "http://tandoor:8080", meals: "true", from: "2024-01-01", existing: "update", slot: "lunch" });
  });

  it("hides fields that depend on an unticked checkbox", () => {
    render(<Form />);
    fireEvent.change(screen.getByLabelText("From date"), { target: { value: "2024-01-01" } });
    fireEvent.click(screen.getByLabelText("Import meal plan history"));
    expect(screen.queryByLabelText("From date")).toBeNull();
    expect(posted().from).toBeUndefined();
    expect(posted().meals).toBe("false");
  });
});
