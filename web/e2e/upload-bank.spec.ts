import { expect, test } from "@playwright/test";

test("学生上传班级和个人题库", async ({ page, request }) => {
  let token = "";
  async function api(action: string, data: object) {
    const response = await request.post("/api/" + action, {
      data, headers: { "X-Session": token },
    });
    expect(response.ok(), action).toBeTruthy();
    return response.json();
  }
  token = (await api("login", { studentId: "admin", password: "TestPass123" })).token;
  const admin = token;
  const major = (await api("group", { name: "上传专业", type: "major" })).id;
  const group = (await api("group", { parent: major, name: "上传班", type: "class" })).id;
  const code = (await api("invite", { count: 1, uses: 1, expires: Date.now() + 600000 })).items[0].id;
  token = (await api("register", {
    studentId: "bankUpload", name: "小陈", code, group, major,
    password: "TestPass123", email: "bankUpload@example.com",
  })).token;
  await page.addInitScript(value => localStorage.passup ||= value, token);
  await page.goto("/");
  for (const personal of [false, true]) {
    if (personal) await page.setViewportSize({ width: 1280, height: 900 });
    await expect(page.locator("nav button")).toHaveText(["练习", "考试", "添加题库", "统计", "我的"]);
    await page.locator("nav").getByText("添加题库").click();
    await expect(page.getByRole("status")).toContainText("上传班 的全班同学");
    if (personal) {
      await page.getByText("仅自己可见", { exact: true }).click();
      await expect(page.getByRole("status")).toContainText("同学无法查看");
    }
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBeTruthy();
    await page.locator('input[type=file]').setInputFiles("public/questions.xlsx");
    const name = personal ? "个人题库示例" : "共享题库示例";
    await page.getByPlaceholder(/高等数学/).fill(name);
    await page.getByText(personal ? "确认上传为个人题库" : "确认上传并分享给全班").click();
    await expect(page).toHaveURL(/#\/study/);
    await expect(page.getByText(name).first()).toBeVisible();
  }
  expect((await api("bank", {})).questions).toHaveLength(10);
  await page.evaluate(value => localStorage.passup = value, admin);
  await page.reload();
  await page.locator("nav").getByText(/题库/).click();
  await page.getByText("分类", { exact: true }).click();
  for (const [index, label] of ["上传专业", "上传班"].entries()) {
    await page.locator(".scope-fields .ant-select").nth(index).click();
    await page.locator(".ant-select-item-option-content:visible").filter({ hasText: label }).click();
  }
  await expect(page.getByText("共享题库示例", { exact: true })).toBeVisible();
  await expect(page.locator(".line").filter({ hasText: "个人题库示例" })).toContainText("仅上传者可见");
});
