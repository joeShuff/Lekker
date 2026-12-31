import { t } from "@lingui/core/macro";
import { commonUnitCodes, unit, unitLabel, units } from "../lib/units";
import { Select } from "./ui";

export function UnitSelect({ value, onChange, className, emptyLabel = t`No unit` }: {
  value: string | null | undefined;
  onChange: (code: string | null) => void;
  className?: string;
  emptyLabel?: string;
}) {
  const rest = units.filter((u) => !commonUnitCodes.includes(u.code));
  const label = (code: string) => {
    const u = unit(code)!;
    return u.code === "usfloz" ? t`fl oz (US)` : unitLabel(u.code);
  };
  return (
    <Select value={value ?? ""} onChange={(e) => onChange(e.target.value || null)} className={className} aria-label={t`Unit`}>
      <option value="">{emptyLabel}</option>
      {commonUnitCodes.map((c) => (
        <option key={c} value={c}>{label(c)}</option>
      ))}
      <optgroup label={t`More`}>
        {rest.map((u) => (
          <option key={u.code} value={u.code}>{label(u.code)}</option>
        ))}
      </optgroup>
    </Select>
  );
}
