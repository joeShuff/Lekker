import { afterEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { Button } from "./ui";

afterEach(cleanup);

it("can't be tapped again while busy, even when the form is ready to send", () => {
  const save = vi.fn();
  render(<Button busy disabled={false} onClick={save}>Save</Button>);
  fireEvent.click(screen.getByRole("button", { name: "Save" }));
  expect(save).not.toHaveBeenCalled();
});

it("can't be tapped while the form isn't ready", () => {
  render(<Button disabled>Save</Button>);
  expect((screen.getByRole("button", { name: "Save" }) as HTMLButtonElement).disabled).toBe(true);
});
