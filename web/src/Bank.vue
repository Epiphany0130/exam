<script setup lang="ts">
import { Plus, Search } from "lucide-vue-next";
import { ref, computed, onMounted, watch } from "vue";
import { message, Modal } from "ant-design-vue";

import { api, use, types, levels, opts, type Row } from "./store";
import Filter from "./Filter.vue";
import Rich from "./Rich.vue";
const s = use(),
  f = ref<Row>({}),
  search = ref(""),
  tab = ref("题目"),
  category = ref<Row>({ type: "subject" }),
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
  if (current.value) current.value.answerMismatch = d.answerMismatch;
  if (current.value) Object.assign(current.value, d);
  else await s.act("question", d);
  draft.value = undefined;
}
const base = import.meta.env.BASE_URL;
const audienceOptions = computed(() =>
  s.groups.filter(g => g.type === "class").map(g => ({ value: g.id, label: g.name })),
);
function classIds(x: Row) {
  const ids = new Set(x.audience ?? []);
  return s.groups.filter(g => g.type === "class" && (ids.has(g.id) || ids.has(g.parent)))
    .map(g => g.id);
}
function audienceLabel(x: Row) {
  return classIds(x).map(id => s.name(id)).join("、") || "未分配，仅管理员可见";
}
function editCategory(x: Row) {
  category.value = { ...x, audience: classIds(x) };
}
const legacy = computed(() => {
  const original = s.bank.categories.find(x => x.id === category.value.id);
  return s.groups.some(g => g.type === "major" && original?.audience?.includes(g.id));
});
async function add() {
  await s.act("category", {
    ...category.value,
    audience: category.value.type === "subject" ? category.value.audience ?? [] : undefined,
    subject: category.value.type === "subject" ? "" : s.subject,
  });
  category.value = { type: category.value.type };
}
const pause = ref(false);
const processing = ref(false);
const remaining = computed(() => pages.value.map((_, i) => i)
  .filter(i => pages.value[i].status !== "已识别"));
const failed = computed(() => pages.value.filter(p => p.status === "处理失败").length);
const expected = computed(() => pages.value.reduce((n, p) => n + (p.answers?.length || 0), 0));
async function upload(e: Event) {
  const input = e.target as HTMLInputElement;
  const files = Array.from(input.files || []);
  input.value = "";
  if (!files.length || busy.value) return;
  busy.value = true;
  try {
    const next: Row[] = [];
    for (const file of files) {
      const data = new FormData();
      data.append("file", file);
      const { items } = await api("import/file", data);
      for (const page of items) {
        if (files.length > 1) page.source = file.name + " · " + page.source;
        next.push(page);
      }
    }
    if (!next.length) return message.warning("未找到题目，请检查文件内容");
    pages.value = next;
    idx.value = 0;
    rows.value = [];
    pages.value.forEach((page, index) => {
      if (!page.direct) return;
      for (const q of page.direct) appendRow(q, index);
      page.status = "待生成解析";
    });
  } finally {
    busy.value = false;
  }
  await parse(remaining.value);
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
  if (!pages.value[index].direct) q.selected = !!q.answer && !q.answerMismatch && !q.duplicate;
  if (pages.value[index].direct) {
    q.duplicate ||= s.bank.questions.some(x => x.subject === s.subject && signature(x) === signature(q));
    q.selected = !q.duplicate;
  }
}
async function parse(indices: number[]) {
  if (busy.value) return;
  pause.value = false;
  processing.value = busy.value = true;
  let cursor = 0;
  async function worker() {
    while (!pause.value && cursor < indices.length) {
      const index = indices[cursor++];
      const page = pages.value[index];
      if (!page.direct && page.status === "已识别") continue;
      idx.value = index;
      page.status = "识别中";
      page.error = "";
      for (let attempt = 0; attempt < 2; attempt++) {
        try {
          if (page.direct) {
            const pending = rows.value.filter(q => q.source === index && !q.explanation && !q.duplicate && q.result !== "已入库");
            if (pending.length) {
              const result = await api("import/explain", { rows: pending });
              pending.forEach((q, i) => q.explanation = result.items[i]);
            }
          } else {
            const result = await api("import/parse", { ...page, subject: s.subject });
            for (const q of result.items) appendRow(q, index);
          }
          page.status = "已识别";
          break;
        } catch (error) {
          if (!attempt && !pause.value) {
            page.status = "自动重试中";
            await new Promise(resolve => setTimeout(resolve, 1800));
            if (!pause.value) continue;
          }
          page.error = error instanceof Error ? error.message : "请求失败";
          page.status = "处理失败";
          break;
        }
      }
    }
  }
  try {
    await Promise.all(Array.from({ length: Math.min(3, indices.length) }, worker));
    rows.value.sort((a, b) => a.source - b.source);
  } finally {
    processing.value = busy.value = false;
  }
}
const selected = computed(() =>
  rows.value.filter((x) => x.selected && x.result !== "已入库"),
);
const reviewed = computed(() => rows.value.filter(q => q.explanation?.trim()).length);
const missing = computed(() => selected.value.some(q => !q.explanation?.trim() || !q.answer?.trim()));
const canConfirm = computed(() => !busy.value && remaining.value.length === 0 && selected.value.length > 0 && !missing.value);
const showOriginal = ref(false);
const showDuplicates = ref(false);
const visibleRows = computed(() => rows.value.filter(q => showDuplicates.value || !q.duplicate));
async function confirm() {
  if (!canConfirm.value) return;
  busy.value = true;
  try {
    await submitRows();
  } finally {
    busy.value = false;
  }
}
async function submitRows() {
  const result = await api("import/confirm", { rows: selected.value });
  for (const x of result.items) {
    const q = rows.value.find((y) => y.ref === x.ref)!;
    q.result = x.result;
    if (x.result === "已入库") q.selected = false;
  }
  const n = result.items.filter((x) => x.result === "已入库").length;
  message.info(
    "已入库 " +
      n +
      "，待处理 " +
      (result.items.length - n) +
      "，未选 " +
      (rows.value.length - result.items.length),
  );
  await s.refresh();
  if (n && n === result.items.length) {
    pages.value = [];
    rows.value = [];
    idx.value = 0;
    search.value = "";
    f.value = {};
    tab.value = "题目";
  }
}
function attach(e) {
  let reader = new FileReader();
  reader.onload = () => {
    draft.value!.image = reader.result;
  };
  reader.readAsDataURL(e.target.files[0]);
}
</script>
<template>
  <div class="stack">
    <h1>题库管理</h1>
    <div class="page-tabs">
      <button
        v-for="item in ['题目', '分类', '智能导入']"
        :disabled="busy" @click="tab = item"
        :class="{ on: item === tab }"
      >
        {{ item }}
      </button>
    </div>
    <div v-if="tab === '分类'" class="card stack">
      <div class="row">
        <a-select
          :disabled="!!category.id"
          v-model:value="category.type"
          @change="category.audience = []"
          :options="[
            { label: '科目', value: 'subject' },
            { label: '章节', value: 'chapter' },
            { label: '知识点', value: 'tag' },
          ]"
        />
        <a-select
          v-if="category.type !== 'subject'"
          v-model:value="s.subject"
          :options="opts(s.subjects)"
        /><a-input
          class="grow"
          v-model:value="category.name"
          placeholder="名称"
        />
        <a-button v-if="category.id" @click="category = { type: category.type }">取消</a-button>
        <a-button type="primary" @click="add">保存</a-button>
      </div>
      <template v-if="category.type === 'subject'">
        <strong>题库可见范围</strong>
        <a-select
          v-model:value="category.audience"
          mode="multiple"
          allow-clear
          option-filter-prop="label"
          placeholder="选择班级，可多选"
          :options="audienceOptions"
        />
        <small v-if="legacy">保存后仅对所选班级开放，今后新增班级需手动勾选。</small>
        <small>留空时学生不可见，关联考试也会隐藏。</small>
      </template>
      <div
        class="row between"
        v-for="x in s.bank.categories.filter(
          (c) =>
            c.type === category.type &&
            (c.type === 'subject' || c.subject === s.subject),
        )"
      >
        <div class="grow">
          <strong>{{ x.name }}</strong>
          <div v-if="x.type === 'subject'">{{ audienceLabel(x) }}</div>
        </div>
        <div>
          <a-button @click="editCategory(x)">{{ x.type === 'subject' ? '编辑范围与名称' : '改名' }}</a-button
          ><a-popconfirm
            title="确认删除？"
            @confirm="s.act('category', { ...x, remove: true })"
            ><a-button danger>删除</a-button></a-popconfirm
          >
        </div>
      </div>
    </div>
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
            :options="opts(s.subjects)"
          /><input
            multiple type="file"
            :disabled="busy || !s.subject || !!pages.length"
            accept=".pdf,.doc,.docx,.xls,.xlsx"
            @change="upload"
          />
        </div>
        <small v-if="!pages.length">支持多选 PDF、Word、Excel，每份限 20 MB。上传后自动发送给 MiMo 识别并生成解析，核对后再入库。</small>
        <div class="row" v-if="!pages.length">
          <a :href="base + 'questions.xlsx'" download>下载 Excel 模板</a>
          <a :href="base + 'questions.docx'" download>下载 Word 模板</a>
          <strong v-if="busy">正在读取文件…</strong>
        </div>
        <div class="row" v-if="pages.length">
          <strong>{{ processing ? "MiMo 正在处理" : remaining.length ? "等待处理" : "请核对题目" }} · {{ pages.length - remaining.length }}/{{ pages.length }} 批</strong>
          <span>识别 {{ rows.length }} 题 · 已生成解析 {{ reviewed }} 题 · 重复 {{ rows.filter(q => q.duplicate).length }} 题</span>
          <span v-if="expected">原卷 {{ expected }} 题</span>
          <span v-if="failed" class="bad">{{ failed }} 批失败</span>
          <a-button v-if="processing" :disabled="pause" @click="pause = true">{{ pause ? "当前请求完成后暂停" : "暂停" }}</a-button>
          <a-button v-else-if="remaining.length" type="primary" :disabled="busy" @click="parse(remaining)">
            {{ failed ? "重试并继续" : "继续处理" }}
          </a-button>
          <a-button @click="showOriginal = !showOriginal">{{ showOriginal ? "收起原文" : "查看原文" }}</a-button>
          <a-popconfirm title="清空本次预览？已入库题目不受影响" @confirm="pages = []; rows = []; idx = 0">
            <a-button :disabled="busy">清空预览</a-button>
          </a-popconfirm>
        </div>
        <small class="bad" v-for="p in pages.filter(x => x.error)">{{ p.source }} · {{ p.error }}</small>
        <a-progress v-if="pages.length && remaining.length" :percent="Math.floor(100 * (pages.length - remaining.length) / pages.length)" />
      </div>
      <div v-if="pages.length" :class="showOriginal ? 'grid' : 'stack'">
        <div v-if="showOriginal" class="card scroll">
          <a-select v-model:value="idx" :options="pages.map((x,i) => ({label: x.source + ' ' + x.status, value: i}))" />
          <h3>原文 · {{ pages[idx].source }}</h3>
          <img v-for="pic in pages[idx].pictures" :src="pic" />
          <p style="white-space: pre-wrap">{{ pages[idx].original }}</p>
        </div>
        <div class="card stack">
          <div class="row">
            <a-checkbox
              @change="
                (e) => visibleRows.forEach((q) => (q.selected = e.target.checked && (!q.duplicate || q.keep)))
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
            ><a-button @click="rows = rows.filter((x) => !x.selected)"
              >移除</a-button
            >
          </div>
          <div class="scroll">
            <div v-for="q in visibleRows" :key="q.ref" class="stack line">
              <a-checkbox
                v-model:checked="q.selected"
                :disabled="q.result === '已入库'"
                @change="idx = q.source"
                >{{ q.title }}</a-checkbox
              >
              <p>
                {{ pages[q.source].source }} · {{ q.chapterName }} ·
                {{ q.tagNames?.join(" / ") }} · {{ q.result }}
              </p>
              <div v-for="(option, i) in q.options" :key="i">{{ String.fromCharCode(65 + Number(i)) }}. {{ option }}</div>
              <strong>答案　{{ q.answer || "待补充" }}</strong>
              <div v-if="q.explanation">解析　{{ q.explanation }}</div>
              <small v-else>{{ q.duplicate ? "重复题默认跳过，如需保留请补充解析" : "等待生成解析" }}</small>
              <b class="bad" v-if="!q.answer">缺少原答案，请手动补充</b
              ><b class="bad" v-else-if="q.answerMismatch"
                >AI 解答与预设答案不一致，已保留原答案</b
              ><a-checkbox
                v-if="q.duplicate || q.result === '重复'"
                v-model:checked="q.keep"
                >疑似重复，仍保留</a-checkbox
              >
              <a-button
                @click="
                  idx = q.source;
                  edit(q, true);
                "
                >校对答案和解析</a-button
              >
            </div>
          </div>
          <small v-if="missing && !busy" class="bad">请先补齐所选题目的答案和解析。</small>
          <a-button type="primary" :disabled="!canConfirm" @click="confirm">确认入库 {{ selected.length }} 题</a-button>
        </div>
      </div></template
    >
    <a-modal
      :open="!!draft"
      width="720px"
      title="题目编辑"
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
          配图<input
            multiple type="file"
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
        <b v-if="draft.answerMismatch" class="bad">AI 解答与预设答案不一致，请核对</b>
        <a-textarea
          placeholder="答案，选择用 A 或 AC，判断 A 对 B 错"
          v-model:value="draft.answer"
        />
        <a-textarea
          placeholder="解析"
          :rows="3"
          v-model:value="draft.explanation"
        /></div
    ></a-modal>
  </div>
</template>
