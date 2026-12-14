import type { Row } from "./store";
export function eligible(pool: Row[], filter: Row) {
  return pool.filter(
    (q) =>
      (!filter.chapter || filter.chapter === q.chapter) &&
      (!filter.tag || q.tags?.includes(filter.tag)) &&
      (!filter.level || q.level === filter.level),
  );
}
export function paperSummary(plan: Row[], questions: Row[]) {
  const rows = questions.length ? questions : plan;
  return rows.reduce<{ points: number; count: number }>(
    (r, row) => {
      const n = questions.length ? 1 : row.count || 0;
      return { count: r.count + n, points: r.points + n * (row.points || 0) };
    },
    { count: 0, points: 0 },
  );
}
