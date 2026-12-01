<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { Bell, BellRing, Check, Plus, Trash2 } from '@lucide/vue'
import { api, ApiError, errorText, post } from '../api'
import { confirmAction } from '../confirmAction'
import { reminderGroups, type ReminderFilter } from '../workspace'

interface Reminder {
  id: string
  title: string
  dueAt: string
  completedAt: string | null
}

const emit = defineEmits<{ dueChange: [count: number] }>()
const filter = defineModel<ReminderFilter>('filter', { default: 'all' })
const title = ref('')
const localTime = ref('')
const titleInput = ref<HTMLInputElement>()
const timeInput = ref<HTMLInputElement>()
const listHeading = ref<HTMLHeadingElement>()
const reminders = ref<Reminder[]>([])
const now = ref(Date.now())
const loading = ref(false)
const loadError = ref('')
const saving = ref(false)
const changing = ref('')
const busy = computed(() => saving.value || !!changing.value || loading.value)
const validation = ref<{ field: 'title' | 'time'; message: string }>()
const saveError = ref('')
const rowError = ref('')
const notice = ref('')

const formatter = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })
const groups = computed(() => {
  const due: Reminder[] = []
  const upcoming: Reminder[] = []
  const completed: Reminder[] = []
  for (const item of reminders.value) {
    if (item.completedAt) completed.push(item)
    else if (Date.parse(item.dueAt) <= now.value) due.push(item)
    else upcoming.push(item)
  }
  completed.sort((a, b) => Date.parse(b.completedAt ?? '') - Date.parse(a.completedAt ?? ''))
  return { due, upcoming, completed }
})
const selectedGroup = computed(() => reminderGroups.find(group => group.key === filter.value))
const visibleGroups = computed(() => reminderGroups
  .filter(group => (filter.value === 'all' || group.key === filter.value) && groups.value[group.key].length)
  .map(group => ({ ...group, items: groups.value[group.key] })))
const dueCount = computed(() => groups.value.due.length)

watch(dueCount, (count) => {
  emit('dueChange', count)
}, { immediate: true })

const quickPresets = [
  { key: '15m', label: '15 分钟后' },
  { key: '1h', label: '1 小时后' },
  { key: 'tonight', label: '今晚 20:00' },
  { key: 'tomorrow', label: '明天 09:00' },
] as const

function toLocalInputValue(date: Date) {
  const pad = (value: number) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

function applyQuickPreset(key: (typeof quickPresets)[number]['key']) {
  const target = new Date()
  target.setSeconds(0, 0)
  if (key === '15m') {
    target.setMinutes(target.getMinutes() + 15)
  } else if (key === '1h') {
    target.setHours(target.getHours() + 1)
  } else if (key === 'tonight') {
    target.setHours(20, 0, 0, 0)
    if (target.getTime() <= Date.now()) target.setDate(target.getDate() + 1)
  } else {
    target.setDate(target.getDate() + 1)
    target.setHours(9, 0, 0, 0)
  }
  localTime.value = toLocalInputValue(target)
  clearValidation('time')
}

function formatCountdown(dueAt: string, currentMs: number) {
  const diffMs = Date.parse(dueAt) - currentMs
  const absMinutes = Math.floor(Math.abs(diffMs) / 60_000)
  if (diffMs <= 0) {
    if (absMinutes < 1) return '刚刚到期'
    if (absMinutes < 60) return `已到期 ${absMinutes} 分钟`
    const hours = Math.floor(absMinutes / 60)
    if (hours < 24) return `已到期 ${hours} 小时`
    return `已到期 ${Math.floor(hours / 24)} 天`
  }
  if (absMinutes < 1) return '不足 1 分钟'
  if (absMinutes < 60) return `还有 ${absMinutes} 分钟`
  const hours = Math.floor(absMinutes / 60)
  const minutes = absMinutes % 60
  if (hours < 24) return minutes ? `还有 ${hours} 小时 ${minutes} 分钟` : `还有 ${hours} 小时`
  const days = Math.floor(hours / 24)
  const remHours = hours % 24
  return remHours ? `还有 ${days} 天 ${remHours} 小时` : `还有 ${days} 天`
}

function focusNewReminder() {
  titleInput.value?.focus()
}

function focusReminderList() {
  listHeading.value?.focus()
}

defineExpose({ focusNewReminder, focusReminderList })

function showDate(value: string) {
  return formatter.format(new Date(value))
}

function tick() {
  now.value = Date.now()
}

let timer: number | undefined
onMounted(() => {
  tick()
  timer = window.setInterval(tick, 1000)
  document.addEventListener('visibilitychange', tick)
  void loadReminders()
})
onUnmounted(() => {
  window.clearInterval(timer)
  document.removeEventListener('visibilitychange', tick)
})

async function loadReminders() {
  if (loading.value) return
  loading.value = true
  loadError.value = ''
  try {
    reminders.value = await api<Reminder[]>('/reminders')
    tick()
  } catch (error) {
    loadError.value = errorText(error)
  } finally {
    loading.value = false
  }
}

function clearValidation(field: 'title' | 'time') {
  if (validation.value?.field === field) validation.value = undefined
}

function rejectField(field: 'title' | 'time', message: string) {
  validation.value = { field, message }
  void nextTick(() => (field === 'title' ? titleInput : timeInput).value?.focus())
}

async function addReminder() {
  if (busy.value) return
  validation.value = undefined
  saveError.value = ''
  notice.value = ''
  const text = title.value.trim()
  if (!text || Array.from(text).length > 120) {
    rejectField('title', '请输入 1 至 120 字的提醒标题。')
    return
  }

  const date = new Date(localTime.value)
  if (!Number.isFinite(date.getTime()) || date.getTime() <= Date.now() || date.getUTCFullYear() > 9999) {
    rejectField('time', '请选择晚于当前时间的有效提醒时间。')
    return
  }
  const adjusted = new Date(date.getTime() - date.getTimezoneOffset() * 60_000)
  if (!adjusted.toISOString().startsWith(localTime.value)) {
    rejectField('time', '这个本地时间不可用，请选择其他时间。')
    return
  }

  saving.value = true
  try {
    const item = await post<Reminder>('/reminders', { title: text, dueAt: date.toISOString() })
    reminders.value = [...reminders.value, item].sort((a, b) => Date.parse(a.dueAt) - Date.parse(b.dueAt))
    title.value = ''
    localTime.value = ''
    if (filter.value !== 'all') filter.value = 'upcoming'
    notice.value = '提醒已添加。'
    if (loadError.value) void loadReminders()
    void nextTick(() => titleInput.value?.focus())
  } catch (error) {
    saveError.value = errorText(error)
  } finally {
    saving.value = false
  }
}

async function changeReminder(item: Reminder, action: 'complete' | 'delete') {
  if (busy.value) return
  if (action === 'delete' && !await confirmAction('删除提醒', `删除「${item.title}」后将无法恢复。`, '删除')) return
  const trigger = document.activeElement
  changing.value = item.id
  rowError.value = ''
  notice.value = ''
  const path = `/reminders/${encodeURIComponent(item.id)}`
  try {
    if (action === 'complete') {
      const updated = await post<Reminder>(`${path}/complete`)
      reminders.value = reminders.value.map((current) => current.id === item.id ? updated : current)
      notice.value = '提醒已完成。'
    } else {
      await api(path, { method: 'DELETE' })
      reminders.value = reminders.value.filter((current) => current.id !== item.id)
      notice.value = '提醒已删除。'
    }
    void nextTick(() => listHeading.value?.focus())
  } catch (error) {
    rowError.value = errorText(error)
    if (error instanceof ApiError && error.status === 404) void loadReminders()
    else if (trigger instanceof HTMLElement) void nextTick(() => trigger.focus())
  } finally {
    changing.value = ''
  }
}
</script>

<template>
  <main class="reminder-workspace" aria-labelledby="reminder-title">
    <div class="reminder-content">
      <header class="reminder-heading">
        <span class="reminder-emblem" aria-hidden="true"><Bell :size="25" /></span>
        <div>
          <h1 id="reminder-title">定时提醒</h1>
          <p>设置一次性提醒。提醒到期后会显示在此页，时间以当前设备的时区为准。</p>
        </div>
      </header>

      <form class="reminder-form" novalidate @submit.prevent="addReminder">
        <div class="reminder-field">
          <label for="reminder-name">提醒事项</label>
          <input
            id="reminder-name" ref="titleInput" v-model="title" type="text" required
            placeholder="例如：整理项目周报" autocomplete="off" :disabled="saving"
            :aria-invalid="validation?.field === 'title' || undefined"
            :aria-describedby="validation?.field === 'title' ? 'reminder-validation' : undefined"
            @input="clearValidation('title')"
          />
        </div>
        <div class="reminder-field">
          <label for="reminder-time">提醒时间</label>
          <input
            id="reminder-time" ref="timeInput" v-model="localTime" type="datetime-local" required
            :disabled="saving" :aria-invalid="validation?.field === 'time' || undefined"
            :aria-describedby="validation?.field === 'time' ? 'reminder-validation' : undefined"
            @input="clearValidation('time')"
          />
        </div>
        <button type="submit" class="reminder-add" :disabled="busy">
          <Plus :size="17" aria-hidden="true" />{{ saving ? '添加中…' : '添加提醒' }}
        </button>
        <div class="reminder-presets" role="group" aria-label="快捷时间预设">
          <button
            v-for="preset in quickPresets"
            :key="preset.key"
            type="button"
            class="reminder-preset-chip"
            :disabled="saving"
            @click="applyQuickPreset(preset.key)"
          >
            {{ preset.label }}
          </button>
        </div>
        <p v-if="validation" id="reminder-validation" class="reminder-form-error" role="alert">{{ validation.message }}</p>
        <p v-else-if="saveError" class="reminder-form-error" role="alert">{{ saveError }}</p>
      </form>

      <section id="reminder-list" class="reminder-list" aria-labelledby="reminder-list-title">
        <div class="reminder-list-heading">
          <h2 id="reminder-list-title" ref="listHeading" tabindex="-1">{{ selectedGroup?.label ?? '我的提醒' }}</h2>
          <p class="reminder-due-message" role="status">
            <template v-if="dueCount"><BellRing :size="16" aria-hidden="true" />{{ dueCount }} 条提醒已到期</template>
          </p>
          <p class="sr-only" role="status">{{ notice }}</p>
        </div>
        <p v-if="rowError" class="reminder-list-error" role="alert">{{ rowError }}</p>
        <p v-if="loading" class="reminder-empty" role="status">正在加载提醒…</p>
        <div v-else-if="loadError" class="reminder-empty">
          <p role="alert">{{ loadError }}</p>
          <button type="button" class="reminder-action" :disabled="busy" @click="loadReminders">重新加载</button>
        </div>
        <p v-if="!loading && !loadError && !visibleGroups.length" class="reminder-empty">{{ selectedGroup?.empty ?? '暂无提醒。添加事项和时间，开始创建提醒。' }}</p>
        <template v-if="visibleGroups.length">
          <section
            v-for="group in visibleGroups" :key="group.key"
            class="reminder-group" :class="`reminder-group--${group.key}`"
            :aria-labelledby="filter === 'all' ? `reminder-group-${group.key}` : undefined"
          >
            <h3 v-if="filter === 'all'" :id="`reminder-group-${group.key}`"><component :is="group.icon" :size="15" aria-hidden="true" />{{ group.label }}</h3>
            <TransitionGroup name="reminder-item" tag="ul">
              <li
                v-for="item in group.items"
                :key="item.id"
                class="reminder-row"
                :class="{ 'reminder-row--due': group.key === 'due' }"
              >
                <div class="reminder-details">
                  <strong>{{ item.title }}</strong>
                  <div class="reminder-meta">
                    <time :datetime="item.dueAt">{{ showDate(item.dueAt) }}</time>
                    <span v-if="!item.completedAt" class="reminder-countdown" :class="{ 'reminder-countdown--due': group.key === 'due' }">
                      {{ formatCountdown(item.dueAt, now) }}
                    </span>
                  </div>
                </div>
                <div class="reminder-actions">
                  <button
                    v-if="!item.completedAt" type="button" class="reminder-action"
                    :aria-label="`完成提醒：${item.title}`" :disabled="busy"
                    @click="changeReminder(item, 'complete')"
                  ><Check :size="16" aria-hidden="true" />完成</button>
                  <button
                    type="button" class="reminder-action reminder-delete" title="删除提醒"
                    :aria-label="`删除提醒：${item.title}`" :disabled="busy"
                    @click="changeReminder(item, 'delete')"
                  ><Trash2 :size="16" aria-hidden="true" /></button>
                </div>
              </li>
            </TransitionGroup>
          </section>
        </template>
      </section>
    </div>
  </main>
</template>

<style scoped>
.reminder-workspace {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  scrollbar-gutter: stable;
}

.reminder-content {
  width: min(100%, 920px);
  margin-inline: auto;
  padding: clamp(26px, 5.5vw, 68px) clamp(16px, 4vw, 42px) 50px;
}

.reminder-heading {
  display: flex;
  align-items: flex-start;
  gap: 15px;
  margin-bottom: 28px;
}

.reminder-emblem {
  display: grid;
  flex: 0 0 48px;
  aspect-ratio: 1;
  place-items: center;
  border: 1px solid var(--line);
  border-radius: 13px;
  background: var(--white);
  color: var(--accent-strong);
}

.reminder-heading h1 {
  margin: 0;
  color: var(--ink);
  font-size: clamp(28px, 4vw, 40px);
  line-height: 1.2;
}

.reminder-heading p {
  margin: 7px 0 0;
  color: var(--muted);
  line-height: 1.65;
}

.reminder-form {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(194px, 0.66fr) auto;
  align-items: end;
  gap: 12px;
  padding: 17px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--white);
}

.reminder-field {
  display: grid;
  min-width: 0;
  gap: 7px;
}

.reminder-field label {
  color: var(--ink);
  font-weight: 650;
}

.reminder-field input {
  width: 100%;
  min-width: 0;
  height: 42px;
  padding: 0 10px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--paper);
  color: var(--ink);
  font: inherit;
}

.reminder-field input::placeholder {
  color: var(--muted);
}

.reminder-field input[aria-invalid='true'] {
  border-color: var(--waiting);
}

.reminder-field input[type='datetime-local'],
.reminder-details time {
  font-family: var(--number-font);
}

.reminder-add,
.reminder-action {
  display: inline-flex;
  min-height: 42px;
  align-items: center;
  justify-content: center;
  gap: 5px;
  padding: 0 12px;
  border: 1px solid var(--line);
  border-radius: 8px;
  white-space: nowrap;
}

.reminder-add {
  min-width: 110px;
  border-color: var(--accent);
  background: var(--accent);
  color: var(--paper);
  font-weight: 700;
}

.reminder-action {
  background: var(--white);
  color: var(--ink);
}

.reminder-add:not(:disabled):hover,
.reminder-add:not(:disabled):active {
  background: var(--accent-strong);
  color: var(--paper);
}

.reminder-action:not(:disabled):hover,
.reminder-action:not(:disabled):active {
  border-color: var(--accent);
  background: var(--accent-soft);
}

.reminder-workspace button:not(:disabled) {
  cursor: pointer;
}

.reminder-workspace button:disabled {
  cursor: default;
  opacity: .6;
}

.reminder-workspace :is(button, input, h2):focus-visible {
  outline: 2px solid var(--focus);
  outline-offset: 2px;
}

.reminder-form-error,
.reminder-list-error {
  grid-column: 1 / -1;
  margin: 0;
  color: var(--waiting);
  line-height: 1.6;
}

.reminder-list {
  margin-top: 30px;
}

.reminder-list-heading {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  justify-content: space-between;
  gap: 4px 12px;
  margin-bottom: 13px;
}

.reminder-list-heading h2 {
  margin: 0;
  font-size: 20px;
}

.reminder-due-message {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin: 0;
  color: var(--waiting);
}

.reminder-empty {
  display: grid;
  justify-items: start;
  gap: 10px;
  margin: 0;
  padding: 18px;
  border: 1px solid var(--line);
  border-radius: 10px;
  color: var(--muted);
  line-height: 1.6;
}

.reminder-empty p {
  margin: 0;
}

.reminder-group + .reminder-group {
  margin-top: 21px;
}

.reminder-group h3 {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0 0 8px;
  color: var(--muted);
  font-size: 13px;
}

.reminder-group--due h3 {
  color: var(--waiting);
}

.reminder-group--completed h3 {
  color: var(--signal);
}

.reminder-group ul {
  overflow: hidden;
  margin: 0;
  padding: 0;
  border: 1px solid var(--line);
  border-radius: 10px;
  list-style: none;
}

.reminder-row {
  display: flex;
  min-height: 64px;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 10px 8px 14px;
  background: var(--white);
}

.reminder-row + .reminder-row {
  border-top: 1px solid var(--line);
}

.reminder-details {
  display: grid;
  min-width: 0;
  gap: 4px;
}

.reminder-details strong {
  overflow-wrap: anywhere;
}

.reminder-details time {
  color: var(--muted);
  font-size: 12px;
}

.reminder-actions {
  display: flex;
  flex: 0 0 auto;
  gap: 4px;
}

.reminder-delete {
  width: 42px;
  padding: 0;
}

.reminder-delete:not(:disabled):hover {
  color: var(--waiting);
}

.reminder-presets {
  grid-column: 1 / -1;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.reminder-preset-chip {
  min-height: 30px;
  padding: 2px 11px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--paper);
  color: var(--muted);
  font-size: 12px;
  font-weight: 600;
  transition: border-color 160ms ease, background-color 160ms ease, color 160ms ease, transform 150ms ease;
}

.reminder-preset-chip:not(:disabled):hover {
  border-color: var(--accent);
  background: var(--accent-soft);
  color: var(--accent-strong);
  transform: translateY(-1px);
}

.reminder-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.reminder-countdown {
  display: inline-flex;
  align-items: center;
  padding: 1px 7px;
  border-radius: 999px;
  background: var(--accent-soft);
  color: var(--accent-strong);
  font-size: 11px;
  font-weight: 640;
}

.reminder-countdown--due {
  background: color-mix(in srgb, var(--waiting) 18%, transparent);
  color: var(--waiting);
}

.reminder-row--due {
  box-shadow: inset 3px 0 0 var(--waiting);
  animation: reminder-due-pulse 2.6s ease-in-out infinite;
}

.reminder-item-enter-active,
.reminder-item-leave-active {
  transition: opacity 220ms ease, transform 220ms ease;
}

.reminder-item-enter-from {
  opacity: 0;
  transform: translateY(6px);
}

.reminder-item-leave-to {
  opacity: 0;
  transform: translateX(12px);
}

@keyframes reminder-due-pulse {
  0%, 100% { background-color: var(--glass-strong); }
  50% { background-color: color-mix(in srgb, var(--waiting) 7%, var(--glass-strong)); }
}

@media (prefers-reduced-motion: reduce) {
  .reminder-row--due { animation: none; }
  .reminder-item-enter-active,
  .reminder-item-leave-active { transition: none; }
}

@media (max-width: 690px) {
  .reminder-form {
    grid-template-columns: minmax(0, 1fr);
    justify-items: stretch;
  }

  .reminder-add {
    justify-self: start;
  }
}

@media (max-width: 360px) {
  .reminder-content {
    padding-inline: 12px;
  }

  .reminder-heading {
    gap: 9px;
  }

  .reminder-row {
    gap: 6px;
    padding-inline: 8px;
  }

  .reminder-action:not(.reminder-delete) {
    padding-inline: 7px;
  }
}
</style>
