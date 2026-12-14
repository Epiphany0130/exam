<script setup lang="ts">
import { Minus, Plus } from "lucide-vue-next";
const value = defineModel<number>({ default: 0 });
const props = withDefaults(
  defineProps<{ label: string; min?: number; max?: number }>(),
  { min: 0, max: 10000 },
);
function set(n: number) {
  const next = Math.min(props.max, Math.max(props.min, Math.trunc(n) || 0));
  value.value = next;
  return next;
}
</script>
<template>
  <div class="stepper">
    <button
      type="button"
      :aria-label="'减少' + label"
      :disabled="value <= min"
      @click="set(value - 1)"
    >
      <Minus :size="14" />
    </button>
    <input
      :aria-label="label"
      inputmode="numeric"
      type="number"
      :min="min"
      :max="max"
      :value="value"
      @change="
        (e) => {
          const el = e.target as HTMLInputElement;
          el.value = String(set(el.valueAsNumber));
        }
      "
    />
    <button
      type="button"
      :aria-label="'增加' + label"
      :disabled="value >= max"
      @click="set(value + 1)"
    >
      <Plus :size="14" />
    </button>
  </div>
</template>
