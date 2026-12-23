<script setup lang="ts">
import { computed, ref, onUnmounted } from "vue";
import { message } from "ant-design-vue";
import { Timer, Swords, Trophy } from "lucide-vue-next";
import { use, type Row } from "./store";
import { choice } from "./rules";
import PkSettings from "./PkSettings.vue";
import PkReview from "./PkReview.vue";
import Rich from "./Rich.vue";
const emit = defineEmits(["back", "active", "finished"]);
const types = ref(["单选", "多选", "判断"]);
const count = ref<number | null>(10);
const s = use(),
  subject = ref(s.subject),
  code = ref(""),
  room = ref<Row>({}),
  answer = ref(""),
  online = ref(false),
  pending = ref(false),
  now = ref(Date.now()),
  failure = ref("");
const q = computed(() => room.value.question);
let socket: WebSocket,
  offset = 0,
  retry: number,
  closed = false;
const clock = setInterval(() => (now.value = Date.now() + offset), 150);
const heartbeat = setInterval(() => {
  if (socket.readyState === 1) socket.send(JSON.stringify({ action: "ping" }));
}, 20000);
function send(action: string) {
  if (socket.readyState !== 1 || pending.value) return;
  pending.value = true;
  socket.send(
    JSON.stringify({
      action,
      token: localStorage.passup,
      dynamicTotal: true,
      subject: subject.value,
      ...(action === "create" && { types: types.value, count: count.value }),
      code: room.value.code || code.value.trim(),
      index: room.value.count,
      answer: answer.value,
    }),
  );
}
function connect() {
  const url = new URL(import.meta.env.BASE_URL + "api/ws/race", location.href);
  url.protocol = location.protocol === "https:" ? "wss:" : "ws:";
  socket = new WebSocket(url);
  socket.onopen = () => {
    online.value = false;
    pending.value = false;
    send("resume");
  };
  socket.onmessage = (e) => {
    const r = JSON.parse(e.data);
    if (r.pong) return;
    if (r.replaced) {
      failure.value = "已在其他窗口打开";
      closed = true;
      socket.close();
      return;
    }
    if (r.error) {
      pending.value = false;
      message.error(r.error);
      if (!online.value) failure.value = r.error;
      return;
    }
    const wasOnline = online.value;
    online.value = true;
    if (r.reason) message.info(r.reason);
    if (r.now) {
      offset = r.now - Date.now();
      now.value = r.now;
    }
    if (r.count !== room.value.count || r.idle || r.result) {
      answer.value = "";
      pending.value = false;
    }
    if (!r.start || !room.value.start || !wasOnline) pending.value = false;
    if (r.mistakes && !room.value.mistakes) s.addPkMistakes(r.mistakes);
    room.value = r.idle ? {} : r;
    emit("active", !!(r.code || r.result));
    if (r.result) {
      emit("finished");
      closed = true;
      socket.close();
    }
  };
  socket.onclose = () => {
    if (!closed) {
      online.value = false;
      retry = window.setTimeout(connect, 2000);
    }
  };
}
connect();
onUnmounted(() => {
  closed = true;
  clearTimeout(retry);
  clearInterval(clock);
  clearInterval(heartbeat);
  socket.close();
});
function pick(i: number) {
  if (pending.value) return;
  answer.value = choice(
    answer.value,
    String.fromCharCode(65 + i),
    q.value.type === "多选",
  );
  if (q.value.type !== "多选") send("answer");
}
async function copy() {
  try {
    await navigator.clipboard.writeText(room.value.code);
    message.success("房间码已复制");
  } catch {
    message.info("请长按房间码复制");
  }
}
const seconds = computed(() =>
  Math.max(0, Math.ceil((room.value.end - now.value) / 1000)),
);
</script>
<template>
  <section class="stack race">
    <div v-if="room.code || failure" class="row between">
      <h3><Swords />实时竞速</h3>
      <a-button v-if="failure" @click="emit('back')">重新连接</a-button>
      <small v-else-if="room.start"
        ><Timer :size="15" /> 剩余 {{ seconds }} 秒</small
      >
    </div>
    <p v-if="failure">{{ failure }}</p>
    <p v-else-if="!online">正在连接比赛服务器…</p>
    <template v-else-if="room.result">
      <div class="race-banner">
        <Trophy :size="36" />
        <h2>
          {{
            room.result === "胜"
              ? "挑战胜利"
              : room.result === "平"
                ? "平局"
                : "惜败"
          }}
        </h2>
      </div>
      <b>我　{{ room.score }} / {{ room.count }} · {{ (room.ms / 1000).toFixed(3) }} 秒</b>
      <b
        >{{ room.opponent }}　{{ room.otherScore }} / {{ room.count }} ·
        {{ (room.otherMs / 1000).toFixed(3) }} 秒</b
      >
      <a-button type="primary" @click="emit('back')">查看战绩</a-button>
    </template>
    <template v-else-if="!room.code">
      <p>
        同时开赛，独立答题。答对多者胜，同分比用时。单选和判断点选即提交。
      </p>
      <a-select v-model:value="subject" :options="s.subjectOptions" />
      <PkSettings v-model:types="types" v-model:count="count" live />
      <a-button
        type="primary"
        :disabled="!subject || !types.length || !count || pending"
        @click="send('create')"
        >创建实时房间</a-button
      >
      <div class="join-code">
        <a-input
          v-model:value="code"
          placeholder="输入 8 位房间码"
          :maxlength="8"
        /><a-button
          :disabled="pending || code.trim().length !== 8"
          @click="send('join')"
          >进入房间</a-button
        >
      </div>
    </template>
    <template v-else-if="!room.start">
      <div class="lobby">
        <div class="race-banner">
          <b class="subject" :title="room.title">{{ room.title }}</b>
          <span>{{ room.total }} 题 · 限时 {{ (room.end - room.start) / 1000 }} 秒</span>
          <div class="room-code">
            房间码 <code>{{ room.code }}</code>
            <a-button type="link" @click="copy">复制</a-button>
          </div>
        </div>
        <div class="players">
          <div>
            <b>我</b
            ><span :class="{ ready: room.ready }">{{
              room.ready ? "已准备" : "未准备"
            }}</span>
          </div>
          <div>
            <b :title="room.opponent">{{ room.opponent || "等待好友加入" }}</b>
            <span :class="{ ready: room.otherReady }">{{
              !room.opponent
                ? "待加入"
                : !room.online
                  ? "已离线"
                  : room.otherReady
                    ? "已准备"
                    : "未准备"
            }}</span>
          </div>
        </div>
        <div class="room-actions">
          <a-button :disabled="pending" @click="send('leave')"
            >解散房间</a-button
          >
          <a-button
            type="primary"
            :disabled="pending || room.ready"
            @click="send('ready')"
            >{{ room.ready ? "已准备" : "准备开赛" }}</a-button
          >
        </div>
        <small>5 分钟内未开赛自动解散，关闭弹窗后可重进。</small>
      </div>
    </template>
    <template v-else>
      <div
        v-for="x in [
          { name: '我', n: room.count },
          {
            name: room.opponent + (room.online ? '' : '（离线）'),
            n: room.otherCount,
          },
        ]"
        :key="x.name"
      >
        <div class="row between">
          <b>{{ x.name }}</b>{{ x.n }} / {{ room.total }}
        </div>
        <a-progress
          :percent="(x.n / room.total) * 100"
          :show-info="false"
          :stroke-color="x.name === '我' ? '#159978' : '#e9a044'"
        />
      </div>
      <h2 v-if="now < room.start" class="race-banner">
        {{ Math.ceil((room.start - now) / 1000) }} 秒后开赛
      </h2>
      <p v-else-if="room.count === room.total">已交卷，双方完成后公布胜负。</p>
      <template v-else-if="q && seconds">
        <b>第 {{ room.count + 1 }} 题 · {{ q.type }}</b>
        <Rich :text="q.title" /><img
          v-if="q.image"
          :src="q.image"
          style="max-width: 100%"
        />
        <button
          class="pick"
          v-for="(opt, i) in q.options"
          :key="room.count + '-' + i"
          :class="{
            active: answer.includes(String.fromCharCode(65 + Number(i))),
          }"
          :disabled="pending"
          @click="pick(Number(i))"
        >
          <b>{{ String.fromCharCode(65 + Number(i)) }}</b><Rich :text="opt" />
        </button>
        <a-button
          v-if="q.type === '多选'"
          type="primary"
          :disabled="pending || !answer"
          @click="send('answer')"
          >提交本题</a-button
        >
      </template>
      <small>退出后计时继续，可从实时竞速入口重连。</small>
    </template>
    <PkReview v-if="room.mistakes" :mistakes="room.mistakes" :answered="room.answered ?? room.count" />
  </section>
</template>
<style scoped>
.race-banner {
  display: grid;
  justify-items: center;
  text-align: center;
  background: var(--soft);
  border-radius: 16px;
  padding: 20px 8px;
  color: var(--green);
}
.lobby {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 14px;
}
.lobby .race-banner {
  padding: 12px 6px 6px;
  grid-template-columns: minmax(0, 1fr);
}
.room-code {
  display: flex;
  align-items: center;
  gap: 8px;
}
.room-code button {
  padding-inline: 6px;
}
.players,
.room-actions {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}
.players > div {
  display: grid;
  text-align: center;
  gap: 4px;
}
.players > div + div {
  border-left: 1px solid var(--line);
}
.subject,
.players b {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  min-width: 0;
}
.players span,
.lobby small {
  font-size: 12px;
  color: var(--quiet);
}
.players .ready {
  color: var(--green);
  font-weight: 600;
}
.room-actions button {
  height: 42px;
  padding-inline: 4px;
}
code {
  font-weight: 700;
  letter-spacing: 2px;
  font-size: 18px;
}
.race small {
  display: flex;
  align-items: center;
  gap: 5px;
}
</style>
