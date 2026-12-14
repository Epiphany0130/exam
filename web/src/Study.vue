<script setup lang="ts">
import { ref, computed, onUnmounted } from "vue";
import { use, api, type Row } from "./store";
import Question from "./Question.vue";
import Filter from "./Filter.vue";
import { streak } from "./rules";
import { ArrowUpRight } from "lucide-vue-next";
const s = use(),
  f = ref<Row>({ mode: "顺序" }),
  r = ref<any>(),
  val = ref(""),
  busy = ref(false);
const q = computed(() => r.value?.questions[r.value.index]),
  events = computed(() =>
    s.stats.events.filter((e) => e.subject === s.subject),
  );
let timer: number;
function set(x) {
  r.value = x;
  val.value = q.value.value || "";
  window.scrollTo(0, 0);
}
async function open(restart = false) {
  set(await api("practice", { ...f.value, subject: s.subject, restart }));
}
async function go(index) {
  clearTimeout(timer);
  if (!busy.value && r.value)
    set(await api("position", { id: r.value.id, index }));
}
async function answer(right?: boolean) {
  if (!r.value || busy.value) return;
  busy.value = true;
  try {
    set(
      await api("answer", {
        id: r.value.id,
        index: r.value.index,
        value: val.value,
        right,
      }),
    );
    if (
      s.me.auto &&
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
}
onUnmounted(() => clearTimeout(timer));
</script>
<template>
  <div v-if="!r" class="stack">
    <div class="hero">
      <div>
        <h1>{{ s.me.name }}，今天练什么？</h1>
        <p>
          已连续学习 {{ streak(s.stats.events.map((x) => x.at)) }} 天 · 共完成
          {{ s.stats.events.length }} 道练习
        </p>
      </div>
      <a-button type="primary" size="large" @click="$router.push('/exam')"
        >模拟考试 ↗</a-button
      >
    </div>
    <div class="split">
      <div class="stack">
        <div class="card stack">
          <div class="row between">
            <h2>分科练习</h2>
            <span class="pill"
              >{{
                s.bank.questions.filter((x) => x.subject === s.subject).length
              }}
              题</span
            >
          </div>
          <template v-if="s.subject"
            ><Filter :f="f" />
            <a-segmented
              block
              v-model:value="f.mode"
              :options="['顺序', '随机', '背题']"
            />
            <div class="row">
              <a-button
                v-for="[key, name] in [
                  ['', '全部'],
                  ['wrong', '错题本'],
                  ['favorite', '收藏夹'],
                ]"
                :type="(f.list || '') === key ? 'primary' : 'default'"
                @click="f.list = key"
                >{{ name }}
                {{
                  key
                    ? s.bank[key].filter((id) =>
                        s.bank.questions.some(
                          (x) => x.id === id && x.subject === s.subject,
                        ),
                      ).length
                    : ""
                }}</a-button
              >
            </div>
            <div class="row">
              <a-button class="grow" type="primary" @click="open()"
                >开始 / 继续练习</a-button
              ><a-popconfirm title="重开本轮练习？" @confirm="open(true)"
                ><a-button>重新开始</a-button></a-popconfirm
              >
            </div> </template
          ><a-empty v-else description="等待管理员添加科目" />
        </div>
        <div class="grid">
          <button
            class="card row between"
            v-for="x in s.subjects"
            @click="
              s.subject = x.id;
              f = { mode: '顺序' };
            "
          >
            <h3>{{ x.name }}</h3>
            <ArrowUpRight /><a-progress
              :percent="
                Math.round(
                  (100 *
                    new Set(
                      s.stats.events
                        .filter(
                          (e) =>
                            e.subject === x.id &&
                            s.bank.questions.some((q) => q.id === e.question),
                        )
                        .map((e) => e.question),
                    ).size) /
                    Math.max(
                      1,
                      s.bank.questions.filter((q) => q.subject === x.id).length,
                    ),
                )
              "
            />
          </button>
        </div>
      </div>
      <div class="stack">
        <div class="card stack">
          <h3>本科概览</h3>
          <div class="row between">
            <div>
              <p>练习次数</p>
              <div class="metric">{{ events.length }}</div>
            </div>
            <div>
              <p>正确率</p>
              <div class="metric">
                {{
                  events.length
                    ? Math.round(
                        (100 * events.filter((x) => x.right).length) /
                          events.length,
                      ) + "%"
                    : "—"
                }}
              </div>
            </div>
          </div>
          <div class="card">
            <h3>公告</h3>
            <p v-if="!s.news.notices.length">暂无新公告</p>
            <div class="line" v-for="n in s.news.notices">
              <b>{{ n.title }}</b>
              <p>{{ n.text }}</p>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
  <div v-else class="split">
    <div class="card stack">
      <div class="row between">
        <a-button type="text" @click="exit">← 返回</a-button
        ><b>{{ s.name(s.subject) }} · {{ r.mode }}</b
        >{{ r.index + 1 }} / {{ r.questions.length }}
      </div>
      <Question
        :key="q.id"
        :q="q"
        v-model="val"
        :back="r.mode === '背题'"
        @answer="answer"
      />
      <div class="row between">
        <a-button :disabled="!r.index" @click="go(r.index - 1)">上一题</a-button
        ><a-button
          v-if="f.list === 'wrong'"
          @click="s.act('removeWrong', { id: q.id })"
          >移出错题本</a-button
        ><a-button
          type="primary"
          @click="r.index + 1 === r.questions.length ? exit() : go(r.index + 1)"
          >{{
            r.index + 1 === r.questions.length ? "结束练习" : "下一题"
          }}</a-button
        >
      </div>
    </div>
    <div class="card stack">
      <h3>答题卡</h3>
      <div class="row">
        <a-button
          v-for="(item, i) in r.questions"
          :type="i === r.index ? 'primary' : 'default'"
          :danger="item.right === false"
          @click="go(i)"
          >{{ Number(i) + 1 }}{{ item.right ? "✓" : "" }}</a-button
        >
      </div>
    </div>
  </div>
</template>
