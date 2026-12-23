<script setup lang="ts">
const types = defineModel<string[]>("types", { required: true });
const count = defineModel<number | null>("count", { required: true });
defineProps<{ live?: boolean }>();
</script>

<template>
  <div class="row between">
    <span>题型</span>
    <a-checkbox-group v-model:value="types" :options="['单选', '多选', '判断']" />
  </div>
  <div class="row between">
    <span>题量</span>
    <a-input-number v-model:value="count" aria-label="题量" :min="1" :max="100" :precision="0" addon-after="题" />
  </div>
  <small v-if="!types.length">请至少选择一种题型</small>
  <small v-else>可填 1–100 题<template v-if="live && count"> · 限时 {{ count * 18 }} 秒</template></small>
</template>

<style scoped>
.ant-input-number-group-wrapper {
  width: 130px;
}
</style>
