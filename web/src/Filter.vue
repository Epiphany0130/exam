<script setup lang="ts">
import { use, opts, types, levels } from "./store";
const s = use(),
  p = defineProps<{ f: any; exam?: boolean; hideSubject?: boolean }>();
</script>
<template>
  <div class="filters">
    <a-select
      v-if="!hideSubject"
      :value="s.subject || undefined"
      placeholder="选择科目"
      :options="s.subjectOptions"
      @change="
        (v) => {
          s.subject = v;
          f.chapter = f.tag = undefined;
        }
      "
    />
    <a-select
      allow-clear
      placeholder="全部章节"
      v-model:value="f.chapter"
      :options="opts(s.cats('chapter'))"
    />
    <a-select
      allow-clear
      placeholder="知识点"
      v-model:value="f.tag"
      :options="opts(s.cats('tag'))"
    />
    <a-select
      v-if="!exam"
      allow-clear
      placeholder="全部题型"
      v-model:value="f.type"
      :options="opts(types)"
    />
    <a-select
      allow-clear
      placeholder="难度"
      v-model:value="f.level"
      :options="opts(levels)"
    />
  </div>
</template>
