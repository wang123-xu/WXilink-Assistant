<script setup lang="ts">
import {
  ArrowDown, ArrowLeft, ArrowRight, ArrowUp, BookOpen, AudioLines, Check, Clock3, Compass, Landmark,
  History, LayoutPanelTop, MessageCircle, Moon, PanelRight, Plus, Search, Shield, Smartphone, Square, Sun, Trash2, X,
} from '@lucide/vue'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import {
  api, ApiError, errorText, post, resetCsrf, streamTurn,
  type Citation, type CityGuideStatus, type CitySummary, type Conversation, type ConversationDetail, type Message, type Mode, type User,
} from './api'
import { confirmAction } from './confirmAction'
import CityCatalog from './components/CityCatalog.vue'
import CityGuideCityForm from './components/CityGuideCityForm.vue'
import ConfirmDialog from './components/ConfirmDialog.vue'
import ConversationSignal from './components/ConversationSignal.vue'
import ExploreHome from './components/ExploreHome.vue'
import MessageBubble from './components/MessageBubble.vue'
import OrbitHome from './components/OrbitHome.vue'
import ReminderPanel from './components/ReminderPanel.vue'
import WechatPanel from './components/WechatPanel.vue'
import WorkspaceScenery from './components/WorkspaceScenery.vue'
import { modes, reminderFilters, shortDate, type ReminderFilter } from './workspace'

const user = ref<User>()
const authLoading = ref(true)
const authError = ref('')
type Planet = Exclude<Mode, 'KNOWLEDGE' | 'CITY_GUIDE'> | 'SCHEDULE' | 'WECHAT'
const page = ref<'home' | 'chat' | 'cities' | 'wechat' | 'schedule'>('home')
const homeIntro = ref(true)
const citySlug = ref<string>()
const city = ref<CitySummary>()
const guideCity = ref<string>()
const guideStatus = ref<CityGuideStatus>()
const editingGuideCity = ref(false)
const guideCityTrigger = ref<HTMLButtonElement>()
const refreshingCity = ref(false)
const hasDock = computed(() => page.value === 'chat' || page.value === 'cities' || page.value === 'schedule')
const reminderPanel = ref<InstanceType<typeof ReminderPanel>>()
const reminderFilter = ref<ReminderFilter>('all')
const dueReminderCount = ref(0)
const cityModeKey = 'wxassistant.city-mode'
const operatorHost = ['localhost', '127.0.0.1', '[::1]', '::1'].includes(window.location.hostname)
const operatorUrl = `http://127.0.0.1:${import.meta.env.VITE_ADMIN_PORT || '8091'}/admin`
const operatorInfo = ref<HTMLDialogElement>()
const daylight = ref(readCityMode())
const threadHeading = ref<HTMLElement>()
const defaultMode: Mode = 'CHAT'
const mode = ref<Mode>(defaultMode)
const isCityChat = computed(() => mode.value === 'CITY' || mode.value === 'CITY_GUIDE')
const currentMode = computed(() => modes[mode.value])
const inputLimit = 4000
const conversations = ref<Conversation[]>([])
const conversation = ref<ConversationDetail>()
const selectedId = ref<Conversation['id']>()
const historyLoading = ref(false)
const historyError = ref('')
const messagesLoading = ref(false)
const workError = ref('')
const draft = ref('')
type ToolsView = 'tools' | 'history'
const desktop = window.matchMedia('(min-width: 861px)')
const wide = ref(desktop.matches)
const dockCollapsed = ref(true)
const mobileDockOpen = ref(false)
const toolsView = ref<ToolsView>('history')
const toolsDock = ref<HTMLElement>()
const toolsTrigger = ref<HTMLButtonElement>()
const dockExpanded = computed(() => wide.value ? !dockCollapsed.value : mobileDockOpen.value)
let lastDockTrigger: HTMLElement | undefined
const historyFilter = ref('')
const historySearchOpen = ref(false)
const historyInput = ref<HTMLInputElement>()
const chatScroll = ref<HTMLElement>()
const composer = ref<HTMLTextAreaElement>()
const citationDialog = ref<HTMLDialogElement>()
const citation = ref<Citation>()
const pendingUser = ref<Message>()
const streamText = ref('')
const sending = ref(false)
const atBottom = ref(true)
const emptyWorkspace = computed(() => !conversation.value && !pendingUser.value && !messagesLoading.value)
const modelWelcome = computed(() => mode.value === 'CHAT' && emptyWorkspace.value)
const signalReplySize = computed(() => {
  if (sending.value) return streamText.value.length
  const latest = conversation.value?.messages.at(-1)
  return latest?.role.toUpperCase() === 'ASSISTANT' ? latest.content.length : 0
})
const botActivity = computed<'idle' | 'typing' | 'thinking' | 'streaming' | 'error'>(() => {
  if (workError.value) return 'error'
  if (sending.value) return streamText.value ? 'streaming' : 'thinking'
  if (draft.value.trim()) return 'typing'
  return 'idle'
})
const modeOrder = ['CHAT', 'TRAVEL'] as const
const modeHints = { CHAT: '写作、分析与代码', TRAVEL: '生成行程与预算' }
const scopedConversations = computed(() => conversations.value.filter(item => {
  if (page.value === 'cities') return item.mode === 'CITY' || item.mode === 'CITY_GUIDE'
  if (mode.value === 'CITY_GUIDE') return item.mode === 'CITY_GUIDE' && item.cityName === guideCity.value
  if (mode.value === 'CITY') return item.mode === 'CITY' && item.citySlug === citySlug.value
  if (mode.value === 'CHAT') return item.mode === 'CHAT' || item.mode === 'KNOWLEDGE'
  return item.mode === mode.value
}))
const filteredConversations = computed(() => {
  const filter = historyFilter.value.trim().toLowerCase()
  return scopedConversations.value.filter(item => (item.title + ' ' + (item.cityName ?? '')).toLowerCase().includes(filter))
})
const historyLabel = computed(() => {
  if (page.value === 'cities' || isCityChat.value) return '历史城市问答'
  return mode.value === 'TRAVEL' ? '历史行程' : '聊天历史'
})
const cityUnavailable = computed(() => mode.value === 'CITY_GUIDE'
  ? guideStatus.value !== 'READY'
  : mode.value === 'CITY' && city.value?.knowledgeStatus !== 'READY')
const cityUnavailableText = computed(() => {
  if (mode.value === 'CITY_GUIDE') {
    if (refreshingCity.value) return '正在检查模型配置…'
    if (guideStatus.value === 'UNCONFIGURED') return '模型尚未配置。管理员配置百炼后，刷新状态即可发送。'
    return '暂时无法确认模型配置，请刷新状态。'
  }
  if (!city.value) return refreshingCity.value ? '正在检查城市知识库…' : '暂时无法确认城市知识库状态。'
  if (city.value.knowledgeStatus === 'UNCONFIGURED') return '模型尚未配置。管理员配置模型并完成索引后，即可发送问题。'
  if (city.value.knowledgeStatus === 'FAILED') return '城市知识库暂不可用。'
  return '正在建立城市向量索引。'
})
const shownMessages = computed<Message[]>(() => [
  ...(conversation.value?.messages ?? []),
  ...(pendingUser.value ? [pendingUser.value] : []),
  ...(sending.value ? [{ id: 'stream', role: 'ASSISTANT', content: streamText.value }] : []),
])
const latestTravelPrompt = computed(() => {
  if (mode.value !== 'TRAVEL' || messagesLoading.value) return
  const latest = conversation.value?.messages.at(-1)
  if (latest?.role.toUpperCase() === 'ASSISTANT') return latest
})

function travelReplyLabel(message: Message, previous?: Message) {
  if (mode.value !== 'TRAVEL' || message.role.toUpperCase() !== 'USER'
    || previous?.role.toUpperCase() !== 'ASSISTANT') return
  if (message.content === '/取消') return '取消规划'
  if (/^[1-9]\d*$/.test(message.content.trim())) {
    return previous.travel?.options?.[Number(message.content) - 1]
  }
}

function chooseTravelReply(prompt: Message, reply: string) {
  if (latestTravelPrompt.value?.id !== prompt.id || sending.value) return
  void sendMessage(reply, String(prompt.id))
}
let workspaceVersion = 0
let sessionVersion = 0
let request: AbortController | undefined
let retry: { conversationId: Conversation['id']; content: string; requestId: string; replyTo?: string } | undefined

async function checkSession() {
  authError.value = ''
  authLoading.value = true
  try {
    let account: User
    try {
      account = await api<User>('/auth/me')
    } catch (failure) {
      if (!(failure instanceof ApiError && failure.status === 401)) throw failure
      resetCsrf()
      account = await post<User>('/auth/guest')
      resetCsrf()
    }
    setUser(account)
  } catch (failure) {
    authError.value = errorText(failure)
  } finally {
    authLoading.value = false
  }
}

function setUser(account: User) {
  sessionVersion += 1
  user.value = account
  resetWorkspace(defaultMode)
  page.value = 'home'
  conversations.value = []
  void loadHistory()
}

function showFailure(failure: unknown, target: typeof workError) {
  if (failure instanceof ApiError && failure.status === 401) {
    clearUser()
    void checkSession()
    return
  }
  target.value = errorText(failure)
}

function clearUser() {
  sessionVersion += 1
  resetWorkspace(defaultMode)
  conversations.value = []
  historyFilter.value = ''
  historySearchOpen.value = false
  historyLoading.value = false
  historyError.value = ''
  user.value = undefined
  resetCsrf()
}

async function loadHistory() {
  const version = sessionVersion
  historyLoading.value = true
  historyError.value = ''
  try {
    const result = await api<Conversation[]>('/conversations')
    if (version === sessionVersion) conversations.value = result
  } catch (failure) {
    if (version === sessionVersion) showFailure(failure, historyError)
  } finally {
    if (version === sessionVersion) historyLoading.value = false
  }
}

function resetWorkspace(nextMode: Mode, nextCity?: string, nextGuideCity?: string) {
  workspaceVersion += 1
  request?.abort()
  request = undefined
  retry = undefined
  page.value = 'chat'
  mode.value = nextMode
  if (citySlug.value !== nextCity) city.value = undefined
  citySlug.value = nextCity
  guideCity.value = nextGuideCity
  guideStatus.value = undefined
  editingGuideCity.value = false
  refreshingCity.value = false
  toolsView.value = 'history'
  historyFilter.value = ''
  historySearchOpen.value = false
  selectedId.value = undefined
  conversation.value = undefined
  dismissSheet()
  messagesLoading.value = false
  workError.value = ''
  draft.value = ''
  pendingUser.value = undefined
  streamText.value = ''
  sending.value = false
  atBottom.value = true
}

function changeMode(nextMode: Mode) {
  if (mode.value === nextMode) {
    page.value = 'chat'
    dismissSheet()
    void scrollToBottom()
    return
  }
  resetWorkspace(nextMode)
}

function readCityMode() {
  try {
    return localStorage.getItem(cityModeKey) === 'day'
  } catch {
    return false
  }
}

function toggleCityMode() {
  daylight.value = !daylight.value
  try {
    localStorage.setItem(cityModeKey, daylight.value ? 'day' : 'night')
  } catch {
    // The current page can still switch modes if storage is unavailable.
  }
}

function returnHome() {
  dismissSheet(false)
  page.value = 'home'
}

function openPanel(nextPage: 'wechat' | 'schedule') {
  if (nextPage === 'schedule' && page.value !== 'schedule') {
    reminderFilter.value = 'all'
  }
  page.value = nextPage
  dismissSheet(false)
  nextTick(() => threadHeading.value?.focus({ preventScroll: true }))
}

function openCityCatalog() {
  toolsView.value = 'history'
  historyFilter.value = ''
  historySearchOpen.value = false
  dismissSheet(false)
  homeIntro.value = false
  page.value = 'cities'
  nextTick(() => threadHeading.value?.focus({ preventScroll: true }))
}

function startCity(selected: CitySummary) {
  resetWorkspace('CITY', selected.slug)
  city.value = selected
  if (wide.value) focusComposer()
  else nextTick(() => threadHeading.value?.focus({ preventScroll: true }))
}

function startGuide(name: string) {
  resetWorkspace('CITY_GUIDE', undefined, name)
  void refreshCity()
  if (wide.value) focusComposer()
  else void nextTick(() => threadHeading.value?.focus({ preventScroll: true }))
}

function closeGuideCityEditor() {
  editingGuideCity.value = false
  void nextTick(() => guideCityTrigger.value?.focus())
}

function changeGuideCity(name: string) {
  if (name === guideCity.value) {
    closeGuideCityEditor()
    return
  }
  const question = draft.value
  startGuide(name)
  draft.value = question
}

async function refreshCity() {
  const slug = citySlug.value
  const guide = mode.value === 'CITY_GUIDE'
  if ((!guide && !slug) || refreshingCity.value) return
  const version = workspaceVersion
  refreshingCity.value = true
  try {
    if (guide) {
      const current = await api<{ status: CityGuideStatus }>('/cities/guide-status')
      if (version === workspaceVersion) guideStatus.value = current.status
    } else if (slug) {
      const current = await api<CitySummary>('/cities/' + encodeURIComponent(slug))
      if (version === workspaceVersion) city.value = current
    }
  } catch (failure) {
    if (version === workspaceVersion) {
      if (guide) guideStatus.value = 'FAILED'
      else showFailure(failure, workError)
    }
  } finally {
    if (version === workspaceVersion) refreshingCity.value = false
  }
}

function newConversation() {
  resetWorkspace(mode.value === 'KNOWLEDGE' ? 'CHAT' : mode.value, citySlug.value, guideCity.value)
  if (isCityChat.value) void refreshCity()
  if (wide.value) focusComposer()
}

function openPlanet(destination: Planet) {
  homeIntro.value = false
  if (destination === 'CITY') {
    openCityCatalog()
    return
  }
  if (destination === 'SCHEDULE' || destination === 'WECHAT') {
    openPanel(destination === 'SCHEDULE' ? 'schedule' : 'wechat')
    return
  }
  changeMode(destination)
  nextTick(() => threadHeading.value?.focus({ preventScroll: true }))
}

function focusDockSelection() {
  const selector = page.value === 'schedule'
    ? '.reminder-filters [aria-pressed="true"]'
    : '[role="tab"][aria-selected="true"]'
  nextTick(() => toolsDock.value?.querySelector<HTMLElement>(selector)?.focus())
}

function openReminderForm() {
  dismissSheet(false)
  nextTick(() => reminderPanel.value?.focusNewReminder())
}

function selectReminderFilter(filter: ReminderFilter) {
  reminderFilter.value = filter
  if (!mobileDockOpen.value) return
  dismissSheet(false)
  nextTick(() => reminderPanel.value?.focusReminderList())
}

function openDock(view: ToolsView, event?: MouseEvent) {
  toolsView.value = view
  if (wide.value) {
    dockCollapsed.value = false
    focusDockSelection()
    return
  }
  const dialog = toolsDock.value
  if (!(dialog instanceof HTMLDialogElement) || dialog.open) return
  lastDockTrigger = event?.currentTarget instanceof HTMLElement ? event.currentTarget : toolsTrigger.value
  dialog.showModal()
  mobileDockOpen.value = true
  focusDockSelection()
}

function dismissSheet(restoreFocus = true) {
  if (!mobileDockOpen.value) return
  if (toolsDock.value instanceof HTMLDialogElement) toolsDock.value.close()
  mobileDockOpen.value = false
  if (restoreFocus) nextTick(() => (lastDockTrigger?.isConnected ? lastDockTrigger : toolsTrigger.value)?.focus())
}

function closeDock() {
  if (wide.value) {
    dockCollapsed.value = true
    nextTick(() => toolsTrigger.value?.focus())
  } else dismissSheet()
}

function toggleDock(event: MouseEvent) {
  if (dockExpanded.value) closeDock()
  else openDock(toolsView.value, event)
}

function navigateDockTabs(event: KeyboardEvent) {
  if (event.key === 'Home') toolsView.value = 'tools'
  else if (event.key === 'End') toolsView.value = 'history'
  else if (event.key === 'ArrowLeft' || event.key === 'ArrowRight') {
    toolsView.value = toolsView.value === 'tools' ? 'history' : 'tools'
  } else return
  event.preventDefault()
  focusDockSelection()
}

function toggleHistorySearch() {
  historySearchOpen.value = !historySearchOpen.value
  if (historySearchOpen.value) nextTick(() => historyInput.value?.focus())
  else historyFilter.value = ''
}

function workspaceShortcuts(event: KeyboardEvent) {
  if (event.defaultPrevented || event.isComposing || !user.value) return
  const target = event.target as HTMLElement | null
  if (event.key === '/' && !event.ctrlKey && !event.metaKey && !event.altKey && page.value === 'chat'
    && !mobileDockOpen.value && !citationDialog.value?.open
    && !target?.closest('input, textarea, button, [contenteditable]')) {
    event.preventDefault()
    focusComposer()
  }
}

async function selectConversation(item: Conversation) {
  if (selectedId.value === item.id && !messagesLoading.value && conversation.value) {
    page.value = 'chat'
    dismissSheet()
    void scrollToBottom()
    return
  }
  resetWorkspace(item.mode, item.citySlug ?? undefined, item.cityName ?? undefined)
  if (isCityChat.value) void refreshCity()
  const version = workspaceVersion
  selectedId.value = item.id
  messagesLoading.value = true
  try {
    const detail = await api<ConversationDetail>(`/conversations/${encodeURIComponent(item.id)}`)
    if (version !== workspaceVersion) return
    conversation.value = detail
    await scrollToBottom()
  } catch (failure) {
    if (version === workspaceVersion) {
      selectedId.value = undefined
      showFailure(failure, workError)
    }
  } finally {
    if (version === workspaceVersion) messagesLoading.value = false
  }
}

async function deleteConversation(item: Conversation) {
  if (!await confirmAction('删除会话', `确认删除「${item.title}」？`, '删除')) return
  const version = sessionVersion
  try {
    await api(`/conversations/${encodeURIComponent(item.id)}`, { method: 'DELETE' })
    if (version !== sessionVersion) return
    conversations.value = conversations.value.filter((entry) => entry.id !== item.id)
    if (selectedId.value === item.id) newConversation()
  } catch (failure) {
    if (version === sessionVersion) showFailure(failure, historyError)
  }
}

function focusComposer() {
  nextTick(() => {
    composer.value?.focus({ preventScroll: true })
    syncComposerHeight()
  })
}

function syncComposerHeight() {
  const el = composer.value
  if (!el) return
  el.style.height = 'auto'
  const nextHeight = Math.min(200, Math.max(64, el.scrollHeight))
  el.style.height = `${nextHeight}px`
}

watch(draft, () => {
  void nextTick(syncComposerHeight)
})

function suggestionsToDraft(prompt: string) {
  draft.value = prompt
  dismissSheet(false)
  focusComposer()
}

function onScroll() {
  const element = chatScroll.value
  if (element) atBottom.value = element.scrollHeight - element.scrollTop - element.clientHeight < 80
}

async function scrollToBottom() {
  await nextTick()
  const element = chatScroll.value
  if (element) element.scrollTop = element.scrollHeight
  atBottom.value = true
}

function scrollToLatest() {
  const element = chatScroll.value
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  if (element) element.scrollTo({ top: element.scrollHeight, behavior: reduced ? 'instant' : 'smooth' })
}

function makeRequestId() {
  if (typeof crypto.randomUUID === 'function') return crypto.randomUUID()
  return `${Date.now()}-${Array.from(crypto.getRandomValues(new Uint32Array(4)), (number) => number.toString(16)).join('')}`
}

async function sendMessage(action?: string, replyTo?: string) {
  const content = action ?? draft.value.trim()
  if (!content || sending.value || messagesLoading.value || cityUnavailable.value) return
  const version = workspaceVersion
  const controller = new AbortController()
  request = controller
  sending.value = true
  workError.value = ''
  const optimistic = { id: `local-${makeRequestId()}`, role: 'USER', content }
  pendingUser.value = optimistic
  if (!action) draft.value = ''
  streamText.value = ''
  void scrollToBottom()
  let frame: number | undefined
  let streamed = ''
  try {
    if (!conversation.value) {
      const item = await post<Conversation>('/conversations', {
        mode: mode.value,
        title: Array.from(content).slice(0, 36).join(''),
        citySlug: mode.value === 'CITY' ? citySlug.value : undefined,
        cityName: mode.value === 'CITY_GUIDE' ? guideCity.value : undefined,
      })
      if (version !== workspaceVersion) {
        if (user.value) void loadHistory()
        return
      }
      conversation.value = { ...item, messages: [] }
      selectedId.value = item.id
      conversations.value = [item, ...conversations.value.filter((entry) => entry.id !== item.id)]
      if (controller.signal.aborted) throw new DOMException('Stopped', 'AbortError')
    }
    const id = conversation.value.id
    if (!replyTo && mode.value === 'TRAVEL' && /^\d+$/.test(content) && latestTravelPrompt.value?.travel?.options.length) {
      replyTo = String(latestTravelPrompt.value.id)
    }
    const requestId = retry?.content === content && retry.conversationId === id && retry.replyTo === replyTo ? retry.requestId : makeRequestId()
    retry = { content, conversationId: id, requestId, replyTo }
    const reply = await streamTurn(id, { content, requestId, replyTo }, (text) => {
      if (version !== workspaceVersion) return
      streamed += text
      frame ??= requestAnimationFrame(() => {
        frame = undefined
        if (version !== workspaceVersion) return
        streamText.value = streamed
        if (atBottom.value) void scrollToBottom()
      })
    }, controller.signal)
    if (version !== workspaceVersion) return
    conversation.value.messages.push(optimistic, reply)
    retry = undefined
    void loadHistory()
    if (atBottom.value) void scrollToBottom()
  } catch (failure) {
    if (version !== workspaceVersion) return
    if (failure instanceof DOMException && failure.name === 'AbortError') workError.value = '已停止接收回复。'
    else showFailure(failure, workError)
    if (version === workspaceVersion && !action && !draft.value.trim()) draft.value = content
  } finally {
    if (frame !== undefined) cancelAnimationFrame(frame)
    if (version === workspaceVersion) {
      sending.value = false
      pendingUser.value = undefined
      streamText.value = ''
      request = undefined
    }
  }
}

function composerKey(event: KeyboardEvent) {
  if (event.key === 'Enter' && (event.ctrlKey || event.metaKey) && !event.isComposing) {
    event.preventDefault()
    void sendMessage()
  }
}

async function inspectCitation(value: Citation) {
  citation.value = value
  await nextTick()
  if (!citationDialog.value?.open) citationDialog.value?.showModal()
}

function syncViewport(event: MediaQueryListEvent) {
  dismissSheet(false)
  wide.value = event.matches
}

onMounted(() => {
  desktop.addEventListener('change', syncViewport)
  window.addEventListener('keydown', workspaceShortcuts)
  void checkSession()
})
onBeforeUnmount(() => {
  desktop.removeEventListener('change', syncViewport)
  window.removeEventListener('keydown', workspaceShortcuts)
})
</script>

<template>
  <main v-if="authLoading || authError" class="bootstrap workspace-bootstrap">
    <span class="brand-mark"><AudioLines :size="22" /></span>
    <p v-if="authLoading" role="status">正在打开工作台…</p>
    <template v-else><p role="alert">{{ authError }}</p><button class="primary-button" type="button" @click="checkSession">重新连接</button></template>
  </main>
  <div v-else-if="user" class="app-shell" :class="{ 'app-shell--landing': page === 'home', 'app-shell--daylight': daylight }">
    <header class="workbench-bar">
      <template v-if="page === 'home'">
        <a v-if="operatorHost" class="home-operator-link" :href="operatorUrl" target="_blank" rel="noopener noreferrer">
          <Shield :size="16" aria-hidden="true" /> 管理
        </a>
        <button v-else type="button" class="home-operator-link" aria-haspopup="dialog" @click="operatorInfo?.showModal()">
          <Shield :size="16" aria-hidden="true" /> 管理
        </button>
      </template>
      <button v-if="page !== 'home'" type="button" class="brand" aria-label="LLM Chat 首页" @click="returnHome">
        <span class="brand-mark"><ArrowLeft :size="18" /></span><span>LLM Chat</span>
      </button>
      <nav v-if="page !== 'home'" class="workbench-nav" aria-label="快捷切换工作区">
        <button type="button" class="workbench-nav-item" :aria-current="page === 'chat' && (mode === 'CHAT' || mode === 'KNOWLEDGE') ? 'page' : undefined" @click="changeMode('CHAT')">
          <MessageCircle :size="15" aria-hidden="true" /><span>模型聊天</span>
        </button>
        <button type="button" class="workbench-nav-item" :aria-current="page === 'chat' && mode === 'TRAVEL' ? 'page' : undefined" @click="changeMode('TRAVEL')">
          <Compass :size="15" aria-hidden="true" /><span>旅行规划</span>
        </button>
        <button type="button" class="workbench-nav-item" :aria-current="page === 'cities' || (page === 'chat' && isCityChat) ? 'page' : undefined" @click="openCityCatalog">
          <Landmark :size="15" aria-hidden="true" /><span>城市认知</span>
        </button>
        <button type="button" class="workbench-nav-item" :aria-current="page === 'schedule' ? 'page' : undefined" @click="openPanel('schedule')">
          <Clock3 :size="15" aria-hidden="true" /><span>定时提醒</span>
        </button>
        <button type="button" class="workbench-nav-item" :aria-current="page === 'wechat' ? 'page' : undefined" @click="openPanel('wechat')">
          <Smartphone :size="15" aria-hidden="true" /><span>微信连接</span>
        </button>
      </nav>
      <div v-if="hasDock" class="workbench-actions">
        <button v-if="!wide && page !== 'schedule'" type="button" class="workbench-button" aria-label="打开历史" aria-controls="workspace-dock" @click="openDock('history', $event)"><History :size="18" /> <span>历史</span></button>
        <button v-if="!wide && page === 'chat'" type="button" class="workbench-button mobile-thread-new" :aria-label="mode === 'TRAVEL' ? '新建规划' : isCityChat ? '新建问答' : '新建聊天'" @click="newConversation"><Plus :size="18" /></button>
        <button ref="toolsTrigger" type="button" class="workbench-button" :aria-label="page === 'schedule' ? '提醒侧栏' : '工作区工具'" aria-controls="workspace-dock" :aria-expanded="dockExpanded" @click="toggleDock">
          <PanelRight :size="18" /> <span>侧栏</span>
        </button>
      </div>
      <button type="button" role="switch" class="city-mode-button" aria-label="黑夜模式" :aria-checked="!daylight" @click="toggleCityMode">
        <span class="theme-indicator" aria-hidden="true"></span>
        <Sun :size="18" aria-hidden="true" />
        <Moon :size="18" aria-hidden="true" />
      </button>
    </header>

    <Transition name="portal" mode="out-in">
      <OrbitHome v-if="page === 'home'" key="home" :daylight="daylight" :intro="homeIntro" @open="openPlanet" />

      <div v-else key="workbench" class="workbench-split" :class="{ 'workbench-split--collapsed': !hasDock || (wide && dockCollapsed) }">
        <div class="main-shell" :class="{ 'main-shell--travel': page === 'chat' && mode === 'TRAVEL' }">
          <WorkspaceScenery v-if="page === 'chat' && mode === 'CHAT'" kind="bot" :activity="botActivity" />
          <WorkspaceScenery v-else-if="page === 'chat' && mode === 'TRAVEL'" kind="travel" :activity="botActivity" />
          <WorkspaceScenery v-else-if="page === 'schedule'" kind="clocks" :due-count="dueReminderCount" />
          <WorkspaceScenery v-else-if="page === 'cities' || (page === 'chat' && isCityChat)" kind="city" :activity="page === 'chat' ? botActivity : 'idle'" />
          <WorkspaceScenery v-else-if="page === 'wechat'" kind="wechat" />
          <div ref="threadHeading" class="thread-heading" tabindex="-1" role="group" :aria-label="page === 'chat' ? currentMode.label : page === 'cities' ? '城市认知' : page === 'schedule' ? '定时提醒' : '微信连接'">
            <div v-if="page === 'chat'" class="thread-heading-label">
              <component :is="currentMode.icon" :size="18" />
              <span v-if="conversation" class="thread-mode">{{ currentMode.label }}</span>
              <span class="thread-current" :title="guideCity || conversation?.title">{{ guideCity || conversation?.title || city?.name || currentMode.label }}</span>
            </div>
            <span v-else class="thread-current">{{ page === 'cities' ? '城市认知' : page === 'schedule' ? '定时提醒' : '微信连接' }}</span>
            <button v-if="page === 'chat' && mode === 'CITY'" type="button" class="module-new" @click="openCityCatalog"><Landmark :size="16" /> 城市名片</button>
            <button v-if="page === 'chat' && mode === 'CITY_GUIDE'" ref="guideCityTrigger" type="button" class="module-new"
              :aria-expanded="editingGuideCity" :aria-controls="editingGuideCity ? 'guide-city-editor' : undefined"
              :disabled="sending || messagesLoading" @click="editingGuideCity ? closeGuideCityEditor() : editingGuideCity = true">
              修改城市
            </button>
          </div>

        <Transition name="stage" mode="out-in">
        <WechatPanel v-if="page === 'wechat'" key="wechat" />
        <ReminderPanel v-else-if="page === 'schedule'" key="schedule" ref="reminderPanel" v-model:filter="reminderFilter" @due-change="dueReminderCount = $event" />
        <CityCatalog v-else-if="page === 'cities'" key="cities" @ask="startCity" @guide="startGuide" />
        <main v-else :key="'chat-' + mode" class="chat-workspace" :class="{ 'chat-workspace--empty': emptyWorkspace, 'chat-workspace--model-start': modelWelcome }" aria-label="助理对话">
          <CityGuideCityForm v-if="mode === 'CITY_GUIDE' && editingGuideCity" id="guide-city-editor"
            class="workspace-width" :initial="guideCity" submit-label="开启新会话"
            @submit="changeGuideCity" @cancel="closeGuideCityEditor" />
          <div ref="chatScroll" class="chat-scroll" @scroll.passive="onScroll">
            <template v-if="modelWelcome">
              <section class="thread-start thread-start--editorial workspace-width" aria-labelledby="console-title">
                <span class="thread-start-icon" aria-hidden="true"><AudioLines :size="23" /></span>
                <h1 id="console-title">{{ currentMode.title }}</h1>
                <p>{{ currentMode.description }}</p>
              </section>
              <ExploreHome mode="CHAT" placement="chips" class="workspace-width explore--chips explore--chips-center" @prompt="suggestionsToDraft" />
            </template>
            <template v-else-if="emptyWorkspace">
              <ExploreHome :key="mode" :mode="mode" placement="intro" @start="focusComposer" />
              <ExploreHome :key="mode + '-chips'" :mode="mode" placement="chips" class="workspace-width explore--chips" @prompt="suggestionsToDraft" />
            </template>
          <TransitionGroup v-else tag="div" name="message" class="message-list workspace-width" aria-label="消息">
            <div v-if="messagesLoading" key="loading" class="chat-loading" role="status"><span class="sr-only">正在加载会话…</span><i></i><i></i><i></i></div>
            <p v-else-if="!conversation?.messages.length && !pendingUser" key="empty" class="loading-note">发送一条消息，开始这段对话。</p>
            <MessageBubble v-for="(message, index) in shownMessages" :key="message.id" :message="message"
              :reply-label="travelReplyLabel(message, shownMessages[index - 1])" :active-travel="message.id === latestTravelPrompt?.id"
              :author-label="mode === 'CITY_GUIDE' ? 'AI 城市指南' : undefined" :busy="sending" :streaming="message.id === 'stream'" @travel-reply="chooseTravelReply(message, $event)" @citation="inspectCitation" />
            <span v-if="sending && mode !== 'CHAT'" key="stream-status" class="sr-only" role="status">正在生成回复</span>
          </TransitionGroup>
        </div>
        <div class="composer-area workspace-width">
          <Transition name="reveal"><button v-if="!atBottom && conversation" class="icon-button scroll-bottom" type="button" title="跳到最新消息" aria-label="跳到最新消息" @click="scrollToLatest"><ArrowDown :size="18" /></button></Transition>
          <div v-if="workError" class="form-error composer-error console-error">
            <span role="alert">{{ workError }}</span>
            <button v-if="(mode === 'CHAT' || mode === 'CITY_GUIDE') && draft.trim() && !sending && !messagesLoading && !cityUnavailable" type="button" class="text-button" @click="sendMessage()">重试</button>
          </div>
          <div v-if="cityUnavailable" class="city-chat-state">
            <span id="city-chat-state" role="status">{{ cityUnavailableText }}</span>
            <button class="text-button" type="button" :disabled="refreshingCity" @click="refreshCity">刷新状态</button>
          </div>
          <form class="composer" :class="{ 'composer--console': mode === 'CHAT' }" novalidate @submit.prevent="sendMessage()">
            <ConversationSignal v-if="mode === 'CHAT'" :draft-size="draft.length" :reply-size="signalReplySize" :limit="inputLimit" :waiting="sending" :loading="messagesLoading" :failure="!!workError" />
            <label class="sr-only" for="composer-input">消息内容</label>
            <textarea id="composer-input" ref="composer" v-model="draft" style="resize: none" rows="2" :maxlength="inputLimit" :placeholder="currentMode.placeholder" :aria-describedby="cityUnavailable ? 'city-chat-state' : undefined" @input="syncComposerHeight" @keydown="composerKey"></textarea>
            <div class="composer-footer"><span class="composer-mode"><component :is="currentMode.icon" :size="15" /> {{ currentMode.label }}</span><span class="composer-shortcut">Ctrl / ⌘ + Enter 发送</span>
              <button v-if="sending" type="button" class="send-button send-button--busy" title="停止接收回复" aria-label="停止接收回复" @click="request?.abort()"><Square :size="16" fill="currentColor" /><span v-if="mode === 'CHAT'">停止</span></button>
              <button v-else type="submit" class="send-button" title="发送消息" aria-label="发送消息" :disabled="!draft.trim() || messagesLoading || cityUnavailable"><ArrowUp :size="20" /><span v-if="mode === 'CHAT'">发送</span></button>
            </div>
          </form>
          <p v-if="mode === 'TRAVEL'" class="composer-note">出发前请核实开放时间、交通和价格。</p>
          <p v-else-if="mode === 'CITY_GUIDE'" class="composer-note">AI 旅行参考，开放时间、票价和实时交通请另行核实。</p>
        </div>
        </main>
        </Transition>
        <p v-if="page !== 'chat' && workError" class="form-error panel-global-error" role="alert">{{ workError }}</p>
      </div>

      <component
        v-if="hasDock"
        :is="wide ? 'aside' : 'dialog'"
        id="workspace-dock"
        ref="toolsDock"
        class="workbench-dock"
        aria-labelledby="dock-title"
        :hidden="wide && dockCollapsed"
        @cancel.prevent="closeDock"
        @click.self="!wide && dismissSheet()"
      >
        <div class="dock-shell">
          <div class="dock-heading">
            <h2 id="dock-title"><LayoutPanelTop :size="18" /> {{ page === 'schedule' ? '提醒' : historyLabel }}</h2>
            <button type="button" class="icon-button" :aria-label="wide ? '收起工具栏' : '关闭工作区抽屉'" @click="closeDock"><X :size="19" /></button>
          </div>
          <template v-if="page === 'schedule'">
            <div class="dock-new">
              <button class="workbench-new" type="button" @click="openReminderForm"><Plus :size="17" /> 新建提醒</button>
            </div>
            <div class="dock-body">
              <nav class="dock-modes reminder-filters" aria-label="提醒状态筛选">
                <button v-for="filter in reminderFilters" :key="filter.key" type="button" :aria-pressed="reminderFilter === filter.key" aria-controls="reminder-list" @click="selectReminderFilter(filter.key)">
                  <span class="dock-mode-icon"><component :is="filter.icon" :size="18" aria-hidden="true" /></span>
                  <span><strong>{{ filter.label }}</strong></span>
                  <Check v-if="reminderFilter === filter.key" class="dock-mode-check" :size="16" aria-hidden="true" />
                </button>
              </nav>
            </div>
          </template>
          <template v-else>
            <div v-if="page === 'chat'" class="dock-new"><button class="workbench-new" type="button" @click="newConversation"><Plus :size="17" /> {{ mode === 'TRAVEL' ? '新建规划' : isCityChat ? '新建问答' : '新建聊天' }}</button></div>
            <div class="dock-tabs" role="tablist" aria-label="工作区内容" @keydown="navigateDockTabs">
              <button id="dock-tools-tab" type="button" role="tab" aria-controls="dock-tools-panel" :aria-selected="toolsView === 'tools'" :tabindex="toolsView === 'tools' ? 0 : -1" @click="toolsView = 'tools'">工具</button>
              <button id="dock-history-tab" type="button" role="tab" aria-controls="dock-history-panel" :aria-selected="toolsView === 'history'" :tabindex="toolsView === 'history' ? 0 : -1" @click="toolsView = 'history'">会话历史</button>
            </div>
            <div v-show="toolsView === 'tools'" id="dock-tools-panel" class="dock-body" role="tabpanel" aria-labelledby="dock-tools-tab">
              <nav class="dock-modes" aria-label="助理模式">
                <button v-for="key in modeOrder" :key="key" type="button" :aria-pressed="page === 'chat' && mode === key" @click="changeMode(key)">
                  <span class="dock-mode-icon"><component :is="modes[key].icon" :size="18" /></span>
                  <span><strong>{{ modes[key].label }}</strong><small>{{ modeHints[key] }}</small></span>
                  <Check v-if="page === 'chat' && mode === key" class="dock-mode-check" :size="16" aria-hidden="true" />
                </button>
                <button type="button" :aria-pressed="page === 'cities' || (page === 'chat' && isCityChat)" @click="openCityCatalog">
                  <span class="dock-mode-icon"><Landmark :size="18" /></span>
                  <span><strong>城市认知</strong><small>七城风物与问答</small></span>
                </button>
                <button type="button" @click="openPanel('schedule')">
                  <span class="dock-mode-icon"><Clock3 :size="18" /></span>
                  <span><strong>定时提醒</strong><small>查看待办与到期事项</small></span>
                </button>
              </nav>
              <ExploreHome v-if="page === 'chat'" :key="mode" :mode="mode" placement="templates" @prompt="suggestionsToDraft" />
            </div>
            <div v-show="toolsView === 'history'" id="dock-history-panel" class="dock-body dock-body--history" role="tabpanel" aria-labelledby="dock-history-tab">
              <section class="history" aria-labelledby="history-label">
                <div class="history-heading"><p id="history-label" class="sidebar-label">{{ historyLabel }}</p><button type="button" class="icon-button history-search-toggle" :aria-expanded="historySearchOpen" :aria-controls="historySearchOpen ? 'history-filter' : undefined" :aria-label="historySearchOpen ? '关闭会话搜索' : '搜索会话'" @click="toggleHistorySearch"><X v-if="historySearchOpen" :size="16" /><Search v-else :size="16" /></button></div>
                <Transition name="reveal">
                  <input v-if="historySearchOpen" id="history-filter" ref="historyInput" v-model="historyFilter" class="history-filter" type="search" aria-label="筛选会话标题" placeholder="搜索会话标题" />
                </Transition>
                <div class="history-content">
                  <p v-if="historyError" class="history-empty" role="alert">{{ historyError }} <button type="button" class="text-button" @click="loadHistory">重试</button></p>
                  <p v-else-if="!scopedConversations.length" class="history-empty">{{ historyLoading ? '正在加载…' : '这里还没有会话' }}</p>
                  <p v-else-if="!filteredConversations.length" class="history-empty" role="status">没有匹配的会话。</p>
                  <ul v-else>
                    <li v-for="item in filteredConversations" :key="item.id" :class="{ active: page === 'chat' && selectedId === item.id }">
                      <button type="button" class="history-select" :title="item.cityName ? item.cityName + ' · ' + item.title : item.title" :aria-current="page === 'chat' && selectedId === item.id ? 'page' : undefined" @click="selectConversation(item)"><component :is="modes[item.mode]?.icon ?? MessageCircle" :size="15" /><span>{{ item.cityName ? item.cityName + ' · ' + item.title : item.title }}</span><time v-if="shortDate(item.updatedAt)" :datetime="item.updatedAt">{{ shortDate(item.updatedAt) }}</time></button>
                      <button type="button" class="history-delete icon-button danger-button" :aria-label="`删除 ${item.title}`" :title="`删除 ${item.title}`" @click="deleteConversation(item)"><Trash2 :size="15" /></button>
                    </li>
                  </ul>
                </div>
              </section>
            </div>
          </template>
          <div class="dock-footer">
            <button v-if="page === 'schedule'" type="button" class="workbench-button" @click="returnHome"><ArrowLeft :size="17" /> 返回首页</button>
            <button v-else type="button" class="workbench-button" @click="openPanel('wechat')"><Smartphone :size="17" /> 微信连接</button>
            <span>访客会话</span>
          </div>
        </div>
      </component>
      </div>
    </Transition>

    <dialog ref="operatorInfo" class="citation-dialog" aria-labelledby="operator-info-title" @click.self="operatorInfo?.close()">
      <div class="citation-dialog-content">
        <header>
          <span class="settings-card-icon"><Shield :size="19" aria-hidden="true" /></span>
          <h2 id="operator-info-title">本机管理台</h2>
          <button type="button" class="icon-button" aria-label="关闭管理提示" autofocus @click="operatorInfo?.close()"><X :size="20" /></button>
        </header>
        <p>请在运行项目的电脑里打开下面的地址，并用管理员账号登录。</p>
        <a class="citation-source-link" :href="operatorUrl" target="_blank" rel="noopener noreferrer">{{ operatorUrl }}</a>
      </div>
    </dialog>
    <ConfirmDialog />
    <dialog ref="citationDialog" class="citation-dialog" aria-labelledby="citation-title" @click.self="citationDialog?.close()">
      <div v-if="citation" class="citation-dialog-content">
        <header><span class="settings-card-icon"><BookOpen :size="19" /></span><div><p>引用资料</p><h2 id="citation-title">{{ citation.title }}</h2></div><button type="button" class="icon-button" aria-label="关闭引用" autofocus @click="citationDialog?.close()"><X :size="20" /></button></header>
        <p v-if="citation.location" class="citation-location"><ArrowRight :size="15" /> {{ citation.location }}</p>
        <blockquote>{{ citation.excerpt }}</blockquote>
        <a v-if="citation.sourceUrl && /^https?:\/\//i.test(citation.sourceUrl)" class="citation-source-link" :href="citation.sourceUrl" target="_blank" rel="noopener noreferrer">查看原始资料 <ArrowRight :size="15" /></a>
      </div>
    </dialog>
  </div>
</template>
