<script setup lang="ts">
import { computed } from "vue";
import { theme } from "ant-design-vue";
import { groupQuestionIndices } from "./rules";

const props = defineProps<{
  questions: { type: string; right?: boolean }[];
  current: number;
  values?: string[];
}>();
defineEmits<{ select: [index: number] }>();
const { token } = theme.useToken();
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
          :type="index === current && (values || questions[index].right == null) ? 'primary' : 'default'"
          :class="{
            correct: !values && questions[index].right === true,
            incorrect: !values && questions[index].right === false,
          }"
          :aria-label="!values && questions[index].right != null
            ? `第${index + 1}题，${questions[index].right ? '答对' : '答错'}`
            : undefined"
          :aria-current="index === current ? 'step' : undefined"
          @click="$emit('select', index)"
        >
          {{ index + 1 }}{{ values?.[index] ? "✓" : "" }}
        </a-button>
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
.numbers .ant-btn.correct {
  color: v-bind("token.colorSuccessTextActive");
  background-color: v-bind("token.colorSuccessBgHover");
  border-color: v-bind("token.colorSuccessBorder");
}
.numbers .ant-btn.incorrect {
  color: v-bind("token.colorErrorTextActive");
  background-color: v-bind("token.colorErrorBgHover");
  border-color: v-bind("token.colorErrorBorder");
}
.numbers .ant-btn:is(.correct, .incorrect)[aria-current] {
  outline: 2px solid currentColor;
  outline-offset: 1px;
}
</style>
