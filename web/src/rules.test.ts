import { it, expect } from "vitest";
import { rank, choice, streak } from "./rules";
it("P04 multiple choice toggle", () =>
  expect(choice("AC", "A", true)).toBe("C"));
it("P09 ties", () =>
  expect(rank([{ n: 2 }, { n: 3 }, { n: 3 }], "n").map((x) => x.rank)).toEqual([
    1, 1, 3,
  ]));
it("P09 streak across midnight", () =>
  expect(
    streak(
      [Date.parse("2026-12-13T15:59Z"), Date.parse("2026-12-13T16:01Z")],
      Date.parse("2026-12-13T17:00Z"),
    ),
  ).toBe(2));
