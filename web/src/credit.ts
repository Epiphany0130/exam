export type Operation = "充值" | "赠送" | "扣减";
export function pointsFor(operation: Operation, value: number, rate: number) {
  if (!Number.isFinite(value) || value <= 0) return 0;
  const cents = Math.round(value * 100);
  const points = operation === "充值" ? (cents * rate) / 100 : value;
  if (
    !Number.isSafeInteger(points) ||
    points > 2147483647 ||
    Math.abs(cents / 100 - value) > 1e-8
  )
    return 0;
  return operation === "扣减" ? -points : points;
}
