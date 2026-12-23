<script setup lang="ts">
import { computed, ref, onMounted, onUnmounted } from "vue";
import {
  Swords,
  Trophy,
  Sprout,
  BookOpenCheck,
  Crown,
  Target,
  Flame,
  Library,
  Flag,
  LockKeyhole,
  Check,
} from "lucide-vue-next";
import { message } from "ant-design-vue";
import { use, api, type Row } from "./store";
import { choice, milestones } from "./rules";
import { announce } from "./achievements";
import Race from "./Race.vue";
import PkSettings from "./PkSettings.vue";
import PkReview from "./PkReview.vue";
import Rich from "./Rich.vue";
const types = ref(["单选", "多选", "判断"]);
const count = ref<number | null>(10);
const s = use(),
  mode = ref("实时竞速"),
  live = computed(() => mode.value === "实时竞速"),
  inRoom = ref(false),
  raceKey = ref(0),
  history = computed(() =>
    games.value.filter((g) => g.id.startsWith("live-") === live.value),
  ),
  open = ref(false),
  tab = ref("好友 PK"),
  code = ref(""),
  subject = ref(""),
  games = ref<Row[]>([]),
  game = ref<Row>(),
  submitted = ref<Row>(),
  answers = ref<string[]>([]),
  index = ref(0),
  busy = ref(false),
  now = ref(Date.now());
const timer = setInterval(() => (now.value = Date.now()), 1000);
onUnmounted(() => clearInterval(timer));
const q = computed(() => game.value?.questions[index.value]);
const badges = computed(() =>
  milestones(
    s.stats.events,
    games.value.filter((g) => g.result === "胜").length,
  ),
);
const icons = [
  Sprout,
  BookOpenCheck,
  Crown,
  Target,
  Flame,
  Library,
  BookOpenCheck, Library, Target, Flame, Check, Flame,
  Sprout, Crown, Library, Target, BookOpenCheck, Swords,
  Flag, Swords,
];
const wall = computed(() => !game.value && tab.value === "成就");
const unlocked = computed(
  () => badges.value.filter((b) => b.n >= b.goal).length,
);
const letter = (i: number) => String.fromCharCode(65 + i);
function updateGames(items: Row[]) {
  games.value = items;
  const key = "passup.pkWins." + s.me.id;
  const previous = localStorage.getItem(key);
  const wins = items.filter(g => g.result === "胜").length;
  localStorage.setItem(key, String(wins));
  if (previous !== null && wins > Number(previous))
    announce(milestones([], Number(previous)), milestones([], wins));
}
onMounted(() => {
  if (!s.me.admin) refresh().catch(() => {});
});
let request = 0;
async function refresh() {
  const current = ++request;
  const { items } = await api("arena");
  if (current === request) updateGames(items);
}
async function show(name: string) {
  mode.value = "实时竞速";
  inRoom.value = false;
  tab.value = name;
  subject.value = s.subject;
  open.value = true;
  await refresh();
}
async function play(id?: string) {
  busy.value = true;
  try {
    const r = id
      ? await api("joinPK", { id })
      : await api("challenge", { subject: subject.value, types: types.value, count: count.value });
    answers.value = r.questions.map(() => "");
    index.value = 0;
    now.value = Date.now();
    submitted.value = undefined;
    game.value = r;
  } finally {
    busy.value = false;
  }
}
async function submit() {
  busy.value = true;
  try {
    const r = await api("finishPK", {
      id: game.value!.id,
      answers: answers.value,
    });
    if (r.mistakes) s.addPkMistakes(r.mistakes);
    submitted.value = r;
    game.value = undefined;
    code.value = "";
    request++;
    updateGames([r, ...games.value.filter((g) => g.id !== r.id)]);
    message.success(r.host ? "已交卷，请分享挑战码" : "已交卷，查看战绩");
  } finally {
    busy.value = false;
  }
}
async function copy(id: string) {
  try {
    await navigator.clipboard.writeText(id);
    message.success("挑战码已复制");
  } catch {
    message.info("请长按挑战码复制");
  }
}
</script>
<template>
  <div class="arena">
    <a-button @click="show('好友 PK')"><Swords :size="17" />好友 PK</a-button>
    <a-button @click="show('成就')"><Trophy :size="17" />我的成就</a-button>
  </div>
  <a-modal
    v-model:open="open"
    :footer="null"
    :width="wall ? 710 : 520"
    :centered="wall || inRoom"
    :wrap-class-name="wall ? 'medal-wall' : ''"
    :mask-closable="false"
    :title="game ? game.title + ' · 好友 PK' : wall ? '我的成就' : tab"
  >
    <div v-if="game" class="stack">
      <div class="row between">
        <b>{{ index + 1 }} / {{ game.count }} · {{ q.type }}</b
        ><span
          >已用
          {{ Math.max(0, Math.floor((now - game.start) / 1000)) }} 秒</span
        >
      </div>
      <Rich :text="q.title" /><img
        v-if="q.image"
        :src="q.image"
        style="max-width: 100%"
      />
      <button
        v-for="(opt, i) in q.options"
        :key="i"
        class="pick"
        :aria-pressed="answers[index].includes(letter(Number(i)))"
        @click="
          answers[index] = choice(
            answers[index],
            letter(Number(i)),
            q.type === '多选',
          )
        "
      >
        <b>{{ letter(Number(i)) }}</b><Rich :text="opt" />
      </button>
      <div class="row between">
        <a-button :disabled="!index" @click="index--">上一题</a-button>
        <a-button
          v-if="index + 1 < game.count"
          type="primary"
          :disabled="!answers[index]"
          @click="index++"
          >下一题</a-button
        >
        <a-button
          v-else
          type="primary"
          :disabled="answers.includes('')"
          :loading="busy"
          @click="submit"
          >交卷</a-button
        >
      </div>
      <small>离开后继续计时，刷新页面会清空本场已选答案。</small>
    </div>
    <section v-else-if="wall" class="collection" :class="{ night: s.me.dark }">
      <div class="summary">
        <Trophy :size="25" />
        <b>已解锁 {{ unlocked }} / {{ badges.length }} 枚勋章</b>
        <div class="segments" aria-hidden="true">
          <i
            v-for="n in badges.length"
            :key="n"
            :class="{ lit: n <= unlocked }"
          />
        </div>
      </div>
      <div class="shelf">
        <article
          v-for="(b, i) in badges"
          :key="b.title"
          :class="{ earned: b.n >= b.goal }"
        >
          <div class="crest">
            <component :is="icons[i]" :size="26" :stroke-width="2.2" />
            <span
              ><component
                :is="b.n >= b.goal ? Check : LockKeyhole"
                :size="11"
                :stroke-width="2.6"
            /></span>
          </div>
          <b>{{ b.title }}</b>
          <small>{{ b.rule }}</small>
          <strong>{{ b.n >= b.goal ? "已解锁" : b.n + " / " + b.goal }}</strong>
        </article>
      </div>
    </section>
    <div v-else class="stack">
      <a-segmented
        v-show="!inRoom"
        block
        size="large"
        v-model:value="mode"
        :options="['实时竞速', '异步挑战']"
        :disabled="busy"
      />
      <Race
        v-if="live && open"
        :key="'race-' + raceKey"
        @finished="refresh"
        @active="inRoom = $event"
        @back="
          raceKey++;
          inRoom = false;
          refresh();
        "
      />
      <template v-else-if="!live">
        <template v-if="submitted">
          <div class="row between">
            <b>{{ submitted.title }} · {{ submitted.score }} / {{ submitted.count }} · {{ submitted.result || "已交卷" }}</b>
            <a-button type="link" @click="submitted = undefined">收起</a-button>
          </div>
          <div v-if="submitted.host">
            挑战码 <code>{{ submitted.id }}</code>
            <a-button type="link" @click="copy(submitted.id)">复制</a-button>
          </div>
          <PkReview v-if="submitted.mistakes" :mistakes="submitted.mistakes" :answered="submitted.count" />
        </template>
        <p>
          各自选时间答题。交卷后分享挑战码，答对多者胜，同分比用时。
        </p>
        <a-select v-model:value="subject" :options="s.subjectOptions" />
        <PkSettings v-model:types="types" v-model:count="count" />
        <a-button
          type="primary"
          :disabled="!subject || !types.length || !count"
          :loading="busy"
          @click="play()"
          >发起挑战并开始答题</a-button
        >
        <div class="join-code">
          <a-input
            v-model:value="code"
            placeholder="输入 8 位挑战码"
            :maxlength="8"
          /><a-button
            :disabled="code.trim().length !== 8 || busy"
            @click="play(code.trim())"
            >加入挑战</a-button
          >
        </div>
      </template>
      <template v-if="!inRoom">
        <div class="row between">
          <b>{{ live ? "实时战绩" : "异步战绩" }}</b><a-button
            type="link"
            @click="refresh"
            >刷新</a-button
          >
        </div>
        <a-empty v-if="!history.length" description="还没有挑战记录" />
        <div v-for="g in history" :key="g.id" class="match">
          <b
            >{{ g.title }} ·
            {{ g.result || (g.done ? "等待好友" : "进行中") }}</b
          >
          <div v-if="g.done">
            我　{{ g.score }} / {{ g.count }} ·
            {{ (g.ms / 1000).toFixed(3) }} 秒
          </div>
          <div v-if="g.result">
            {{ g.opponent }}　{{ g.otherScore }} / {{ g.count }} ·
            {{ (g.otherMs / 1000).toFixed(3) }} 秒
          </div>
          <div v-else-if="g.done">
            挑战码 <code>{{ g.id }}</code><a-button
              type="link"
              @click="copy(g.id)"
              >复制</a-button
            >
          </div>
          <a-button v-else :disabled="busy" @click="play(g.id)"
            >继续答题</a-button
          >
        </div>
      </template>
    </div>
  </a-modal>
</template>
<style scoped>
.join-code,
:deep(.race .join-code) {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 8px;
}

.arena {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.arena button,
.pick {
  display: flex;
  align-items: center;
  gap: 9px;
  border-radius: 14px;
  background: var(--card);
  color: var(--ink);
  border: 1px solid var(--line);
  padding: 12px;
  height: auto;
}
.arena button {
  justify-content: center;
  font-weight: 600;
}
.arena button:first-child svg,
.pick[aria-pressed="true"] {
  color: var(--green);
}
.arena button:last-child svg {
  color: #e79528;
}
.pick {
  text-align: left;
  overflow-wrap: anywhere;
  cursor: pointer;
}
.pick[aria-pressed="true"] {
  border-color: var(--green);
  background: var(--soft);
}
.match {
  border-top: 1px solid var(--line);
  padding-top: 10px;
}
</style>

<style>
.medal-wall .ant-modal-content {
  border-radius: 22px;
  padding: 22px;
}
.medal-wall .ant-modal-title {
  font-size: 20px;
  font-weight: 750;
}
.medal-wall .ant-modal-close {
  top: 18px;
  right: 18px;
}
@media (max-width: 600px) {
  .medal-wall .ant-modal-content {
    padding: 16px;
  }
  .medal-wall .ant-modal-close {
    top: 12px;
    right: 12px;
  }
}
</style>
<style scoped>
.collection {
  --muted: #60756e;
  --tile: #f7f9f8;
  --rim: #e6ede9;
  --tint: #e3f5ec;
  --accent: #116349;
  --gold: #924d07;
  --shine: #fff6df;
  margin-top: 16px;
}
.night {
  --muted: #b5b5b5;
  --tile: #1c1c1c;
  --rim: #383838;
  --tint: #292929;
  --accent: #e6e6e6;
  --gold: #ffda83;
  --shine: #413522;
}
.summary,
.segments,
.crest,
.crest span {
  display: flex;
  align-items: center;
  justify-content: center;
}
.summary {
  background: var(--tint);
  color: var(--accent);
  padding: 15px;
  gap: 10px;
  border-radius: 14px;
}
.segments {
  margin-left: auto;
  gap: 4px;
  width: 34%;
}
.segments i {
  height: 7px;
  border-radius: 6px;
  background: currentColor;
  opacity: 0.16;
  flex: 1;
}
.segments .lit {
  opacity: 1;
}
.shelf {
  margin-top: 14px;
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  max-height: calc(100dvh - 200px);
  overflow: auto;
}
article {
  display: grid;
  justify-items: center;
  align-content: center;
  padding: 18px 2px 14px;
  gap: 3px;
  border: 1px solid var(--rim);
  background: var(--tile);
  border-radius: 16px;
}
.crest {
  position: relative;
  margin-bottom: 9px;
  width: 54px;
  height: 54px;
  border-radius: 50%;
  background: linear-gradient(145deg, #f9fffd, #cadcd6);
  border: 2px solid #bbcec6;
  box-shadow:
    inset 0 0 0 3px #eef6f3,
    0 3px 0 #bacdc6;
  color: #526f64;
}
.crest span {
  position: absolute;
  bottom: -2px;
  right: -5px;
  border-radius: 50%;
  width: 21px;
  height: 21px;
  border: 2px solid var(--tile);
  background: #60796f;
  color: white;
}
article b {
  font-size: 15px;
}
article small,
article strong {
  color: var(--muted);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}
article strong {
  margin-top: 3px;
}
.earned {
  background: var(--shine);
  border-color: #e4ba65;
}
.earned .crest {
  background: linear-gradient(145deg, #fff4c0, #ffbf3a);
  color: #925008;
  border-color: #edac30;
  box-shadow:
    inset 0 0 0 3px #fff2b0,
    0 3px 0 #d88b21;
}
.earned .crest span {
  background: #12815b;
  border-color: var(--shine);
}
.earned strong {
  color: var(--gold);
}
@media (max-width: 600px) {
  .shelf {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 8px;
    max-height: calc(100dvh - 166px);
  }
  article {
    padding: 10px 1px;
    gap: 1px;
  }
  .crest {
    width: 40px;
    height: 40px;
    margin-bottom: 5px;
  }
  .crest > svg {
    width: 21px;
  }
  .summary {
    padding: 10px;
    gap: 6px;
    font-size: 13px;
  }
  .segments {
    width: 28%;
    gap: 2px;
  }
}
</style>
