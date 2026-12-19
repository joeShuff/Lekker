import { describe, expect, it } from "vitest";
import { ingredientName } from "../pages/RecipePage";
import { singularOf } from "./plurals";

describe("plurals", () => {
  it("guesses simple singulars", () => {
    expect(singularOf("eggs")).toBe("egg");
    expect(singularOf("chicken breasts")).toBe("chicken breast");
    expect(singularOf("Tomatoes")).toBe("Tomato");
    expect(singularOf("cherries")).toBe("cherry");
    expect(singularOf("peaches")).toBe("peach");
    expect(singularOf("sausages")).toBe("sausage");
    expect(singularOf("cress")).toBe("cress");
    expect(singularOf("hummus")).toBe("hummus");
  });

  it("names one of something in the singular", () => {
    expect(ingredientName({ name: "eggs", pluralName: null }, 1)).toBe("egg");
    expect(ingredientName({ name: "eggs", pluralName: null }, 2)).toBe("eggs");
    expect(ingredientName({ name: "onion", pluralName: "onions" }, 1)).toBe("onion");
    expect(ingredientName({ name: "onion", pluralName: "onions" }, 3)).toBe("onions");
    expect(ingredientName({ name: "chicken breasts", pluralName: null }, 200, "g")).toBe("chicken breasts");
  });
});
