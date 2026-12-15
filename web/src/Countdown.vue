<script setup lang="ts">
import { ref, computed, onUnmounted } from "vue";
import { CalendarClock } from "lucide-vue-next";
import { use, type Row } from "./store";
const s = use(),
  now = ref(Date.now()),
  draft = ref<Row>({}),
  busy = ref(false);
const timer = setInterval(() => (now.value = Date.now()), 1000);
onUnmounted(() => clearInterval(timer));
const items = computed(() =>
  (s.news.countdowns || []).filter((c) => s.me.admin || c.at > now.value),
);
function date(at: number) {
  return new Date(at + 28800000).toISOString().slice(0, 16);
}
function left(at: number) {
  const m = Math.ceil((at - now.value) / 60000);
  return m <= 0
    ? "已开始"
    : (m >= 1440 ? Math.floor(m / 1440) + " 天 " : "") +
        Math.floor((m % 1440) / 60) +
        " 小时 " +
        (m % 60) +
        " 分";
}
async function save(remove?: Row) {
  busy.value = true;
  try {
    await s.act(
      "countdown",
      remove
        ? { id: remove.id, remove: true }
        : { ...draft.value, at: Date.parse(draft.value.date + ":00+08:00") },
    );
    if (!remove || draft.value.id === remove.id) draft.value = {};
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <section v-if="s.me.admin || items.length" class="card stack">
    <h3><CalendarClock />考试倒计时</h3>
    <template v-if="s.me.admin">
      <a-input
        placeholder="考试名称"
        :maxlength="60"
        v-model:value="draft.title"
      />
      <label
        >开考时间（北京时间）<a-input
          type="datetime-local"
          v-model:value="draft.date"
      /></label>
      <div class="row">
        <a-button
          type="primary"
          :loading="busy"
          :disabled="!draft.title?.trim() || !draft.date"
          @click="save()"
          >{{ draft.id ? "保存修改" : "添加倒计时" }}</a-button
        ><a-button v-if="draft.id" @click="draft = {}">取消</a-button>
      </div>
    </template>
    <div class="row between" v-for="c in items" :key="c.id">
      <div style="overflow-wrap: anywhere">
        <b>{{ c.title }}</b
        ><br /><small>{{ date(c.at).replace("T", " ") }} 北京时间</small>
      </div>
      <strong style="color: var(--green)">{{ left(c.at) }}</strong>
      <div v-if="s.me.admin">
        <a-button size="small" @click="draft = { ...c, date: date(c.at) }"
          >编辑</a-button
        ><a-popconfirm title="删除该倒计时？" @confirm="save(c)"
          ><a-button size="small" danger>删除</a-button></a-popconfirm
        >
      </div>
    </div>
  </section>
</template>
