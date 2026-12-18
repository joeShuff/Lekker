import { describe, expect, it } from "vitest";
import { render } from "@testing-library/react";
import { RichText } from "./RichText";

describe("RichText", () => {
  it("renders bold, italic, links and line breaks", () => {
    const { container } = render(<RichText text={"**Marinate**\nMix *well*, see [here](https://example.com)."} />);
    expect(container.innerHTML).toBe('<strong>Marinate</strong><br>Mix <em>well</em>, see <a href="https://example.com" target="_blank" rel="noreferrer" class="text-brand-700 underline">here</a>.');
  });
  it("leaves plain text alone", () => {
    const { container } = render(<RichText text="Heat oven to 180C" />);
    expect(container.textContent).toBe("Heat oven to 180C");
  });
});
