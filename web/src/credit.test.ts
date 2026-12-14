import { expect, it } from "vitest";
import { pointsFor } from "./credit";
it("P11 applies the configured conversion rate to each selected student", () => {
  expect(pointsFor("充值", 5, 50)).toBe(250);
  expect(pointsFor("充值", 5, 60)).toBe(300);
  expect(pointsFor("充值", 1.1, 50)).toBe(55);
  expect(pointsFor("扣减", 10, 50)).toBe(-10);
  expect(pointsFor("赠送", 10, 50)).toBe(10);
});
it("P11 rejects fractional points, negative values and empty amounts", () => {
  for (const v of [0, -1, NaN, 0.01]) expect(pointsFor("充值", v, 50)).toBe(0);
  expect(pointsFor("扣减", 0.1, 50)).toBe(0);
});
