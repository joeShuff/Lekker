/** The kinds of barcode a card can have, the commonest first. The same as CARD_FORMATS in shared/models. */
export const cardFormats: Record<string, string> = {
  CODE_128: "Barcode (Code 128)",
  EAN_13: "Barcode (EAN-13)",
  QR_CODE: "QR code",
  AZTEC: "Aztec code",
  DATA_MATRIX: "Data Matrix",
  PDF_417: "PDF417",
  CODE_39: "Barcode (Code 39)",
  CODE_93: "Barcode (Code 93)",
  ITF: "Barcode (ITF)",
  CODABAR: "Barcode (Codabar)",
  EAN_8: "Barcode (EAN-8)",
  UPC_A: "Barcode (UPC-A)",
  UPC_E: "Barcode (UPC-E)",
};

/** Colours to pick from, besides any other. The same as CARD_COLOURS in shared/models. */
export const cardColours: Record<string, string> = {
  "#B8431B": "Orange",
  "#B3261E": "Red",
  "#A8326E": "Pink",
  "#6B3FA0": "Purple",
  "#00539F": "Blue",
  "#0B6E75": "Teal",
  "#2F6B45": "Green",
  "#4A4A4A": "Grey",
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
