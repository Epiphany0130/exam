export function choice(value: string, letter: string, multi: boolean) {
  return multi
    ? value.includes(letter)
      ? value.replace(letter, "")
      : value + letter
    : letter;
}
export function rank(rows: any[], field: string) {
  let n = 0;
  return [...rows]
    .sort((a, b) => b[field] - a[field])
    .map((x, i, a) => ({
      ...x,
      rank: i && x[field] === a[i - 1][field] ? n : (n = i + 1),
    }));
}
const day = (t: number) => Math.floor((t + 28800000) / 86400000);
export function streak(times: number[], now = Date.now()) {
  const days = new Set(times.map(day));
  let d = day(now),
    n = 0;
  if (!days.has(d)) d--;
  while (days.has(d--)) n++;
  return n;
}

export function groupQuestionIndices(questions: { type: string }[]) {
  const groups = new Map<string, number[]>();
  questions.forEach(({ type }, index) => {
    if (!groups.has(type)) groups.set(type, []);
    groups.get(type)!.push(index);
  });
  return Array.from(groups, ([type, indices]) => ({ type, indices }));
}
