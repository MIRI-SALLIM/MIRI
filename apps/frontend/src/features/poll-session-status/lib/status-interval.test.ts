import { expect, it } from "vitest";

import { getStatusInterval } from "./status-interval";

it.each([
  [0, 5_000],
  [299_999, 5_000],
  [300_000, 10_000],
  [899_999, 10_000],
  [900_000, 20_000],
  [1_799_999, 20_000],
  [1_800_000, false],
])("at %i ms polls every %s", (elapsed, expected) => {
  expect(getStatusInterval(elapsed)).toBe(expected);
});
