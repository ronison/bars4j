import { InvalidSymbolException } from "../encode/api/invalid-symbol-exception.ts";

/**
 * The external check-digit strategy of a linear format: how the check value is computed and where
 * it is placed. Used together with {@link import("./linear-barcode-format.js").LinearBarcodeFormat.withFixedLength}
 * and the format-level configuration parameters to configure business-specific symbol layouts
 * (e.g. the FEBRABAN boleto barcode) without dedicated format ids.
 *
 * Port of {@code org.bars4j.format.CheckDigitSpec}.
 *
 * <p>Three shapes cover the linear symbologies shipped with the library:
 *
 * <ul>
 *   <li>{@link NONE} — no external check value (Code 39, Codabar, EAN-5, ...)</li>
 *   <li>{@link gs1Mod10} / {@link mod10Right} / {@link mod10Left} — a digit appended at
 *       the end (Interleaved 2 of 5, 2-of-5 family, Code 11, MSI, EAN/UPC)</li>
 *   <li>{@link positionalMod11} — a modulo-11 digit living <em>inside</em> the number at a
 *       fixed position (the FEBRABAN boleto general DV at position 5)</li>
 * </ul>
 */
/** Weights are anchored to the right of the payload (GS1/GTIN, Interleaved 2 of 5). */
export const ANCHOR_RIGHT = 0;
/** Weights are anchored to the left of the payload. */
export const ANCHOR_LEFT = 1;

export class CheckDigitSpec {
  /** No external check value: {@link compute} returns an empty string. */
  static readonly NONE = new CheckDigitSpec("NONE", 0, true, 0);

  private readonly kind: "NONE" | "MOD10" | "MOD11_POSITIONAL";
  private readonly position: number;
  private readonly anchorRight: boolean;
  private readonly minPayload: number;

  private constructor(kind: "NONE" | "MOD10" | "MOD11_POSITIONAL", position: number,
                      anchorRight: boolean, minPayload: number) {
    this.kind = kind;
    this.position = position;
    this.anchorRight = anchorRight;
    this.minPayload = minPayload;
  }

  /**
   * A mod-10 digit appended at the end, weights anchored to the right (the GS1/GTIN shape used
   * by Interleaved 2 of 5 and the 2-of-5 family; the rightmost data digit gets weight 3).
   */
  static gs1Mod10(): CheckDigitSpec {
    return new CheckDigitSpec("MOD10", 0, true, 1);
  }

  /** A mod-10 digit appended at the end with the weights anchored to the right. */
  static mod10Right(): CheckDigitSpec {
    return CheckDigitSpec.gs1Mod10();
  }

  /** A mod-10 digit appended at the end with the weights anchored to the left. */
  static mod10Left(): CheckDigitSpec {
    return new CheckDigitSpec("MOD10", 0, false, 1);
  }

  /**
   * A mod-10 digit appended at the end; the caller picks the weight anchoring
   * ({@link ANCHOR_RIGHT} or {@link ANCHOR_LEFT}).
   */
  static mod10(anchor: number): CheckDigitSpec {
    if (anchor !== ANCHOR_RIGHT && anchor !== ANCHOR_LEFT) {
      throw new Error("anchor must be ANCHOR_RIGHT or ANCHOR_LEFT");
    }
    return new CheckDigitSpec("MOD10", 0, anchor === ANCHOR_RIGHT, 1);
  }

  /**
   * A modulo-11 digit (weights 2-9 cycling from the right; the result is 1 for remainders
   * 0, 1 or 10) living <em>inside</em> the code at the given 1-based position. The digit itself
   * is excluded from its own calculation.
   *
   * @param position 1-based position of the digit in the complete code (1 = first digit)
   */
  static positionalMod11(position: number): CheckDigitSpec {
    if (position < 1) {
      throw new Error("position must be >= 1");
    }
    return new CheckDigitSpec("MOD11_POSITIONAL", position, true, position);
  }

  /** True when this spec places an external check value. */
  present(): boolean {
    return this.kind !== "NONE";
  }

  /** True when the check digit lives inside the code at a fixed position (not appended). */
  positional(): boolean {
    return this.kind === "MOD11_POSITIONAL";
  }

  /** The 1-based position of a positional check digit ({@code -1} when appended or absent). */
  position1(): number {
    return this.positional() ? this.position : -1;
  }

  /** The minimum payload length the computation requires (0 for {@link NONE}). */
  minPayloadLength(): number {
    return this.minPayload;
  }

  /**
   * Computes the check value over the given payload (a positional digit's own slot excluded).
   *
   * @throws InvalidSymbolException when the payload is too short for this spec
   */
  compute(payload: string): string {
    if (this.kind === "NONE") {
      return "";
    }
    requireDigits(payload);
    if (payload.length < this.minPayload) {
      throw new InvalidSymbolException(`Check-digit payload too short (${payload.length} digits, ${this.minPayload} required).`);
    }
    if (this.kind === "MOD10") {
      return mod10(payload, this.anchorRight);
    }
    return String(mod11(payload));
  }

  /**
   * The complete code for the given payload: the payload with the check value applied.
   *
   * @throws InvalidSymbolException when the payload is too short for this spec
   */
  apply(payload: string): string {
    if (this.kind === "MOD11_POSITIONAL") {
      const dv = this.compute(payload);
      return payload.substring(0, this.position - 1) + dv + payload.substring(this.position - 1);
    }
    return payload + this.compute(payload);
  }

  equals(other: CheckDigitSpec): boolean {
    return this.kind === other.kind && this.position === other.position
      && this.anchorRight === other.anchorRight;
  }

  toString(): string {
    if (this.kind === "NONE") {
      return "NONE";
    }
    if (this.kind === "MOD10") {
      return `MOD10(${this.anchorRight ? "right" : "left"})`;
    }
    return `MOD11@${this.position}(weights 2-9)`;
  }
}

/** Rejects non-numeric payloads (Number() would otherwise yield NaN or a wrong digit). */
function requireDigits(payload: string): void {
  for (let i = 0; i < payload.length; i++) {
    const c = payload.charCodeAt(i);
    if (c < 48 || c > 57) {
      throw new InvalidSymbolException(
        `Check-digit payload must be numeric (found '${payload.charAt(i)}' at position ${i + 1}).`,
      );
    }
  }
}

/** The value of a positional check digit over the complete code without it. */
function mod11(payload: string): number {
  let total = 0;
  let weight = 2;
  for (let i = payload.length - 1; i >= 0; i--) {
    total += Number(payload.charAt(i)) * weight;
    weight = weight === 9 ? 2 : weight + 1;
  }
  const dv = 11 - (total % 11);
  if (dv === 0 || dv === 10 || dv === 11) {
    return 1;
  }
  return dv;
}

/** Mod-10 with the weights anchored to the given side. */
function mod10(payload: string, anchorRight: boolean): string {
  if (payload.length === 0) {
    throw new InvalidSymbolException("Check-digit payload must not be empty.");
  }
  let sum = 0;
  const length = payload.length;
  for (let charPos = 0; charPos < length; charPos++) {
    const digit = Number(payload.charAt(charPos));
    const weighted = anchorRight ? (length - charPos) % 2 === 1 : (charPos + 1) % 2 === 1;
    sum += digit * (weighted ? 3 : 1);
  }
  const result = sum % 10;
  return result === 0 ? "0" : String(10 - result);
}
