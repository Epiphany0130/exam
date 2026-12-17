import { expect, test } from "@playwright/test";

test("背题按判断题标准答案筛选，切换范围后恢复进度", async ({ page, request }) => {
  let token = "";
  async function api(action: string, data: object) {
    const response = await request.post("/api/" + action, {
      data, headers: { "X-Session": token },
    });
    expect(response.ok(), action).toBeTruthy();
    return response.json();
  }
  token = (await api("login", { studentId: "admin", password: "TestPass123" })).token;
  const major = (await api("group", { name: "背题专业", type: "major" })).id;
  const group = (await api("group", { parent: major, name: "背题班", type: "class" })).id;
  const subject = (await api("category", { type: "subject", name: "数学", audience: [group] })).id;
  let favorite = "";
  for (const [title, type, answer] of [
    ["一加一等于几？", "单选", "A"],
    ["二是偶数", "判断", "A"],
    ["三是偶数", "判断", "B"],
    ["四是偶数", "判断", "A"],
  ]) {
    const item = await api("question", { subject, title, type, answer, level: "简单", options: ["二", "三"] });
    if (answer === "B") favorite = item.id;
  }
  const code = (await api("invite", { count: 1, uses: 1, expires: Date.now() + 600000 })).items[0].id;
  token = (await api("register", {
    studentId: "memorize", name: "小陈", code, group, major,
    password: "TestPass123", email: "memorize@example.com",
  })).token;
  await api("favorite", { id: favorite });
  await page.addInitScript((value) => (localStorage.passup = value), token);
  await page.setViewportSize({ width: 320, height: 640 });
  await page.goto("/");
  const filter = page.getByRole("group", { name: "判断题答案" });
  const heading = page.locator(".practice-heading");
  await page.getByText("背题模式", { exact: true }).click();
  await expect(heading).toContainText("1 / 4");
  await filter.getByText("只看正确").click();
  await expect(heading).toContainText("1 / 2");
  await expect(page.locator(".pick.ok")).toContainText("正确");
  await filter.getByText("题目列表").click();
  const list = page.locator(".study-overview");
  await expect(list.locator("button")).toHaveCount(2);
  await expect(list).toContainText("二是偶数");
  await list.getByText("四是偶数").click();
  await expect(heading).toContainText("2 / 2");
  await filter.getByText("只看错误").click();
  await expect(heading).toContainText("1 / 1");
  await expect(page.locator(".pick.ok")).toContainText("错误");
  await expect(page.locator(".practice-body h3")).toHaveText("三是偶数");
  await filter.getByText("题目列表").click();
  await expect(list.locator("button")).toHaveCount(1);
  await expect(list).toContainText("三是偶数");
  await page.locator(".ant-modal-close").click();
  await expect(list).toBeHidden();
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(320);
  if (process.env.PASSUP_VISUAL) await page.screenshot({ path: "test-results/judgment.png" });
  await page.setViewportSize({ width: 1200, height: 800 });
  await expect(page.locator(".answer-sheet button")).toHaveCount(1);
  if (process.env.PASSUP_VISUAL) await page.screenshot({ path: "test-results/judgment-desktop.png" });
  const bar = await filter.boundingBox();
  const body = await page.locator(".practice-body").boundingBox();
  expect(bar!.height).toBeLessThanOrEqual(32);
  expect(body!.y - (bar!.y + bar!.height)).toBeLessThanOrEqual(8);
  await filter.getByText("只看正确").click();
  await expect(heading).toContainText("2 / 2");
  await expect(page.locator(".answer-sheet button")).toHaveCount(2);
  await page.reload();
  await expect(page.locator(".focus-config")).toContainText("只看正确");
  await page.getByText("继续练习").click();
  await expect(heading).toContainText("2 / 2");
  await filter.getByText("全部").click();
  await expect(heading).toContainText("1 / 4");
  await page.getByRole("button", { name: "返回" }).click();
  await page.getByText("练习设置").click();
  await filter.getByText("只看错误").click();
  await page.getByText("顺序", { exact: true }).click();
  await expect(filter).toHaveCount(0);
  await page.getByText("背题", { exact: true }).click();
  await expect(filter.getByRole("radio", { name: "全部" })).toBeChecked();
  await page.locator(".scope-form").getByText(/收藏夹/).click();
  await filter.getByText("只看错误").click();
  await page.getByText("完成", { exact: true }).click();
  await page.getByText("开始背题").click();
  await expect(heading).toContainText("1 / 1");
  await filter.getByText("只看正确").click();
  await expect(page.getByText("当前范围内暂无答案为“正确”的判断题")).toBeVisible();
  await expect(filter.getByRole("radio", { name: "只看错误" })).toBeChecked();
  await expect(page.locator(".practice-body h3")).toHaveText("三是偶数");
  expect((await api("stats", {})).events).toHaveLength(0);
});
