<script setup lang="ts">
defineProps<{ value?: string; disabled?: boolean }>();
defineEmits<{ change: [answer: string] }>();
const options = [
  { label: "全部", value: "" },
  { label: "只看正确", value: "A" },
  { label: "只看错误", value: "B" },
];
</script>

<template>
  <div class="judgment-filter" role="group" aria-label="判断题答案">
    <span>判断题</span>
    <a-segmented
      block
      :value="value || ''"
      :disabled="disabled"
      :options="options"
      @change="$emit('change', $event)"
    />
    <slot />
  </div>
</template>

<style scoped>
.judgment-filter {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}
.judgment-filter :deep(.ant-segmented-item-label) {
  min-height: 0;
  padding-inline: 2px;
  font-size: 13px;
  line-height: 26px;
  @media (max-width: 760px) {
    line-height: 32px;
  }
}
</style>
