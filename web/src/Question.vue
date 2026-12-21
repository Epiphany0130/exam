<script setup lang="ts">
import { ref, computed } from "vue";
import { Star, Sparkles, Flag } from "lucide-vue-next";
import { choice, displayedAnswer } from "./rules";
import { api, use, headers, type Row } from "./store";
import Rich from "./Rich.vue";
import { message } from "ant-design-vue";
const props = defineProps<{
  q: Row;
  practice?: boolean;
  live?: boolean;
  review?: boolean;
  back?: boolean;
  submitting?: boolean;
  instant?: boolean;
}>();
const value = defineModel<string>({ default: "" });
const emit = defineEmits(["answer", "inspect"]);
const s = use(),
  ask = ref(""),
  chat = ref<Row[]>([]),
  show = ref(false),
  busy = ref(false),
  feedback = ref(""),
  report = ref(false);
const letter = (i: number) => String.fromCharCode(i + 65);
const shuffled = computed(() => props.practice && props.q.type.endsWith("选") &&
  props.q.order.some((id: number, pos: number) => id !== pos));
const originalLabels = computed(() => props.q.order.map(
  (id: number, pos: number) => `原${letter(id)}→${letter(pos)}`,
).join("、"));
const visible = computed(() => !props.live && !!props.q.answer);
const multi = computed(() => props.q.type === "多选");
function select(i) {
  value.value = choice(value.value, letter(i), multi.value);
  if (props.instant && !props.live) emit("answer");
}
async function history() {
  show.value = true;
  chat.value = (await api("tutor/history", { id: props.q.id })).items;
}
async function send() {
  if (busy.value) return;
  const text = ask.value.trim() || "请引导我理解这道题";
  busy.value = true;
  ask.value = "";
  chat.value.push({ text, reply: "" });
  let last = chat.value.at(-1)!;
  try {
    const res = await fetch(import.meta.env.BASE_URL + "api/tutor/stream", {
      method: "POST",
      headers: { ...headers(), "Content-Type": "application/json" },
      body: JSON.stringify({ ref: crypto.randomUUID(), text, id: props.q.id }),
    });
    const reader = res.body!.pipeThrough(new TextDecoderStream()).getReader();
    let buffer = "",
      ok = false;
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      buffer += value;
      const lines = buffer.split("\n");
      buffer = lines.pop()!;
      for (const line of lines) {
        const part = JSON.parse(line);
        if (part.error) throw Error(part.error);
        if (part.delta) last.reply += part.delta;
        if (part.done) ok = true;
      }
    }
    if (!ok) throw Error("讲解未完成，请重试");
  } catch (e: any) {
    message.error(e.message);
    chat.value.pop();
    ask.value = text;
  } finally {
    busy.value = false;
    s.me = await api("me");
  }
}
</script>
<template>
  <div class="stack">
    <div class="row between">
      <span class="pill">{{ q.type }} · {{ q.level }}</span
      ><slot name="hint" /><small v-if="q.points">{{ q.score ?? "—" }} / {{ q.points }} 分</small>
      <a-button
        v-if="!live && !s.me.admin"
        type="text"
        :aria-label="s.bank.favorite.includes(q.id) ? '已收藏' : '收藏'"
        @click="s.act('favorite', { id: q.id })"
        ><Star
          :size="16"
          :fill="s.bank.favorite.includes(q.id) ? '#ecb051' : 'none'"
        /><span v-if="!$slots.hint">{{ s.bank.favorite.includes(q.id) ? "已收藏" : "收藏" }}</span></a-button
      >
    </div>
    <slot name="notice" />
    <h3><Rich :text="q.title" /></h3>
    <img v-if="q.image" :src="q.image" />
    <template v-if="['判断', '单选', '多选'].includes(q.type)">
      <button
        v-for="(i, pos) in q.order"
        class="pick"
        :disabled="visible || review || submitting"
        :class="{
          active: value.includes(letter(i)),
          ok: visible && q.answer.includes(letter(i)),
          bad:
            visible &&
            value.includes(letter(i)) &&
            !q.answer.includes(letter(i)),
        }"
        @click="select(i)"
      >
        <b>{{ letter(practice ? pos : i) }}</b><Rich :text="q.options[i]" /><small
          v-if="value.includes(letter(i))"
          >已选</small
        ><small v-if="visible && q.answer.includes(letter(i))">✓</small>
      </button>
    </template>
    <a-textarea
      v-else
      v-model:value="value"
      :disabled="visible || review || submitting"
      :rows="4"
      placeholder="输入你的答案"
    />
    <div v-if="visible" class="card stack feedback-box" @pointerdown="emit('inspect')" @keydown="emit('inspect')">
      <b v-if="q.right !== undefined" :class="q.right ? 'ok' : 'bad'">{{
        q.right ? "回答正确" : "回答错误"
      }}</b>
      <b>参考答案（题库答案）</b>
      <Rich :text="shuffled ? displayedAnswer(q.answer, q.order) : q.answer" />
      <img v-for="(src, i) in q.answerImages" :key="i" :src="src" :alt="'答案配图 ' + (Number(i) + 1)" />
      <b v-if="q.explanation">解析（AI 解析）</b>
      <small v-if="shuffled && q.explanation">原题字母对照：{{ originalLabels }}</small>
      <Rich :text="q.explanation || '暂无解析'" />
      <div v-if="!review && !back && q.right === undefined" class="row">
        <span>自评</span
        ><a-button @click="emit('answer', false)">答错了</a-button
        ><a-button type="primary" @click="emit('answer', true)"
          >答对了</a-button
        >
      </div>
      <div v-else-if="practice && !back && q.type === '填空' && q.eventId" class="row">
        <span>自评</span>
        <a-button :disabled="submitting" @click="emit('answer', !q.right)">
          {{ q.right ? "改判为错误" : "改判为正确" }}
        </a-button>
      </div>
      <div v-if="!s.me.admin" class="row">
        <a-button @click="history"
          ><Sparkles :size="15" />AI 讲题 · 1 积分 / 轮</a-button
        ><a-button type="text" @click="report = true"
          ><Flag :size="14" />题目纠错</a-button
        >
      </div>
    </div>
    <a-modal
      v-model:open="report"
      title="反馈题目错误"
      ok-text="提交"
      cancel-text="取消"
      @ok="
        async () => {
          await s.act('feedback', { question: q.id, text: feedback });
          report = false;
        }
      "
      ><a-textarea v-model:value="feedback" placeholder="请描述错误"
    /></a-modal>
    <a-drawer v-model:open="show" title="AI 讲题" width="min(480px,100vw)"
      ><div class="stack" :class="{ 'tutor-dark': s.me.dark }">
        <small v-if="shuffled">讲题使用原题字母：{{ originalLabels }}</small>
        <div v-for="c in chat" class="stack">
          <b class="chat-ask">{{ c.text }}</b><Rich
            :text="c.reply || '正在思考…'"
          />
        </div>
        <p>剩余 {{ s.me.balance }} 积分 · 每轮 1 积分</p>
        <p v-if="!s.me.balance">{{ s.me.config.contact }}</p>
        <a-textarea
          v-model:value="ask"
          placeholder="想先了解哪一步？"
        /><a-button
          type="primary"
          :disabled="!s.me.balance"
          :loading="busy"
          @click="send"
          >{{ ask ? "发送" : "开始讲解" }}</a-button
        >
      </div></a-drawer
    >
  </div>
</template>

<style scoped>
.tutor-dark .chat-ask,
.tutor-dark .rich {
  color: #f5f5f5;
}
.tutor-dark > p,
.tutor-dark > small {
  color: #d0d0d0;
}
</style>
