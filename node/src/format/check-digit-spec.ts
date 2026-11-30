import { InvalidSymbolException } from "../encode/api/invalid-symbol-exception.ts";

/** Weights are anchored to the right of the payload (GS1/GTIN, Interleaved 2 of 5). */
export const ANCHOR_RIGHT = 0;
/** Weights are anchored to the left of the payload. */
export const ANCHOR_LEFT = 1;

type Kind = "NONE" | "MODULO" | "BY_DIGIT";

interface Fields {
  kind: Kind;
  modulus: number;
  weights: readonly number[];
  anchorRight: boolean;
  sumProductDigits: boolean;
  /** Final digit for each raw result 0..modulus. */
  resultMap: readonly number[];
  /** 1-based position of the digit in the complete code; 0 = appended at the end. */
  position: number;
  /** 1-based position of the selecting digit (BY_DIGIT only). */
  selector: number;
  branches: ReadonlyMap<string, CheckDigitSpec>;
}

/**
 * The external check-digit strategy of a linear format: how the check value is computed and where
 * it is placed. Used together with {@link import("./linear-barcode-format.js").LinearBarcodeFormat.withFixedLength}
 * and the format-level configuration parameters to configure business-specific symbol layouts
 * (e.g. the FEBRABAN boleto and arrecadação barcodes) without dedicated format ids.
 *
 * Port of {@code org.bars4j.format.CheckDigitSpec}.
 *
 * <ul>
 *   <li>{@link modulo} — a weighted modulo digit: {@link weights} (cycled from the anchor side,
 *       the right by default), {@link sumProductDigits} (Luhn style), {@link mapResult} (raw
 *       result {@code modulus - sum % modulus} to the final digit; by default 10 or more become 0)
 *       and {@link at} (1-based position inside the code; appended by default).</li>
 *   <li>{@link byDigit} — picks one of several specs from the digit at a given position.</li>
 * </ul>
 *
 * <pre>
 * // FEBRABAN arrecadação (concessionárias e tributos)
 * const arrecadacao = CheckDigitSpec.byDigit(3)
 *   .when("67", CheckDigitSpec.modulo(10).weights(2, 1).sumProductDigits(true).at(4))
 *   .when("89", CheckDigitSpec.modulo(11).weights(2, 3, 4, 5, 6, 7, 8, 9).at(4));
 * </pre>
 */
export class CheckDigitSpec {
  /** No external check value: {@link compute} returns an empty string. */
  static readonly NONE = new CheckDigitSpec({
    kind: "NONE", modulus: 0, weights: [], anchorRight: true, sumProductDigits: false,
    resultMap: [], position: 0, selector: 0, branches: new Map(),
  });

  private readonly f: Fields;

  private constructor(fields: Fields) {
    this.f = fields;
  }

  private with(changes: Partial<Fields>): CheckDigitSpec {
    return new CheckDigitSpec({ ...this.f, ...changes });
  }

  // --- generic builder ---------------------------------------------------------------------------

  /**
   * A weighted modulo check digit, appended at the end, with weight 1, no product-digit sum and
   * the default result mapping (raw results of 10 or more become 0).
   *
   * @param modulus the modulus, between 2 and 97
   */
  static modulo(modulus: number): CheckDigitSpec {
    if (!Number.isInteger(modulus) || modulus < 2 || modulus > 97) {
      throw new Error(`modulus must be between 2 and 97: ${modulus}`);
    }
    return new CheckDigitSpec({
      kind: "MODULO", modulus, weights: [1], anchorRight: true, sumProductDigits: false,
      resultMap: defaultResultMap(modulus), position: 0, selector: 0, branches: new Map(),
    });
  }

  /** The weights, cycled from the anchor side (the rightmost digit by default). */
  weights(...weights: number[]): CheckDigitSpec {
    this.requireModulo("weights");
    if (weights.length === 0) {
      throw new Error("At least one weight is required");
    }
    for (const w of weights) {
      if (!Number.isInteger(w) || w < 0) {
        throw new Error(`Weights must be non-negative integers: ${w}`);
      }
    }
    return this.with({ weights: [...weights] });
  }

  /** Which end of the payload the first weight applies to: {@link ANCHOR_RIGHT} or {@link ANCHOR_LEFT}. */
  anchor(anchor: number): CheckDigitSpec {
    this.requireModulo("anchor");
    if (anchor !== ANCHOR_RIGHT && anchor !== ANCHOR_LEFT) {
      throw new Error("anchor must be ANCHOR_RIGHT or ANCHOR_LEFT");
    }
    return this.with({ anchorRight: anchor === ANCHOR_RIGHT });
  }

  /** Whether each weighted product is reduced to the sum of its digits (e.g. 14 counts as 5). */
  sumProductDigits(sumProductDigits: boolean): CheckDigitSpec {
    this.requireModulo("sumProductDigits");
    return this.with({ sumProductDigits });
  }

  /**
   * Maps a raw result ({@code modulus - sum % modulus}, between 1 and {@code modulus}) to the
   * final digit, e.g. {@code mapResult(10, 1).mapResult(11, 1)} for the boleto general DV.
   */
  mapResult(raw: number, digit: number): CheckDigitSpec {
    this.requireModulo("mapResult");
    if (!Number.isInteger(raw) || raw < 0 || raw > this.f.modulus) {
      throw new Error(`raw result must be between 0 and ${this.f.modulus}: ${raw}`);
    }
    if (!Number.isInteger(digit) || digit < 0 || digit > 9) {
      throw new Error(`digit must be between 0 and 9: ${digit}`);
    }
    const map = [...this.f.resultMap];
    map[raw] = digit;
    return this.with({ resultMap: map });
  }

  /** Places the digit inside the complete code at the given 1-based position. */
  at(position: number): CheckDigitSpec {
    this.requireModulo("at");
    if (!Number.isInteger(position) || position < 1) {
      throw new Error("position must be >= 1");
    }
    return this.with({ position });
  }

  /** Appends the digit at the end of the code (the default). */
  appended(): CheckDigitSpec {
    this.requireModulo("appended");
    return this.with({ position: 0 });
  }

  /**
   * A spec that picks one of several specs from the digit at the given 1-based position. Add the
   * alternatives with {@link when}; a digit without an alternative is rejected when encoding.
   */
  static byDigit(position: number): CheckDigitSpec {
    if (!Number.isInteger(position) || position < 1) {
      throw new Error("position must be >= 1");
    }
    return new CheckDigitSpec({
      kind: "BY_DIGIT", modulus: 0, weights: [], anchorRight: true, sumProductDigits: false,
      resultMap: [], position: 0, selector: position, branches: new Map(),
    });
  }

  /**
   * Adds the spec used when the selecting digit is one of {@code digits} (e.g. {@code "67"}). The
   * selecting digit must come before a positional check digit.
   */
  when(digits: string, spec: CheckDigitSpec): CheckDigitSpec {
    if (this.f.kind !== "BY_DIGIT") {
      throw new Error("when(...) applies to byDigit(...) specs only");
    }
    if (!digits) {
      throw new Error("At least one selecting digit is required");
    }
    if (spec.f.kind !== "MODULO") {
      throw new Error(`The alternative must be a modulo spec: ${spec.toString()}`);
    }
    if (spec.f.position !== 0 && this.f.selector >= spec.f.position) {
      throw new Error(`The selecting digit (position ${this.f.selector}) must come before the check digit (position ${spec.f.position})`);
    }
    const map = new Map(this.f.branches);
    for (const c of digits) {
      if (c < "0" || c > "9") {
        throw new Error(`Selecting digits must be 0-9: ${c}`);
      }
      map.set(c, spec);
    }
    return this.with({ branches: new Map([...map.entries()].sort(([a], [b]) => a.localeCompare(b))) });
  }

  // --- presets -----------------------------------------------------------------------------------

  /**
   * A mod-10 digit appended at the end, weights anchored to the right (the GS1/GTIN shape used
   * by Interleaved 2 of 5 and the 2-of-5 family; the rightmost data digit gets weight 3).
   */
  static gs1Mod10(): CheckDigitSpec {
    return CheckDigitSpec.modulo(10).weights(3, 1);
  }

  /** A mod-10 digit appended at the end with the weights anchored to the right. */
  static mod10Right(): CheckDigitSpec {
    return CheckDigitSpec.gs1Mod10();
  }

  /** A mod-10 digit appended at the end with the weights anchored to the left. */
  static mod10Left(): CheckDigitSpec {
    return CheckDigitSpec.modulo(10).weights(3, 1).anchor(ANCHOR_LEFT);
  }

  /**
   * A mod-10 digit appended at the end; the caller picks the weight anchoring
   * ({@link ANCHOR_RIGHT} or {@link ANCHOR_LEFT}).
   */
  static mod10(anchor: number): CheckDigitSpec {
    return CheckDigitSpec.modulo(10).weights(3, 1).anchor(anchor);
  }

  /**
   * A modulo-11 digit (weights 2-9 cycling from the right; raw results 10 and 11 become 1, the
   * FEBRABAN boleto general DV) living <em>inside</em> the code at the given 1-based position.
   */
  static positionalMod11(position: number): CheckDigitSpec {
    if (position < 1) {
      throw new Error("position must be >= 1");
    }
    return CheckDigitSpec.modulo(11).weights(2, 3, 4, 5, 6, 7, 8, 9)
      .mapResult(10, 1).mapResult(11, 1).at(position);
  }

  // --- queries -----------------------------------------------------------------------------------

  /** True when this spec places an external check value. */
  present(): boolean {
    return this.f.kind !== "NONE";
  }

  /**
   * True when the check digit lives inside the code at a fixed position (not appended). A
   * {@link byDigit} spec is positional when all its alternatives share the same position.
   */
  positional(): boolean {
    return this.position1() > 0;
  }

  /** The 1-based position of a positional check digit ({@code -1} when appended or absent). */
  position1(): number {
    if (this.f.kind === "MODULO") {
      return this.f.position > 0 ? this.f.position : -1;
    }
    if (this.f.kind === "BY_DIGIT" && this.f.branches.size > 0) {
      const positions = new Set([...this.f.branches.values()].map((b) => b.position1()));
      return positions.size === 1 ? [...positions][0] : -1;
    }
    return -1;
  }

  /** The minimum payload length the computation requires (0 for {@link NONE}). */
  minPayloadLength(): number {
    if (this.f.kind === "MODULO") {
      return this.f.position > 0 ? this.f.position : 1;
    }
    if (this.f.kind === "BY_DIGIT") {
      let min = this.f.selector;
      for (const b of this.f.branches.values()) {
        min = Math.max(min, b.minPayloadLength());
      }
      return min;
    }
    return 0;
  }

  // --- computation -------------------------------------------------------------------------------

  /**
   * Computes the check value over the given payload (a positional digit's own slot excluded).
   *
   * @throws InvalidSymbolException when the payload is not numeric or too short for this spec
   */
  compute(payload: string): string {
    if (this.f.kind === "NONE") {
      return "";
    }
    this.requirePayload(payload);
    if (this.f.kind === "BY_DIGIT") {
      return this.select(payload).compute(payload);
    }
    return String(this.moduloDigit(payload));
  }

  /**
   * The complete code for the given payload: the payload with the check value applied.
   *
   * @throws InvalidSymbolException when the payload is not numeric or too short for this spec
   */
  apply(payload: string): string {
    if (this.f.kind === "NONE") {
      return payload;
    }
    if (this.f.kind === "BY_DIGIT") {
      this.requirePayload(payload);
      return this.select(payload).apply(payload);
    }
    const dv = this.compute(payload);
    const p = this.f.position;
    return p > 0 ? payload.substring(0, p - 1) + dv + payload.substring(p - 1) : payload + dv;
  }

  /**
   * Validates a complete code (payload plus check value) and throws when the check value does not
   * match.
   *
   * @throws InvalidSymbolException when the code is not numeric, too short or its digit is wrong
   */
  verify(code: string): void {
    if (this.f.kind === "NONE") {
      return;
    }
    requireDigits(code);
    if (this.f.kind === "BY_DIGIT") {
      if (code.length < this.f.selector) {
        throw new InvalidSymbolException("Code too short to select a check-digit rule.");
      }
      this.select(code).verify(code);
      return;
    }
    if (code.length < 2) {
      throw new InvalidSymbolException("Code too short for check digit verification.");
    }
    const p = this.f.position;
    const index = p > 0 ? p - 1 : code.length - 1;
    if (index >= code.length) {
      throw new InvalidSymbolException(`Check digit position ${p} is beyond the code length (${code.length}).`);
    }
    const expected = this.compute(code.substring(0, index) + code.substring(index + 1));
    if (code.charAt(index) !== expected) {
      throw new InvalidSymbolException(`Invalid check digit${p > 0 ? ` at position ${p}` : ""}: expected ${expected} but was ${code.charAt(index)}.`);
    }
  }

  equals(other: CheckDigitSpec): boolean {
    const a = this.f;
    const b = other.f;
    if (a.kind !== b.kind || a.modulus !== b.modulus || a.anchorRight !== b.anchorRight
      || a.sumProductDigits !== b.sumProductDigits || a.position !== b.position
      || a.selector !== b.selector || !sameNumbers(a.weights, b.weights)
      || !sameNumbers(a.resultMap, b.resultMap) || a.branches.size !== b.branches.size) {
      return false;
    }
    for (const [digit, spec] of a.branches) {
      const otherSpec = b.branches.get(digit);
      if (otherSpec === undefined || !spec.equals(otherSpec)) {
        return false;
      }
    }
    return true;
  }

  toString(): string {
    const f = this.f;
    if (f.kind === "NONE") {
      return "NONE";
    }
    if (f.kind === "BY_DIGIT") {
      const parts = [...f.branches.entries()].map(([d, s]) => `${d}=${s.toString()}`);
      return `BY_DIGIT@${f.selector}{${parts.join(", ")}}`;
    }
    let s = `MOD${f.modulus}${f.position > 0 ? `@${f.position}` : ""}(weights [${f.weights.join(", ")}] ${f.anchorRight ? "from right" : "from left"}`;
    if (f.sumProductDigits) {
      s += ", sum product digits";
    }
    const def = defaultResultMap(f.modulus);
    for (let raw = 0; raw <= f.modulus; raw++) {
      if (f.resultMap[raw] !== def[raw]) {
        s += `, ${raw}->${f.resultMap[raw]}`;
      }
    }
    return `${s})`;
  }

  private select(text: string): CheckDigitSpec {
    const c = text.charAt(this.f.selector - 1);
    const spec = this.f.branches.get(c);
    if (spec === undefined) {
      throw new InvalidSymbolException(`No check-digit rule for '${c}' at position ${this.f.selector} (configured: [${[...this.f.branches.keys()].join(", ")}]).`);
    }
    return spec;
  }

  private moduloDigit(payload: string): number {
    const { weights, anchorRight, sumProductDigits, modulus, resultMap } = this.f;
    const n = payload.length;
    let total = 0;
    for (let k = 0; k < n; k++) {
      const i = anchorRight ? n - 1 - k : k;
      const product = (payload.charCodeAt(i) - 48) * weights[k % weights.length];
      total += sumProductDigits ? digitSum(product) : product;
    }
    return resultMap[modulus - (total % modulus)];
  }

  private requirePayload(payload: string): void {
    requireDigits(payload);
    const min = this.minPayloadLength();
    if (payload.length < min) {
      throw new InvalidSymbolException(`Check-digit payload too short (${payload.length} digits, ${min} required).`);
    }
  }

  private requireModulo(method: string): void {
    if (this.f.kind !== "MODULO") {
      throw new Error(`${method}(...) applies to modulo(...) specs only`);
    }
  }
}

/** Rejects non-numeric payloads (Number() would otherwise yield NaN or a wrong digit). */
function requireDigits(payload: string): void {
  if (payload == null) {
    throw new InvalidSymbolException("Check-digit payload must not be null.");
  }
  for (let i = 0; i < payload.length; i++) {
    const c = payload.charCodeAt(i);
    if (c < 48 || c > 57) {
      throw new InvalidSymbolException(
        `Check-digit payload must be numeric (found '${payload.charAt(i)}' at position ${i + 1}).`,
      );
    }
  }
}

function digitSum(value: number): number {
  let sum = 0;
  while (value > 0) {
    sum += value % 10;
    value = Math.floor(value / 10);
  }
  return sum;
}

function defaultResultMap(modulus: number): number[] {
  const map: number[] = [];
  for (let raw = 0; raw <= modulus; raw++) {
    map.push(raw >= 10 ? 0 : raw);
  }
  return map;
}

function sameNumbers(a: readonly number[], b: readonly number[]): boolean {
  return a.length === b.length && a.every((v, i) => v === b[i]);
}
