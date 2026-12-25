import { QueryClient } from "@tanstack/react-query";
import { expect, it } from "vitest";
import { putBack } from "./cache";

it("puts data back when a change fails, but not after signing out", () => {
  const qc = new QueryClient();
  qc.setQueryData(["plan"], ["changed"]);
  putBack(qc, ["plan"], ["before"]);
  expect(qc.getQueryData(["plan"])).toEqual(["before"]);
  qc.removeQueries();
  putBack(qc, ["plan"], ["before"]);
  expect(qc.getQueryData(["plan"])).toBeUndefined();
});
