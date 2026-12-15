<script setup lang="ts">
import Countdown from "./Countdown.vue";
import Arena from "./Arena.vue";
import AnswerSheet from "./AnswerSheet.vue";
import { ref, computed, onUnmounted } from "vue";
import { use, api, opts, types, levels, type Row } from "./store";
import Question from "./Question.vue";
import { useRouter } from "vue-router";
import { Drawer, message } from "ant-design-vue";
import { streak } from "./rules";
import Books from "./Books.vue";
import QuickIcon from "./QuickIcon.vue";
import {
  ArrowUpRight,
  ArrowRight,
  ChevronDown,
  Check,
  SlidersHorizontal,
  Megaphone,
  RotateCcw,
  Flame,
  ArrowLeft,
} from "lucide-vue-next";
const s = use(),
  f = ref<Row>({ mode: "顺序" }),
  r = ref<any>(),
  val = ref(""),
  busy = ref(false);
const q = computed(() => r.value?.questions[r.value.index]),
  events = computed(() =>
    s.stats.events.filter((e) => e.subject === s.subject),
  );
const instant = computed(
  () => !s.me.manualSubmit && ["单选", "判断"].includes(q.value?.type),
);
const router = useRouter();
const expanded = ref(false),
  subjectsOpen = ref(false);
const scopeKeys = ["", "wrong", "favorite"],
  scopeNames = ["全部题目", "错题本", "收藏夹"];
const current = computed(() => progress.value.find((x) => x.id === s.subject));
const week = computed(() => {
  const today = Math.floor((Date.now() + 28800000) / 86400000);
  const start = today - ((today + 3) % 7);
  const done = new Set(
    s.stats.events.map((e) => Math.floor((e.at + 28800000) / 86400000)),
  );
  return Array.from("一二三四五六日").map((label, i) => ({
    label,
    date: new Date((start + i) * 86400000).getUTCDate(),
    today: start + i === today,
    done: done.has(start + i),
  }));
});
function choose(id) {
  s.subject = id;
  f.value = { mode: "顺序" };
  subjectsOpen.value = false;
}
function quick(index) {
  if (index === 3) {
    router.push("/exam");
    return;
  }
  if (index < 2 && !totalFor(scopeKeys[index + 1])) {
    message.info(index === 0 ? "本科目暂无错题" : "本科目暂无收藏题目");
    return;
  }
  f.value =
    index === 2
      ? { mode: "背题" }
      : { mode: "顺序", list: scopeKeys[index + 1] };

  open();
}
const caption = computed(() =>
  [
    f.value.mode === "背题" ? "背题模式" : f.value.mode + "练习",
    f.value.list ? scopeNames[scopeKeys.indexOf(f.value.list)] : "",
    f.value.chapter ? s.name(f.value.chapter) : "",
    f.value.tag ? s.name(f.value.tag) : "",
    f.value.type,
    f.value.level,
  ]
    .filter(Boolean)
    .join(" · "),
);
const progress = computed(() => {
  const attempted = new Set(s.stats.events.map((e) => e.question));
  return s.subjects.map((x) => {
    const qs = s.bank.questions.filter((q) => q.subject === x.id);
    const done = qs.filter((q) => attempted.has(q.id)).length;
    return {
      ...x,
      done,
      total: qs.length,
      percent: qs.length ? Math.round((done * 100) / qs.length) : 0,
    };
  });
});
const totalFor = (key: string) =>
  s.bank.questions.filter(
    (x) => x.subject === s.subject && (!key || s.bank[key].includes(x.id)),
  ).length;
const mobile = window.matchMedia("(max-width: 760px)");
const compact = ref(mobile.matches);
const sheetOpen = ref(false);
function updateLayout() {
  compact.value = mobile.matches;
  sheetOpen.value = false;
}
mobile.addEventListener("change", updateLayout);
onUnmounted(() => mobile.removeEventListener("change", updateLayout));

let timer: number;
function openSheet() {
  clearTimeout(timer);
  sheetOpen.value = true;
}
const drafts = new Map<string, string>();
let swipe: { x: number; y: number; index: number } | undefined;
function startSwipe(e: TouchEvent) {
  swipe = undefined;
  if (!compact.value || busy.value || sheetOpen.value || e.touches.length !== 1) return;
  const target = e.target as HTMLElement;
  if (target.closest("textarea,input,select,a,[contenteditable],.practice-controls,.practice-heading")) return;
  for (let el: HTMLElement | null = target; el && el !== e.currentTarget; el = el.parentElement) {
    if (el.scrollWidth > el.clientWidth + 1 && /auto|scroll/.test(getComputedStyle(el).overflowX)) return;
  }
  const { clientX: x, clientY: y } = e.touches[0];
  if (x > 20 && x < window.innerWidth - 20) swipe = { x, y, index: r.value.index };
}
function moveSwipe(e: TouchEvent) {
  if (!swipe) return;
  const point = e.touches[0];
  if (e.touches.length !== 1 || Math.abs(point.clientY - swipe.y) > 45) swipe = undefined;
}
function endSwipe(e: TouchEvent) {
  const start = swipe;
  swipe = undefined;
  if (!start || !compact.value || r.value?.index !== start.index || busy.value || sheetOpen.value) return;
  const point = e.changedTouches[0];
  const dx = point.clientX - start.x;
  const dy = point.clientY - start.y;
  if (Math.abs(dx) < 55 || Math.abs(dx) < Math.abs(dy) * 2 || window.getSelection()?.toString()) return;
  if (e.cancelable) e.preventDefault();
  const index = start.index + (dx < 0 ? 1 : -1);
  if (index >= 0 && index < r.value.questions.length) go(index);
}
function set(x) {
  r.value = x;
  val.value = q.value.value ?? drafts.get(q.value.id) ?? "";
  window.scrollTo(0, 0);
}
async function open(restart = false) {
  drafts.clear();
  set(await api("practice", { ...f.value, subject: s.subject, restart }));
}
async function go(index) {
  sheetOpen.value = false;
  clearTimeout(timer);
  if (busy.value || !r.value) return;
  const round = r.value;
  drafts.set(q.value.id, val.value);
  busy.value = true;
  try {
    const next = await api("position", { id: round.id, index });
    if (r.value === round) set(next);
  } finally {
    busy.value = false;
  }
}
async function answer(right?: boolean) {
  if (!r.value || busy.value) return;
  busy.value = true;
  try {
    const round = r.value;
    const result = await api("answer", {
        id: r.value.id,
        index: r.value.index,
        value: val.value,
        right,
      });
    if (r.value !== round) return;
    set(result);
    if (
      s.me.auto &&
      !sheetOpen.value &&
      q.value.right &&
      r.value!.index + 1 < r.value!.questions.length
    )
      timer = window.setTimeout(() => go(r.value!.index + 1), 1200);
  } finally {
    busy.value = false;
  }
}
async function exit() {
  clearTimeout(timer);
  r.value = undefined;
  await s.refresh();
  if (f.value.list && !totalFor(f.value.list)) f.value.list = "";
}
onUnmounted(() => clearTimeout(timer));
</script>
<template>
  <div v-if="!r" class="study-home">
    <div class="study-head">
      <h1>{{ s.me.name }}，今天练什么？</h1>
      <p>
        <Flame :size="15" />连续学习
        {{ streak(s.stats.events.map((x) => x.at)) }} 天<span />累计练习
        {{ s.stats.events.length }} 题
      </p>
    </div>
    <div class="split">
      <div class="stack">
        <Countdown />
        <Arena />
        <section class="focus-panel" v-if="current">
          <Books />
          <button class="subject-name" @click="subjectsOpen = true">
            {{ current.name }} <ChevronDown :size="18" />
          </button>
          <div class="progress-note">
            已练 {{ current.done }} / {{ current.total }} 题
          </div>
          <div class="track">
            <i :style="{ width: current.percent + '%' }" />
          </div>
          <button class="focus-action" @click="open()">
            {{
              f.mode === "背题"
                ? "开始背题"
                : current.done
                  ? "继续练习"
                  : "开始练习"
            }}
            <ArrowRight :size="17" />
          </button>
          <button class="focus-config" @click="expanded = true">
            <span>{{ caption }}</span><b
              ><SlidersHorizontal :size="14" />练习设置</b
            >
          </button>
        </section>
        <div v-else class="focus-panel no-subjects">
          <Books />
          <h2>暂无练习科目</h2>
          <p>请联系管理员为你的专业或班级分配科目</p>
          <button class="focus-action" @click="s.refresh()">
            刷新科目 <RotateCcw :size="15" />
          </button>
        </div>
        <div class="shortcuts">
          <button
            v-for="(label, j) in ['错题本', '收藏夹', '背题模式', '模拟考试']"
            :disabled="!current && j !== 3"
            @click="quick(j)"
          >
            <span><QuickIcon :index="j" /></span>{{ label }}
          </button>
        </div>
        <section v-if="progress.length > 1" class="stack subjects">
          <h3>我的科目</h3>
          <button
            v-for="x in progress"
            class="subject-progress"
            @click="choose(x.id)"
          >
            <span class="row between"
              ><b>{{ x.name }}</b
              ><small
                >{{ x.done }} / {{ x.total }} 题
                <ArrowUpRight :size="14" /></small
            ></span>
            <div class="track"><i :style="{ width: x.percent + '%' }" /></div>
          </button>
        </section>
      </div>
      <div class="stack">
        <section class="card study-activity">
          <div class="row between">
            <h3>本周学习</h3>
            <button class="text-action" @click="router.push('/stats')">
              学习统计<ArrowUpRight :size="14" />
            </button>
          </div>
          <div class="week-strip">
            <div
              v-for="day in week"
              :class="{ today: day.today, done: day.done }"
            >
              <small>{{ day.label }}</small><span
                ><Check v-if="day.done" :size="16" /><template v-else>{{
                  day.date
                }}</template></span
              >
            </div>
          </div>
          <hr />
          <div class="subject-metrics">
            <div>
              <strong>{{ events.length }}</strong>
              <p>练习次数</p>
            </div>
            <div>
              <strong>{{
                events.length
                  ? Math.round(
                      (100 * events.filter((x) => x.right).length) /
                        events.length,
                    ) + "%"
                  : "—"
              }}</strong>
              <p>正确率</p>
            </div>
            <div>
              <strong>{{ totalFor("wrong") }}</strong>
              <p>待复习</p>
            </div>
          </div>
        </section>
        <section v-if="s.news.notices.length" class="card stack">
          <h3><Megaphone />公告</h3>
          <div v-for="n in s.news.notices" class="line">
            <b>{{ n.title }}</b>
            <p>{{ n.text }}</p>
          </div>
        </section>
      </div>
    </div>
    <a-modal
      v-model:open="subjectsOpen"
      title="选择科目"
      :footer="null"
      centered
    >
      <button
        v-for="x in progress"
        class="subject-option row between"
        @click="choose(x.id)"
      >
        {{ x.name }} <Check v-if="s.subject === x.id" :size="16" />
      </button>
    </a-modal>
    <a-modal v-model:open="expanded" title="练习设置" :footer="null" centered>
      <div class="stack scope-form">
        <label>练习模式</label
        ><a-segmented
          block
          v-model:value="f.mode"
          :options="['顺序', '随机', '背题']"
        />
        <small v-if="f.mode === '随机'" class="random-note">
          题目和选项顺序均随机。单选、多选自动打乱，继续本轮时顺序不变。
        </small>
        <label>题目范围</label
        ><a-radio-group
          :value="f.list || ''"
          @change="(e) => (f.list = e.target.value)"
          ><a-radio
            v-for="(key, j) in scopeKeys"
            :disabled="!!key && !totalFor(key)"
            :value="key"
            >{{ scopeNames[j] }} {{ totalFor(key) }}</a-radio
          ></a-radio-group
        >
        <p v-if="f.list && !totalFor(f.list)">
          本科目暂无{{ f.list === "wrong" ? "错题" : "收藏题目" }}
        </p>
        <div class="filters">
          <a-select
            allow-clear
            v-model:value="f.chapter"
            placeholder="全部章节"
            :options="opts(s.cats('chapter'))"
          /><a-select
            allow-clear
            v-model:value="f.tag"
            placeholder="全部知识点"
            :options="opts(s.cats('tag'))"
          /><a-select
            allow-clear
            v-model:value="f.type"
            placeholder="全部题型"
            :options="opts(types)"
          /><a-select
            allow-clear
            v-model:value="f.level"
            placeholder="全部难度"
            :options="opts(levels)"
          />
        </div>
        <div class="row">
          <a-popconfirm
            title="重开本轮练习？"
            @confirm="
              expanded = false;
              open(true);
            "
            ><a-button><RotateCcw :size="15" />重新开始</a-button></a-popconfirm
          ><a-button type="primary" class="grow" @click="expanded = false"
            >完成</a-button
          >
        </div>
      </div></a-modal
    >
  </div>
  <div v-else class="split practice-session"
    @touchstart.passive="startSwipe" @touchmove.passive="moveSwipe"
    @touchcancel="swipe = undefined" @touchend="endSwipe">
    <div class="card stack">
      <div class="row between practice-heading">
        <a-button type="text" aria-label="返回" @click="exit"
          ><ArrowLeft :size="compact ? 20 : 16" /><span v-if="!compact">返回</span></a-button
        ><div style="text-align: center">
          <b :title="s.name(s.subject)">{{ s.name(s.subject) }}<template v-if="!compact || r.mode !== '随机'"> · {{ r.mode }}</template></b>
          <small v-if="!compact && r.mode === '随机'" class="random-note">题目和选项顺序均随机</small>
        </div
        ><span>{{ r.index + 1 }} / {{ r.questions.length }}</span>
      </div>
      <a-progress
        :percent="((r.index + 1) * 100) / r.questions.length"
        :show-info="false"
        :stroke-color="compact ? 'var(--green)' : undefined"
        :trail-color="compact ? 'var(--line)' : undefined"
        :stroke-width="compact ? 3 : 5"
      /><Question
        class="practice-body"
        :key="q.id"
        :q="q"
        v-model="val"
        :back="r.mode === '背题'"
        :submitting="busy"
        :instant="instant"
        @answer="answer"
      >
        <template v-if="compact && r.mode === '随机'" #hint>
          <small class="random-note">题目和选项顺序均随机</small>
        </template>
      </Question>
      <a-button
        v-if="compact && f.list === 'wrong'"
        @click="s.act('removeWrong', { id: q.id })"
        >移出错题本</a-button
      >
      <div class="row between practice-controls">
        <a-button :disabled="!r.index" @click="go(r.index - 1)"
          >上一题</a-button
        >
        <a-button v-if="compact" @click="openSheet">答题卡</a-button>
        <a-button
          v-else-if="f.list === 'wrong'"
          @click="s.act('removeWrong', { id: q.id })"
          >移出错题本</a-button
        >
        <a-button
          v-if="!instant && !q.answer && r.mode !== '背题'"
          type="primary"
          :loading="busy"
          :disabled="!val.trim()"
          @click="answer()"
          >提交</a-button
        >
        <a-button
          v-else
          type="primary"
          :disabled="busy"
          @click="r.index + 1 === r.questions.length ? exit() : go(r.index + 1)"
          >{{
            r.index + 1 === r.questions.length ? "结束练习" : "下一题"
          }}</a-button
        >
      </div>
    </div>
    <component
      :is="compact ? Drawer : 'div'"
      v-bind="
        compact
          ? {
              open: sheetOpen,
              title: '答题卡',
              placement: 'bottom',
              height: '65dvh',
              destroyOnClose: true,
            }
          : { class: 'card stack' }
      "
      @close="sheetOpen = false"
    >
      <h3 v-if="!compact">答题卡</h3>
      <AnswerSheet :questions="r.questions" :current="r.index" @select="go" />
    </component>
  </div>
</template>
