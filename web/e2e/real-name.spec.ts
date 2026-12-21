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
    const fields = { studentId, name: "昵称", major, group };
    expect((await api("createUser", fields)).pending).toBe(true);
    const { setupToken } = await api("login", { studentId, password: studentId });
    await api("activate", { ...fields, setupToken, password, email: studentId + "@example.com" });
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
  const rows = page.locator(".member-table.line");
  async function filter(index: number, label: string) {
    await page.locator(".member-filters .ant-select").nth(index).click();
    await page.locator(".ant-select-item-option:visible").filter({ hasText: label }).click();
  }
  await filter(0, "实名专业");
  await filter(1, "实名班");
  await filter(2, "正常");
  await expect(rows).toHaveCount(2);
  await rows.first().locator(".ant-checkbox-wrapper").click();
  await filter(2, "待激活");
  await expect(rows).toHaveCount(0);
  await page.getByText("重置筛选").click();
  await page.getByPlaceholder("搜索姓名或学号").fill("NAME00");
  await expect(rows).toHaveCount(2);
  await expect(rows.locator("input:checked")).toHaveCount(0);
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
  await page.getByText("有封禁记录").click();
  const row = page.locator(".member-table.line").filter({ hasText: "name001" });
  await expect(row).toContainText("李明");
  await expect(row).toContainText("曾封禁 1 次");
  await expect(row).toContainText("正常");
  await row.locator(".ant-checkbox-wrapper").click();
  await page.getByText("永久封禁（1）").click();
  await expect(page.getByText(/改名无法恢复/)).toBeVisible();
  await page.getByText("确认封禁", { exact: true }).click();
  await expect(row).toContainText("永久封禁");
  await student.reload();
  await expect(student.getByText("由于您多次违反平台规定，您的账号已被永久封禁，如需解除请联系管理员")).toBeVisible();
  await expect(student.getByPlaceholder("真实姓名")).toHaveCount(0);
  await row.getByText("解除封禁").click();
  await page.getByText("确认解除", { exact: true }).click();
  await expect(row).toContainText("待改名");
  await student.evaluate(() => document.dispatchEvent(new Event("visibilitychange")));
  await expect(student.getByText(/管理员已解除永久封禁/)).toBeVisible();
  await expect(student.locator("nav")).toHaveCount(0);
  await student.getByPlaceholder("真实姓名").fill("李明");
  await expect(student.getByText("保存并恢复使用")).toBeDisabled();
  await student.getByPlaceholder("真实姓名").fill("李明轩");
  await student.getByText("保存并恢复使用").click();
  await expect(student.getByText(/李明轩，今天练什么/)).toBeVisible();
  await page.reload();
  await expect(row).toContainText("正常");
  await expect(row).toContainText("曾封禁 2 次");
  await student.close();
});

test("新增学生无需密码，用户和专业班级可按顺序分页筛选", async ({ page, request }) => {
  let token = "";
  async function api(action: string, data: object) {
    const response = await request.post("/api/" + action, { data, headers: { "X-Session": token } });
    expect(response.ok(), action).toBeTruthy();
    return response.json();
  }
  token = (await api("login", { studentId: "admin", password: "TestPass123" })).token;
  await api("importRoster", { rows: Array.from({ length: 12 }, (_, i) => ({
    studentId: "sort" + (12 - i), name: "测试学生", majorName: "排序专业", className: "排序班" + (12 - i),
  })) });
  await page.setViewportSize({ width: 1280, height: 850 });
  await page.addInitScript(t => localStorage.passup = t, token);
  await page.goto("/#/manage");
  await page.getByPlaceholder("搜索姓名或学号").fill("sort");
  const members = page.locator(".member-table.line");
  await expect(members).toHaveCount(10);
  await expect(members.first()).toContainText("排序班1");
  await expect(members.nth(1)).toContainText("排序班2");
  await page.locator(".ant-pagination-next").click();
  await expect(members).toHaveCount(2);
  await page.getByPlaceholder("搜索姓名或学号").fill("sort8");
  await expect(members).toHaveCount(1);
  await page.getByText("新增学生", { exact: true }).click();
  const dialog = page.getByRole("dialog");
  await expect(dialog.getByText(/首次登录时账号和密码均为学号/)).toBeVisible();
  await expect(dialog.locator("input[type=password],input[type=email]")).toHaveCount(0);
  await dialog.getByPlaceholder("学号").fill("sort88");
  await dialog.getByPlaceholder("真实姓名").fill("新同学");
  for (const [i, label] of ["排序专业", "排序班1"].entries()) {
    await dialog.locator(".ant-select").nth(i).click();
    await page.locator(".ant-select-item-option:visible").getByText(label, { exact: true }).click();
  }
  await dialog.locator(".ant-modal-footer .ant-btn-primary").click();
  await expect(members.filter({ hasText: "新同学" })).toContainText("待激活");
  await page.getByText("专业班级", { exact: true }).click();
  const search = page.getByPlaceholder("搜索专业或班级");
  await search.fill("排序班");
  const groups = page.locator(".org-row.line");
  await expect(groups).toHaveCount(10);
  await expect(groups.nth(1)).toContainText("排序班2");
  await page.locator(".ant-pagination-next").click();
  await expect(groups).toHaveCount(2);
  await search.fill("排序班9");
  await expect(groups).toHaveCount(1);
});
