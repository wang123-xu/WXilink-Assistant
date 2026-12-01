<script setup lang="ts">
const strokes = [
  [2, 1, 7], [1, 2, 10], [4, 3, 7], [3, 4, 9],
  [6, 5, 7], [4, 6, 8], [8, 7, 5], [7, 8, 5],
]
</script>

<template>
  <div class="signal-field" aria-hidden="true">
    <div class="signal-traces">
      <i v-for="([column, row, length], index) in strokes" :key="row" :style="{ gridColumn: `${column} / span ${length}`, gridRow: row, '--signal-order': index }"></i>
    </div>
  </div>
</template>
