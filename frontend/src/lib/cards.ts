import type { MessageDescriptor } from "@lingui/core";
import { msg } from "@lingui/core/macro";

/** The kinds of barcode a card can have, the commonest first. The same as CARD_FORMATS in shared/models. */
export const cardFormats: Record<string, MessageDescriptor> = {
  CODE_128: msg`Barcode (Code 128)`,
  EAN_13: msg`Barcode (EAN-13)`,
  QR_CODE: msg`QR code`,
  AZTEC: msg`Aztec code`,
  DATA_MATRIX: msg`Data Matrix`,
  PDF_417: msg`PDF417`,
  CODE_39: msg`Barcode (Code 39)`,
  CODE_93: msg`Barcode (Code 93)`,
  ITF: msg`Barcode (ITF)`,
  CODABAR: msg`Barcode (Codabar)`,
  EAN_8: msg`Barcode (EAN-8)`,
  UPC_A: msg`Barcode (UPC-A)`,
  UPC_E: msg`Barcode (UPC-E)`,
};

/** Colours to pick from, besides any other. The same as CARD_COLOURS in shared/models. */
export const cardColours: Record<string, MessageDescriptor> = {
  "#B8431B": msg`Orange`,
  "#B3261E": msg`Red`,
  "#A8326E": msg`Pink`,
  "#6B3FA0": msg`Purple`,
  "#00539F": msg`Blue`,
  "#0B6E75": msg`Teal`,
  "#2F6B45": msg`Green`,
  "#4A4A4A": msg`Grey`,
};

/** A card's colour, with whichever of black and white text is easier to read on it. */
export function cardStyle(colour: string) {
  const [r, g, b] = [1, 3, 5].map((i) => {
    const c = parseInt(colour.slice(i, i + 2), 16) / 255;
    return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  });
  // Brighter than this, black has more contrast than white (WCAG).
  return { backgroundColor: colour, color: 0.2126 * r + 0.7152 * g + 0.0722 * b > 0.179 ? "#000" : "#fff" };
}

/** A long number in groups of four, to read out. Anything else as it is. */
export function readableNumber(number: string) {
  return /^\d{9,}$/.test(number) ? number.replace(/(\d{4})(?=\d)/g, "$1 ") : number;
}

/** An SVG path of the black squares of a barcode, one unit each, with neighbours in a row joined so there are no hairlines. */
export function barsPath(bars: string[]) {
  return bars.flatMap((row, y) => [...row.matchAll(/1+/g)].map((run) => `M${run.index} ${y}h${run[0].length}v1h-${run[0].length}z`)).join("");
}
