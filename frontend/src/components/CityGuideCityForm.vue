<script setup lang="ts">
import { nextTick, onMounted, ref, useId } from 'vue'

const props = defineProps<{ initial?: string; submitLabel: string }>()
const emit = defineEmits<{ submit: [city: string]; cancel: [] }>()
const city = ref(props.initial ?? '')
const error = ref('')
const input = ref<HTMLInputElement>()
const id = useId()

onMounted(() => input.value?.focus())

function submit() {
  const name = city.value.replace(/　/g, ' ').trim()
  if (!/^[\p{L}\p{M}\p{N} ·．.・'’（）()\-]{1,60}$/u.test(name) || !/\p{L}/u.test(name)) {
    error.value = '请输入 1–60 字的城市名，例如「福建泉州」。'
    void nextTick(() => input.value?.focus())
    return
  }
  emit('submit', name)
}
</script>

<template>
  <form class="city-guide-form" novalidate @submit.prevent="submit" @keydown.esc.stop="emit('cancel')">
    <label :for="id">城市名</label>
    <div class="city-guide-fields">
      <input :id="id" ref="input" v-model="city" type="text" maxlength="60" placeholder="例如福建泉州"
        :aria-invalid="!!error || undefined" :aria-describedby="error ? id + '-error' : undefined"
        @input="error = ''" />
      <button type="submit" class="primary-button">{{ submitLabel }}</button>
      <button type="button" class="secondary-button" @click="emit('cancel')">取消</button>
    </div>
    <p v-if="error" :id="id + '-error'" class="form-error" role="alert">{{ error }}</p>
  </form>
</template>

<style scoped>
.city-guide-form { display: grid; gap: 8px; padding: 14px; border: 1px solid var(--line); border-radius: 12px; background: var(--paper); }
.city-guide-form label { color: var(--ink); font-weight: 600; font-size: 14px; }
.city-guide-fields { display: flex; flex-wrap: wrap; gap: 8px; align-items: stretch; }
.city-guide-fields input { flex: 1 1 180px; min-width: 0; padding: 9px 11px; color: var(--ink); border: 1px solid var(--line); border-radius: 9px; background: var(--white); font: inherit; }
.city-guide-fields input::placeholder { color: var(--muted); }
.city-guide-fields input:focus-visible { outline: 2px solid var(--focus); outline-offset: 2px; }
.city-guide-form p { margin: 0; }
</style>
