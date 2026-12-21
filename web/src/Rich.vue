<script setup lang="ts">
import { computed } from "vue";
import { renderRich } from "./rich";
import "katex/dist/katex.min.css";

const props = defineProps<{ text?: string }>();
const html = computed(() => renderRich(String(props.text ?? "")));
</script>
<template><div class="rich" v-html="html" /></template>
