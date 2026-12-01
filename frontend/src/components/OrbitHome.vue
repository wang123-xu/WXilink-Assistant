<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import CityScene from './CityScene.vue'
import WorkspacePreview from './WorkspacePreview.vue'

type OrbitDestination = 'CHAT' | 'TRAVEL' | 'CITY' | 'SCHEDULE' | 'WECHAT'

withDefaults(defineProps<{ daylight: boolean; intro?: boolean }>(), { intro: true })
const emit = defineEmits<{ open: [destination: OrbitDestination] }>()
const launchDuration = 360
const home = ref<HTMLElement>()
const hidden = ref(false)
const launchingTarget = ref<OrbitDestination | null>(null)
const reducedMotion = ref(false)
const held = ref(false)
const introDismissed = ref(false)
const parallaxX = ref(0)
const parallaxY = ref(0)
let motionPreference: MediaQueryList | undefined
let launchTimer: number | undefined
let rebound: Animation | undefined
let suppressClickFor: HTMLButtonElement | undefined
let drag: {
  button: HTMLButtonElement
  destination: OrbitDestination
  pointer: number
  originX: number
  originY: number
  left: number
  right: number
  top: number
  bottom: number
  x: number
  y: number
  moved: boolean
  reach: number
} | undefined

const bubbles = [
  { destination: 'CHAT', label: '模型聊天', lines: ['模型聊天'] },
  { destination: 'TRAVEL', label: '旅行规划', lines: ['旅行', '规划'] },
  { destination: 'CITY', label: '城市认知', lines: ['城市', '认知'] },
  { destination: 'SCHEDULE', label: '定时提醒', lines: ['定时', '提醒'] },
  { destination: 'WECHAT', label: '微信连接', lines: ['微信', '连接'] },
] as const

function updateVisibility() {
  hidden.value = document.hidden
}

function finishLaunch() {
  window.clearTimeout(launchTimer)
  launchTimer = undefined
  const target = launchingTarget.value
  launchingTarget.value = null
  if (target) emit('open', target)
}

function stopRebound() {
  if (!rebound) return
  rebound.cancel()
  rebound = undefined
  held.value = false
}

function updateMotionPreference() {
  reducedMotion.value = motionPreference?.matches ?? false
  if (!reducedMotion.value) return
  introDismissed.value = true
  parallaxX.value = 0
  parallaxY.value = 0
  stopRebound()
  if (launchTimer !== undefined) finishLaunch()
}

function open(destination: OrbitDestination, event: MouseEvent) {
  if (event.detail && event.currentTarget === suppressClickFor) {
    suppressClickFor = undefined
    return
  }
  activate(destination)
}

function activate(destination: OrbitDestination) {
  if (launchingTarget.value) return
  if (reducedMotion.value) {
    emit('open', destination)
    return
  }
  launchingTarget.value = destination
  launchTimer = window.setTimeout(finishLaunch, launchDuration)
}

function updateSceneParallax(event: PointerEvent) {
  if (event.pointerType !== 'mouse' || reducedMotion.value || drag || launchingTarget.value || !home.value) return
  const rect = home.value.getBoundingClientRect()
  if (!rect.width || !rect.height) return
  parallaxX.value = Number((((event.clientX - rect.left) / rect.width - 0.5) * 2).toFixed(3))
  parallaxY.value = Number((((event.clientY - rect.top) / rect.height - 0.5) * 2).toFixed(3))
}

function resetSceneParallax() {
  parallaxX.value = 0
  parallaxY.value = 0
}

function moveBubbleMagnet(event: PointerEvent) {
  if (event.pointerType !== 'mouse' || reducedMotion.value || drag || launchingTarget.value) return
  const button = event.currentTarget as HTMLButtonElement
  const rect = button.getBoundingClientRect()
  if (!rect.width || !rect.height) return
  const offsetX = Math.max(-4, Math.min(4, ((event.clientX - (rect.left + rect.width / 2)) / (rect.width / 2)) * 4))
  const offsetY = Math.max(-4, Math.min(4, ((event.clientY - (rect.top + rect.height / 2)) / (rect.height / 2)) * 4))
  button.style.setProperty('--orb-mag-x', `${offsetX.toFixed(2)}px`)
  button.style.setProperty('--orb-mag-y', `${offsetY.toFixed(2)}px`)
}

function clearBubbleMagnet(event: PointerEvent) {
  const button = event.currentTarget as HTMLButtonElement
  button.style.removeProperty('--orb-mag-x')
  button.style.removeProperty('--orb-mag-y')
}

function startDrag(event: PointerEvent, destination: OrbitDestination) {
  if (!event.isPrimary || event.button !== 0 || drag || launchingTarget.value || !home.value) return
  suppressClickFor = undefined
  stopRebound()
  const button = event.currentTarget as HTMLButtonElement
  button.style.removeProperty('--orb-mag-x')
  button.style.removeProperty('--orb-mag-y')
  const bounds = button.getBoundingClientRect()
  const scene = home.value.getBoundingClientRect()
  drag = {
    button,
    destination,
    pointer: event.pointerId,
    originX: event.clientX,
    originY: event.clientY,
    left: Math.min(0, Math.ceil(scene.left + 4 - bounds.left)),
    right: Math.max(0, Math.floor(scene.right - 4 - bounds.right)),
    top: Math.min(0, Math.ceil(scene.top + 4 - bounds.top)),
    bottom: Math.max(0, Math.floor(scene.bottom - 4 - bounds.bottom)),
    x: 0,
    y: 0,
    moved: false,
    reach: event.pointerType === 'touch' ? 28 : 43,
  }
  held.value = true
  // Browsers already capture direct touch until the finger lifts.
  if (event.pointerType !== 'touch') button.setPointerCapture(event.pointerId)
}

function moveDrag(event: PointerEvent) {
  if (!drag || event.pointerId !== drag.pointer) return
  const x = event.clientX - drag.originX
  const y = event.clientY - drag.originY
  const distance = Math.hypot(x, y)
  if (!drag.moved && distance < 6) return

  drag.moved = true
  const scale = Math.min(.72, drag.reach / Math.max(1, distance))
  drag.x = Math.min(drag.right, Math.max(drag.left, x * scale))
  drag.y = Math.min(drag.bottom, Math.max(drag.top, y * scale))
  drag.button.style.setProperty('--orb-drag-x', `${drag.x}px`)
  drag.button.style.setProperty('--orb-drag-y', `${drag.y}px`)
  drag.button.classList.add('orb-dragging')
}

function endDrag(event: PointerEvent) {
  if (!drag || event.pointerId !== drag.pointer) return
  const { button, destination, moved, x, y } = drag
  drag = undefined
  button.classList.remove('orb-dragging')
  button.style.removeProperty('--orb-drag-x')
  button.style.removeProperty('--orb-drag-y')
  if (!moved) {
    held.value = false
    // A browser may omit the compatibility click after a previous touch drag.
    if (event.type === 'pointerup' && event.pointerType === 'touch'
      && document.elementFromPoint(event.clientX, event.clientY) === button) {
      suppressClickFor = button
      activate(destination)
    }
    return
  }

  suppressClickFor = button
  if (reducedMotion.value || (!x && !y)) {
    held.value = false
    return
  }

  const animation = button.animate([
    { translate: `${x}px ${y}px` },
    { translate: `${x * -.2}px ${y * -.2}px`, offset: .58 },
    { translate: `${x * .055}px ${y * .055}px`, offset: .82 },
    { translate: '0px 0px' },
  ], { duration: 325, easing: 'ease-out' })
  rebound = animation
  animation.addEventListener('finish', () => {
    if (rebound !== animation) return
    rebound = undefined
    held.value = false
  }, { once: true })
}

const dragHandlers = {
  pointermove: moveDrag,
  pointerup: endDrag,
  pointercancel: endDrag,
  lostpointercapture: endDrag,
}

onMounted(() => {
  motionPreference = window.matchMedia('(prefers-reduced-motion: reduce)')
  motionPreference.addEventListener('change', updateMotionPreference)
  document.addEventListener('visibilitychange', updateVisibility)
  updateMotionPreference()
  updateVisibility()
})

onUnmounted(() => {
  motionPreference?.removeEventListener('change', updateMotionPreference)
  document.removeEventListener('visibilitychange', updateVisibility)
  window.clearTimeout(launchTimer)
  stopRebound()
})
</script>

<template>
  <section
    ref="home"
    class="orbit-home"
    :class="{
      'orbit-home--intro': intro && !introDismissed,
      'orbit-home--paused': hidden || held || !!launchingTarget,
      'orbit-home--hidden': hidden,
      'orbit-home--launching': !!launchingTarget,
      'orbit-home--day': daylight,
    }"
    :style="{ '--launch-duration': `${launchDuration}ms` }"
    aria-labelledby="home-title"
    @pointermove="updateSceneParallax"
    @pointerleave="resetSceneParallax"
  >
    <CityScene :daylight="daylight" :parallax-x="parallaxX" :parallax-y="parallaxY" />
    <h1 id="home-title" class="home-title">LLM <em>Chat</em></h1>

    <nav class="home-bubbles" aria-label="工作区入口">
      <button
        v-for="bubble in bubbles"
        :key="bubble.destination"
        type="button"
        class="home-bubble"
        :class="[
          `home-bubble--${bubble.destination.toLowerCase()}`,
          { 'home-bubble--launching': launchingTarget === bubble.destination },
        ]"
        :aria-label="bubble.label"
        :aria-disabled="!!launchingTarget || undefined"
        v-on="dragHandlers"
        @pointerdown="startDrag($event, bubble.destination)"
        @pointermove="moveBubbleMagnet"
        @pointerleave="clearBubbleMagnet"
        @touchend.prevent
        @click="open(bubble.destination, $event)"
      >
        <span class="home-bubble-face" aria-hidden="true">
          <span class="home-bubble-surface">
            <span class="home-bubble-preview">
              <WorkspacePreview :destination="bubble.destination" :daylight="daylight" />
            </span>
            <span class="home-bubble-caption">{{ bubble.label }}</span>
          </span>
          <span class="home-bubble-label">
            <span v-for="line in bubble.lines" :key="line">{{ line }}</span>
          </span>
        </span>
      </button>
    </nav>

  </section>
</template>

<style scoped>
.orbit-home {
  --bubble-size: clamp(88px, 8.2vw, 120px);
  --chat-size: clamp(119px, min(13.3vw, 22svh), 192px);
  --home-ink: color-mix(in srgb, #f5eed9 74%, var(--ink, #eef1fb));
  --bubble-ink: color-mix(in srgb, #e3e7e9 79%, var(--ink, #eef1fb));
  --bubble-rim: #aab5c48c;
  --bubble-focus: color-mix(in srgb, #e5bf87 68%, var(--accent, #a8bddc));
  --bubble-preview-shell: #182437;
  position: relative;
  isolation: isolate;
  flex: 1 1 auto;
  min-width: 0;
  min-height: 405px;
  overflow: clip;
  background: var(--paper, #080e1d);
}

.orbit-home--day {
  --home-ink: color-mix(in srgb, #172a3c 92%, var(--ink, #263b52));
  --bubble-ink: color-mix(in srgb, #1a344b 95%, var(--ink, #263b52));
  --bubble-rim: #233e569f;
  --bubble-focus: #284860;
  --bubble-preview-shell: #abb9be;
}

.home-title {
  position: absolute;
  z-index: 1;
  inset: clamp(24px, 6.4svh, 65px) 0 auto;
  margin: 0;
  color: var(--home-ink);
  font: 400 clamp(73px, min(10.7vw, 17svh), 156px)/.88 'Instrument Serif', 'Baskerville', Georgia, 'Times New Roman', serif;
  letter-spacing: -.059em;
  text-align: center;
  white-space: nowrap;
  text-rendering: optimizeLegibility;
  pointer-events: none;
  transition: color 750ms ease;
}

.home-title em {
  color: color-mix(in srgb, currentColor 87%, var(--bubble-focus));
  font-weight: 400;
  letter-spacing: -.056em;
}

.orbit-home--intro .home-title { animation: home-title-in 800ms ease-out 100ms both; }

.home-bubbles {
  position: absolute;
  z-index: 2;
  inset: 0;
  pointer-events: none;
}

.home-bubble {
  --size: calc(var(--bubble-size) * var(--bubble-scale, 1));
  --focus-scale: 1.57;
  --float-range: 1;
  position: absolute;
  z-index: 1;
  inset: var(--y) auto auto var(--x);
  display: grid;
  place-items: center;
  width: var(--size);
  aspect-ratio: 1;
  padding: 0;
  border: 0;
  border-radius: 50%;
  background: transparent;
  color: var(--bubble-ink);
  cursor: pointer;
  transform: translate(-50%, -50%);
  translate: calc(var(--orb-drag-x, 0px) + var(--orb-mag-x, 0px)) calc(var(--orb-drag-y, 0px) + var(--orb-mag-y, 0px));
  transition: color 650ms ease, opacity 220ms ease, translate 180ms ease-out;
  touch-action: none;
  user-select: none;
  pointer-events: auto;
  animation: home-bubble-float var(--float-time) ease-in-out var(--float-delay) infinite;
}

.orbit-home--paused .home-bubble,
.home-bubble:focus-visible { animation-play-state: paused; }

.home-bubble--chat {
  --size: var(--chat-size);
  --focus-scale: 1.42;
  --x: 48%;
  --y: 47%;
  --float-x: 9px;
  --float-y: -12px;
  --float-time: 12.5s;
  --float-delay: -2.3s;
  --intro-delay: 250ms;
  --bubble-type: clamp(24px, 2.55vw, 36px);
}

.home-bubble--travel {
  --x: 25.5%;
  --y: 31%;
  --bubble-scale: .94;
  --float-x: 21px;
  --float-y: -17px;
  --float-time: 9.8s;
  --float-delay: -3.1s;
  --intro-delay: 340ms;
}

.home-bubble--city {
  --x: 73.5%;
  --y: 33%;
  --bubble-scale: 1.07;
  --float-x: -16px;
  --float-y: 22px;
  --float-time: 13.6s;
  --float-delay: -7.4s;
  --intro-delay: 430ms;
}

.home-bubble--schedule {
  --x: 69%;
  --y: 58%;
  --bubble-scale: .87;
  --float-x: 18px;
  --float-y: 16px;
  --float-time: 11.7s;
  --float-delay: -4.7s;
  --intro-delay: 500ms;
}

.home-bubble--wechat {
  --x: 29.5%;
  --y: 63%;
  --bubble-scale: .96;
  --float-x: -20px;
  --float-y: -14px;
  --float-time: 14.1s;
  --float-delay: -8.6s;
  --intro-delay: 570ms;
}

.home-bubble-face {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  border-radius: inherit;
  pointer-events: none;
}

.orbit-home--intro .home-bubble-face {
  animation: home-bubble-in 660ms cubic-bezier(.21, .67, .32, 1) var(--intro-delay) both;
}

.orbit-home--hidden .home-title, .orbit-home--hidden .home-bubble-face { animation-play-state: paused; }

.home-bubble-surface {
  position: absolute;
  inset: 0;
  overflow: hidden;
  border: 1px solid var(--bubble-rim);
  border-radius: inherit;
  background: radial-gradient(circle at 30% 24%, rgba(255, 255, 255, 0.14), rgba(16, 25, 48, 0.16) 68%, transparent);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.18), 0 8px 24px rgba(4, 9, 22, 0.24);
  backdrop-filter: blur(4px);
  -webkit-backdrop-filter: blur(4px);
  transition: transform 350ms cubic-bezier(.2, .67, .28, 1), background-color 300ms ease, border-color 500ms ease, box-shadow 300ms ease;
}

.orbit-home--day .home-bubble-surface {
  background: radial-gradient(circle at 30% 24%, rgba(255, 255, 255, 0.56), rgba(220, 231, 245, 0.22) 68%, transparent);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.72), 0 8px 22px rgba(24, 42, 74, 0.12);
}

.home-bubble--chat .home-bubble-surface { border-color: color-mix(in srgb, var(--bubble-rim) 84%, var(--bubble-focus)); }

.home-bubble-preview {
  position: absolute;
  inset: 0;
  border-radius: inherit;
  opacity: 0;
  filter: blur(1.4px);
  transform: scale(.74);
  transition: opacity 250ms ease, filter 340ms ease, transform 360ms cubic-bezier(.22, .65, .26, 1);
}

.home-bubble-caption {
  position: absolute;
  left: 50%;
  bottom: 8%;
  z-index: 2;
  padding: 2px 8px;
  border: 1px solid var(--bubble-rim);
  border-radius: 999px;
  background: rgba(14, 22, 42, 0.84);
  color: #eef3ff;
  font-size: clamp(9px, calc(var(--size) * .082), 12px);
  font-weight: 650;
  letter-spacing: .04em;
  white-space: nowrap;
  opacity: 0;
  transform: translate(-50%, 6px);
  transition: opacity 200ms ease, transform 240ms ease;
  pointer-events: none;
}

.orbit-home--day .home-bubble-caption {
  background: rgba(250, 252, 255, 0.92);
  color: #1c2e4a;
}

.home-bubble-label {
  position: relative;
  font: 700 var(--bubble-type, clamp(17px, 1.7vw, 24px))/1.04 'Kaiti SC', STKaiti, KaiTi, 'Noto Serif CJK SC', 'Songti SC', SimSun, serif;
  letter-spacing: .06em;
  text-align: center;
  white-space: nowrap;
  transition: opacity 160ms ease;
}

.home-bubble-label > span { display: block; }
.home-bubble-label > span + span { margin: .18em 0 0 .32em; }

.home-bubble:focus-visible {
  z-index: 4;
  outline: 2px solid var(--bubble-focus);
  outline-offset: 4px;
}

.home-bubble:focus-visible .home-bubble-face { animation: none; }
.home-bubble:focus-visible .home-bubble-surface { outline: 2px solid var(--bubble-focus); outline-offset: -4px; }

.home-bubble.orb-dragging { z-index: 5; cursor: grabbing; transition: color 650ms ease, opacity 220ms ease; }

.home-bubble:focus-visible:not(.orb-dragging) .home-bubble-surface {
  border-color: var(--bubble-focus);
  background: var(--bubble-preview-shell);
  transform: scale(var(--focus-scale));
}

.home-bubble:focus-visible:not(.orb-dragging) .home-bubble-preview {
  opacity: .98;
  filter: blur(0px);
  transform: scale(1);
}

.home-bubble:focus-visible:not(.orb-dragging) .home-bubble-caption {
  opacity: 1;
  transform: translate(-50%, 0);
}

.home-bubble:focus-visible:not(.orb-dragging) .home-bubble-label { opacity: 0; }

.orbit-home--launching .home-title { animation: none; opacity: .22; transition: opacity 300ms ease; }
.orbit-home--launching .home-bubble:not(.home-bubble--launching) { opacity: .15; }
.orbit-home--launching .home-bubble--launching { z-index: 5; outline: none; }
.orbit-home--launching .home-bubble--launching .home-bubble-surface {
  outline: none;
  animation: home-lens-launch var(--launch-duration) cubic-bezier(.19, .62, .31, 1) both;
}
.orbit-home--launching .home-bubble--launching .home-bubble-label,
.orbit-home--launching .home-bubble--launching .home-bubble-caption { opacity: 0; }


@media (hover: hover) {
  .home-bubble:hover { animation-play-state: paused; }
  .home-bubble:hover { z-index: 4; }
  .home-bubble:hover:not(.orb-dragging) .home-bubble-surface {
    border-color: var(--bubble-focus);
    background: var(--bubble-preview-shell);
    box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.28), 0 14px 36px rgba(4, 10, 26, 0.36);
    transform: scale(var(--focus-scale));
  }
  .home-bubble:hover:not(.orb-dragging) .home-bubble-preview {
    opacity: .98;
    filter: blur(0px);
    transform: scale(1);
  }
  .home-bubble:hover:not(.orb-dragging) .home-bubble-caption {
    opacity: 1;
    transform: translate(-50%, 0);
  }
  .home-bubble:hover:not(.orb-dragging) .home-bubble-label { opacity: 0; }
}

@media (max-width: 680px) {
  .orbit-home {
    --bubble-size: clamp(74px, 22vw, 97px);
    --chat-size: clamp(112px, 33vw, 145px);
  }
  .home-title {
    inset-block-start: clamp(23px, 7.4svh, 52px);
    font-size: clamp(57px, 16.6vw, 100px);
  }
  .home-bubble { --focus-scale: 1.45; --float-range: .52; }
  .home-bubble--chat { --x: 47%; --y: 47%; --bubble-type: clamp(19px, 5.65vw, 25px); }
  .home-bubble--travel { --x: 24%; --y: 29%; }
  .home-bubble--city { --x: 76%; --y: 33%; }
  .home-bubble--schedule { --x: 75%; --y: 61%; }
  .home-bubble--wechat { --x: 25%; --y: 67%; }
}

@media (max-height: 570px) {
  .home-title { inset-block-start: 22px; }
  .home-bubble { --float-range: .35; }
}

@media (prefers-reduced-motion: reduce) {
  .orbit-home .home-bubble,
  .orbit-home .home-bubble-face,
  .orbit-home .home-title {
    animation: none;
    transition: none;
  }
  .home-bubble-surface, .home-bubble-preview, .home-bubble-label { transition: none; }
}

@media (forced-colors: active) {
  .home-bubble-surface { border-color: ButtonText; }
  .home-bubble-label { color: ButtonText; }
  .home-bubble:focus-visible { outline-color: Highlight; }
  .home-bubble:focus-visible:not(.orb-dragging) .home-bubble-label { opacity: 1; }
  .home-bubble:focus-visible:not(.orb-dragging) .home-bubble-preview { opacity: 0; }
}

@keyframes home-title-in {
  from { opacity: 0; }
  to { opacity: 1; }
}

@keyframes home-bubble-in {
  from { opacity: 0; transform: translateY(24px); }
  to { opacity: 1; transform: translateY(0); }
}

@keyframes home-bubble-float {
  23% {
    transform: translate(-50%, -50%) translate(
      calc(var(--float-x) * var(--float-range) * .57),
      calc(var(--float-y) * var(--float-range))
    );
  }
  49% {
    transform: translate(-50%, -50%) translate(
      calc(var(--float-x) * var(--float-range)),
      calc(var(--float-y) * var(--float-range) * -.31)
    );
  }
  76% {
    transform: translate(-50%, -50%) translate(
      calc(var(--float-x) * var(--float-range) * -.57),
      calc(var(--float-y) * var(--float-range) * -.68)
    );
  }
}

@keyframes home-lens-launch {
  0% { transform: scale(var(--focus-scale)); opacity: 1; }
  34% { transform: scale(1.6); opacity: 1; }
  100% { transform: scale(2.7); opacity: 0; }
}
</style>


