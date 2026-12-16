import { expect, test } from "@playwright/test";

test("判断自动跳题、填空改判和错题提示", async ({ page, request }) => {
  let token = "";
  async function api(action: string, data: object) {
    const response = await request.post("/api/" + action, {
      data, headers: { "X-Session": token },
    });
    expect(response.ok(), action).toBeTruthy();
    return response.json();
  }
  token = (await api("login", { studentId: "admin", password: "TestPass123" })).token;
  const major = (await api("group", { name: "填空专业", type: "major" })).id;
  const group = (await api("group", { parent: major, name: "填空班", type: "class" })).id;
  const subject = (await api("category", { type: "subject", name: "数学", audience: [group] })).id;
  for (const [title, type, answer] of [
    ["二是偶数", "判断", "A"],
    ["一加一", "填空", "二；2"],
    ["二加二", "填空", "四；4"],
  ]) await api("question", { subject, title, type, answer, level: "简单" });
  const code = (await api("invite", { count: 1, uses: 1, expires: Date.now() + 600000 })).items[0].id;
  token = (await api("register", {
    studentId: "blank", name: "小陈", code, group, major,
    password: "TestPass123", email: "blank@example.com",
  })).token;
  await api("profile", { auto: false });
  await page.addInitScript((value) => (localStorage.passup = value), token);
  await page.goto("/");
  await page.locator(".focus-action").click();
  await page.locator(".pick").filter({ hasText: "正确" }).click();
  await expect(page.locator(".practice-heading")).toContainText("2 / 3");
  const submit = page.getByRole("button", { name: /^提\s*交$/ });
  await page.locator("textarea").fill("2");
  await submit.click();
  await expect(page.getByText("回答正确")).toBeVisible();
  await page.getByText("下一题").click();
  await page.locator("textarea:enabled").fill("肆");
  await submit.click();
  await expect(page.getByText("回答错误")).toBeVisible();
  await page.getByText("改判为正确").click();
  await expect(page.getByText("回答正确")).toBeVisible();
  expect((await api("bank", {})).wrong).toHaveLength(0);
  await page.getByText("改判为错误").click();
  await expect(page.getByText("回答错误")).toBeVisible();
  expect((await api("stats", {})).events).toHaveLength(3);
  await page.getByText("结束练习").click();
  await expect(page.locator(".subject-metrics").getByText("1", { exact: true })).toBeVisible();
  await page.getByText("错题本", { exact: true }).click();
  await expect(page.getByText(/连续答对 3 次/)).toBeVisible();
});
