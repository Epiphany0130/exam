// The server stores choices by original index, even after the options move.
export function displayedAnswer(answer: string, order: number[]) {
  return order.map((original, position) =>
    answer.includes(String.fromCharCode(65 + original))
      ? String.fromCharCode(65 + position)
      : "",
  ).join("");
}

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

export function milestones(events: Record<string, any>[], wins: number) {
  let run = 0,
    best = 0,
    days = 0,
    longest = 0,
    last = -2;
  const subjects = new Set<string>();
  const attempted = new Set<string>();
  const mistakes = new Set<string>();
  const recovered = new Set<string>();
  let correct = 0, daily = 0, peak = 0, activeDays = 0;
  for (const e of [...events].sort((a, b) => a.at - b.at)) {
    subjects.add(e.subject);
    if (e.question) attempted.add(e.question);
    if (e.right) {
      correct++;
      if (mistakes.has(e.question)) recovered.add(e.question);
    } else if (e.question) mistakes.add(e.question);
    run = e.right ? run + 1 : 0;
    best = Math.max(run, best);
    const d = day(e.at);
    daily = d === last ? daily + 1 : 1;
    peak = Math.max(peak, daily);
    if (d !== last) {
      activeDays++;
      days = d === last + 1 ? days + 1 : 1;
      last = d;
      longest = Math.max(longest, days);
    }
  }
  return [
    { title: "初出茅庐", rule: "完成首次练习作答", n: events.length, goal: 1 },
    { title: "百题斩", rule: "累计练习 100 题", n: events.length, goal: 100 },
    {
      title: "刷题达人",
      rule: "累计练习 1000 题",
      n: events.length,
      goal: 1000,
    },
    { title: "百发百中", rule: "连续答对 30 题", n: best, goal: 30 },
    { title: "持之以恒", rule: "连续练习 7 天", n: longest, goal: 7 },
    { title: "博学多才", rule: "练习 3 门科目", n: subjects.size, goal: 3 },
    { title: "渐入佳境", rule: "累计练习 10 题", n: events.length, goal: 10 },
    { title: "半千积累", rule: "累计练习 500 题", n: events.length, goal: 500 },
    { title: "小试锋芒", rule: "连续答对 5 题", n: best, goal: 5 },
    { title: "势如破竹", rule: "连续答对 15 题", n: best, goal: 15 },
    { title: "稳扎稳打", rule: "累计答对 50 题", n: correct, goal: 50 },
    { title: "一鼓作气", rule: "单日练习 30 题", n: peak, goal: 30 },
    { title: "三日之约", rule: "连续练习 3 天", n: longest, goal: 3 },
    { title: "日积月累", rule: "累计练习 30 天", n: activeDays, goal: 30 },
    { title: "广泛涉猎", rule: "练习 100 道不同的题", n: attempted.size, goal: 100 },
    { title: "知错就改", rule: "重新答对 1 道错题", n: recovered.size, goal: 1 },
    { title: "查漏补缺", rule: "重新答对 20 道不同错题", n: recovered.size, goal: 20 },
    { title: "再接再厉", rule: "累计赢得 3 场 PK", n: wins, goal: 3 },
    { title: "首战告捷", rule: "赢得一次好友 PK", n: wins, goal: 1 },
    { title: "常胜将军", rule: "累计赢得 10 场 PK", n: wins, goal: 10 },
  ];
}

export function newlyEarned(before: ReturnType<typeof milestones>, after: ReturnType<typeof milestones>) {
  const earned = new Set(before.filter(b => b.n >= b.goal).map(b => b.title));
  return after.filter(b => b.n >= b.goal && !earned.has(b.title));
}
