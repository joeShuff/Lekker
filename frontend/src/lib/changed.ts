/** The fields of [after] that differ from [before], so an edit doesn't undo someone else's change to another field. */
export function changed<T extends object>(before: T, after: T): Partial<T> {
  return Object.fromEntries(
    Object.entries(after).filter(([k, v]) => JSON.stringify(v ?? null) !== JSON.stringify(before[k as keyof T] ?? null)),
  ) as Partial<T>;
}
