import { expect, test } from "@playwright/test";

test("管理员批量临封，学生修改姓名后恢复并保留历史", async ({ page, browser, request }) => {
  let token = "";
  async function api(action: string, data: object) {
    const response = await request.post("/api/" + action, {
      data, headers: { "X-Session": token },
    });
    expect(response.ok(), action).toBeTruthy();
    return response.json();
  }
  token = (await api("login", { studentId: "admin", password: "TestPass123" })).token;
  const major = (await api("group", { name: "实名专业", type: "major" })).id;
  const group = (await api("group", { parent: major, name: "实名班", type: "class" })).id;
  const password = "TestPass123";
  for (const studentId of ["name001", "name002"]) {
    await api("createUser", { studentId, name: "昵称", major, group, password, email: studentId + "@example.com" });
  }
  const student = await browser.newPage({ viewport: { width: 360, height: 800 } });
  const login = await api("login", { studentId: "name001", password });
  await student.addInitScript(t => localStorage.passup = t, login.token);
  await student.goto("/");
  await expect(student.getByText(/昵称，今天练什么/)).toBeVisible();
  await page.setViewportSize({ width: 1280, height: 850 });
  await page.addInitScript(t => localStorage.passup = t, token);
  await page.goto("/#/manage");
  await page.getByPlaceholder("搜索姓名或学号").fill("name00");
  await expect(page.locator(".member-table.line")).toHaveCount(2);
  for (const row of await page.locator(".member-table.line").all()) {
    await row.locator(".ant-checkbox-wrapper").click();
  }
  await page.getByText("临时封禁（2）").click();
  await page.getByText("确认封禁", { exact: true }).click();
  await expect(page.locator(".member-table.line").getByText("临时封禁")).toHaveCount(2);
  await student.evaluate(() => document.dispatchEvent(new Event("visibilitychange")));
  await expect(student.getByText(/由于系统检测未使用真实学生信息/)).toBeVisible();
  await expect(student.locator("nav")).toHaveCount(0);
  await student.goto("/#/exam");
  await expect(student.getByPlaceholder("真实姓名")).toBeVisible();
  await student.getByPlaceholder("真实姓名").fill("李明");
  await student.getByText("保存并恢复使用").click();
  await expect(student.getByText(/李明，今天练什么/)).toBeVisible();
  await page.reload();
  await page.getByText("有临封记录").click();
  const row = page.locator(".member-table.line").filter({ hasText: "name001" });
  await expect(row).toContainText("李明");
  await expect(row).toContainText("曾临封 1 次");
  await expect(row).toContainText("正常");
  await student.close();
});
