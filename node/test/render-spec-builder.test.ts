import { test } from "node:test";
import assert from "node:assert/strict";

import {
  RenderSpecBuilder,
  linearDefaults,
  matrixDefaults,
  renderSpec,
  toBuilder,
} from "../src/render/render-spec.ts";

/**
 * RenderSpecBuilder (item 6 of the 2.2.0 plan, Node mirror): the builder produces a spec equal
 * to the equivalent factory call, out-of-bounds values fail with the same messages, and
 * toBuilder(spec).build() reproduces the original.
 */

test("builder produces the equivalent spec", () => {
  const built = new RenderSpecBuilder()
    .barWidth(2)
    .barHeight(80)
    .wideRatio(3.0)
    .moduleSize(6)
    .foreground("#123456")
    .background("#654321")
    .build();
  assert.deepEqual(built, renderSpec(2, 80, 3.0, 6, "#123456", "#654321"));
});

test("unset fields keep the defaults", () => {
  assert.deepEqual(new RenderSpecBuilder().build(), linearDefaults());
  assert.deepEqual(new RenderSpecBuilder().build(), matrixDefaults());
});

test("toBuilder reproduces the original", () => {
  const original = renderSpec(3, 90, 2.5, 8, "#ff0000", "#0000ff");
  assert.deepEqual(toBuilder(original).build(), original);
  assert.deepEqual(toBuilder(original).barWidth(5).build(), renderSpec(5, 90, 2.5, 8, "#ff0000", "#0000ff"));
});

test("out-of-bounds values fail with the same messages", () => {
  let viaBuilder: unknown;
  let viaFactory: unknown;
  try {
    new RenderSpecBuilder().barWidth(101).build();
  } catch (e) {
    viaBuilder = (e as Error).message;
  }
  try {
    renderSpec(101, 0, 0, 0, "#000000", "#ffffff");
  } catch (e) {
    viaFactory = (e as Error).message;
  }
  assert.equal(viaFactory, viaBuilder);
});
