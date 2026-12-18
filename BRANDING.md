# Lekker brand

**Lekker** is Dutch and Afrikaans for "tasty", and it's what you say when something is just right. The app should feel like that: warm, quick and a bit cheerful, never fussy.

## Logo

- The mark is a cream bowl with steam on a paprika tile, with a herb leaf and a saffron swirl. Source: `frontend/public/icon.svg`.
- The wordmark is **lekker** in lowercase, set in Fraunces semibold, paprika (`#B8431B`). Use `<Logo />` from `frontend/src/components/Logo.tsx`.
- Give the mark clear space of at least a quarter of its width. Don't recolour it, outline it or put it on busy photos.
- PWA icons: `icon-192.png`, `icon-512.png`, `icon-maskable-512.png` (artwork inside the 80% safe zone) and `apple-touch-icon.png`. Regenerate them from the SVG if it changes.

## Colour

| Name | Hex | Use |
| --- | --- | --- |
| Paprika | `#B8431B` | Primary buttons, links, active nav, theme colour. 5.4:1 on white. |
| Paprika dark | `#9C3714` | Hover and pressed states, text on paprika tints. |
| Paprika bright | `#D9531E` / `#E5672C` | Icon gradient and highlights only, not body text. |
| Paprika tints | `#FCEFE8`, `#F8DCCD` | Selected rows, chips, soft backgrounds. |
| Herb | `#3E7C59` | Success, "in stock", freezer counts. |
| Leaf | `#7DBE8A` | Illustration only. |
| Saffron | `#F2B43C` | Urgent flags and highlights, with ink text on top. |
| Cream | `#FBF6EE` | Page background. |
| Ink | `#2B2118` | Body text. |

The Tailwind tokens live in `frontend/src/index.css` (`brand-*`, `herb`, `leaf`, `saffron`, `cream`, `ink`).

## Type

- Headings: **Fraunces** (variable, bundled via `@fontsource-variable/fraunces`, so it works offline).
- Everything else: the system UI font, for speed and legibility on phones.

## Voice

- UK English: colour, aisle, favourite, "add to the list", "pop it in the freezer".
- Short and friendly. Say what happened ("Added 4 items to Weekly shop"), not what the system did.
- Tagline: *Cook it, shop it, freeze it.*

## Dark theme

Same token names, night values, set on `.dark` in `frontend/src/index.css`: background `#17120E`, surfaces `#221A15`, text `#F3EBE1`, paprika `#C94E22` for buttons and `#F0A07A` for links. Stone runs the other way, so `stone-50` is the darkest. Components don't need `dark:` classes. Use `bg-surface` rather than `bg-white`. The choice (Match phone, Light or Dark) is saved per device under Household → Appearance.
