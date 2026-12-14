<script setup lang="ts">
defineProps<{ index: number }>();
</script>
<template>
  <svg viewBox="0 0 50 50" fill="none" aria-hidden="true">
    <g v-if="index === 0" transform="rotate(-10 25 25)">
      <rect x="11" y="6" width="30" height="38" rx="6" fill="#e96148" />
      <rect x="10" y="5" width="30" height="36" rx="6" fill="#ff9279" />
      <path
        d="M9 14h6m-6 9h6m-6 9h6"
        stroke="#ba5542"
        stroke-width="3.5"
        stroke-linecap="round"
      />
      <circle cx="28" cy="24" r="9" fill="#fffaf1" />
      <path
        d="M25 21l6 6m-6 0 6-6"
        stroke="#ff765b"
        stroke-width="2.7"
        stroke-linecap="round"
      />
    </g>
    <g v-else-if="index === 1" transform="rotate(8 25 25)">
      <path
        d="M8 13q0-4 4-4h9l5 5h13q4 0 4 4v19q0 5-5 5H12q-4 0-4-4Z"
        fill="#e99825"
      />
      <rect x="12" y="14" width="27" height="12" rx="3" fill="white" />
      <rect x="6" y="17" width="38" height="24" rx="5" fill="#ffbf4c" />
      <path d="M25 20l3 6 7 1-5 5 1 6-6-3-6 3 1-6-5-5 7-1Z" fill="#fffbee" />
    </g>
    <g v-else-if="index === 2" transform="rotate(-9 25 25)">
      <rect x="9" y="8" width="30" height="36" rx="5" fill="#078360" />
      <rect x="11" y="6" width="28" height="35" rx="4" fill="white" />
      <rect x="9" y="5" width="31" height="33" rx="5" fill="#40c498" />
      <path d="M16 5v33" stroke="#119e75" stroke-width="2" />
      <path
        d="M23 15h11m-11 6h8"
        stroke="white"
        stroke-width="3"
        stroke-linecap="round"
      />
      <path d="M27 33h8v12l-4-3-4 3" fill="#f7bc4b" />
    </g>
    <g v-else transform="rotate(8 25 25)">
      <rect x="8" y="7" width="32" height="38" rx="5" fill="#388e91" />
      <rect x="11" y="10" width="26" height="31" rx="3" fill="#faffff" />
      <rect x="17" y="4" width="14" height="8" rx="3" fill="#5ec8c7" />
      <path
        d="M17 19h13M17 25h9M17 31h6"
        stroke="#5ab4ad"
        stroke-width="2.8"
        stroke-linecap="round"
      />
      <path d="M28 39l3-10 10-14 5 4-10 14Z" fill="#ffae49" />
    </g>
  </svg>
</template>
