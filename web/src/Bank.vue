<script setup lang="ts">
import { Plus, Search } from "lucide-vue-next";
import { ref, computed, onMounted, watch } from "vue";
import { message, Modal } from "ant-design-vue";

import { api, use, types, levels, opts, type Row } from "./store";
import BankCategories from "./BankCategories.vue";
import Filter from "./Filter.vue";
import Rich from "./Rich.vue";
const s = use(),
  f = ref<Row>({}),
  search = ref(""),
  tab = ref("题目"),
  draft = ref<Row>(),
  current = ref<Row>(),
  pages = ref<Row[]>([]),
  rows = ref<Row[]>([]),
  busy = ref(false),
  batch = ref<Row>({}),
  idx = ref(0);
const pool = computed(() =>
  s.bank.questions.filter(
    (q) =>
      q.subject === s.subject &&
      q.title.includes(search.value.trim()) &&
      ["chapter", "level", "type"].every(
        (k) => !f.value[k] || q[k] === f.value[k],
      ) &&
      (!f.value.tag || q.tags?.includes(f.value.tag)),
  ),
);
const checked = ref(new Set<string>());
watch([pool, tab], () => checked.value.clear());
function toggleAll(value: boolean) {
  checked.value = new Set(value ? pool.value.map(q => q.id) : []);
}
function removeChecked() {
  const ids = pool.value.filter(q => checked.value.has(q.id)).map(q => q.id);
  const subject = s.subject;
  if (!ids.length) return;
  Modal.confirm({
    title: `确定删除《${s.name(subject)}》中的 ${ids.length} 道题？`,
    content: "删除后无法恢复。",
    okText: "确认删除",
    okType: "danger",
    cancelText: "取消",
    async onOk() {
      await s.act("question", { subject, ids, remove: true });
      checked.value.clear();
    },
  });
}
function edit(q: Row = {}, candidate = false) {
  current.value = candidate ? q : undefined;
  draft.value = {
    type: "单选",
    level: "简单",
    subject: s.subject,
    ...q,
    answerImages: [...(q.answerImages || [])],
    lines: (q.options || []).join("\n"),
  };
}
onMounted(() => {
  if (s.edit) {
    const q = s.bank.questions.find((x) => x.id === s.edit);
    if (q) {
      s.subject = q.subject;
      edit(q);
    }
    s.edit = "";
  }
});
async function save() {
  const d = draft.value!;
  d.options = d.type.endsWith("选")
    ? d.lines.split("\n")
    : d.type === "判断"
      ? ["正确", "错误"]
      : [];
  const original = current.value ?? s.bank.questions.find((q) => q.id === d.id);
  if (original && (original.answer !== d.answer || original.title !== d.title ||
      original.type !== d.type || original.options?.join("\n") !== d.options.join("\n")))
    delete d.answerMismatch;
  if (current.value && current.value.answer !== d.answer) d.generatedAnswer = false;
  if (current.value) current.value.answerMismatch = d.answerMismatch;
  if (current.value) Object.assign(current.value, d);
  else await s.act("question", d);
  draft.value = undefined;
}
const base = import.meta.env.BASE_URL;
function openBank(id: string) {
  s.subject = id;
  f.value = {};
  search.value = "";
  tab.value = "题目";
}
const filename = ref("")
async function upload(e: Event) {
  const input = e.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = "";
  if (!file || busy.value) return;
  if (!/\.xlsx?$/i.test(file.name)) return message.error("仅支持 Excel 文件（.xls、.xlsx）");
  busy.value = true;
  try {
    const data = new FormData();
    data.append("file", file);
    const { items: next } = await api("import/file", data);
    if (!next.length) return message.warning("未找到题目，请检查文件内容");
    filename.value = file.name;
    batch.value = {};
    pages.value = next;
    idx.value = 0;
    rows.value = [];
    pages.value.forEach((page, index) => {
      if (!page.direct) return;
      for (const q of page.direct) appendRow(q, index);
      page.status = "待确认";
    });
    if (!rows.value.length) {
      pages.value = [];
      return message.error("Excel 格式不符合模板，请使用下载的 Excel 模板");
    }
  } finally {
    busy.value = false;
  }
}
function signature(item) {
  return JSON.stringify([
    item.title.replace(/\s/g, ""),
    (item.options || []).map(x => x.replace(/\s/g, "")).sort(),
    item.image || "",
  ]);
}
function appendRow(q: Row, index: number) {
  q.subject = s.subject;
  q.chapter = s
    .cats("chapter")
    .find((x) => x.name === q.chapterName)?.id;
  q.tags = s
    .cats("tag")
    .filter((x) => q.tagNames?.includes(x.name))
    .map((x) => x.id);
  q.duplicate ||= rows.value.some((x) => signature(x) === signature(q));
  q.source = index;
  rows.value.push(q);
  if (!pages.value[index].direct) q.selected = !!q.answer && !q.generatedAnswer && !q.answerMismatch && !q.duplicate;
  if (pages.value[index].direct) {
    q.duplicate ||= s.bank.questions.some(x => x.subject === s.subject && signature(x) === signature(q));
    q.selected = !q.duplicate;
  }
}
const selected = computed(() =>
  rows.value.filter((x) => x.selected && x.result !== "已入库"),
);
const useAI = ref(true);
const missing = computed(() => selected.value.some(q => !q.answer?.trim() || !q.title?.trim()));
const saved = computed(() => rows.value.filter(q => q.result === "已入库").length);
const showOriginal = ref(false);
const showDuplicates = ref(false);
const visibleRows = computed(() => rows.value.filter(q => showDuplicates.value || !q.duplicate));
async function confirm() {
  if (busy.value || missing.value || !selected.value.length) return;
  busy.value = true;
  try {
    await submitRows();
  } finally {
    busy.value = false;
  }
}
async function submitRows() {
  const pending = [...selected.value];
  const total = pending.length;
  const skipExplanation = !useAI.value;
  const size = skipExplanation ? 100 : 1;
  let n = 0;
  for (let i = 0; i < total; i += size) {
    const group = pending.slice(i, i + size);
    try {
      if (!skipExplanation) {
        const q = group[0];
        q.result = "正在生成解析";
        const analysis = await api("import/explain", { rows: [q] });
        q.explanation = analysis.items[0];
      }
      for (const q of group) q.result = "正在入库";
      const result = await api("import/confirm", { rows: group, skipExplanation });
      const statuses = new Map(result.items.map((x: Row) => [x.ref, x.result]));
      for (const q of group) {
        q.result = statuses.get(q.ref) || "处理失败";
        if (q.result === "已入库") {
          if (skipExplanation) q.explanation = "";
          q.selected = false;
          n++;
        }
      }
      const failed = group.find(q => q.result !== "已入库");
      if (failed) {
        message.error(failed.location + " · " + failed.result);
        break;
      }
    } catch (error) {
      for (const q of group) q.result = error instanceof Error ? error.message : "处理失败";
      break;
    }
  }
  message.info(
    "已入库 " +
      n +
      "，待处理 " +
      (total - n) +
      "，未选 " +
      (rows.value.length - total),
  );
  await s.refresh();
  if (n && n === total) {
    pages.value = [];
    rows.value = [];
    idx.value = 0;
    search.value = "";
    f.value = {};
    tab.value = "题目";
  }
}
const readingImages = ref(false);
async function attach(e: Event, answer = false) {
  const input = e.target as HTMLInputElement;
  const files = Array.from(input.files || []);
  const item = draft.value;
  input.value = "";
  if (!item || !files.length || readingImages.value) return;
  readingImages.value = true;
  try {
    const images = await Promise.all(files.map(file => new Promise<string>((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(String(reader.result));
      reader.onerror = reject;
      reader.readAsDataURL(file);
    })));
    if (answer) item.answerImages.push(...images);
    else item.image = images[0];
  } catch {
    message.error("图片读取失败，请重新选择");
  } finally {
    readingImages.value = false;
  }
}
</script>
<template>
  <div class="stack">
    <h1>题库管理</h1>
    <div class="page-tabs">
      <button
        v-for="item in ['题目', '分类', '智能导入']"
        :disabled="busy || (!!pages.length && item !== '智能导入')" @click="tab = item"
        :class="{ on: item === tab }"
      >
        {{ item }}
      </button>
    </div>
    <BankCategories v-if="tab === '分类'" @open="openBank" />
    <div v-else-if="tab === '题目'" class="card stack">
      <Filter :f="f" />
      <div class="row">
        <a-input
          v-model:value="search"
          class="grow"
          placeholder="搜索题干"
          allow-clear
          ><template #prefix><Search :size="16" /></template></a-input
        ><a-button type="primary" @click="s.subject ? edit() : (tab = '分类')"
          ><Plus :size="15" />{{
            s.subject ? "新增题目" : "先添加科目"
          }}</a-button
        >
      </div>
      <div class="row between">
        <a-checkbox
          :disabled="!pool.length"
          :checked="!!pool.length && checked.size === pool.length"
          :indeterminate="checked.size > 0 && checked.size < pool.length"
          @change="toggleAll($event.target.checked)"
        >全选当前结果（{{ pool.length }} 题）</a-checkbox>
        <a-button danger :disabled="!checked.size" @click="removeChecked">
          批量删除（{{ checked.size }}）
        </a-button>
      </div>
      <a-empty v-if="!pool.length" description="当前范围暂无题目" />
      <div class="row line question-data" v-for="q in pool" :key="q.id">
        <a-checkbox
          :aria-label="'选择题目 ' + q.title"
          :checked="checked.has(q.id)"
          @change="$event.target.checked ? checked.add(q.id) : checked.delete(q.id)"
        />
        <span class="pill">{{ q.type }}</span>
        <div class="grow"><Rich :text="q.title" /><b class="bad" v-if="q.answerMismatch">AI 解答与预设答案不一致，请核对</b></div>
        <span class="muted">{{ q.level }}</span><a-button
          type="link"
          @click="edit(q)"
          >编辑</a-button
        ><a-popconfirm
          title="确定移出题库？"
          @confirm="s.act('question', { id: q.id, remove: true })"
          ><a-button danger>删除</a-button></a-popconfirm
        >
      </div>
    </div>
    <template v-else
      ><div class="card stack">
        <div class="row">
          <a-select
            placeholder="选择科目"
            :value="s.subject || undefined"
            @change="(v) => (s.subject = v)"
            :disabled="busy || !!pages.length"
            :options="s.subjectOptions"
          /><input
            type="file"
            :disabled="busy || !s.subject || !!pages.length"
            accept=".xls,.xlsx,application/vnd.ms-excel,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            @change="upload"
          />
        </div>
        <small v-if="!pages.length">先选择科目，再上传 Excel。预览时可选择生成 AI 解析或直接入库。</small>
        <div class="row" v-if="!pages.length">
          <a :href="base + 'questions.xlsx'" download>下载 Excel 模板</a>
          <strong v-if="busy">正在读取文件…</strong>
        </div>
        <div v-if="pages.length" class="row">
          <a-checkbox v-model:checked="useAI" :disabled="busy">生成 AI 解析</a-checkbox>
          <small>{{ useAI ? "确认后逐题调用 MiMo 生成解析并入库。" : "保留 Excel 中的答案，直接入库，不调用 AI。" }}</small>
        </div>
        <div class="row" v-if="pages.length">
          <strong>{{ filename }} · {{ s.name(s.subject) }} · 共 {{ rows.length }} 题</strong>
          <span>重复 {{ rows.filter(q => q.duplicate).length }} 题 · 已入库 {{ saved }} 题</span>
          <span v-if="busy">{{ useAI ? "正在逐题解析并入库" : "正在直接入库" }}，请保留此页面</span>
          <a-button @click="showOriginal = !showOriginal">{{ showOriginal ? "收起原文" : "查看原文" }}</a-button>
          <a-popconfirm title="清空本次预览？已入库题目不受影响" @confirm="pages = []; rows = []; idx = 0">
            <a-button :disabled="busy">清空预览</a-button>
          </a-popconfirm>
        </div>
        <a-progress v-if="busy && pages.length" :percent="Math.floor(100 * saved / (saved + selected.length))" />
      </div>
      <div v-if="pages.length" :class="showOriginal ? 'grid' : 'stack'">
        <div v-if="showOriginal" class="card scroll">
          <a-select v-model:value="idx" :options="pages.map((x,i) => ({label: x.source + ' ' + x.status, value: i}))" />
          <h3>原文 · {{ pages[idx].source }}</h3>
          <img v-for="pic in pages[idx].pictures" :src="pic" />
          <p style="white-space: pre-wrap">{{ pages[idx].original }}</p>
        </div>
        <div class="card stack" :inert="busy">
          <div class="row">
            <a-checkbox
              @change="
                (e) => visibleRows.filter(q => q.result !== '已入库').forEach((q) => (q.selected = e.target.checked && (!q.duplicate || q.keep)))
              "
              >全选</a-checkbox><a-checkbox v-model:checked="showDuplicates">显示重复题</a-checkbox
            ><a-select
              v-model:value="batch.level"
              placeholder="难度"
              :options="opts(levels)"
            /><a-select
              v-model:value="batch.chapter"
              placeholder="章节"
              :options="opts(s.cats('chapter'))"
            /><a-button
              @click="selected.forEach((x) => Object.assign(x, batch))"
              >批改</a-button
            ><a-button @click="selected.forEach(q => q.selected = false)"
              >取消选择</a-button
            >
          </div>
          <div class="scroll">
            <div v-for="q in visibleRows" :key="q.ref" class="stack line">
              <a-checkbox
                v-model:checked="q.selected"
                :disabled="q.result === '已入库' || (q.duplicate && !q.keep)"
                @change="idx = q.source"
                ><Rich :text="q.title" /></a-checkbox
              >
              <p>
                {{ q.location }} · {{ q.chapterName }} ·
                {{ q.tagNames?.join(" / ") }} · {{ q.result }}
              </p>
              <div class="row" v-for="(option, i) in q.options" :key="i">
                {{ String.fromCharCode(65 + Number(i)) }}. <Rich :text="option" />
              </div>
              <div class="row"><strong>答案</strong><Rich :text="q.answer || '待补充'" /></div>
              <div v-if="q.explanation && (useAI || q.result === '已入库')" class="row">解析（AI 解析）<Rich :text="q.explanation" /></div>
              <small v-else-if="q.result !== '已入库'">{{ q.duplicate && !q.keep ? "重复题默认跳过" : useAI ? "等待生成解析" : "直接入库，不生成解析" }}</small>
              <b class="bad" v-if="!q.answer">缺少原答案，请手动补充</b
              ><b class="bad" v-else-if="q.generatedAnswer">原文未提供答案，AI 已补全，请核对后勾选</b
              ><b class="bad" v-else-if="q.answerMismatch"
                >AI 解答与预设答案不一致，已保留原答案</b
              ><a-checkbox
                v-if="q.result !== '已入库' && (q.duplicate || q.result === '重复')"
                v-model:checked="q.keep" @change="q.selected = $event.target.checked"
                >疑似重复，仍保留</a-checkbox
              >
              <a-button
                @click="
                  idx = q.source;
                  edit(q, true);
                "
                v-if="q.result !== '已入库'">校对题目</a-button
              >
            </div>
          </div>
          <small v-if="missing && !busy" class="bad">请先补齐所选题目的题干和答案。</small>
          <a-button type="primary" :disabled="busy || missing || !selected.length" @click="confirm">{{ useAI ? "确认并逐题解析入库" : "确认直接入库" }} {{ selected.length }} 题</a-button>
        </div>
      </div></template
    >
    <a-modal
      :open="!!draft"
      width="720px"
      title="题目编辑"
      :ok-button-props="{ disabled: readingImages }"
      ok-text="保存"
      cancel-text="取消"
      @cancel="draft = undefined"
      @ok="save"
    >
      <div class="stack" v-if="draft">
        <div class="row">
          <a-select
            v-model:value="draft.type"
            :options="opts(types)"
          /><a-select
            v-model:value="draft.level"
            :options="opts(levels)"
          /><a-select
            allow-clear
            v-model:value="draft.chapter"
            placeholder="不分章节"
            :options="opts(s.cats('chapter'))"
          />
        </div>
        <a-select
          mode="multiple"
          placeholder="知识点"
          v-model:value="draft.tags"
          :options="opts(s.cats('tag'))"
        />
        <a-textarea
          :rows="3"
          placeholder="题干，公式用 $ 包裹"
          v-model:value="draft.title"
        /><Rich :text="draft.title" />
        <div class="row">
          题干配图<input
            :disabled="readingImages" type="file"
            accept="image/png,image/jpeg"
            @change="attach"
          /><a-button
            v-if="current && pages[idx].pictures.length"
            @click="draft.image = pages[idx].pictures[0]"
            >引用原图</a-button
          ><a-button v-if="draft.image" @click="draft.image = ''"
            >清除</a-button
          >
        </div>
        <img v-if="draft.image" :src="draft.image" />
        <a-textarea
          v-if="draft.type.endsWith('选')"
          :rows="4"
          placeholder="选项，每行一项，不带字母"
          v-model:value="draft.lines"
        />
        <template v-if="draft.type.endsWith('选') && draft.lines">
          <Rich v-for="(line, i) in draft.lines.split('\n')" :key="i" :text="line" />
        </template>
        <b v-if="draft.answerMismatch" class="bad">AI 解答与预设答案不一致，请核对</b>
        <a-textarea
          placeholder="答案，选择用 A 或 AC，判断 A 对 B 错"
          v-model:value="draft.answer"
        />
        <Rich v-if="draft.answer" :text="draft.answer" />
        <label class="row">答案配图
          <input type="file" multiple accept="image/png,image/jpeg" :disabled="readingImages" @change="attach($event, true)" />
        </label>
        <div v-for="(src, i) in draft.answerImages" :key="i" class="stack">
          <img :src="src" alt="答案配图" />
          <a-button @click="draft.answerImages.splice(i, 1)">移除此图</a-button>
        </div>
        <a-textarea
          v-if="!current"
          placeholder="解析支持 Markdown，行内公式用 $...$，独立公式用 $$...$$"
          :rows="3"
          v-model:value="draft.explanation"
        />
        <Rich v-if="draft.explanation" :text="draft.explanation" /></div
    ></a-modal>
  </div>
</template>
