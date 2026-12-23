import { createServer } from "node:http";
const stub = createServer(async (req, res) => {
  let text = "";
  for await (const data of req) text += data;
  const body = JSON.parse(text);
  const usage = { prompt_tokens: 160, completion_tokens: 20 };
  if (body.stream) {
    res.setHeader("Content-Type", "text/event-stream");
    for (const data of [
      { choices: [{ delta: { content: "先看看加法。" } }] },
      { choices: [{ delta: {}, finish_reason: "stop" }], usage },
    ])
      res.write("data: " + JSON.stringify(data) + "\n\n");
    res.end("data: [DONE]\n\n");
  } else {
    const content = JSON.stringify({
      items: [
        {
          title: "一加一等于几？",
          options: ["三", "二"],
          type: "单选",
          answer: "B",
          index: 0, solution: "B", explanation: "两个一相加得二。",
        },
      ],
    });
    res.end(JSON.stringify({ choices: [{ message: { content } }], usage }));
  }
});
test.beforeAll(async () => {
  await new Promise<void>((ok) => stub.listen(19373, "127.0.0.1", ok));
});
test.afterAll(() => {
  stub.closeAllConnections();
  stub.close();
});
import { test, expect } from "@playwright/test";
test("admin setup, student registration, practice and exam", async ({
  page,
  request,
}) => {
  const errors: string[] = [];
  page.on("pageerror", (e) => errors.push(e.message));
  page.on("response", (r) => {
    if (r.status() >= 400) console.log(r.status(), r.url());
  });
  let token = "";
  async function api(action, data) {
    const r = await request.post("/api/" + action, {
      data,
      headers: { "X-Session": token },
    });
    expect(r.ok(), action + " " + (r.ok() ? "" : await r.text())).toBeTruthy();
    return r.json();
  }
  token = (await api("login", { studentId: "admin", password: "TestPass123" }))
    .token;
  const major = (await api("group", { name: "软件工程", type: "major" })).id;
  const group = (
    await api("group", { parent: major, name: "一班", type: "class" })
  ).id;
  const code = (
    await api("invite", { count: 1, uses: 1, expires: Date.now() + 600000 })
  ).items[0].id;
  const subject = (await api("category", { type: "subject", audience: [group], name: "信息系统分析与设计" })).id;
  const question = await api("question", {
    subject,
    title: "一加一等于几？",
    options: ["二", "三"],
    answer: "A",
    explanation: "计算结果为二。",
    type: "单选",
    level: "简单",
  });
  await api("question", {
    subject,
    title: "四减二等于几？",
    options: ["二", "三"],
    answer: "A",
    explanation: "计算结果为二。",
    type: "单选",
    level: "简单",
  });
  await api("paper", {
    subject,
    title: "数学期末",
    open: Date.now() - 100,
    close: Date.now() + 600000,
    minutes: 10,
    limit: 1,
    questions: [{ id: question.id, points: 5 }],
    published: true,
  });
  await api("countdown", { title: "期末倒计时测试", at: Date.now() + 600000 });
  const preview = await api("import/parse", {
    original: "一加一等于几？",
    subject,
  });
  expect(preview.items[0].duplicate).toBe(true);
  await page.goto("/");
  const click = async (text: string) =>
    page.getByText(text, { exact: true }).first().click({ timeout: 8000 });
  const fill = async (text: string, v: string) =>
    page.getByPlaceholder(text).first().fill(v);
  await page.setViewportSize({ width: 1360, height: 850 });
  await page.getByText("欢迎回来").waitFor();
  const capture = async (name: string) => {
    if (process.env.PASSUP_VISUAL) {
      await page.screenshot({
        path: "test-results/" + name + ".png",
        fullPage: true,
        animations: "disabled",
      });
    }
  };
  await capture("login");
  await page.setViewportSize({ width: 360, height: 800 });
  await click("注册");
  await fill("学号", "2026001");
  await fill("设置新密码", "Passup123");
  await fill("真实姓名", "小林");
  for (const [i, name] of ["软件工程", "一班"].entries()) {
    await page.locator(".ant-select").nth(i).click();
    await click(name);
  }
  await fill("邀请码", code);
  await fill("预留邮箱", "lin@example.com");
  await page.locator("button[type=submit]").click();
  await expect(
    page.getByText("忘记密码时，可用恢复码重置密码。"),
  ).toBeVisible();
  await expect(
    page.getByText("如果忘记或遗失恢复码，请联系管理员重置密码。"),
  ).toBeVisible();
  await click("已保存");
  await expect(page.getByText("练习设置")).toBeVisible();
  const width = () => page.evaluate(() => document.documentElement.scrollWidth);
  expect(await width()).toBe(360);
  await capture("study");
  await expect(page.getByText("期末倒计时测试")).toBeVisible();
  await click("我的成就");
  await expect(page.getByText("初出茅庐")).toBeVisible();
  await page.locator(".ant-modal-close:visible").click();
  await page.locator(".ant-modal").first().waitFor({ state: "hidden" });
  await click("好友 PK");
  await expect(page.getByText("创建实时房间")).toBeVisible();
  await expect(page.getByPlaceholder("输入 8 位挑战码")).toHaveCount(0);
  await click("异步挑战");
  await expect(page.getByPlaceholder("输入 8 位房间码")).toHaveCount(0);
  await expect(page.getByText("异步战绩")).toBeVisible();
  await page.getByLabel("题量", { exact: true }).fill("2");
  await click("发起挑战并开始答题");
  await page.locator(".pick").first().click();
  await click("下一题");
  await page.locator(".pick").first().click();
  await page.locator(".ant-modal button.ant-btn-primary").click();
  await expect(page.locator(".match code")).toHaveText(/^[a-f0-9]{8}$/);
  await page.locator(".ant-modal-close:visible").click();
  await page.getByRole("button", { name: "切换深色" }).click();
  await expect(page.locator(".shell")).toHaveClass(/dark/);
  await expect(page.locator(".shell")).toHaveCSS("background-color", "rgb(0, 0, 0)");
  await expect(page.locator(".focus-panel")).toHaveCSS("background-color", "rgb(20, 20, 20)");
  await capture("dark");
  await page.setViewportSize({ width: 1184, height: 800 });
  await expect(page.locator(".appbar")).toBeVisible();
  await capture("dark-desktop");
  await page.setViewportSize({ width: 360, height: 800 });
  await page.getByRole("button", { name: "切换浅色" }).click();
  await expect(page.locator(".shell")).not.toHaveClass(/dark/);
  await click("我的");
  await expect(page.getByLabel("点选即提交")).toBeChecked();
  await click("手动提交");
  await expect(page.getByLabel("手动提交")).toBeChecked();
  await page.reload();
  await expect(page.getByLabel("手动提交")).toBeChecked();
  await click("练习");
  await click("练习设置");
  await click("完成");
  await click("开始练习");
  await capture("practice");
  const controls = page.locator(".practice-controls");
  await expect(controls).toHaveCSS("position", "fixed");
  await expect(controls).toBeInViewport({ ratio: 1 });
  const bar = await controls.boundingBox();
  const nav = page.locator("nav");
  await expect(nav).toBeHidden();
  await expect(page.locator(".appbar .logo")).toBeVisible();
  await expect(page.locator(".profile").getByText("小林", { exact: true })).toBeVisible();
  expect(bar!.y + bar!.height).toBeCloseTo(page.viewportSize()!.height, 0);
  await click("答题卡");
  const sheet = page.locator(".ant-drawer-content");
  await expect(sheet).toBeVisible();
  await expect(sheet.locator(".answer-sheet h4")).toContainText("单选题");
  await sheet.getByRole("button", { name: "1", exact: true }).click();
  await expect(sheet).toBeHidden();
  const submit = controls.getByRole("button", { name: /^提\s*交$/ });
  await expect(submit).toBeDisabled();
  await page.setViewportSize({ width: 1184, height: 800 });
  await expect(controls).toHaveCSS("position", /^(?!fixed).+/);
  await expect(page.locator(".practice-session .answer-sheet")).toBeVisible();
  await page.keyboard.press("2");
  await expect(page.locator(".pick.active b")).toHaveText("B");
  await page.keyboard.press("Tab");
  await expect(page.locator(".practice-heading")).toContainText("2 / 2");
  await page.keyboard.press("Shift+Tab");
  await expect(page.locator(".practice-heading")).toContainText("1 / 2");
  await expect(page.locator(".pick.active b")).toHaveText("B");
  await page.setViewportSize({ width: 360, height: 800 });
  await click("三");
  await expect(submit).toBeEnabled();
  await expect(page.getByText("参考答案")).toHaveCount(0);
  await click("二");
  await expect(page.locator(".pick.active")).toContainText("二");
  await submit.click();
  await expect(page.getByText("回答正确")).toBeVisible();
  await expect(page.getByText("🏆 解锁成就 · 初出茅庐")).toBeVisible();
  await expect(page.locator(".feedback-box")).toContainText(/参考答案\s*A\s*解析\s*计算结果为二。/);
  await expect(page.locator(".practice-heading")).toContainText("2 / 2");
  await controls.getByText("上一题").click();
  await page.getByText(/AI 讲题 ·/).click();
  await click("开始讲解");
  await expect(page.getByText("先看看加法。")).toBeVisible();
  await expect(page.getByText(/剩余 29 积分/)).toBeVisible();
  await page.locator(".ant-drawer-close").click();
  await expect(submit).toHaveCount(0);
  await page.setViewportSize({ width: 1184, height: 739 });
  await expect(nav).toBeVisible();
  await expect(controls.getByText("上一题")).toBeInViewport({ ratio: 1 });
  await expect(controls.getByText("下一题")).toBeInViewport({ ratio: 1 });
  await page.setViewportSize({ width: 1024, height: 480 });
  await expect(controls).toBeInViewport({ ratio: 1 });
  await controls.getByText("下一题").click();
  await page.setViewportSize({ width: 360, height: 800 });
  await expect(submit).toBeDisabled();
  await click("三");
  await submit.click();
  await click("答题卡");
  const correctNumber = sheet.getByRole("button", { name: "第1题，答对" });
  const wrongNumber = sheet.getByRole("button", { name: "第2题，答错" });
  await expect(correctNumber).toHaveText("1");
  await expect(wrongNumber).toHaveText("2");
  await expect(wrongNumber).toHaveAttribute("aria-current", "step");
  for (const property of ["background-color", "color"]) {
    const channels = (button: typeof correctNumber) => button.evaluate(
      (el, key) => getComputedStyle(el).getPropertyValue(key).match(/\d+/g)!.map(Number), property,
    );
    const green = await channels(correctNumber);
    const red = await channels(wrongNumber);
    expect(green[1]).toBeGreaterThan(green[0]);
    expect(red[0]).toBeGreaterThan(red[1]);
  }
  await capture("answer-colors");
  await wrongNumber.click();
  await expect(sheet).toBeHidden();
  await controls.getByText("结束练习").click();
  await expect(nav).toBeVisible();
  await click("练习设置");
  await click("随机");
  await expect(page.locator(".scope-form .random-note")).toContainText("题目和选项顺序均随机");
  await click("完成");
  await page.locator(".focus-action").first().click();
  await expect(page.locator(".practice-session .random-note")).toHaveText("题目和选项顺序均随机");
  await expect(page.locator(".pick b")).toHaveText(["A", "B"]);
  await expect(controls).toBeInViewport({ ratio: 1 });
  await expect(nav).toBeHidden();
  await page.setViewportSize({ width: 320, height: 640 });
  const header = await page.locator(".practice-heading").boundingBox();
  const body = await page.locator(".practice-body").boundingBox();
  expect(body!.y - header!.y).toBeLessThan(68);
  expect(await width()).toBe(320);
  await capture("compact-practice");
  const touch = await page.context().newCDPSession(page);
  async function slide(from: number, to: number, y: number) {
    for (const [type, x] of [["touchStart", from], ["touchMove", to], ["touchEnd", to]] as const)
      await touch.send("Input.dispatchTouchEvent", {
        type, touchPoints: type === "touchEnd" ? [] : [{ x, y }],
      });
  }
  await page.locator(".pick").first().click();
  const active = page.locator(".practice-card:not(.preview)");
  const nextCard = page.locator(".practice-card.preview");
  const left = (await active.boundingBox())!.x;
  await slide(80, 220, 480);
  await expect.poll(async () => (await active.boundingBox())!.x).toBe(left);
  await slide(240, 200, 480);
  await expect(nextCard).toHaveCount(0);
  await expect(active).toContainText("1 / 2");
  await touch.send("Input.dispatchTouchEvent", {type: "touchStart", touchPoints: [{x:240,y:480}]});
  await touch.send("Input.dispatchTouchEvent", {type: "touchMove", touchPoints: [{x:110,y:480}]});
  await expect.poll(async () => (await active.boundingBox())!.x).toBe(left - 130);
  expect((await nextCard.boundingBox())!.x).toBe(left + 320 - 130);
  expect((await controls.boundingBox())!.x).toBe(0);
  await capture("practice-drag");
  await touch.send("Input.dispatchTouchEvent", {type:"touchEnd",touchPoints:[]});
  await expect(nextCard).toHaveCount(0);
  await expect(page.locator(".practice-heading")).toContainText("2 / 2");
  await slide(60, 240, 250);
  await expect(nextCard).toHaveCount(0);
  await expect(page.locator(".practice-heading")).toContainText("1 / 2");
  await expect(page.locator(".pick.active")).toHaveCount(1);
  await page.locator(".pick").filter({ hasText: "三" }).click();
  await submit.click();
  await expect(page.getByText("回答错误")).toBeVisible();
  const correctLabel = await active.locator(".pick.ok b").innerText();
  await expect(active.locator(".pick.ok")).toContainText("二");
  await expect(active.locator(".feedback-box .rich").first()).toHaveText(correctLabel);
  await page.waitForTimeout(1500);
  await expect(active).toContainText("1 / 2");
  await slide(240, 60, 480);
  await expect(nextCard).toHaveCount(0);
  await expect(active).toContainText("2 / 2");
  const lastTitle = await active.locator(".practice-body h3").first().innerText();
  const lastChoices = await active.locator(".pick").allTextContents();
  await page.getByRole("button", { name: "返回", exact: true }).click();
  await expect(nav).toBeVisible();
  await page.reload();
  await expect(page.locator(".focus-config")).toContainText("随机练习");
  await click("继续练习");
  await expect(active).toContainText("2 / 2");
  await expect(active.locator(".practice-body h3").first()).toHaveText(lastTitle);
  expect(await active.locator(".pick").allTextContents()).toEqual(lastChoices);
  await page.getByRole("button", { name: "返回", exact: true }).click();
  await page.setViewportSize({ width: 360, height: 800 });
  await expect(nav).toBeVisible();
  await click("考试");
  await click("参加考试");
  await capture("answer");
  await expect(page.locator(".answer-sheet h4")).toContainText("单选题");
  await click("二");
  await expect(page.getByText("参考答案")).toHaveCount(0);
  await page.locator("main").getByText("交卷", { exact: true }).click();
  await page.locator(".ant-modal-confirm .ant-btn-primary").click();
  await expect(page.getByText("待阅卷")).toBeVisible();
  const attempt = (await api("attempts", {})).items[0];
  expect(
    (await api("score", { id: attempt.id, publish: true, scores: [] })).total,
  ).toBe(5);
  await click("← 返回");
  await expect(page.getByText(/已发布 5 \/ 5/)).toBeVisible();
  await click("统计");
  await expect(page.getByText("学习统计")).toBeVisible();
  await capture("mobile-stats");
  expect(await width()).toBe(360);
  await page.setViewportSize({ width: 1360, height: 900 });
  await page.evaluate((t) => (localStorage.passup = t), token);
  await page.reload();
  await expect(page.getByText("数据看板")).toBeVisible();
  await capture("stats");
  for (const [tab, heading] of [
    ["题库", "题库管理"],
    ["用户", "用户管理"],
    ["运营", "公告管理"],
    ["考试", "试卷与阅卷"],
  ]) {
    await page.locator("nav").getByText(tab).click();
    await expect(
      page.locator("main").getByText(heading, { exact: true }),
    ).toBeVisible();
    if (tab === "题库") {
      await page.locator(".filters .ant-select").first().click();
      await page.locator(".ant-select-item-option").filter({ hasText: "信息系统分析与设计" }).click();
      const field = page.getByPlaceholder("搜索题干");
      await expect(page.getByText("一加一等于几？")).toBeVisible();
      await field.fill("不存在的关键字");
      await expect(page.getByText("当前范围暂无题目")).toBeVisible();
      await field.clear();
      await expect(page.getByText("一加一等于几？")).toBeVisible();
    }
    await capture(tab);
  }
  expect(errors).toEqual([]);
  for (const w of [375, 810, 1024, 1280]) {
    await page.setViewportSize({ width: w, height: 850 });
    expect(await width()).toBe(w);
  }
  await page.getByPlaceholder("如：高等数学期末模拟卷").fill("数学单元测试");
  await page.getByRole("button", { name: "增加单选数量" }).click();
  await page.getByRole("button", { name: "增加单选分值" }).click();
  await expect(page.locator(".paper-totals strong").last()).toHaveText("2");
  await click("抽取题目");
  await expect(page.locator(".question-line")).toHaveCount(1);
  await click("保存草稿");
  await click("继续编辑");
  await expect(page.locator(".paper-totals strong").last()).toHaveText("2");
  await capture("draft");
  await click("手动选题");
  await click("已选");
  await click("添加");
  await page.setViewportSize({ width: 360, height: 800 });
  expect(await width()).toBe(360);
  await page.setViewportSize({ width: 1360, height: 900 });
  await page.locator("nav").getByText("用户").click();
  await click("积分充值");
  const credit = page.locator(".quick-credit");
  await credit.locator(".ant-select").click();
  await credit.getByRole("combobox").fill("2026001");
  await page
    .locator(".ant-select-item-option")
    .filter({ hasText: "小林" })
    .click();
  await page.keyboard.press("Escape");
  await credit.getByRole("button", { name: /5 元 250 积分/ }).click();
  await expect(credit.getByText("279 分", { exact: true })).toBeVisible();
  await capture("credit");
  const balance = async () =>
    (await api("users", {})).items.find((x) => x.studentId === "2026001")
      .balance;
  expect(await balance()).toBe(29);
  await click("确认充值");
  await click("确认入账");
  await expect(credit.getByText("充值成功")).toBeVisible();
  expect(await balance()).toBe(279);
  await click("批量导入");
  await expect(page.getByPlaceholder(/2026001,250/)).toBeVisible();
  await click("名单导入");
  await page.locator("input[type=file]").setInputFiles({
    name: "学生名单.csv",
    mimeType: "text/csv",
    buffer: Buffer.from("学号,姓名\n00123,王同学\n00123,王同学\n2026001,小林"),
  });
  await expect(page.getByText("名单重复")).toBeVisible();
  await expect(page.getByText("已存在")).toBeVisible();
  await click("确认导入");
  await expect(page.getByText("已导入", { exact: true })).toBeVisible();
  await page.locator("nav").getByText("运营").click();
  await click("退出登录");
  await expect(page.getByText("欢迎回来")).toBeVisible();
  await page.setViewportSize({ width: 360, height: 800 });
  await page.reload();
  await fill("学号", "00123");
  await fill("密码", "00123");
  await page.locator("button[type=submit]").click();
  await expect(page.getByPlaceholder("学号")).toBeDisabled();
  await expect(
    page.getByPlaceholder("真实姓名", { exact: true }),
  ).toBeVisible();
  await fill("设置新密码", "changed123");
  await fill("真实姓名", "昵称");
  for (const [index, name] of ["软件工程", "一班"].entries()) {
    await page.locator(".ant-select").nth(index).click();
    await click(name);
  }
  await expect(page.getByPlaceholder("邀请码")).toHaveCount(0);
  await click("完成设置");
  await expect(
    page.getByPlaceholder("预留邮箱", { exact: true }),
  ).toBeFocused();
  await fill("预留邮箱", "wang@example.com");
  await click("完成设置");
  await expect(page.getByText(/姓名与导入名单不一致/)).toBeVisible();
  await fill("真实姓名", "王同学");
  await click("完成设置");
  await expect(
    page.getByText("忘记密码时，可用恢复码重置密码。"),
  ).toBeVisible();
  await expect(
    page.getByText("如果忘记或遗失恢复码，请联系管理员重置密码。"),
  ).toBeVisible();
  await click("已保存");
  await expect(page.getByText("王同学，今天练什么？")).toBeVisible();
  expect(errors).toEqual([]);
});
