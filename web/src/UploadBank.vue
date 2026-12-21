<script setup lang="ts">
import { ref } from "vue";
import { useRouter } from "vue-router";
import { message } from "ant-design-vue";
import { Copy, Download, FileSpreadsheet } from "lucide-vue-next";
import { api, use } from "./store";

const s = use(), router = useRouter();
const base = import.meta.env.BASE_URL;
const name = ref(""), visibility = ref("class"), file = ref<File>(), busy = ref(false);
const prompt = String.raw`请按附件中的 Excel 模板整理我的题库，返回可下载的 .xlsx 文件。删除模板示例，只保留一张题目表，每行一题，首行依次为「题型、题干、A、B、C、D、答案、难度、章节、标签」，不要增减列。
单选、多选按顺序填 2 至 4 个选项，中间不留空，答案只写字母（如 B、AC）。判断题答案写“正确”或“错误”。填空、计算、简答、编程题填完整参考答案。除选择题外，A 至 D 列全部留空。
难度只填简单、中等或困难，留空默认中等。章节和标签可留空，多个标签用逗号分隔。
按文本保存，数学公式使用 KaTeX 支持的 LaTeX，行内如 $x^2$，独立公式如 $$\frac{a}{b}$$，其余内容使用 Markdown。不要插入图片、Excel 公式或合并单元格。
保留原题和答案，不要猜测。缺少答案、超过四个选项或无法转成文字的题请在回复中单独列出，勿写入表格。每份最多 1000 题、5 MB，超出请分文件。`;
async function copy() {
  try {
    await navigator.clipboard.writeText(prompt);
    message.success("提示词已复制");
  } catch {
    message.info("请长按或选中下方提示词复制");
  }
}
function choose(event: Event) {
  const input = event.target as HTMLInputElement;
  const selected = input.files?.[0];
  file.value = undefined;
  if (!selected) return;
  if (!/\.xlsx?$/i.test(selected.name) || selected.size > 5 * 1024 * 1024) {
    input.value = "";
    return message.error("请选择 5 MB 以内的 .xls 或 .xlsx 文件");
  }
  file.value = selected;
  if (!name.value.trim()) name.value = selected.name.replace(/\.xlsx?$/i, "").slice(0, 60);
}
async function submit() {
  if (!file.value || !name.value.trim() || busy.value) return;
  busy.value = true;
  try {
    const data = new FormData();
    data.append("file", file.value);
    data.append("name", name.value.trim());
    data.append("visibility", visibility.value);
    const result = await api("import/student", data);
    file.value = undefined;
    message.success("已导入 " + result.count + " 道题");
    s.bank = await api("bank");
    s.subject = result.id;
    await router.push("/study");
  } catch {
    // api already displays the server's validation message.
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <div class="upload-bank stack">
    <h1>添加题库</h1>
    <section class="guide stack">
      <div class="row between">
        <h2><FileSpreadsheet :size="20" />用 AI 整理题库</h2>
        <a-button :href="base + 'questions.xlsx'" download><Download :size="16" />下载 Excel 模板</a-button>
      </div>
      <p>把<strong>题库原文件和 Excel 模板</strong>一起发给 AI，再粘贴下面的提示词。上传前请核对题目和答案，删除示例题。</p>
      <div class="row between"><strong>AI 提示词</strong><a-button @click="copy"><Copy :size="15" />复制提示词</a-button></div>
      <p class="prompt" tabindex="0">{{ prompt }}</p>
    </section>
    <form class="card stack" @submit.prevent="submit">
      <h2>上传 Excel</h2>
      <label>选择文件 · .xls / .xlsx，最多 1000 题，5 MB
        <input type="file" accept=".xls,.xlsx" :disabled="busy" @change="choose" />
      </label>
      <label>题库名称
        <a-input v-model:value="name" :maxlength="60" :disabled="busy" placeholder="例如：高等数学期末复习" />
      </label>
      <strong>谁可以看到题库？</strong>
      <a-radio-group v-model:value="visibility" :disabled="busy">
        <a-radio value="class">班级内可见（默认）</a-radio>
        <a-radio value="private">仅自己可见</a-radio>
      </a-radio-group>
      <div class="notice" role="status">
        <strong>{{ visibility === "class" ? "上传后，" + s.name(s.me.group) + " 的全班同学都能查看并练习。" : "上传后，同学无法查看这份题库。" }}</strong>
        <p>两种设置下，管理员都能查看题库。</p>
      </div>
      <a-button type="primary" size="large" html-type="submit" :loading="busy" :disabled="!file || !name.trim()">
        {{ visibility === "class" ? "确认上传并分享给全班" : "确认上传为个人题库" }}
      </a-button>
    </form>
  </div>
</template>

<style scoped>
.upload-bank { max-width: 760px; margin: auto; }
.guide { padding: 18px; background: var(--mint); border-radius: 16px; }
.guide h2 { color: var(--green); }
.prompt { white-space: pre-wrap; user-select: text; background: var(--card); max-height: 9em; overflow: auto; line-height: 1.75; }
.notice, .prompt { padding: 12px 14px; border-radius: 10px; }
.notice { background: var(--warm); }
input { display: block; margin-top: 6px; width: 100%; }
input::file-selector-button { padding: 8px 14px; background: var(--mint); color: var(--green); border: none; border-radius: 8px; cursor: pointer; }
</style>
