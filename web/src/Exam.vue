<script setup lang="ts">
import { computed, ref, onUnmounted, watch } from "vue";
import { use, api, when, types, opts, type Row } from "./store";
import { rank } from "./rules";
import Question from "./Question.vue";
import Filter from "./Filter.vue";
import { Modal } from "ant-design-vue";
const s = use(),
  admin = s.me.admin;
const fresh = () => ({
  minutes: 60,
  counts: {},
  limit: 1,
  questions: [],
  open: Date.now(),
  close: Date.now() + 86400000,
});
const form = ref<Row>(fresh()),
  a = ref<Row>(),
  i = ref(0),
  values = ref<string[]>([]),
  scores = ref<any[]>([]),
  remain = ref(0),
  status = ref(""),
  add = ref(""),
  filter = ref(""),
  saving = ref(false);
const live = computed(() => a.value?.state === "考试中"),
  q = computed(() => a.value?.questions[i.value]);
const canScore = computed(
  () => a.value?.state === (admin ? "待阅卷" : "待自评"),
);
const pool = computed(() =>
  s.bank.questions.filter((x) => x.subject === s.subject),
);
const ranking = computed(() => {
  const top = new Map();
  for (const x of s.attempts.filter(
    (x) => x.paper === filter.value && x.state === "已发布",
  ))
    if (!top.has(x.owner) || x.total > top.get(x.owner).total)
      top.set(x.owner, x);
  return rank([...top.values()], "total");
});
const results = computed(() =>
  s.attempts.filter((x) => x.paper === filter.value && x.results),
);
const local = (t) =>
  new Date(t - new Date(t).getTimezoneOffset() * 60000)
    .toISOString()
    .slice(0, 16);
let clock: number,
  offset = 0,
  queue = Promise.resolve();
function load(data) {
  clearInterval(clock);
  a.value = data;
  i.value = 0;
  values.value = data.questions.map((q) => q.value || "");
  scores.value = data.questions.map((q) => q.score ?? null);
  if (live.value) {
    offset = Date.now() - data.now;
    const tick = () => {
      remain.value = Math.max(
        0,
        Math.ceil((data.end - Date.now() + offset) / 1000),
      );
      if (!remain.value && !saving.value) void submit();
    };
    clock = window.setInterval(tick, 1000);
    tick();
  }
  window.scrollTo(0, 0);
}
async function open(action, p) {
  load(await api(action, p));
}
watch(
  () => values.value[i.value],
  (v, old) => {
    if (!live.value || v === undefined || !a.value) return;
    const payload = { id: a.value.id, values: [...values.value] };
    status.value = "保存中";
    queue = queue
      .then(async () => {
        if (!live.value || a.value?.id !== payload.id) return;
        const result = await api("save", payload);
        status.value = "已保存";
        if (result.state !== "考试中") load(result);
      })
      .catch(() => {
        status.value = "未同步，请重试";
      });
  },
);
async function submit() {
  saving.value = true;
  try {
    await queue;
    await open("submit", { id: a.value!.id, values: values.value });
  } finally {
    saving.value = false;
  }
}
function confirm() {
  Modal.confirm({
    title: "确认交卷？",
    content:
      "还有 " +
      values.value.filter((x) => !x.trim()).length +
      " 题未答，交卷后不能修改。",
    okText: "交卷",
    cancelText: "继续作答",
    onOk: submit,
  });
}
async function leave() {
  await queue;
  a.value = undefined;
  clearInterval(clock);
  await s.refresh();
}
async function paper(published) {
  await s.act("paper", { ...form.value, subject: s.subject, published });
  form.value = fresh();
}
async function score(publish) {
  await open("score", { id: a.value!.id, scores: scores.value, publish });
  await s.refresh();
}
function edit(p) {
  s.subject = p.subject;
  form.value = JSON.parse(JSON.stringify(p));
  window.scrollTo(0, 0);
}
onUnmounted(() => clearInterval(clock));
</script>
<template>
  <div v-if="!a" class="stack">
    <h1>{{ admin ? "试卷与阅卷" : "模拟考试" }}</h1>
    <div class="card stack">
      <h2>{{ admin ? "创建试卷" : "自主组卷" }}</h2>
      <Filter :f="form" exam />
      <div class="metrics">
        <label v-for="type in types"
          >{{ type }}<br /><a-input-number
            v-model:value="form.counts[type]"
            :min="0"
            :precision="0"
            placeholder="0" /></label
        ><label
          >时长 / 分<br /><a-input-number v-model:value="form.minutes" :min="1"
        /></label>
      </div>
      <a-button
        v-if="!admin"
        type="primary"
        @click="open('mock', { ...form, subject: s.subject })"
        >开始模拟考试</a-button
      >
      <template v-else
        ><a-input v-model:value="form.title" placeholder="试卷名称" />
        <div class="row">
          <label v-for="key in ['open', 'close']"
            >{{ key === "open" ? "开放" : "截止" }}
            <input
              type="datetime-local"
              :value="local(form[key])"
              @change="
                form[key] = Date.parse(
                  ($event.target as HTMLInputElement).value,
                )
              " /></label
          ><label
            >次数 <a-input-number v-model:value="form.limit" :min="1"
          /></label>
        </div>
        <div class="row">
          <a-button
            @click="
              async () =>
                (form.questions = (
                  await api('draw', { ...form, subject: s.subject })
                ).items)
            "
            >随机抽题</a-button
          ><a-select
            show-search
            option-filter-prop="label"
            :options="opts(pool)"
            v-model:value="add"
          /><a-button
            :disabled="!add"
            @click="form.questions.push({ id: add, points: 1 })"
            >手动添加</a-button
          >
        </div>
        <div v-for="(item, k) in form.questions" class="row">
          {{ Number(k) + 1
          }}<a-select
            v-model:value="item.id"
            :options="opts(pool)"
          /><a-input-number v-model:value="item.points" :min="1" />分<a-button
            danger
            @click="form.questions.splice(k, 1)"
            >移除</a-button
          >
        </div>
        <div class="row">
          总分 {{ form.questions.reduce((n, x) => n + x.points, 0)
          }}<a-button @click="paper(false)">保存草稿</a-button
          ><a-button type="primary" @click="paper(true)">发布考试</a-button>
        </div></template
      >
    </div>
    <div class="card">
      <h2>考试列表</h2>
      <a-empty v-if="!s.papers.length" description="暂无考试" />
      <div v-for="p in s.papers" class="line row between">
        <div>
          <b>{{ p.title }} · {{ p.max }} 分</b>
          <p>
            {{ when(p.open) }} — {{ when(p.close) }} · {{ p.minutes }} 分钟 · 限
            {{ p.limit }} 次
          </p>
        </div>
        <a-button v-if="!admin" @click="open('start', { id: p.id })"
          >参加考试</a-button
        ><a-button v-else-if="!p.published" @click="edit(p)">继续编辑</a-button
        ><a-button v-else @click="filter = filter === p.id ? '' : p.id"
          >成绩分析</a-button
        >
      </div>
      <div v-if="filter" class="stack">
        <h3>最高分排名</h3>
        <span v-for="r in ranking"
          >{{ r.rank }} · {{ r.name }} {{ r.total }} 分</span
        >
        <div class="row">
          <span v-for="(_, j) in results[0]?.results" class="pill"
            >第 {{ Number(j) + 1 }} 题
            {{
              Math.round(
                (100 * results.filter((x) => x.results[j]).length) /
                  results.length,
              )
            }}%</span
          >
        </div>
      </div>
    </div>
    <div class="card">
      <div class="row between">
        <h2>{{ admin ? "考生答卷" : "考试记录" }}</h2>
        <a-button @click="s.refresh()">刷新</a-button>
      </div>
      <div
        v-for="x in s.attempts.filter((x) => !filter || x.paper === filter)"
        class="line row between"
      >
        <div>
          {{ x.title }} · {{ x.name }}
          <p>
            {{ when(x.submitted || x.end) }} · {{ x.state }}
            {{ x.total ?? "—" }} / {{ x.max }}
          </p>
        </div>
        <a-button @click="open('attempt', { id: x.id })">{{
          x.state === "考试中" ? "继续考试" : "查看答卷"
        }}</a-button>
      </div>
    </div>
  </div>
  <div v-else class="split">
    <div class="card stack">
      <div class="row between">
        <a-button type="text" @click="leave">← 返回</a-button
        ><b>{{ a.title }}</b
        ><span class="pill">{{ a.state }}</span>
      </div>
      <div v-if="live" class="row between">
        <b>剩余 {{ Math.floor(remain / 60) }} 分 {{ remain % 60 }} 秒</b
        ><small>{{ status }}</small
        ><a-button
          v-if="status.includes('重试')"
          @click="open('save', { id: a.id, values })"
          >重试</a-button
        >
      </div>
      <h3 v-else>{{ a.name }} · {{ a.total ?? "—" }} / {{ a.max }} 分</h3>
      <Question
        :key="q.id + '-' + a.state"
        :q="q"
        :live="live"
        :review="!live"
        v-model="values[i]"
      />
      <div
        v-if="canScore && ['简答', '填空'].includes(q.type) && q.value"
        class="row"
      >
        评分
        <a-input-number
          v-if="admin"
          v-model:value="scores[i]"
          :min="0"
          :max="q.points"
          :precision="0"
        />
        <a-radio-group v-else v-model:value="scores[i]"
          ><a-radio :value="0">错误</a-radio
          ><a-radio :value="q.points">正确</a-radio></a-radio-group
        >
      </div>
      <div class="row between">
        <a-button :disabled="!i" @click="i--">上一题</a-button>{{ i + 1 }} /
        {{ a.questions.length
        }}<a-button :disabled="i === a.questions.length - 1" @click="i++"
          >下一题</a-button
        >
      </div>
    </div>
    <div class="card stack">
      <h3>答题卡</h3>
      <div class="row">
        <a-button
          v-for="(_, j) in values"
          :type="j === i ? 'primary' : 'default'"
          @click="i = j"
          >{{ j + 1 }}{{ values[j] ? "✓" : "" }}</a-button
        >
      </div>
      <a-button v-if="live" type="primary" @click="confirm" :loading="saving"
        >交卷</a-button
      >
      <template v-if="canScore"
        ><a-button v-if="admin" @click="score(false)">暂存评分</a-button
        ><a-button type="primary" @click="score(true)">{{
          admin ? "发布成绩" : "完成自评"
        }}</a-button></template
      >
    </div>
  </div>
</template>
