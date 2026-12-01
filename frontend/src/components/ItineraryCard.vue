<script setup lang="ts">
import { Check, ChevronDown, Copy, MapPin, Route, Wallet } from '@lucide/vue'
import { computed, ref, useId } from 'vue'
import type { Message } from '../api'
import { yuan } from '../workspace'

const props = defineProps<{ plan: NonNullable<Message['plan']> }>()
const id = useId()
const expandedDays = ref<Set<number>>(new Set(props.plan.days[0] ? [props.plan.days[0].day] : []))
const copyState = ref<'idle' | 'success' | 'failure'>('idle')
const canCopy = typeof navigator.clipboard?.writeText === 'function'
const allExpanded = computed(() => props.plan.days.length > 0 && props.plan.days.every((day) => expandedDays.value.has(day.day)))

const budgetMeter = computed(() => {
  const context = props.plan.budgetContext
  if (!context || context.amountCents == null) return null
  const limitCny = context.amountCents * (context.perPerson ? context.people : 1) / 100
  if (limitCny <= 0) return null
  const ratio = Math.min(100, Math.round((props.plan.totalEstimatedCny / limitCny) * 100))
  return {
    ratio,
    over: context.deficitCents > 0,
    limitCny,
  }
})

const budgetTotalForItems = computed(() =>
  props.plan.budget.reduce((sum, entry) => sum + Math.max(0, entry.estimatedCny), 0) || props.plan.totalEstimatedCny || 1,
)

const budgetNotes = computed(() => {
  const context = props.plan.budgetContext
  if (!context) return []
  const scope = context.railCents == null ? '仅目的地开销' : '含已计铁路费用'
  const notes = [`${context.people} 人合计 · ${scope}`]
  if (context.amountCents != null) {
    const groupLimit = context.amountCents * (context.perPerson ? context.people : 1) / 100
    const individual = context.perPerson ? `（每人 ${yuan(context.amountCents / 100)}）` : ''
    notes.push(`${context.hardCap ? '预算上限' : '参考预算'} ${yuan(groupLimit)}${individual}`)
  }
  if (context.deficitCents > 0) notes.push(`超出预算 ${yuan(context.deficitCents / 100)}`)
  else if (context.remainingCents != null) notes.push(`预算结余 ${yuan(context.remainingCents / 100)}`)
  return notes
})

function toggleDay(day: number) {
  const next = new Set(expandedDays.value)
  if (next.has(day)) next.delete(day)
  else next.add(day)
  expandedDays.value = next
}

function toggleAllDays() {
  expandedDays.value = allExpanded.value
    ? new Set()
    : new Set(props.plan.days.map((day) => day.day))
}

function itemShare(estimatedCny: number) {
  return Math.min(100, Math.max(4, Math.round((Math.max(0, estimatedCny) / budgetTotalForItems.value) * 100)))
}

async function copyTrip() {
  const { destination, summary, days, budget, totalEstimatedCny } = props.plan
  const itinerary = days.flatMap((day) => [
    `第 ${day.day} 天 · ${day.title}`,
    ...day.activities.map((activity) => `- ${activity}`),
  ])
  const costs = budget.length
    ? [`预算估算 ${yuan(totalEstimatedCny)}`, ...budget.map((entry) => `${entry.item} ${yuan(entry.estimatedCny)}`)]
    : []
  try {
    await navigator.clipboard.writeText([`${destination} · ${days.length} 天`, summary, props.plan.railSummary ?? '', ...itinerary, '', ...costs, ...budgetNotes.value].join('\n').trim())
    copyState.value = 'success'
  } catch {
    copyState.value = 'failure'
  }
}
</script>

<template>
  <section class="trip-card" aria-label="旅行行程">
    <header class="trip-card-header">
      <span class="trip-pin"><MapPin :size="24" /></span>
      <div class="trip-heading"><h2>{{ plan.destination }}</h2><span><Route :size="14" /> {{ plan.days.length }} 天行程</span></div>
      <div class="trip-header-actions">
        <button v-if="plan.days.length > 1" type="button" class="trip-copy trip-expand-all" @click="toggleAllDays">
          {{ allExpanded ? '收起全部' : '全部展开' }}
        </button>
        <button v-if="canCopy" type="button" class="trip-copy" @click="copyTrip">
          <Check v-if="copyState === 'success'" :size="16" /><Copy v-else :size="16" />
          {{ copyState === 'success' ? '已复制' : '复制行程' }}
        </button>
      </div>
    </header>
    <p v-if="copyState !== 'idle'" class="trip-copy-status" :class="{ 'sr-only': copyState === 'success' }" role="status">{{ copyState === 'success' ? '行程已复制' : '无法复制到剪贴板，请检查浏览器权限。' }}</p>
    <p v-if="plan.summary" class="trip-summary">{{ plan.summary }}</p>
    <p v-if="plan.railSummary" class="trip-summary">{{ plan.railSummary }}</p>
    <ol v-if="plan.days.length" class="trip-days">
      <li v-for="day in plan.days" :key="day.day" class="trip-day" :class="{ 'trip-day--open': expandedDays.has(day.day) }">
        <h3>
          <button type="button" class="trip-day-toggle" :aria-expanded="expandedDays.has(day.day)" :aria-controls="`${id}-day-${day.day}`" @click="toggleDay(day.day)">
            <span class="trip-day-marker">{{ day.day }}</span><span class="trip-day-title">{{ day.title }}</span><ChevronDown :size="18" class="trip-chevron" aria-hidden="true" />
          </button>
        </h3>
        <div :id="`${id}-day-${day.day}`" class="trip-day-content" :inert="!expandedDays.has(day.day)">
          <div><ul><li v-for="(activity, index) in day.activities" :key="index">{{ activity }}</li></ul></div>
        </div>
      </li>
    </ol>
    <div v-if="budgetNotes.length" class="trip-budget-notes"><p v-for="note in budgetNotes" :key="note">{{ note }}</p></div>
    <div v-if="budgetMeter" class="trip-budget-meter" :class="{ 'trip-budget-meter--over': budgetMeter.over }">
      <div class="trip-budget-track" role="progressbar" :aria-valuenow="budgetMeter.ratio" aria-valuemin="0" aria-valuemax="100" :aria-label="`预算使用占比 ${budgetMeter.ratio}%`">
        <span :style="{ width: `${budgetMeter.ratio}%` }"></span>
      </div>
    </div>
    <details v-if="plan.budget.length" class="budget trip-budget">
      <summary><Wallet :size="18" /> 预算估算 <strong>{{ yuan(plan.totalEstimatedCny) }}</strong><ChevronDown :size="17" class="trip-chevron" /></summary>
      <dl>
        <div v-for="(entry, index) in plan.budget" :key="index" class="trip-budget-item">
          <div class="trip-budget-row"><dt>{{ entry.item }}</dt><dd>{{ yuan(entry.estimatedCny) }}</dd></div>
          <div class="trip-budget-item-bar" aria-hidden="true"><span :style="{ width: `${itemShare(entry.estimatedCny)}%` }"></span></div>
        </div>
      </dl>
    </details>
  </section>
</template>

<style scoped>
.trip-header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}
.trip-header-actions .trip-copy {
  margin-left: 0;
}
.trip-budget-meter {
  padding: 0 clamp(12px, 3vw, 20px) 12px;
}
.trip-budget-track {
  overflow: hidden;
  height: 7px;
  border-radius: 999px;
  background: var(--progress-track);
}
.trip-budget-track span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--progress-fill);
  transition: width 360ms cubic-bezier(.22, .72, .24, 1);
}
.trip-budget-meter--over .trip-budget-track span {
  background: var(--progress-over);
}
.trip-budget-item {
  display: grid !important;
  gap: 5px;
}
.trip-budget-row {
  display: flex;
  justify-content: space-between;
  gap: 10px;
}
.trip-budget-item-bar {
  overflow: hidden;
  height: 4px;
  border-radius: 999px;
  background: var(--progress-track);
}
.trip-budget-item-bar span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--accent);
}
</style>
