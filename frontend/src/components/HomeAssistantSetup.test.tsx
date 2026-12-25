import { afterEach, expect, it } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { HomeAssistantSetup } from "./HomeAssistantSetup";

afterEach(cleanup);

it("links to the integration in the Marketplace, then to adding it", () => {
  render(<HomeAssistantSetup householdName="Home" />);
  const href = (name: string) => new URL(screen.getByRole("link", { name }).getAttribute("href")!);

  const marketplace = href("Open in the Marketplace");
  expect(marketplace.origin + marketplace.pathname).toBe("https://my.home-assistant.io/redirect/marketplace_repository/");
  expect(Object.fromEntries(marketplace.searchParams)).toEqual({ owner: "joeShuff", repository: "lekker-homeassistant", category: "integration" });
  expect(href("Add the integration").searchParams.get("domain")).toBe("lekker");
  expect(screen.getByText(window.location.origin)).toBeTruthy();
});
