<script setup lang="ts">
import type { Row } from "./store";
import Rich from "./Rich.vue";

defineProps<{ mistakes: Row[]; answered: number }>();
</script>

<template>
  <section class="stack review">
    <b v-if="mistakes.length">我的错题 · {{ mistakes.length }} 道，已加入错题本</b>
    <b v-else>{{ answered ? "已答题目全部正确" : "本场未作答" }}</b>
    <article v-for="q in mistakes" :key="q.number" class="stack">
      <b>第 {{ q.number }} 题 · {{ q.type }}</b>
      <Rich :text="q.title" />
      <img v-if="q.image" :src="q.image" alt="题图" />
      <div v-for="(opt, i) in q.options" :key="i" class="option">
        {{ String.fromCharCode(65 + Number(i)) }}. <Rich :text="opt" />
      </div>
      <div>我的答案 {{ q.mine }}　<strong>正确答案 {{ q.answer }}</strong></div>
      <Rich v-if="q.explanation" :text="q.explanation" />
    </article>
  </section>
</template>

<style scoped>
.review { overflow-wrap: anywhere; }
article { background: var(--soft); border-radius: 12px; padding: 14px; }
img { max-width: 100%; }
.option { display: flex; gap: 8px; }
strong { color: var(--green); }
</style>
