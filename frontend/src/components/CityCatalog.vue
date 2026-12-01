<script setup lang="ts">
import { ArrowLeft, ArrowUpRight, MessageCircle } from '@lucide/vue'
import { computed, nextTick, onMounted, ref } from 'vue'
import { api, errorText, type CityDetail, type CitySummary } from '../api'
import CityGuideCityForm from './CityGuideCityForm.vue'
import CityLandmark from './CityLandmark.vue'

const emit = defineEmits<{ ask: [city: CitySummary]; guide: [city: string] }>()
const cities = ref<CitySummary[]>([])
const guideOpen = ref(false)
const guideTrigger = ref<HTMLButtonElement>()
const selected = ref<CityDetail>()
const pendingSlug = ref('')
const loading = ref(false)
const listError = ref('')
const detailError = ref('')
const detailHeading = ref<HTMLHeadingElement>()
const cityList = ref<HTMLElement>()
const activeTopic = ref(0)
let detailVersion = 0
let selectedSlug = ''

const statusText = computed(() => {
  switch (selected.value?.knowledgeStatus) {
    case 'UNCONFIGURED': return '模型尚未配置。可以打开问答编辑问题。'
    case 'PENDING': return '正在建立向量索引。稍后可刷新问答状态。'
    case 'FAILED': return '城市索引暂不可用，问答框可以编辑问题。'
    default: return ''
  }
})

async function loadCities() {
  if (loading.value) return
  loading.value = true
  listError.value = ''
  try {
    cities.value = await api<CitySummary[]>('/cities')
  } catch (error) {
    listError.value = errorText(error)
  } finally {
    loading.value = false
  }
}

async function openCity(slug: string) {
  const version = ++detailVersion
  selectedSlug = slug
  pendingSlug.value = slug
  detailError.value = ''
  try {
    const detail = await api<CityDetail>(`/cities/${encodeURIComponent(slug)}`)
    if (version !== detailVersion) return
    const opening = !selected.value
    selected.value = detail
    activeTopic.value = 0
    cities.value = cities.value.map(city => city.slug === detail.slug ? { ...city, knowledgeStatus: detail.knowledgeStatus } : city)
    if (opening) nextTick(() => detailHeading.value?.focus())
  } catch (error) {
    if (version === detailVersion) detailError.value = errorText(error)
  } finally {
    if (version === detailVersion) pendingSlug.value = ''
  }
}

function closeCity() {
  detailVersion += 1
  selected.value = undefined
  pendingSlug.value = ''
  detailError.value = ''
  nextTick(() => {
    const card = cityList.value?.closest('.city-catalog-content')?.querySelector<HTMLElement>(`[data-city-slug="${CSS.escape(selectedSlug)}"]`)
    ;(card ?? cityList.value)?.focus()
  })
}

function closeGuide() {
  guideOpen.value = false
  void nextTick(() => guideTrigger.value?.focus())
}

function jumpToTopic(index: number) {
  activeTopic.value = index
  const target = document.getElementById(`city-topic-${index}`)
  if (!target) return
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  target.scrollIntoView({ behavior: reduced ? 'auto' : 'smooth', block: 'start' })
}

onMounted(() => { void loadCities() })
</script>

<template>
  <main class="city-catalog" aria-label="城市认知">
    <Transition name="stage" mode="out-in">
      <div v-if="!selected" key="grid" class="city-catalog-content">
        <header class="city-catalog-heading">
          <h1 ref="cityList" tabindex="-1">城市认知</h1>
          <p>选择一座城市，浏览资料或进入 AI 问答。</p>
          <button ref="guideTrigger" type="button" class="secondary-button more-cities-button"
            :aria-expanded="guideOpen" :aria-controls="guideOpen ? 'more-cities-form' : undefined"
            @click="guideOpen ? closeGuide() : guideOpen = true">
            <MessageCircle :size="17" /> 更多城市查询
          </button>
          <CityGuideCityForm v-if="guideOpen" id="more-cities-form" submit-label="开始问答"
            @submit="emit('guide', $event)" @cancel="closeGuide" />
        </header>
        <p v-if="loading" class="loading-note" role="status">正在打开城市名片…</p>
        <p v-else-if="listError" class="form-error" role="alert">{{ listError }} <button class="text-button" type="button" @click="loadCities">重试</button></p>
        <p v-if="detailError" class="form-error" role="alert">{{ detailError }}</p>
        <div class="city-card-grid">
          <button
            v-for="city in cities"
            :key="city.slug"
            type="button"
            class="city-card"
            :aria-label="city.name + '城市名片'"
            :aria-busy="pendingSlug === city.slug"
            :data-city-slug="city.slug"
            @click="openCity(city.slug)"
          >
            <CityLandmark :slug="city.slug" />
            <span class="city-card-copy">
              <strong>{{ city.name }}</strong>
              <ArrowUpRight :size="17" aria-hidden="true" />
              <small>{{ city.landmark }}</small>
            </span>
          </button>
        </div>
      </div>
      <div v-else key="profile" class="city-catalog-content city-profile">
        <button type="button" class="secondary-button city-return" @click="closeCity"><ArrowLeft :size="16" /> 返回城市名片</button>
        <header class="city-profile-heading">
          <CityLandmark :slug="selected.slug" />
          <div>
            <h1 ref="detailHeading" tabindex="-1">{{ selected.name }}</h1>
            <p>{{ selected.summary }}</p>
            <button type="button" class="primary-button" @click="emit('ask', selected)"><MessageCircle :size="17" /> 问问{{ selected.name }}</button>
            <div v-if="statusText" class="city-profile-state">
              <p role="status">{{ statusText }}</p>
              <button type="button" class="text-button" :disabled="!!pendingSlug" @click="openCity(selected.slug)">{{ pendingSlug ? '正在刷新…' : '刷新问答状态' }}</button>
            </div>
          </div>
        </header>
        <nav v-if="selected.sections.length > 1" class="city-topic-nav" aria-label="城市主题目录">
          <button
            v-for="(section, index) in selected.sections"
            :key="section.topic"
            type="button"
            class="city-topic-pill"
            :aria-pressed="activeTopic === index"
            @click="jumpToTopic(index)"
          >
            {{ section.topic }}
          </button>
        </nav>
        <p v-if="detailError" class="form-error" role="alert">{{ detailError }}</p>
        <section v-for="(section, index) in selected.sections" :id="`city-topic-${index}`" :key="section.topic" class="city-topic">
          <h2>{{ section.topic }}</h2>
          <article v-for="item in section.items" :key="item.title + item.sourceUrl">
            <h3>{{ item.title }}</h3>
            <p>{{ item.text }}</p>
            <a v-if="/^https?:\/\//i.test(item.sourceUrl)" :href="item.sourceUrl" target="_blank" rel="noopener noreferrer">{{ item.sourceTitle }} <ArrowUpRight :size="13" /></a>
            <small>核验于 {{ item.verifiedAt }}</small>
          </article>
        </section>
      </div>
    </Transition>
  </main>
</template>

<style scoped>
.more-cities-button { margin-block: 12px; }
#more-cities-form { max-width: 560px; text-align: start; }
.city-catalog { position: relative; z-index: 1; min-height: 0; flex: 1; overflow: auto; padding: clamp(22px, 4vw, 52px); }
.city-catalog-content { max-width: 960px; margin-inline: auto; }
.city-catalog-heading { margin-bottom: 24px; }
.city-catalog h1 { font-family: var(--feature-type); font-size: clamp(30px, 4vw, 53px); font-weight: 700; line-height: 1.2; }
.city-catalog h1:focus { outline: none; }
.city-catalog-heading p, .city-profile-heading p { color: var(--muted); line-height: 1.65; }
.city-catalog-heading p { margin-top: 7px; }
.city-card-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 178px), 1fr)); gap: 14px; }
.city-card {
  overflow: hidden;
  padding: 0;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--glass-strong);
  color: var(--ink);
  text-align: left;
  backdrop-filter: blur(10px);
  -webkit-backdrop-filter: blur(10px);
  box-shadow: var(--card-shadow), inset 0 1px 0 var(--glass-highlight);
  transition: transform 200ms cubic-bezier(.22, .72, .24, 1), border-color 200ms ease, box-shadow 200ms ease;
}
.city-card:hover { transform: translateY(-4px); border-color: var(--accent); box-shadow: var(--card-hover-shadow), inset 0 1px 0 var(--glass-highlight); }
.city-card:active { transform: translateY(0) scale(.985); }
.city-card-copy { display: grid; grid-template-columns: 1fr auto; gap: 3px 6px; align-items: center; padding: 12px 14px; }
.city-card-copy strong { font-family: var(--feature-type); font-size: 22px; line-height: 1; }
.city-card-copy svg { color: var(--accent); transition: transform 200ms ease; }
.city-card:hover .city-card-copy svg { transform: translate(2px, -2px); }
.city-card-copy small { grid-column: 1/-1; color: var(--muted); }
.city-return { margin-bottom: 16px; }
.city-profile-heading { display: grid; align-items: center; grid-template-columns: minmax(140px, 30%) 1fr; gap: clamp(15px, 3vw, 31px); margin-bottom: 18px; padding-bottom: 22px; border-bottom: 1px solid var(--line); }
.city-profile-heading .city-landmark { height: 160px; border-radius: 14px; border: 1px solid var(--line); }
.city-profile-heading .primary-button { margin-top: 12px; }
.city-profile-state p { margin-top: 8px; }
.city-topic-nav {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 14px;
}
.city-topic-pill {
  min-height: 34px;
  padding: 4px 12px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--glass-bg);
  color: var(--muted);
  font-size: 13px;
  font-weight: 600;
  transition: border-color 180ms ease, background-color 180ms ease, color 180ms ease, transform 150ms ease;
}
.city-topic-pill:hover { border-color: var(--accent); color: var(--ink); transform: translateY(-1px); }
.city-topic-pill[aria-pressed='true'] {
  border-color: var(--accent);
  background: var(--accent-soft);
  color: var(--accent-strong);
}
.city-topic { padding-block: 17px; border-bottom: 1px solid var(--line); scroll-margin-top: 16px; }
.city-topic h2 { margin-bottom: 11px; font-family: var(--feature-type); font-size: 23px; }
.city-topic article {
  margin: 12px 0;
  padding: 13px 15px;
  border: 1px solid var(--line);
  border-left: 3px solid var(--accent);
  border-radius: 11px;
  background: var(--glass-bg);
  box-shadow: var(--card-shadow);
}
.city-topic h3 { font-size: 15px; }
.city-topic p { margin: 4px 0 6px; line-height: 1.75; }
.city-topic a { margin-right: 8px; color: var(--accent-strong); overflow-wrap: anywhere; }
.city-topic small { color: var(--muted); }
@media (max-width: 560px) {
  .city-catalog { padding-inline: 15px; }
  .city-card-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .city-profile-heading { grid-template-columns: 1fr; }
  .city-profile-heading .city-landmark { height: 120px; }
}
@media (prefers-reduced-motion: reduce) { .city-card:hover { transform: none; } }
</style>
