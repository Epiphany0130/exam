import { it, expect } from "vitest";
import { displayedAnswer, rank, choice, streak, groupQuestionIndices } from "./rules";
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
import { paperSummary, eligible } from "./paper";
it("P06 filters the pool by chapter, difficulty and knowledge point", () => {
  const rows = [
    { type: "单选", chapter: "a", tags: ["k"], level: "简单" },
    { type: "判断", chapter: "a", level: "简单" },
  ];
  expect(eligible(rows, { chapter: "a", tag: "k", level: "简单" })).toEqual(
    rows.slice(0, 1),
  );
  expect(eligible(rows, {})).toHaveLength(2);
});
it("P06 shows planned points until a selection replaces the plan", () => {
  const plan = [
    { type: "多选", count: 3, points: 2 },
    { type: "填空", count: 2, points: 4 },
  ];
  expect(paperSummary(plan, [])).toEqual({ count: 5, points: 14 });
  expect(paperSummary(plan, [{ points: 5 }, { points: 4 }])).toEqual({
    count: 2,
    points: 9,
  });
});

it("groups by first appearance while preserving original question indices", () => {
  expect(
    groupQuestionIndices(
      ["判断", "单选", "判断", "简答"].map((type) => ({ type })),
    ),
  ).toEqual([
    { type: "判断", indices: [0, 2] },
    { type: "单选", indices: [1] },
    { type: "简答", indices: [3] },
  ]);
});

import { milestones, newlyEarned } from "./rules";
it("保留历史最长连续学习和连对记录", () => {
  const events = Array.from({ length: 7 }, (_, i) => ({
    at: i * 86400000,
    right: true,
  }));
  events.push({ at: 12 * 86400000, right: false });
  expect(milestones(events.reverse(), 1).slice(0,6).map((m) => m.n)).toEqual([
    8, 8, 8, 7, 7, 1,
  ]);
});

it("maps original answers to the displayed positions", () => {
  expect(displayedAnswer("D", [3, 2, 1, 0])).toBe("A");
  expect(displayedAnswer("AC", [2, 3, 0, 1])).toBe("AC");
  expect(displayedAnswer("AD", [2, 0, 3, 1])).toBe("BC");
  expect(displayedAnswer("B", [0, 1, 2])).toBe("B");
});

it("同时解锁，错题去重，重复刷新不提示", () => {
  const events = Array.from({length: 10}, (_, at) => ({at, question:"a", right: at >= 5}));
  const badges = milestones(events, 3);
  expect(newlyEarned(milestones(events.slice(0,9),2), badges).map(b=>b.title))
    .toEqual(["渐入佳境","小试锋芒","再接再厉"]);
  expect(badges.find(b=>b.title==="查漏补缺")?.n).toBe(1);
  expect(newlyEarned(badges,badges)).toEqual([]);
  expect(new Set(badges.map(b=>b.title)).size).toBe(20);
});
