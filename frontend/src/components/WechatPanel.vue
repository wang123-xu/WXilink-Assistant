<script setup lang="ts">
import { confirmAction } from '../confirmAction'
import { QrCode, RefreshCw } from '@lucide/vue'
import QRCode from 'qrcode'
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { api, errorText, post, type Binding, type BindingStatus } from '../api'

const statuses: Record<BindingStatus, { label: string; detail: string }> = {
  UNBOUND: { label: '未绑定', detail: '使用要绑定的微信扫码。' },
  WAITING: { label: '等待扫码', detail: '打开微信扫一扫，扫描下方二维码。' },
  SCANNED: { label: '已扫码', detail: '请在微信中确认连接，这里会自动刷新状态。' },
  ONLINE: { label: '已连接', detail: '可以在微信里向助理发送消息。微信与网页各自保存会话。' },
  OFFLINE: { label: '已离线', detail: '微信连接目前不可用，可刷新状态或重新绑定。' },
  EXPIRED: { label: '二维码已过期', detail: '请重新生成二维码，然后用微信扫码。' },
}
const binding = ref<Binding>()
const qrImage = ref('')
const busy = ref(false)
const refreshing = ref(false)
const error = ref('')
const status = computed(() => binding.value?.status)
const statusInfo = computed(() => status.value ? statuses[status.value] : undefined)
const qrContent = computed(() => status.value === 'WAITING' || status.value === 'SCANNED' ? binding.value?.qrContent : undefined)
const currentStep = computed(() => {
  if (status.value === 'ONLINE') return 3
  if (status.value === 'SCANNED') return 2
  if (status.value === 'WAITING') return 1
  return 0
})
const tiltX = ref(0)
const tiltY = ref(0)
const reducedMotion = typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches

function tiltHandset(event: PointerEvent) {
  if (event.pointerType !== 'mouse' || reducedMotion) return
  const target = event.currentTarget as HTMLElement
  const rect = target.getBoundingClientRect()
  if (!rect.width || !rect.height) return
  const nx = ((event.clientX - rect.left) / rect.width - 0.5) * 2
  const ny = ((event.clientY - rect.top) / rect.height - 0.5) * 2
  tiltY.value = Number((nx * 5).toFixed(2))
  tiltX.value = Number((-ny * 5).toFixed(2))
}

function resetTilt() {
  tiltX.value = 0
  tiltY.value = 0
}
let poll: ReturnType<typeof setInterval> | undefined
let bindingVersion = 0
let active = true

watch(qrContent, async (content, _, onCleanup) => {
  let stale = false
  onCleanup(() => { stale = true })
  qrImage.value = ''
  if (!content) return
  try {
    if (/^data:image\/(?:png|jpeg|webp);base64,[a-z0-9+/=]+$/i.test(content)) {
      qrImage.value = content
      return
    }
    const image = await QRCode.toDataURL(content, { margin: 3, width: 230, errorCorrectionLevel: 'M' })
    if (!stale) qrImage.value = image
  } catch {
    if (!stale) error.value = '二维码无法显示，请重新生成。'
  }
}, { immediate: true })

async function refresh(silent = false) {
  if (busy.value || refreshing.value) return
  const version = bindingVersion
  refreshing.value = true
  if (!silent) error.value = ''
  try {
    const result = await api<Binding>('/wechat/binding')
    if (version === bindingVersion) binding.value = result
  } catch (failure) {
    if (!silent && version === bindingVersion) error.value = errorText(failure)
  } finally {
    refreshing.value = false
  }
}

async function changeBinding(unbind = false) {
  if (busy.value) return
  const oldStatus = status.value
  if (unbind && !await confirmAction('解除微信绑定', '确认解除当前微信绑定？', '解除绑定')) return
  busy.value = true
  bindingVersion += 1
  error.value = ''
  try {
    binding.value = unbind
      ? await api<Binding>('/wechat/binding', { method: 'DELETE' }) ?? { status: 'UNBOUND' }
      : await post<Binding>('/wechat/binding') ?? await api<Binding>('/wechat/binding')
  } catch (failure) {
    error.value = errorText(failure)
    if (!oldStatus) binding.value = undefined
  } finally {
    busy.value = false
  }
}

onMounted(() => {
  void refresh().then(() => {
    if (active && status.value === 'UNBOUND') void changeBinding()
  })
  poll = setInterval(() => {
    if (status.value === 'WAITING' || status.value === 'SCANNED' || status.value === 'ONLINE') void refresh(true)
  }, 2500)
})
onUnmounted(() => {
  active = false
  bindingVersion += 1
  clearInterval(poll)
})
</script>

<template>
  <main class="wechat-workspace" aria-labelledby="wechat-title">
    <div class="wechat-layout">
      <section class="wechat-summary" aria-label="微信绑定状态">
        <h1 id="wechat-title">微信连接</h1>
        <p class="wechat-status" aria-live="polite">{{ busy ? '正在生成二维码…' : statusInfo?.detail ?? (refreshing ? '正在查询连接状态…' : '请刷新以查询连接状态。') }}</p>
        <span v-if="statusInfo" class="status-pill" :class="`status-${status?.toLowerCase()}`"><i></i>{{ statusInfo.label }}</span>
        <ol class="wechat-steps" aria-label="绑定步骤">
          <li :class="{ active: currentStep === 1, done: currentStep > 1 }"><span>1</span>微信扫码</li>
          <li :class="{ active: currentStep === 2, done: currentStep > 2 }"><span>2</span>手机确认</li>
          <li :class="{ active: currentStep === 3, done: currentStep === 3 }"><span>3</span>连接成功</li>
        </ol>
        <p v-if="error" class="form-error" role="alert">{{ error }}</p>
        <div class="card-actions">
          <button v-if="status && ['UNBOUND', 'OFFLINE', 'EXPIRED'].includes(status)" class="primary-button" type="button" :disabled="busy || refreshing" @click="changeBinding()"><QrCode :size="17" /> {{ status === 'UNBOUND' ? '生成二维码' : '重新生成二维码' }}</button>
          <button class="secondary-button" type="button" :disabled="refreshing || busy" @click="refresh()"><RefreshCw :size="16" :class="{ spin: refreshing }" /> 刷新状态</button>
          <button v-if="status && status !== 'UNBOUND'" class="text-button danger-button" type="button" :disabled="busy" @click="changeBinding(true)">解除绑定</button>
        </div>
      </section>
      <div
        class="wechat-handset"
        :class="{ 'wechat-handset--active': status === 'SCANNED' || status === 'ONLINE' }"
        :style="{ '--tilt-x': `${tiltX}deg`, '--tilt-y': `${tiltY}deg` }"
        @pointermove="tiltHandset"
        @pointerleave="resetTilt"
      >
        <div class="wechat-phone-body" aria-hidden="true"></div>
        <div class="wechat-phone-code" aria-live="polite">
          <img v-if="qrImage" :src="qrImage" width="230" height="230" alt="微信账号绑定二维码" />
          <span v-else class="wechat-phone-state"><QrCode :size="31" aria-hidden="true" />{{ busy || refreshing || qrContent ? '正在准备二维码…' : statusInfo?.label ?? '微信连接' }}</span>
        </div>
      </div>
    </div>
  </main>
</template>

<style scoped>
.wechat-workspace { flex: 1; min-height: 0; overflow: auto; padding: clamp(26px, 6vw, 75px) clamp(17px, 6vw, 85px); }
.wechat-layout { max-width: 1060px; min-height: min(570px, 68vh); margin-inline: auto; display: grid; grid-template-columns: minmax(210px, 1fr) minmax(230px, 1fr); align-items: center; gap: clamp(29px, 7vw, 115px); }
.wechat-summary h1 { margin-bottom: 14px; font: 700 clamp(37px, 6vw, 75px)/1.05 var(--feature-type); }
.wechat-status { min-height: 42px; color: var(--muted); font-size: 15px; line-height: 1.65; }
.wechat-summary .status-pill { margin-block: 8px 14px; color: var(--ink); background: var(--accent-soft); }
.wechat-steps {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 14px;
  margin: 0 0 18px;
  padding: 0;
  list-style: none;
}
.wechat-steps li {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  color: var(--muted);
  font-size: 13px;
  font-weight: 600;
  transition: color 220ms ease;
}
.wechat-steps li span {
  display: grid;
  width: 22px;
  height: 22px;
  place-items: center;
  border: 1px solid var(--line);
  border-radius: 50%;
  background: var(--glass-bg);
  font-family: var(--number-font);
  font-size: 11px;
  transition: border-color 220ms ease, background-color 220ms ease, color 220ms ease;
}
.wechat-steps li.active { color: var(--accent-strong); }
.wechat-steps li.active span {
  border-color: var(--accent);
  background: var(--accent-soft);
  color: var(--accent-strong);
}
.wechat-steps li.done { color: var(--signal); }
.wechat-steps li.done span {
  border-color: var(--signal);
  background: color-mix(in srgb, var(--signal) 20%, transparent);
  color: var(--signal);
}
.wechat-summary .form-error { margin-bottom: 12px; }
.wechat-handset {
  isolation: isolate;
  position: relative;
  display: grid;
  place-items: center;
  margin-inline: auto;
  width: min(100%, 292px);
  aspect-ratio: .64;
  transform: perspective(760px) rotateX(var(--tilt-x, 0deg)) rotateY(var(--tilt-y, 0deg));
  transition: transform 220ms ease-out;
}
.wechat-phone-body { position: absolute; z-index: -1; inset: 0; border: 8px solid var(--accent-strong); border-radius: 45px; transform: rotate(-9deg); background: var(--accent-soft); box-shadow: 11px 15px 0 color-mix(in srgb, var(--accent) 27%, transparent), 0 0 58px color-mix(in srgb, var(--accent) 12%, transparent); transition: box-shadow 320ms ease, border-color 320ms ease; }
.wechat-handset--active .wechat-phone-body {
  border-color: var(--signal);
  box-shadow: 11px 15px 0 color-mix(in srgb, var(--signal) 25%, transparent), 0 0 64px color-mix(in srgb, var(--signal) 24%, transparent);
  animation: wechat-aura 2.8s ease-in-out infinite;
}
.wechat-phone-body::before, .wechat-phone-body::after { position: absolute; left: 36%; width: 28%; height: 6px; border-radius: 8px; background: var(--accent-strong); content: ''; }
.wechat-phone-body::before { top: 14px; }
.wechat-phone-body::after { bottom: 13px; opacity: .46; }
.wechat-phone-code { position: relative; overflow: hidden; display: grid; place-items: center; width: min(81%, 230px); aspect-ratio: 1; border-radius: 12px; background: #fff; color: #283957; box-shadow: var(--card-shadow); }
.wechat-phone-code img { display: block; width: 100%; height: 100%; border-radius: inherit; }
.wechat-phone-state { display: grid; justify-items: center; gap: 9px; text-align: center; }
@keyframes wechat-aura {
  0%, 100% { filter: drop-shadow(0 0 0 transparent); }
  50% { filter: drop-shadow(0 0 18px color-mix(in srgb, var(--signal) 35%, transparent)); }
}
@media (prefers-reduced-motion: reduce) {
  .wechat-handset { transition: none; transform: none; }
  .wechat-handset--active .wechat-phone-body { animation: none; }
}
@media (max-width: 680px) {
  .wechat-layout { grid-template-columns: minmax(0, 1fr); gap: 27px; }
  .wechat-status { min-height: initial; }
  .wechat-handset { width: min(73%, 244px); }
}
</style>
