<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { DatePicker, message, Modal } from "ant-design-vue";
import {
  CalendarDays,
  Clock3,
  FileText,
  ListChecks,
  Shuffle,
  Plus,
  Check,
  Search,
  Trash2,
  Save,
  Send,
  CircleDot,
  SquareCheckBig,
  CheckCheck,
  TextCursorInput,
  AlignLeft,
  Repeat2,
  ArrowRight,
  Eye,
  ChevronRight,
} from "lucide-vue-next";
import { api, use, opts, types, levels, type Row } from "./store";
import { eligible, paperSummary } from "./paper";
import Stepper from "./Stepper.vue";
import Rich from "./Rich.vue";
const props = defineProps<{ draft?: Row }>();
const emit = defineEmits(["done"]);
const s = use();
const now = Math.floor(Date.now() / 60000) * 60000;
const f = ref<Row>(
  props.draft
    ? JSON.parse(JSON.stringify(props.draft))
    : {
        title: "",
        subject: s.subject || undefined,
        open: now,
        close: now + 86400000,
        minutes: 60,
        limit: 1,
        questions: [],
      },
);
const plan = ref(types.map((type) => ({ type, count: 0, points: 1 })));
const symbols = [
  CircleDot,
  SquareCheckBig,
  CheckCheck,
  TextCursorInput,
  AlignLeft,
];
const mode = ref(props.draft ? "已选题目" : "随机抽题");
const filter = ref<Row>({}),
  search = ref(""),
  busy = ref(false),
  preview = ref(false);
const pool = computed(() =>
  s.bank.questions.filter((q) => q.subject === f.value.subject),
);
const matched = computed(() => eligible(pool.value, filter.value));
const available = (type) => matched.value.filter((q) => q.type === type).length;
const manual = computed(() =>
  matched.value.filter((q) => q.title.includes(search.value.trim())),
);
const chosen = computed<Row[]>(() => f.value.questions);
const has = (id) => chosen.value.some((q) => q.id === id);
const planned = computed(() => paperSummary(plan.value, []));
const summary = computed(() =>
  paperSummary(mode.value === "随机抽题" ? plan.value : [], chosen.value),
);
const validPlan = computed(
  () =>
    planned.value.count > 0 &&
    plan.value.every((x) => x.count <= available(x.type)),
);
const options = computed(() =>
  opts(pool.value).map((x) => ({ ...x, disabled: has(x.value) })),
);
const canSave = computed(
  () =>
    f.value.title?.trim() &&
    f.value.subject &&
    f.value.close > f.value.open &&
    f.value.open &&
    (chosen.value.length || (mode.value === "随机抽题" && validPlan.value)),
);
watch(
  () => f.value.subject,
  () => {
    filter.value = {};
    search.value = "";
    plan.value.forEach((x) => (x.count = 0));
  },
);
function changeSubject(subject) {
  const change = () => {
    f.value.subject = subject;
    f.value.questions = [];
    mode.value = "随机抽题";
  };
  if (chosen.value.length)
    Modal.confirm({
      title: "切换科目会清空已选题目",
      onOk: change,
      okText: "切换科目",
      cancelText: "取消",
    });
  else change();
}
function toggle(q) {
  const i = chosen.value.findIndex((x) => x.id === q.id);
  if (i >= 0) chosen.value.splice(i, 1);
  else
    chosen.value.push({
      ...q,
      points: plan.value.find((x) => x.type === q.type)?.points || 1,
    });
}
function replace(i, id) {
  const q = pool.value.find((q) => q.id === id);
  if (q) chosen.value[i] = { ...q, points: chosen.value[i].points };
}
async function generate() {
  const counts = Object.fromEntries(plan.value.map((x) => [x.type, x.count]));
  const r = await api("draw", {
    subject: f.value.subject,
    ...filter.value,
    counts,
  });
  f.value.questions = r.items.map((q) => ({
    ...q,
    points: plan.value.find((x) => x.type === q.type)?.points || 1,
  }));
  mode.value = "已选题目";
}
async function draw() {
  const run = async () => {
    busy.value = true;
    try {
      await generate();
    } finally {
      busy.value = false;
    }
  };
  if (chosen.value.length)
    Modal.confirm({
      title: "重新抽题会替换当前全部题目",
      okText: "重新抽题",
      cancelText: "取消",
      onOk: run,
    });
  else await run();
}
async function save(published: boolean) {
  if (busy.value) return;
  if (!canSave.value) {
    message.warning(
      !f.value.title?.trim()
        ? "请填写试卷名称"
        : !f.value.subject
          ? "请选择考试科目"
          : f.value.close <= f.value.open
            ? "请检查开放和截止时间"
            : "请先设置抽取数量或手动选题",
    );
    return;
  }
  busy.value = true;
  try {
    if (!chosen.value.length) await generate();
    await api("paper", {
      ...f.value,
      published,
      questions: chosen.value.map(({ id, points }) => ({ id, points })),
    });
    await s.refresh();
    message.success(published ? "考试已发布" : "草稿已保存");
    emit("done");
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <div class="builder">
    <div class="stack">
      <section class="card stack">
        <h2><FileText />基本信息</h2>
        <div class="paper-fields">
          <div>
            <label for="paper-name">试卷名称</label
            ><a-input
              id="paper-name"
              placeholder="如：高等数学期末模拟卷"
              v-model:value="f.title"
            />
          </div>
          <div>
            <label>考试科目</label
            ><a-select
              :value="f.subject"
              :options="opts(s.subjects)"
              :placeholder="s.subjects.length ? '请选择科目' : '请先添加科目'"
              @change="changeSubject"
            />
          </div>
          <div v-for="key in ['open', 'close']">
            <label>{{ key === "open" ? "开放时间" : "截止时间" }}</label>
            <DatePicker
              :value="String(f[key])"
              value-format="x"
              :allow-clear="false"
              :show-time="{ format: 'HH:mm' }"
              format="YYYY-MM-DD HH:mm"
              @change="(v) => (f[key] = Number(v))"
              ><template #suffixIcon><CalendarDays :size="16" /></template
            ></DatePicker>
          </div>
        </div>
        <small v-if="f.open >= f.close" class="bad"
          >截止时间需晚于开放时间</small
        >
        <router-link v-if="!s.subjects.length" to="/bank"
          >去题库添加科目 <ChevronRight :size="14"
        /></router-link>
      </section>
      <section class="card stack">
        <div class="row between">
          <h2><ListChecks />题目配置</h2>
          <div class="switches">
            <button
              v-for="tab in ['随机抽题', '手动选题', '已选题目']"
              :class="{ on: tab === mode }"
              @click="mode = tab"
            >
              {{ tab
              }}<span v-if="tab === '已选题目'"> {{ chosen.length }}</span>
            </button>
          </div>
        </div>
        <div class="paper-filters" v-if="mode !== '已选题目'">
          <a-select
            allow-clear
            v-model:value="filter.chapter"
            :options="opts(s.cats('chapter', f.subject))"
            placeholder="全部章节"
          />
          <a-select
            allow-clear
            v-model:value="filter.tag"
            :options="opts(s.cats('tag', f.subject))"
            placeholder="全部知识点"
          />
          <a-select
            allow-clear
            v-model:value="filter.level"
            :options="opts(levels)"
            placeholder="全部难度"
          />
        </div>
        <template v-if="mode === '随机抽题'">
          <div class="paper-table">
            <div class="paper-row labels">
              <span>题型</span><span>可用题数</span><span>抽取数量</span
              ><span>每题分值</span><span>小计</span>
            </div>
            <div class="paper-row" v-for="(x, i) in plan">
              <b
                ><component :is="symbols[i]" :size="16" />{{ x.type }}题<small
                  >{{ available(x.type) }} 道可用</small
                ></b
              >
              <span class="muted">{{ available(x.type) }}</span>
              <Stepper
                v-model="x.count"
                :label="x.type + '数量'"
                :max="available(x.type)"
                :class="{ excess: x.count > available(x.type) }"
              />
              <Stepper v-model="x.points" :label="x.type + '分值'" :min="1" />
              <strong>{{ x.count * x.points }} 分</strong>
            </div>
          </div>
          <div class="row between">
            <small>{{
              !matched.length
                ? "当前范围暂无题目"
                : planned.count && !validPlan
                  ? "请减少超出可用范围的数量"
                  : chosen.length
                    ? "重新抽题将替换已选题目"
                    : "按题型设置数量，可直接保存或先抽题查看"
            }}</small>
            <a-button :disabled="!validPlan" :loading="busy" @click="draw"
              ><Shuffle :size="15" />{{
                chosen.length ? "重新抽题" : "抽取题目"
              }}</a-button
            >
          </div>
        </template>
        <template v-else-if="mode === '手动选题'">
          <a-input placeholder="搜索题干" allow-clear v-model:value="search"
            ><template #prefix><Search :size="16" /></template
          ></a-input>
          <div class="scroll">
            <div v-for="q in manual" :key="q.id" class="row line">
              <span class="pill">{{ q.type }}</span>
              <div class="grow"><Rich :text="q.title" /></div>
              <a-button
                @click="toggle(q)"
                :type="has(q.id) ? 'primary' : 'default'"
                ><Check v-if="has(q.id)" :size="14" /><Plus
                  v-else
                  :size="14"
                />{{ has(q.id) ? "已选" : "添加" }}</a-button
              >
            </div>
            <a-empty v-if="!manual.length" description="暂无匹配题目" />
          </div>
        </template>
        <template v-else
          ><div v-for="(q, i) in chosen" :key="q.id" class="row question-line">
            <b>{{ i + 1 }}</b><a-select
              :value="q.id"
              show-search
              option-filter-prop="label"
              :options="options"
              @change="(id) => replace(i, id)"
            />
            <Stepper v-model="q.points" label="题目分值" :min="1" />分
            <button aria-label="移除题目" @click="toggle(q)">
              <Trash2 :size="16" />
            </button>
          </div>
          <a-empty v-if="!chosen.length" description="尚未选择题目"
        /></template>
      </section>
    </div>
    <aside class="card summary">
      <div class="summary-top">
        <h2>试卷概览</h2>
        <svg viewBox="0 0 126 100" aria-hidden="true">
          <g transform="rotate(13 70 55)">
            <rect x="35" y="15" width="67" height="82" rx="6" fill="#8cd6ba" />
            <rect
              x="28"
              y="11"
              width="66"
              height="82"
              rx="6"
              fill="white"
              stroke="#b5e2d1"
            />
            <path
              d="M42 27h29"
              stroke="#2a966f"
              stroke-width="4"
              stroke-linecap="round"
            />
            <path
              d="M42 39h39m-39 11h33m-33 11h39m-39 11h20"
              stroke="#afdcca"
              stroke-width="3"
              stroke-linecap="round"
            />
          </g>
          <g transform="rotate(36 89 46)">
            <rect x="86" y="10" width="11" height="63" rx="3" fill="#f8ad50" />
            <path d="M86 72l5.5 13L97 72" fill="#f8d49c" />
            <path d="M89 80l2.5 5 2-5" fill="#496a58" />
            <path d="M86 19h11" stroke="white" stroke-width="3" />
          </g>
          <circle cx="36" cy="71" r="15" fill="#139c74" />
          <path
            d="M29 71l5 5 9-10"
            stroke="white"
            stroke-width="3"
            fill="none"
            stroke-linecap="round"
          />
        </svg>
        <div class="paper-totals">
          <div>
            <p>题目总数</p>
            <strong>{{ summary.count }}</strong> 题
          </div>
          <div>
            <p>试卷总分</p>
            <strong>{{ summary.points }}</strong> 分
          </div>
        </div>
      </div>
      <div class="summary-body stack">
        <div class="row between">
          <span><Clock3 />考试时长</span>
          <div class="row">
            <Stepper
              v-model="f.minutes"
              label="时长"
              :max="1440"
              :min="1"
            />分钟
          </div>
        </div>
        <div class="row between">
          <span><Repeat2 />可考次数</span>
          <div class="row">
            <Stepper v-model="f.limit" label="次数" :min="1" />次
          </div>
        </div>
        <hr />
        <button
          v-if="chosen.length"
          class="preview-link"
          @click="preview = true"
        >
          <Eye :size="17" />预览试卷<ArrowRight :size="15" />
        </button>
        <a-button type="primary" :loading="busy" @click="save(true)"
          ><Send :size="16" />发布考试</a-button
        >
        <a-button :loading="busy" @click="save(false)"
          ><Save :size="16" />保存草稿</a-button
        >
      </div>
    </aside>
    <a-drawer
      v-model:open="preview"
      :title="f.title || '试卷预览'"
      width="min(650px,100vw)"
      ><div class="stack">
        <div v-for="(q, i) in chosen" class="line">
          <strong>{{ i + 1 }} · {{ q.type }}题 · {{ q.points }} 分</strong
          ><Rich :text="q.title" /><img v-if="q.image" :src="q.image" />
          <div class="row" v-for="(v, k) in q.options">
            <b>{{ String.fromCharCode(65 + Number(k)) }}</b
            ><Rich :text="v" />
          </div>
        </div></div
    ></a-drawer>
  </div>
</template>
<style lang="scss">
.builder {
  display: grid;
  align-items: start;
  grid-template-columns: minmax(0, 1fr) clamp(298px, 26vw, 342px);
  gap: 22px;
}
.paper-fields,
.paper-filters {
  display: grid;
  gap: 17px 20px;
  grid-template-columns: repeat(2, minmax(0, 1fr));
}
.paper-fields label {
  display: block;
  margin-bottom: 7px;
  color: var(--quiet);
  font-size: 13px;
  font-weight: 500;
}
.paper-fields .ant-select,
.paper-fields .ant-picker {
  width: 100%;
}
.paper-filters {
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}
.paper-table {
  font-size: 13px;
}
.paper-row {
  display: grid;
  grid-template-columns: 1.1fr 0.95fr 1.4fr 1.4fr 0.65fr;
  align-items: center;
  padding: 12px;
  justify-items: center;
  border-bottom: 1px solid var(--line);
  gap: 6px;
}
.paper-row > :first-child {
  justify-self: start;
}
.paper-row > :last-child {
  justify-self: end;
}
.paper-row b,
.summary-body span,
.preview-link {
  display: flex;
  align-items: center;
  gap: 8px;
}
.paper-row b,
.paper-row strong {
  font-weight: 550;
}
.paper-row b svg,
.summary-body svg {
  color: var(--green);
}
.paper-row b small {
  display: none;
}
.paper-row.labels {
  padding-block: 10px;
  background: var(--soft);
  border-bottom: 0;
  border-radius: 8px;
  color: var(--quiet);
}
.summary {
  position: sticky;
  top: 22px;
  overflow: hidden;
  padding: 0;
}
.summary-top {
  background: linear-gradient(
    105deg,
    var(--mint),
    color-mix(in srgb, var(--mint) 50%, var(--card))
  );
  position: relative;
  padding: 22px;
}
.summary-top svg {
  position: absolute;
  width: 103px;
  right: 6px;
  top: 5px;
}
.paper-totals {
  display: flex;
  gap: 38px;
  align-items: center;
  margin-top: 32px;
  color: var(--quiet);
  font-size: 13px;
}
.paper-totals p {
  font-size: 13px;
  margin-bottom: 2px;
}
.paper-totals strong {
  font-size: 29px;
  line-height: 1.25;
  font-weight: 650;
  color: var(--ink);
  margin-right: 3px;
}
.paper-totals > div + div {
  border-left: 1px solid #72b29b47;
  padding-left: 30px;
}
.summary-body {
  padding: 22px;
  gap: 14px;
  font-size: 13px;
}
.summary-body > .row {
  gap: 4px;
}
.summary-body span svg {
  width: 16px;
}
.summary-body .row .row {
  gap: 8px;
  color: var(--quiet);
  min-width: 133px;
}
.summary-body .stepper {
  width: 96px;
  color: var(--ink);
  grid-template-columns: 24px 1fr 24px;
}
.summary-body .ant-btn {
  height: 41px;
}
.summary-body .ant-btn svg {
  color: inherit;
}
.preview-link {
  color: var(--green);
  justify-content: center;
}
.question-line .ant-select {
  min-width: 100px;
}
@media (min-width: 761px) and (max-width: 1150px) {
  .builder {
    grid-template-columns: minmax(0, 1fr) 270px;
    gap: 16px;
  }
  .summary-body {
    padding: 15px;
  }
  .paper-row {
    padding-inline: 5px;
  }
  .paper-row .stepper {
    width: 87px;
    grid-template-columns: 24px 1fr 24px;
  }
  .paper-row b svg {
    display: none;
  }
  .builder .card:not(.summary) {
    padding: 17px;
  }
}
@media (max-width: 900px) {
  .builder {
    grid-template-columns: 100%;
    gap: 14px;
  }
  .summary {
    position: static;
  }
  .summary-top svg {
    width: 122px;
    right: 16px;
  }
  .paper-totals {
    margin-top: 18px;
  }
}
@media (max-width: 600px) {
  .paper-fields {
    grid-template-columns: 100%;
    gap: 11px;
  }
  .paper-filters {
    gap: 7px;
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .paper-filters > :first-child {
    grid-column: 1/-1;
  }
  .builder .switches {
    width: 100%;
  }
  .builder .switches button {
    flex: 1;
    padding-inline: 4px;
    font-size: 12px;
  }
  .paper-row {
    grid-template-columns: 1fr 1fr 1fr;
    gap: 6px;
    padding-inline: 0;
    font-size: 12px;
  }
  .paper-row b {
    display: block;
  }
  .paper-row b small {
    display: block;
    font-size: 10px;
    font-weight: 400;
  }
  .paper-row b svg,
  .paper-row > :nth-child(2),
  .paper-row > :last-child {
    display: none;
  }
  .paper-row.labels span:first-child {
    padding-left: 5px;
  }
  .paper-row .stepper {
    width: min(26vw, 96px);
    grid-template-columns: 24px 1fr 24px;
  }
  .question-line .ant-select {
    flex-basis: 70%;
  }
  .summary-body {
    padding: 18px;
  }
}
</style>
