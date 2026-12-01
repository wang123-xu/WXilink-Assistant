<script setup lang="ts">
import { ArrowDown, ArrowUpRight, Backpack, BookOpen, Braces, Coffee, Feather, LibraryBig, Map, MessagesSquare, Mountain, Route, RotateCw, Sparkles, TrainFront } from '@lucide/vue'
import { computed, ref } from 'vue'
import type { Mode } from '../api'
import { modes } from '../workspace'
import SignalField from './SignalField.vue'

const props = defineProps<{ mode: Mode; placement: 'intro' | 'templates' | 'chips' }>()
const emit = defineEmits<{ prompt: [text: string]; start: [] }>()
const group = ref(0)
const active = ref('')
const current = computed(() => modes[props.mode])
const visible = computed(() => current.value.suggestions.slice(group.value * 3, group.value * 3 + 3))
const chipVisible = computed(() => current.value.suggestions.slice(group.value * 6, group.value * 6 + 6))
const action = computed(() => ({ TRAVEL: '开始规划', KNOWLEDGE: '向资料提问', CITY: '向城市提问', CITY_GUIDE: '向城市提问', CHAT: '开始对话' })[props.mode])
const section = computed(() => ({ TRAVEL: '目的地灵感', KNOWLEDGE: '从这些问题开始', CITY: '城市问题', CITY_GUIDE: '城市问题', CHAT: '快捷提示' })[props.mode])
const icons = {
  TRAVEL: [Map, TrainFront, Mountain, Backpack, Route, Coffee],
  KNOWLEDGE: [BookOpen, LibraryBig, Map, Backpack, Route, Feather],
  CITY: [BookOpen, Coffee, Route],
  CITY_GUIDE: [Coffee, Map],
  CHAT: [Feather, Braces, Sparkles, MessagesSquare, BookOpen, Feather],
}

function cycle() {
  group.value = (group.value + 1) % Math.ceil(current.value.suggestions.length / 3)
  active.value = ''
}

function choose(title: string, prompt: string) {
  active.value = title
  emit('prompt', prompt)
}
</script>

<template>
  <section class="explore" :class="[`explore--${mode.toLowerCase()}`, placement === 'intro' ? 'workspace-width' : placement === 'chips' ? 'explore--chips-host' : 'explore--dock']" :aria-labelledby="placement === 'templates' ? 'suggestions-title' : placement === 'chips' ? undefined : 'welcome-title'">
    <div v-if="placement === 'intro'" class="explore-hero">
      <SignalField v-if="mode === 'KNOWLEDGE'" class="explore-signal" />
      <div class="explore-copy">
        <h1 id="welcome-title">{{ current.title }}</h1>
        <p>{{ current.description }}</p>
        <button type="button" class="explore-action" @click="emit('start')">{{ action }} <ArrowDown :size="17" aria-hidden="true" /></button>
      </div>
    </div>

    <div v-else-if="placement === 'chips'" class="explore-chips" role="group" :aria-label="section">
      <button
        v-for="(item, index) in chipVisible"
        :key="item.title"
        type="button"
        class="explore-chip"
        :class="{ 'explore-chip--active': active === item.title }"
        :style="{ '--card-order': index }"
        :title="item.detail"
        :aria-pressed="active === item.title"
        @click="choose(item.title, item.prompt)"
      >
        <component :is="icons[mode][group * 6 + index] ?? icons[mode][0]" :size="14" :stroke-width="1.8" aria-hidden="true" />
        <span>{{ item.title }}</span>
      </button>
    </div>

    <div v-else class="explore-deck">
      <div class="explore-deck-heading">
        <h2 id="suggestions-title">{{ section }}</h2>
        <button type="button" class="explore-refresh" aria-label="换一组示例" @click="cycle">
          <RotateCw :key="group" :size="15" aria-hidden="true" /> 换一组
        </button>
      </div>
      <div :key="group" class="explore-cards">
        <button
          v-for="(item, index) in visible"
          :key="item.title"
          type="button"
          class="explore-card"
          :class="[`explore-card--${index}`, { 'explore-card--active': active === item.title }]"
          :style="{ '--card-order': index }"
          :aria-pressed="active === item.title"
          :aria-label="item.title"
          @click="choose(item.title, item.prompt)"
        >
          <span class="explore-card-icon"><component :is="icons[mode][group * 3 + index]" :size="20" :stroke-width="1.7" /></span>
          <span class="explore-card-copy"><strong>{{ item.title }}</strong><small>{{ item.detail }}</small></span>
          <ArrowUpRight class="explore-card-arrow" :size="17" aria-hidden="true" />
        </button>
      </div>
    </div>
  </section>
</template>
