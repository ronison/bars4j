import { BitSemantics } from "../../format/bit-semantics.ts";
import type { LinearSymbol } from "../../symbol/linear-symbol.ts";
import type { LinearEncoder } from "../api/barcode-encoder.ts";
import { InvalidSymbolException } from "../api/invalid-symbol-exception.ts";
import { symbol } from "./linear-bits.ts";

const CODES_WIDTH = [
  "0000011", "0000110", "0001001", "1100000", "0010010",
  "1000010", "0100001", "0100100", "0110000", "1001000",
  "0001100", "0011000", "1000101", "1010001", "1010100",
  "0011111", "0011010", "0001011", "0101001", "0001110",
];

const INTER_CHAR = "0";
const START_CHAR_A = 16;
const STOP_CHAR_C = 18;

/**
 * Native Codabar encoder. Ported from the legacy {@code CodabarEncoder}: A, B, C and D are the
 * start/stop characters — when the first and last characters of the text are both in
 * {@code [ABCD]} (case-insensitive) they are used as the start and stop; any other text is
 * wrapped in the historical {@code A...C} default.
 */
export class CodabarEncoder implements LinearEncoder {
  encode(text: string): LinearSymbol {
    if (text == null || text.length < 1) {
      throw new InvalidSymbolException(`[Codabar] Invalid text length (${text == null ? "null" : text.length}).`);
    }
    let start = START_CHAR_A;
    let stop = STOP_CHAR_C;
    let payload = text;
    if (suppliesStartAndStop(text)) {
      // The first and last characters are the start/stop: they are not part of the payload.
      start = startStopIndex(text.charAt(0));
      stop = startStopIndex(text.charAt(text.length - 1));
      payload = text.substring(1, text.length - 1);
      if (payload.length === 0) {
        throw new InvalidSymbolException(`[Codabar] Invalid text length (${text.length}): start/stop characters need a payload between them.`);
      }
    }
    let bits = CODES_WIDTH[start];
    for (let i = 0; i < payload.length; i++) {
      bits += INTER_CHAR;
      bits += CODES_WIDTH[getCharIndex(payload.charAt(i))];
    }
    bits += INTER_CHAR;
    bits += CODES_WIDTH[stop];
    return symbol(bits, BitSemantics.WIDE_NARROW_ALTERNATING);
  }

  computeCheckSum(_text: string): string {
    return "";
  }
}

/** True when the first and last characters are both Codabar start/stop characters. */
function suppliesStartAndStop(text: string): boolean {
  return text.length >= 2 && isStartStop(text.charAt(0)) && isStartStop(text.charAt(text.length - 1));
}

function isStartStop(c: string): boolean {
  const upper = c.toUpperCase();
  return upper === "A" || upper === "B" || upper === "C" || upper === "D";
}

function startStopIndex(c: string): number {
  return 16 + c.toUpperCase().charCodeAt(0) - 65;
}

function getCharIndex(c: string): number {
  const code = c.charCodeAt(0);
  if (c >= "0" && c <= "9") {
    return code - 48;
  } else if (c === "-") {
    return 10;
  } else if (c === "$") {
    return 11;
  } else if (c === ":") {
    return 12;
  } else if (c === "/") {
    return 13;
  } else if (c === ".") {
    return 14;
  } else if (c === "+") {
    return 15;
  }
  throw new InvalidSymbolException(`[Codabar] The text contains unsupported chars (${c}).`);
}
