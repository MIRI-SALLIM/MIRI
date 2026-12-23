import { expect, it } from "vitest";

import { getStatusInterval } from "./status-interval";

it.each([
  [0, false, 2_000],
  [0, true, 1_000],
  [119_999, true, 1_000],
  [120_000, true, 5_000],
  [120_000, false, 5_000],
  [300_000, true, 15_000],
  [900_000, true, 30_000],
  [1_799_999, false, 30_000],
  [1_800_000, true, false],
])("at %i ms with partnerJoined=%s polls every %s", (elapsed, joined, expected) => {
  expect(getStatusInterval(elapsed, joined)).toBe(expected);
});
