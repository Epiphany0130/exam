<script setup lang="ts">
import { computed } from "vue";
import md from "markdown-it";
import katex from "katex";
import "katex/dist/katex.min.css";
const props = defineProps<{ text?: string }>();
const parser = new md({ html: false, breaks: true }).disable("image");
const html = computed(() => {
  const math: string[] = [];
  const raw = (props.text || "").replace(
    /([$]{1,2})([^$]+?)\1/g,
    (_, d, t) =>
      "FORMULA" +
      (math.push(
        katex.renderToString(t, {
          displayMode: d.length === 2,
          throwOnError: false,
          maxExpand: 300,
          maxSize: 20,
        }),
      ) -
        1) +
      "END",
  );
  return parser
    .render(raw)
    .replace(/FORMULA(\d+)END/g, (_, i) => math[i] || "");
});
</script>
<template><div class="rich" v-html="html" /></template>
