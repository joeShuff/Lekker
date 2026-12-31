import { t } from "@lingui/core/macro";
import { useState, type KeyboardEvent, type PointerEvent } from "react";
import { hexToHsv, hsvToHex, type Hsv } from "../lib/colour";

/** Picks any colour: hue round the wheel, paler towards the middle, with a slider for how bright. The browser's own picker is only a few presets on some phones. */
export function ColourWheel({ colour, bright, onChange }: { colour: string; /** Starts at full brightness, whatever the colour. */ bright?: boolean; onChange: (colour: string) => void }) {
  // Kept here because black, white and greys have no hue to work it out from again.
  const [hsv, setHsv] = useState<Hsv>(() => ({ ...hexToHsv(colour), ...(bright && { v: 1 }) }));
  const pick = (change: Partial<Hsv>) => {
    const next = { ...hsv, ...change };
    setHsv(next);
    onChange(hsvToHex(next));
  };

  const point = (e: PointerEvent<HTMLElement>) => {
    const box = e.currentTarget.getBoundingClientRect();
    const x = e.clientX - box.left - box.width / 2;
    const y = e.clientY - box.top - box.height / 2;
    pick({ h: ((Math.atan2(x, -y) * 180) / Math.PI + 360) % 360, s: Math.min(1, Math.hypot(x, y) / (box.width / 2)) });
  };
  const onKeyDown = (e: KeyboardEvent) => {
    const change = {
      ArrowRight: { h: (hsv.h + 5) % 360 },
      ArrowLeft: { h: (hsv.h + 355) % 360 },
      ArrowUp: { s: Math.min(1, hsv.s + 0.05) },
      ArrowDown: { s: Math.max(0, hsv.s - 0.05) },
    }[e.key];
    if (!change) return;
    e.preventDefault();
    pick(change);
  };

  const angle = (hsv.h * Math.PI) / 180;
  return (
    <div className="space-y-4 py-2">
      <div
        role="slider"
        tabIndex={0}
        aria-label={t`Colour wheel`}
        aria-valuemin={0}
        aria-valuemax={360}
        aria-valuenow={Math.round(hsv.h)}
        aria-valuetext={hsvToHex(hsv)}
        className="relative mx-auto size-52 cursor-crosshair touch-none rounded-full select-none"
        style={{
          background: `linear-gradient(rgb(0 0 0 / ${1 - hsv.v}) 0 0), radial-gradient(closest-side, #fff, #fff0), conic-gradient(red, yellow, lime, aqua, blue, magenta, red)`,
        }}
        onPointerDown={(e) => {
          e.currentTarget.setPointerCapture?.(e.pointerId);
          point(e);
        }}
        onPointerMove={(e) => e.buttons > 0 && point(e)}
        onKeyDown={onKeyDown}
      >
        <span
          className="pointer-events-none absolute size-8 -translate-1/2 rounded-full border-3 border-white shadow-md ring-1 ring-black/40"
          style={{ left: `${50 + 50 * hsv.s * Math.sin(angle)}%`, top: `${50 - 50 * hsv.s * Math.cos(angle)}%`, backgroundColor: hsvToHex(hsv) }}
        />
      </div>
      <input
        type="range"
        aria-label={t`Brightness`}
        min={0}
        max={100}
        value={Math.round(hsv.v * 100)}
        onChange={(e) => pick({ v: Number(e.target.value) / 100 })}
        className="colour-slider mx-auto block w-full max-w-72"
        style={{ background: `linear-gradient(to right, #000, ${hsvToHex({ ...hsv, v: 1 })})` }}
      />
    </div>
  );
}
