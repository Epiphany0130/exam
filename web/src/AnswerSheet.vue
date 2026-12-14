<script setup lang="ts">
import { computed } from "vue";
import { groupQuestionIndices } from "./rules";

const props = defineProps<{
  questions: { type: string; right?: boolean }[];
  current: number;
  values?: string[];
}>();
defineEmits<{ select: [index: number] }>();
const groups = computed(() => groupQuestionIndices(props.questions));
</script>

<template>
  <div class="answer-sheet">
    <section v-for="{ type, indices } in groups" :key="type">
      <h4>
        {{ type }}题 <small>{{ indices.length }} 道</small>
      </h4>
      <div class="numbers">
        <a-button
          v-for="index in indices"
          :key="index"
          :type="index === current ? 'primary' : 'default'"
          :aria-current="index === current ? 'step' : undefined"
          :danger="!values && questions[index].right === false"
          @click="$emit('select', index)"
          >{{ index + 1
          }}{{
            (values ? values[index] : questions[index].right) ? "✓" : ""
          }}</a-button
        >
      </div>
    </section>
  </div>
</template>

<style scoped>
section + section {
  margin-top: 20px;
}
h4 {
  margin: 0 0 10px;
  font-size: 14px;
}
small {
  margin-left: 6px;
  opacity: 0.7;
  font-weight: 400;
}
.numbers {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(52px, 1fr));
  gap: 8px;
}
.numbers .ant-btn {
  padding-inline: 2px;
  height: 38px;
  font-variant-numeric: tabular-nums;
}
</style>
