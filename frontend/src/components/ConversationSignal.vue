<script setup lang="ts">
import { AudioLines } from '@lucide/vue'
import { computed } from 'vue'

const props = defineProps<{
  draftSize: number
  replySize: number
  limit: number
  waiting: boolean
  loading: boolean
  failure: boolean
}>()
const stages = {
  idle: '待输入',
  typing: '正在编辑',
  waiting: '等待模型回复',
  streaming: '正在接收回复',
  loading: '正在加载会话',
  done: '回复完成',
  failed: '回复未完成',
}
const state = computed(() => {
  if (props.loading) return 'loading'
  if (props.waiting) return props.replySize ? 'streaming' : 'waiting'
  if (props.failure) return 'failed'
  if (props.draftSize) return 'typing'
  if (props.replySize) return 'done'
  return 'idle'
})

const profile = [4, 6, 5, 8, 10, 7, 13, 19, 24, 11, 9, 17, 29, 41, 31, 18,
  13, 23, 35, 47, 32, 21, 14, 18, 12, 16, 11, 9, 13, 6, 8, 5]
const level = computed(() => Math.min(1, Math.log1p(state.value === 'typing' ? props.draftSize : props.replySize) / 7))
const bars = computed(() => profile.map((height, index) => {
  const spread = state.value === 'waiting' || state.value === 'loading' ? .55
    : state.value === 'idle' ? .33 : .31 + level.value * .58
  const position = state.value === 'typing' ? props.draftSize : props.replySize
  const variation = (position + index * 7) % 9
  return {
    '--bar-height': `${Math.round(3 + height * spread + variation * level.value)}px`,
    '--wait-delay': `${index * 32}ms`,
  }
}))
</script>

<template>
  <div class="conversation-signal" :data-state="state">
    <div class="signal-status">
      <AudioLines :size="17" aria-hidden="true" />
      <span role="status">{{ stages[state] }}</span>
    </div>
    <div class="signal-wave" aria-hidden="true">
      <i v-for="(bar, index) in bars" :key="index" :style="bar"></i>
    </div>
    <span class="signal-budget" :aria-label="`已输入 ${draftSize} 个字符，上限 ${limit}`">{{ draftSize }}<span> / {{ limit }}</span></span>
  </div>
</template>
