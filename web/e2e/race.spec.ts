import { test, expect, type Page } from "@playwright/test";
test("two students race independently, reconnect and settle", async ({
  page,
  browser,
  request,
}) => {
  async function api(action: string, data: any, token = "") {
    const r = await request.post("/api/" + action, {
      data,
      headers: { "X-Session": token },
    });
    expect(r.ok(), action + " " + (r.ok() ? "" : await r.text())).toBeTruthy();
    return r.json();
  }
  const { token } = await api("login", {
    studentId: "admin",
    password: "TestPass123",
  });
  const admin = (action: string, data: any) => api(action, data, token);
  const major = (await admin("group", { name: "竞速专业", type: "major" })).id;
  const group = (
    await admin("group", { name: "竞速班", type: "class", parent: major })
  ).id;
  const subject = (
    await admin("category", { type: "subject", audience: [group], name: "竞速科目" })
  ).id;
  for (let i = 1; i <= 30; i++)
    await admin("question", {
      subject,
      title: "竞速题" + i,
      type: "单选",
      level: "简单",
      options: ["甲", "乙"],
      answer: "A",
    });
  async function enter(p: Page) {
    await p.getByText("好友 PK", { exact: true }).first().click();
  }
  async function student(p: Page, n: string) {
    const code = (
      await admin("invite", { count: 1, uses: 1, expires: Date.now() + 600000 })
    ).items[0].id;
    const r = await api("register", {
      studentId: "race" + n,
      name: "学生" + n,
      code,
      group,
      major,
      password: "TestPass123",
      email: "race" + n + "@example.com",
    });
    await p.addInitScript((t) => (localStorage.passup = t), r.token);
    await p.goto("/");
    await enter(p);
    return r.token;
  }
  const guest = await browser.newPage({
    viewport: { width: 360, height: 800 },
  });
  const hostToken = await student(page, "1");
  await student(guest, "2");
  await page.locator(".race .ant-select").click();
  await page
    .locator(".ant-select-item-option")
    .filter({ hasText: "竞速科目" })
    .click();
  await page.getByLabel("题量", { exact: true }).fill("30");
  await page.locator(".race").getByText("判断", { exact: true }).click();
  await page.locator(".race").getByText("多选", { exact: true }).click();
  await page.getByText("创建实时房间").click();
  const code = await page.locator(".race code").innerText({ timeout: 5000 });
  // A stale tab must not occupy the guest seat or hide question 11.
  const stale = await guest.evaluate((code) => new Promise<string>((resolve, reject) => {
    const socket = new WebSocket("/api/ws/race");
    socket.onopen = () => socket.send(JSON.stringify({
      action: "join", token: localStorage.passup, code,
    }));
    socket.onmessage = ({ data }) => {
      resolve(JSON.parse(data).error);
      socket.close();
    };
    socket.onerror = () => reject(new Error("WebSocket failed"));
  }), code);
  expect(stale).toContain("刷新整个网页");
  await guest.getByPlaceholder("输入 8 位房间码").fill(code);
  await guest.getByText("进入房间").click();
  for (const p of [page, guest]) {
    await p.setViewportSize({ width: 320, height: 568 });
    await expect(p.locator(".lobby")).toContainText("30 题 · 限时 540 秒");
    await expect(p.locator(".lobby")).toBeInViewport({ ratio: 1 });
    for (const label of ["准备开赛", "解散房间", "复制"])
      await expect(p.getByText(label, { exact: true })).toBeInViewport({
        ratio: 1,
      });
    await p.getByText("准备开赛").click();
  }
  async function solve(p: Page, from: number, to: number) {
    for (let i = from; i <= to; i++) {
      await expect(p.locator(".race")).toContainText("第 " + i + " 题", {
        timeout: 7500,
      });
      await p.locator(".race .pick").first().click();
    }
  }
  await solve(page, 1, 30);
  await expect(page.getByText(/已交卷，双方完成后公布胜负/)).toBeVisible();
  await expect(guest.locator(".race")).toContainText("30 / 30");
  await solve(guest, 1, 10);
  await expect(guest.locator(".race")).toContainText("第 11 题");
  await guest.reload();
  await enter(guest);
  await solve(guest, 11, 30);
  await expect(page.getByText("挑战胜利")).toBeVisible();
  await expect(guest.getByText("惜败")).toBeVisible();
  expect((await api("arena", {}, hostToken)).items[0].score).toBe(30);
  await page.getByText("查看战绩").click();
  await page.getByText("异步挑战").click();
  await page.locator(".ant-modal .ant-select").click();
  await page.locator(".ant-select-item-option:visible").filter({ hasText: "竞速科目" }).click();
  await page.getByLabel("题量", { exact: true }).fill("2");
  await page.getByText("发起挑战并开始答题").click();
  await expect(page.getByText("1 / 2 · 单选")).toBeVisible();
  await page.locator(".pick").first().click();
  await page.getByText("下一题", { exact: true }).click();
  await page.locator(".pick").first().click();
  await page.locator(".ant-modal button.ant-btn-primary").click();
  await expect(page.locator(".ant-modal")).toContainText("2 / 2 · 已交卷");
  await guest.close();
});
