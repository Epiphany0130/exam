import { expect, test } from "@playwright/test";

test("班级共享已有题库或建立同名独立题库", async ({ page, request }) => {
  let token = "";
  async function api(action: string, data = {}) {
    const res = await request.post("/api/" + action, { data, headers: { "X-Session": token } });
    expect(res.ok()).toBeTruthy();
    return res.json();
  }
  token = (await api("login", { studentId: "admin", password: "TestPass123" })).token;
  const parent = (await api("group", { name: "分类测试专业", type: "major" })).id;
  const ids = [];
  for (const name of ["共享甲班", "共享乙班", "独立丙班"])
    ids.push((await api("group", { type: "class", name, parent })).id);
  const name = "同名网络课";
  const { id } = await api("category", { type: "subject", name, audience: [ids[0]] });
  await api("question", { subject: id, title: "共享题目", type: "单选", options: ["甲","乙"], answer: "A", level: "简单" });
  await page.addInitScript(t => localStorage.passup = t, token);
  await page.goto("/#/bank");
  const click = (label: string) => page.getByText(label, { exact: true }).first().click();
  await click("分类");
  async function choose(index: number, label: string) {
    await page.locator(".scope-fields .ant-select").nth(index).click();
    await page.locator(".ant-select-item-option-content:visible").filter({ hasText: label }).click();
  }
  await expect(page.locator(".scope-fields")).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBeTruthy();
  await choose(0, "分类测试专业");
  await choose(1, "共享乙班");
  await click("共享已有题库");
  await page.locator(".ant-modal .ant-select").click();
  await page.locator(".ant-select-item-option-content:visible").filter({ hasText: name }).click();
  await click("确认共享");
  await expect(page.getByText(/共享 · 共享[甲乙]班、共享[甲乙]班/)).toBeVisible();
  await choose(1, "独立丙班");
  await click("新建独立题库");
  await page.getByPlaceholder("科目名称").fill(name);
  await page.getByRole("button", { name: /保\s*存/ }).click();
  await expect(page.locator(".ant-modal")).toHaveCount(0);
  await expect(page.getByText("0 题", { exact: true })).toBeVisible();
  const banks = (await api("bank")).categories.filter(x => x.name === name);
  expect(banks).toHaveLength(2);
  expect(banks.find(x => x.id === id).audience.sort()).toEqual(ids.slice(0,2).sort());
  expect(banks.find(x => x.id !== id).audience).toEqual([ids[2]]);
  await choose(1, "共享甲班");
  await choose(2, name);
  await page.setViewportSize({ width: 1280, height: 900 });
  await click("查看题目");
  await expect(page.getByText("共享题目", { exact: true })).toBeVisible();
});
