<script setup lang="ts">
import Countdown from "./Countdown.vue";
import Arena from "./Arena.vue";
import AnswerSheet from "./AnswerSheet.vue";
import Rich from "./Rich.vue";
import JudgmentFilter from "./JudgmentFilter.vue";
import { ref, computed, nextTick, onUnmounted, watch } from "vue";
import { use, api, opts, types, levels, type Row } from "./store";
import Question from "./Question.vue";
import { useRouter } from "vue-router";
import { Drawer, message } from "ant-design-vue";
import { announce } from "./achievements";
import { streak, milestones } from "./rules";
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
  f = ref<Row>(savedFilters(s.subject)),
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
function savedFilters(id: string): Row {
  const saved = s.bank.practiceSettings?.[id];
  if (!saved) return { mode: "顺序" };
  const filters = { ...saved };
  delete filters.subject;
  if (filters.list && !s.bank.questions.some(
    item => item.subject === id && s.bank[filters.list]?.includes(item.id),
  )) return { mode: "顺序" };
  return filters;
}
const continuing = computed(() => {
  const saved = s.bank.practiceSettings?.[s.subject];
  return saved && ["mode", "chapter", "tag", "type", "level", "list", "judgmentAnswer"].every(
    key => (saved[key] || "") === (f.value[key] || ""),
  );
});
const overview = ref(false);
const canFilterJudgments = computed(() =>
  f.value.mode === "背题" && (!f.value.type || f.value.type === "判断"),
);
watch(canFilterJudgments, (allowed) => {
  if (!allowed) delete f.value.judgmentAnswer;
});
const hasJudgments = computed(() => {
  if (!canFilterJudgments.value) return false;
  if (f.value.judgmentAnswer) return true;
  return (r.value?.questions ?? s.bank.questions).some(
    (item: Row) => item.subject === s.subject && item.type === "判断",
  );
});
function choose(id) {
  s.subject = id;
  f.value = savedFilters(id);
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
    f.value.judgmentAnswer
      ? "判断题 · " + (f.value.judgmentAnswer === "A" ? "只看正确" : "只看错误")
      : f.value.type,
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
      name: x.name + (x.privateOnly ? " · 仅自己可见" : ""),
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
  cancelSwipe();
  compact.value = mobile.matches;
  sheetOpen.value = false;
}
mobile.addEventListener("change", updateLayout);
onUnmounted(() => mobile.removeEventListener("change", updateLayout));

let timer: number;
function pauseAdvance() {
  clearTimeout(timer);
}
function openSheet() {
  clearTimeout(timer);
  sheetOpen.value = true;
}
const drafts = new Map<string, string>();
const deck = ref<HTMLElement>();
const offset = ref(0);
const neighbor = ref<number>();
const settling = ref(false);
const cards = computed(() => neighbor.value === undefined
  ? [r.value.index]
  : [r.value.index, neighbor.value]);
let swipe: { x: number; y: number; index: number; horizontal: boolean } | undefined;

function cardStyle(index: number) {
  if (!compact.value || (!offset.value && neighbor.value === undefined)) return;
  const side = index - r.value.index;
  return {
    transform: `translate3d(${offset.value + side * deck.value!.clientWidth}px, 0, 0)`,
    top: side ? `${window.scrollY}px` : undefined,
  };
}

function startSwipe(e: TouchEvent) {
  if (swipe) cancelSwipe();
  if (!compact.value || busy.value || settling.value || sheetOpen.value || e.touches.length !== 1) return;
  const target = e.target as HTMLElement;
  if (target.closest("textarea,input,select,a,[contenteditable],.practice-heading,.judgment-filter")) return;
  for (let el: HTMLElement | null = target; el && el !== e.currentTarget; el = el.parentElement) {
    if (el.scrollWidth > el.clientWidth + 1 && /auto|scroll/.test(getComputedStyle(el).overflowX)) return;
  }
  const { clientX: x, clientY: y } = e.touches[0];
  if (x > 20 && x < window.innerWidth - 20)
    swipe = { x, y, index: r.value.index, horizontal: false };
}

function moveSwipe(e: TouchEvent) {
  if (!swipe) return;
  if (e.touches.length !== 1 || busy.value || window.getSelection()?.toString()) return cancelSwipe();
  const dx = e.touches[0].clientX - swipe.x;
  const dy = e.touches[0].clientY - swipe.y;
  if (!swipe.horizontal) {
    if (Math.max(Math.abs(dx), Math.abs(dy)) < 8) return;
    if (Math.abs(dx) < Math.abs(dy) * 1.4) return cancelSwipe();
    swipe.horizontal = true;
    clearTimeout(timer);
  }
  if (e.cancelable) e.preventDefault();
  const index = swipe.index + (dx < 0 ? 1 : -1);
  neighbor.value = r.value.questions[index] ? index : undefined;
  offset.value = neighbor.value === undefined ? dx * 0.2 : dx;
}

function cancelSwipe() {
  swipe = undefined;
  if (!settling.value && (offset.value || neighbor.value !== undefined)) void settle();
}

function endSwipe(e: TouchEvent) {
  if (!swipe?.horizontal) return cancelSwipe();
  if (e.cancelable) e.preventDefault();
  const threshold = Math.min(85, deck.value!.clientWidth * 0.2);
  const commit = r.value.index === swipe.index && Math.abs(offset.value) >= threshold;
  swipe = undefined;
  void settle(commit ? neighbor.value : undefined);
}

async function settle(index?: number) {
  settling.value = true;
  const panel = deck.value!.querySelector<HTMLElement>(".practice-card")!;
  // Flush the drag position before starting the release transition.
  panel.getBoundingClientRect();
  offset.value = index === undefined ? 0 : (r.value.index - index) * deck.value!.clientWidth;
  const motion = nextTick().then(() =>
    Promise.allSettled(panel.getAnimations().map(animation => animation.finished)),
  );
  try {
    if (index === undefined) await motion;
    else await go(index, motion);
  } finally {
    settling.value = false;
    neighbor.value = undefined;
    offset.value = 0;
  }
}
function set(x) {
  r.value = x;
  val.value = q.value.value ?? drafts.get(q.value.id) ?? "";
  window.scrollTo(0, 0);
}
async function open(restart = false, judgmentAnswer = f.value.judgmentAnswer) {
  if (busy.value || settling.value) return;
  const round = r.value;
  const subject = s.subject;
  busy.value = true;
  try {
    const filters = { ...f.value, judgmentAnswer };
    const next = await api("practice", { ...filters, subject, restart });
    if (r.value !== round || s.subject !== subject) return;
    drafts.clear();
    f.value = filters;
    set(next);
  } catch {
    // The API displays the error. Keep the current round when no questions match.
  } finally {
    busy.value = false;
  }
}
async function go(index: number, motion?: Promise<unknown>) {
  sheetOpen.value = false;
  clearTimeout(timer);
  if (busy.value || !r.value || (settling.value && !motion)) return;
  swipe = undefined;
  const round = r.value;
  drafts.set(q.value.id, val.value);
  busy.value = true;
  try {
    const [next] = await Promise.all([api("position", { id: round.id, index }), motion]);
    if (r.value === round) {
      neighbor.value = undefined;
      offset.value = 0;
      set(next);
    }
  } finally {
    busy.value = false;
  }
}
async function answer(right?: boolean) {
  pauseAdvance();
  if (!r.value || busy.value || settling.value) return;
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
    const previous = q.value.right;
    set(result);
    const graded = q.value;
    if (typeof graded.right === "boolean" && previous !== graded.right) {
      const events = s.stats.events;
      const before = milestones(events, 0);
      // Mirror the grade until exit refreshes the server timestamps.
      if (previous === undefined) {
        events.push({ id: graded.eventId, question: graded.id, subject: graded.subject,
          at: Date.now(), right: graded.right });
      } else if (graded.eventId) {
        const original = events.find(e => e.id === graded.eventId);
        if (original) original.right = graded.right;
      }
      announce(before, milestones(events, 0));
    }
    if (
      (["单选", "多选", "判断"].includes(q.value.type) || s.me.auto) &&
      !sheetOpen.value &&
      q.value.right &&
      r.value!.index + 1 < r.value!.questions.length
    )
      timer = window.setTimeout(() => go(r.value!.index + 1), 400);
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
function practiceKey(event: KeyboardEvent) {
  const round = r.value;
  if (!round || compact.value || event.defaultPrevented || event.isComposing ||
      event.ctrlKey || event.metaKey || event.altKey) return;
  if (event.target instanceof HTMLElement &&
      (event.target.isContentEditable || event.target.closest("input, textarea, select, [role=textbox]"))) return;
  if (document.querySelector(".ant-modal-wrap:not([style*='display: none']), .ant-drawer-open")) return;

  const tab = event.key === "Tab";
  if (!tab && (event.shiftKey || !/^[1-4]$/.test(event.key))) return;
  event.preventDefault();
  if (event.repeat || busy.value || settling.value) return;
  if (tab) {
    const index = round.index + (event.shiftKey ? -1 : 1);
    if (index >= 0 && index < round.questions.length) go(index);
    return;
  }
  // Use display order even when the options are shuffled.
  const options = deck.value?.querySelectorAll<HTMLButtonElement>(".practice-card:not(.preview) .pick");
  options?.[Number(event.key) - 1]?.click();
}
window.addEventListener("keydown", practiceKey);
onUnmounted(() => {
  window.removeEventListener("keydown", practiceKey);
  clearTimeout(timer);
});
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
              continuing ? "继续练习" : f.mode === "背题" ? "开始背题" : "开始练习"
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
          <p>可以自己上传 Excel 题库，也可以联系管理员分配科目</p>
          <button class="focus-action" @click="router.push('/upload')">添加题库</button>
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
          题目和选项顺序均随机。单选、多选只打乱内容，字母按 A、B、C 依次排列，继续本轮时顺序不变。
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
        <JudgmentFilter
          v-if="hasJudgments"
          :value="f.judgmentAnswer"
          @change="f.judgmentAnswer = $event"
        />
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
  <div v-else ref="deck" class="split practice-session" :class="{ settling }"
    @touchstart.passive="startSwipe" @touchmove="moveSwipe"
    @touchcancel="cancelSwipe" @touchend="endSwipe">
    <div
      v-for="index in cards"
      :key="r.questions[index].id"
      class="card stack practice-card"
      :class="{ preview: index !== r.index }"
      :style="cardStyle(index)"
      :inert="index !== r.index || settling"
    >
      <div class="row between practice-heading">
        <a-button type="text" aria-label="返回" @click="exit"
          ><ArrowLeft :size="compact ? 20 : 16" /><span v-if="!compact">返回</span></a-button
        ><div style="text-align: center">
          <b :title="s.name(s.subject)">{{ s.name(s.subject) }}<template v-if="!compact || r.mode !== '随机'"> · {{ r.mode }}</template></b>
          <small v-if="!compact && r.mode === '随机'" class="random-note">题目和选项顺序均随机</small>
        </div
        ><span>{{ index + 1 }} / {{ r.questions.length }}</span>
      </div>
      <a-progress
        :percent="((index + 1) * 100) / r.questions.length"
        :show-info="false"
        :stroke-color="compact ? 'var(--green)' : undefined"
        :trail-color="compact ? 'var(--line)' : undefined"
        :stroke-width="compact ? 3 : 5"
      />
      <JudgmentFilter
        v-if="hasJudgments"
        :value="f.judgmentAnswer"
        :disabled="busy || settling"
        @change="open(false, $event)"
      >
        <a-button size="small" :disabled="busy || settling" @click="overview = true">题目列表</a-button>
      </JudgmentFilter>
      <Question
        practice
        class="practice-body"
        :q="r.questions[index]"
        :model-value="index === r.index ? val : (r.questions[index].value ?? drafts.get(r.questions[index].id) ?? '')"
        @update:model-value="val = $event"
        :back="r.mode === '背题'"
        :submitting="busy"
        :instant="instant"
        @answer="answer"
        @inspect="pauseAdvance"
      >
        <template v-if="f.list === 'wrong'" #notice>
          <small>同一道题连续答对 3 次后自动移出错题本，答错会重新计数。</small>
        </template>
        <template v-if="compact && r.mode === '随机'" #hint>
          <small class="random-note">题目和选项顺序均随机</small>
        </template>
      </Question>
      <a-button
        v-if="compact && f.list === 'wrong'"
        @click="s.act('removeWrong', { id: q.id })"
        >移出错题本</a-button
      >
      <Teleport v-if="index === r.index" to=".shell" :disabled="!compact">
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
          @click="index + 1 === r.questions.length ? exit() : go(index + 1)"
          >{{
            index + 1 === r.questions.length ? "结束练习" : "下一题"
          }}</a-button
        >
      </div>
      </Teleport>
    </div>
    <a-modal v-model:open="overview" :footer="null" width="840px" destroy-on-close
      :title="(f.judgmentAnswer === 'B' ? '只看错误' : f.judgmentAnswer === 'A' ? '只看正确' : '全部题目') + ' · ' + r.questions.length + ' 道'">
      <div class="study-overview">
        <button v-for="(item, i) in r.questions" :key="item.id" type="button"
          @click="overview = false; go(i)">
          <small>{{ i + 1 }}</small>
          <span><Rich :text="item.title" />
            <img v-if="item.image" :src="item.image" loading="lazy" alt="题图" />
          </span>
          <strong v-if="!f.judgmentAnswer && item.type === '判断'">{{ item.answer === 'A' ? '正确' : '错误' }}</strong>
        </button>
      </div>
    </a-modal>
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

<style scoped>
.study-overview {
  max-height: 65dvh;
  overflow: auto;
  overscroll-behavior: contain;
}
.study-overview button {
  display: flex;
  gap: 12px;
  width: 100%;
  padding: 12px 4px;
  background: transparent;
  border: none;
  border-bottom: 1px solid var(--line);
  color: inherit;
  font-size: 16px;
  line-height: 1.65;
  text-align: left;
  cursor: pointer;
  overflow-wrap: anywhere;
}
.study-overview button:hover { background: #8881; }
.study-overview small { min-width: 2em; opacity: .65; }
.study-overview span { flex: 1; min-width: 0; }
.study-overview img { display: block; max-width: 100%; }
</style>
