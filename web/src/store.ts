import { h } from "vue";
import { defineStore } from "pinia";
import { message, Modal } from "ant-design-vue";
export type Row = Record<string, any>;
export const types = ["单选", "多选", "判断", "填空", "计算", "简答", "编程"],
  levels = ["简单", "中等", "困难"];
export const when = (t) =>
  new Date(t).toLocaleString("zh-CN", { hour12: false });
export const opts = (rows: any[]) =>
  rows.map((r) => ({ value: r.id ?? r, label: r.name ?? r.title ?? r }));
export const headers = () => ({ "X-Session": localStorage.passup || "" });
export async function api(action: string, data: any = {}): Promise<Row> {
  try {
    let file = data instanceof FormData;
    let res = await fetch(import.meta.env.BASE_URL + "api/" + action, {
      method: "POST",
      headers: file
        ? headers()
        : { ...headers(), "Content-Type": "application/json" },
      body: file ? data : JSON.stringify(data),
    });
    let body = await res.json();
    if (!res.ok) throw Error(body.error || "请求失败，请检查输入后重试");
    return body;
  } catch (e: any) {
    message.error(e.message);
    if (e.message === "请先修改真实姓名" || e.message.includes("您的账号已被永久封禁")) location.reload();
    if (e.message === "请重新登录") {
      localStorage.removeItem("passup");
      location.reload();
    }
    throw e;
  }
}
export function recovery(r: Row) {
  if (r.recovery)
    Modal.info({
      title: "请保存恢复码，仅显示一次",
      width: 480,
      content: h("div", { class: "recovery-info" }, [
        h("div", "忘记密码时，可用恢复码重置密码。"),
        h("code", r.recovery),
        h("div", "如果忘记或遗失恢复码，请联系管理员重置密码。"),
      ]),
      okText: "已保存",
    });
}
export const use = defineStore("passup", {
  state: () => ({
    me: {} as Row,
    groups: [] as Row[],
    bank: { categories: [], questions: [], favorite: [], wrong: [] } as Row,
    subject: "",
    stats: { events: [], board: [] } as Row,
    news: { notices: [], feedback: [] } as Row,
    attempts: [] as Row[],
    papers: [] as Row[],
    edit: "",
  }),
  getters: {
    subjects: (s) => s.bank.categories.filter((c) => c.type === "subject"),
    subjectOptions(): { value: string; label: string }[] {
      return this.subjects.map(x => {
        const same = this.subjects.filter(y => y.name === x.name);
        const name = x.name + (x.privateOnly ? (this.me.admin ? " · 仅 " + x.uploaderName + " 可见" : " · 仅自己可见") : "");
        if (!this.me.admin || same.length === 1) return { value: x.id, label: name };
        const scope = (bank: Row) => this.groups.filter(g => bank.audience?.includes(g.id))
          .map(g => g.name).join("、") || "未分配";
        const label = scope(x);
        const suffix = same.some(y => y.id !== x.id && scope(y) === label) ? " · " + x.id.slice(0, 6) : "";
        return { value: x.id, label: name + " · " + label + suffix };
      });
    },
    cats:
      (s) =>
      (type, subject = s.subject) =>
        s.bank.categories.filter(
          (c) => c.type === type && c.subject === subject,
        ),
    name: (s) => (id) =>
      [...s.bank.categories, ...s.groups].find((x) => x.id === id)?.name || "—",
  },
  actions: {
    addPkMistakes(mistakes: Row[]) {
      this.bank.wrong = [...new Set([...this.bank.wrong, ...mistakes.map(q => q.id)])];
    },
    async refresh() {
      this.groups = (await api("groups")).items;
      if (!localStorage.passup) return;
      this.me = await api("me");
      if (this.me.nameBlocked) return;
      this.bank = await api("bank");
      if (!this.subjects.some((c) => c.id === this.subject))
        this.subject = this.bank.lastSubject || this.subjects[0]?.id || "";
      this.stats = await api("stats");
      this.news = await api("news");
      this.attempts = (await api("attempts")).items.sort(
        (a, b) => b.end - a.end,
      );
      this.papers = (await api("papers")).items;
    },
    async act(action: string, p: any = {}) {
      const r = await api(action, p);
      recovery(r);
      await this.refresh();
      message.success("已更新");
      return r;
    },
  },
});
