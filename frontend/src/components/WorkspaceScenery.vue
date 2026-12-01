<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'

const props = withDefaults(defineProps<{
  kind: 'bot' | 'travel' | 'city' | 'clocks' | 'wechat'
  activity?: 'idle' | 'typing' | 'thinking' | 'streaming' | 'error'
  dueCount?: number
}>(), {
  activity: 'idle',
  dueCount: 0,
})

const now = ref(new Date())
let clockTimer: number | undefined

const hourAngle = computed(() => ((now.value.getHours() % 12) + now.value.getMinutes() / 60) * 30)
const minuteAngle = computed(() => (now.value.getMinutes() + now.value.getSeconds() / 60) * 6)
const secondAngle = computed(() => now.value.getSeconds() * 6)

onMounted(() => {
  if (props.kind !== 'clocks') return
  now.value = new Date()
  clockTimer = window.setInterval(() => {
    now.value = new Date()
  }, 1000)
})

onUnmounted(() => {
  if (clockTimer !== undefined) window.clearInterval(clockTimer)
})
</script>

<template>
  <div class="workspace-art" :class="'workspace-art--' + kind" aria-hidden="true">
    <!-- Chat Bot (Anchor Illustration) -->
    <div v-if="kind === 'bot'" class="bot-art" :data-activity="activity">
      <div class="bot-orbit"></div>
      <i class="bot-blink"></i>
      <div class="bot-antenna"></div>
      <div class="bot-head"><i></i><i></i></div>
      <span class="bot-spark bot-spark--one"></span>
      <span class="bot-spark bot-spark--two"></span>
    </div>

    <!-- Travel: Rounded Suitcase + Boarding Ticket + Map Pin -->
    <div v-else-if="kind === 'travel'" class="companion-art companion-art--travel" :data-activity="activity">
      <div class="art-orbit"></div>
      <span class="art-spark art-spark--a"></span>
      <span class="art-spark art-spark--b"></span>
      <span class="art-spark art-spark--c"></span>
      <svg class="art-svg" viewBox="0 0 240 240" fill="none">
        <!-- Offset solid drop shadow -->
        <rect x="52" y="76" width="114" height="106" rx="24" fill="var(--art-shadow)" transform="translate(0 12)" />
        <!-- Retractable handle -->
        <path d="M88 76V52C88 45.4 93.4 40 100 40H118C124.6 40 130 45.4 130 52V76" stroke="var(--line-art)" stroke-width="5.5" stroke-linecap="round" />
        <!-- Tucked boarding ticket -->
        <g transform="rotate(14 148 72)">
          <rect x="120" y="42" width="54" height="36" rx="8" fill="var(--art-face-alt)" stroke="var(--line-art)" stroke-width="4.5" />
          <line x1="131" y1="54" x2="156" y2="54" stroke="var(--art-dot)" stroke-width="3.5" stroke-linecap="round" />
          <line x1="131" y1="64" x2="147" y2="64" stroke="var(--line-art)" stroke-width="3" stroke-linecap="round" stroke-dasharray="4 4" />
        </g>
        <!-- Suitcase body -->
        <rect x="52" y="76" width="114" height="106" rx="24" fill="var(--art-face)" stroke="var(--line-art)" stroke-width="5.5" />
        <!-- Ribs -->
        <line x1="84" y1="96" x2="84" y2="162" stroke="var(--line-art)" stroke-width="4.5" stroke-linecap="round" opacity=".7" />
        <line x1="109" y1="96" x2="109" y2="162" stroke="var(--line-art)" stroke-width="4.5" stroke-linecap="round" opacity=".7" />
        <line x1="134" y1="96" x2="134" y2="162" stroke="var(--line-art)" stroke-width="4.5" stroke-linecap="round" opacity=".7" />
        <!-- Wheels -->
        <circle cx="76" cy="189" r="7" fill="var(--art-dot)" />
        <circle cx="142" cy="189" r="7" fill="var(--art-dot)" />
        <!-- Dotted route & floating Map Pin -->
        <path d="M168 148C184 148 192 132 186 118" stroke="var(--line-art)" stroke-width="3.5" stroke-linecap="round" stroke-dasharray="5 6" opacity=".75" />
        <g class="art-float-pin">
          <path d="M184 68C171.8 68 162 77.8 162 90C162 106.5 184 126 184 126C184 126 206 106.5 206 90C206 77.8 196.2 68 184 68Z" fill="var(--art-face-alt)" stroke="var(--line-art)" stroke-width="5" stroke-linejoin="round" />
          <circle class="art-accent-dot" cx="184" cy="90" r="8" fill="var(--art-dot)" />
        </g>
      </svg>
    </div>

    <!-- City: Vintage Postcard + Skyline Emblem + Pocket Telescope -->
    <div v-else-if="kind === 'city'" class="companion-art companion-art--city" :data-activity="activity">
      <div class="art-orbit"></div>
      <span class="art-spark art-spark--a"></span>
      <span class="art-spark art-spark--b"></span>
      <span class="art-spark art-spark--c"></span>
      <svg class="art-svg" viewBox="0 0 240 240" fill="none">
        <!-- Offset solid drop shadow -->
        <rect x="40" y="68" width="144" height="100" rx="20" fill="var(--art-shadow)" transform="translate(0 12)" />
        <!-- Postcard frame -->
        <rect x="40" y="68" width="144" height="100" rx="20" fill="var(--art-face)" stroke="var(--line-art)" stroke-width="5.5" />
        <!-- Center divider -->
        <line x1="114" y1="84" x2="114" y2="152" stroke="var(--line-art)" stroke-width="3.5" stroke-linecap="round" opacity=".55" />
        <!-- Minimal skyline / arch emblem on left -->
        <path d="M56 142H98M62 142V114L71 104L80 114V142M84 142V122H95V142" stroke="var(--line-art)" stroke-width="4" stroke-linecap="round" stroke-linejoin="round" />
        <circle class="art-accent-dot" cx="89" cy="94" r="6" fill="var(--art-dot)" />
        <!-- Postage stamp & postmark waves on right -->
        <rect x="144" y="84" width="26" height="30" rx="5" fill="var(--art-face-alt)" stroke="var(--line-art)" stroke-width="3.5" />
        <path d="M126 98Q134 93 142 98M126 108Q134 103 142 108" stroke="var(--art-dot)" stroke-width="3" stroke-linecap="round" opacity=".8" />
        <line x1="126" y1="132" x2="168" y2="132" stroke="var(--line-art)" stroke-width="4" stroke-linecap="round" opacity=".65" />
        <line x1="126" y1="145" x2="156" y2="145" stroke="var(--line-art)" stroke-width="4" stroke-linecap="round" opacity=".45" />
        <!-- Cute pocket telescope peeking at bottom-right -->
        <g transform="rotate(-22 178 164)">
          <rect x="148" y="150" width="54" height="22" rx="9" fill="var(--art-face-alt)" stroke="var(--line-art)" stroke-width="4.5" />
          <rect x="192" y="147" width="14" height="28" rx="6" fill="var(--art-face)" stroke="var(--line-art)" stroke-width="4.5" />
          <circle cx="158" cy="161" r="4" fill="var(--art-dot)" />
        </g>
      </svg>
    </div>

    <!-- Clocks: Twin-Bell Alarm Clock (Live Hands) + Sticky Note Slips -->
    <div v-else-if="kind === 'clocks'" class="companion-art companion-art--clocks" :class="{ 'companion-art--alert': dueCount > 0 }">
      <div class="art-orbit"></div>
      <span class="art-spark art-spark--a"></span>
      <span class="art-spark art-spark--b"></span>
      <span class="art-spark art-spark--c"></span>
      <svg class="art-svg" viewBox="0 0 240 240" fill="none">
        <!-- Floating sticky-note slips -->
        <g transform="rotate(-12 62 152)">
          <rect x="34" y="128" width="52" height="58" rx="10" fill="var(--art-face-alt)" stroke="var(--line-art)" stroke-width="4.5" />
          <line x1="45" y1="145" x2="74" y2="145" stroke="var(--art-dot)" stroke-width="3.5" stroke-linecap="round" />
          <line x1="45" y1="158" x2="68" y2="158" stroke="var(--line-art)" stroke-width="3.5" stroke-linecap="round" opacity=".65" />
        </g>
        <!-- Twin bell ears -->
        <path d="M68 78C60 66 64 52 76 47C88 42 100 50 102 64" fill="var(--art-face-alt)" stroke="var(--line-art)" stroke-width="5" stroke-linecap="round" />
        <path d="M174 78C182 66 178 52 166 47C154 42 142 50 140 64" fill="var(--art-face-alt)" stroke="var(--line-art)" stroke-width="5" stroke-linecap="round" />
        <!-- Clock legs -->
        <line x1="88" y1="176" x2="76" y2="194" stroke="var(--line-art)" stroke-width="5.5" stroke-linecap="round" />
        <line x1="154" y1="176" x2="166" y2="194" stroke="var(--line-art)" stroke-width="5.5" stroke-linecap="round" />
        <!-- Offset solid drop shadow -->
        <circle cx="121" cy="122" r="60" fill="var(--art-shadow)" transform="translate(0 11)" />
        <!-- Clock body -->
        <circle class="clock-face-ring" cx="121" cy="122" r="60" fill="var(--art-face)" stroke="var(--line-art)" stroke-width="5.5" />
        <!-- 12 / 3 / 6 / 9 tick marks -->
        <line x1="121" y1="74" x2="121" y2="82" stroke="var(--art-dot)" stroke-width="4" stroke-linecap="round" />
        <line x1="169" y1="122" x2="161" y2="122" stroke="var(--art-dot)" stroke-width="4" stroke-linecap="round" />
        <line x1="121" y1="170" x2="121" y2="162" stroke="var(--art-dot)" stroke-width="4" stroke-linecap="round" />
        <line x1="73" y1="122" x2="81" y2="122" stroke="var(--art-dot)" stroke-width="4" stroke-linecap="round" />
        <!-- Real-time Hour, Minute, Second Hands -->
        <line x1="121" y1="122" x2="121" y2="94" stroke="var(--line-art)" stroke-width="5.5" stroke-linecap="round" :transform="`rotate(${hourAngle} 121 122)`" />
        <line x1="121" y1="122" x2="121" y2="82" stroke="var(--art-dot)" stroke-width="4" stroke-linecap="round" :transform="`rotate(${minuteAngle} 121 122)`" />
        <line x1="121" y1="128" x2="121" y2="79" stroke="var(--art-dot)" stroke-width="2" stroke-linecap="round" opacity=".75" :transform="`rotate(${secondAngle} 121 122)`" />
        <circle class="art-accent-dot" cx="121" cy="122" r="5.5" fill="var(--art-dot)" />
      </svg>
    </div>

    <!-- WeChat: Dual Chat-Bubble Signal Station + Satellite Antenna -->
    <div v-else class="companion-art companion-art--wechat">
      <div class="art-orbit"></div>
      <span class="art-spark art-spark--a"></span>
      <span class="art-spark art-spark--b"></span>
      <svg class="art-svg" viewBox="0 0 240 240" fill="none">
        <!-- Concentric wireless signal arcs -->
        <path d="M150 56C166 56 179 69 179 85" stroke="var(--art-dot)" stroke-width="4" stroke-linecap="round" opacity=".65" />
        <path d="M150 40C175 40 195 60 195 85" stroke="var(--line-art)" stroke-width="4" stroke-linecap="round" opacity=".45" />
        <!-- Secondary bubble -->
        <rect x="114" y="114" width="84" height="62" rx="22" fill="var(--art-face-alt)" stroke="var(--line-art)" stroke-width="5" />
        <path d="M174 174L184 190L158 176" fill="var(--art-face-alt)" stroke="var(--line-art)" stroke-width="5" stroke-linejoin="round" />
        <!-- Antenna -->
        <line x1="94" y1="84" x2="94" y2="58" stroke="var(--line-art)" stroke-width="5" stroke-linecap="round" />
        <circle class="art-accent-dot" cx="94" cy="52" r="7" fill="var(--art-dot)" />
        <!-- Primary bubble shadow & body -->
        <rect x="42" y="84" width="106" height="76" rx="26" fill="var(--art-shadow)" transform="translate(0 11)" />
        <rect x="42" y="84" width="106" height="76" rx="26" fill="var(--art-face)" stroke="var(--line-art)" stroke-width="5.5" />
        <path d="M68 158L58 176L86 160" fill="var(--art-face)" stroke="var(--line-art)" stroke-width="5.5" stroke-linejoin="round" />
        <!-- Three chat dots -->
        <circle cx="76" cy="122" r="5.5" fill="var(--art-dot)" />
        <circle cx="95" cy="122" r="5.5" fill="var(--art-dot)" />
        <circle cx="114" cy="122" r="5.5" fill="var(--art-dot)" />
      </svg>
    </div>
  </div>
</template>

<style scoped>
.workspace-art {
  --line-art: #587cbc;
  --art-face: #242f53;
  --art-face-alt: #1b2544;
  --art-dot: #a7c7ff;
  --art-shadow: color-mix(in srgb, var(--line-art) 28%, transparent);
  position: absolute;
  inset: 0;
  z-index: 0;
  overflow: hidden;
  pointer-events: none;
}
.app-shell--daylight .workspace-art {
  --line-art: #7289ba;
  --art-face: #c1d1ed;
  --art-face-alt: #d8e3f6;
  --art-dot: #5874ae;
  --art-shadow: color-mix(in srgb, var(--line-art) 24%, transparent);
}

/* Chat Bot (Anchor) */
.bot-art {
  --bot-face: var(--art-face);
  --bot-dot: var(--art-dot);
  position: absolute;
  right: 4%;
  top: 7%;
  width: clamp(230px, 41vw, 560px);
  aspect-ratio: 1;
  opacity: .64;
  transform: rotate(-9deg);
  animation: bot-levitate 7.5s ease-in-out infinite;
  transition: opacity 280ms ease;
}
.app-shell--daylight .bot-art { opacity: .74; }
.bot-orbit {
  position: absolute;
  inset: 7%;
  border: 1px dashed color-mix(in srgb, var(--line-art) 38%, transparent);
  border-radius: 50%;
  transition: border-color 300ms ease, transform 600ms ease;
}
.bot-art[data-activity='thinking'] .bot-orbit,
.bot-art[data-activity='streaming'] .bot-orbit {
  border-color: color-mix(in srgb, var(--bot-dot) 60%, transparent);
  animation: orbit-spin 20s linear infinite;
}
.bot-head {
  position: absolute;
  inset: 33% 18% 25%;
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 17%;
  border: clamp(2px, .36vw, 5px) solid var(--line-art);
  border-radius: 27%;
  background: var(--bot-face);
  box-shadow: 0 14px 0 var(--art-shadow);
  transition: box-shadow 300ms ease, border-color 300ms ease;
}
.bot-art[data-activity='thinking'] .bot-head {
  box-shadow: 0 14px 0 var(--art-shadow), 0 0 36px color-mix(in srgb, var(--waiting) 24%, transparent);
}
.bot-art[data-activity='streaming'] .bot-head {
  box-shadow: 0 14px 0 var(--art-shadow), 0 0 36px color-mix(in srgb, var(--signal) 26%, transparent);
}
.bot-head::before, .bot-head::after { position: absolute; top: 35%; width: 6%; height: 34%; border-radius: 9px; background: var(--line-art); content: ''; }
.bot-head::before { left: -9%; }
.bot-head::after { right: -9%; }
.bot-head i {
  width: 9%;
  height: 21%;
  border-radius: 50%;
  background: var(--bot-dot);
  transform-origin: center;
  animation: bot-eye-blink 6.4s ease-in-out infinite;
  transition: transform 240ms ease, background-color 260ms ease;
}
.bot-art[data-activity='typing'] .bot-head i { transform: translateY(14%); }
.bot-art[data-activity='streaming'] .bot-head i { background: var(--signal); transform: scale(1.1); }
.bot-art[data-activity='thinking'] .bot-head i { background: var(--waiting); }
.bot-antenna { position: absolute; left: calc(50% - 2px); top: 21%; width: 4px; height: 13%; background: var(--line-art); }
.bot-antenna::before {
  position: absolute;
  inset: -9px -5px auto;
  height: 14px;
  border-radius: 50%;
  background: var(--bot-dot);
  content: '';
  transition: background-color 260ms ease, box-shadow 260ms ease;
}
.bot-art[data-activity='typing'] .bot-antenna::before { box-shadow: 0 0 14px var(--bot-dot); }
.bot-art[data-activity='thinking'] .bot-antenna::before { background: var(--waiting); box-shadow: 0 0 18px var(--waiting); animation: beacon-pulse 1.1s ease-in-out infinite alternate; }
.bot-art[data-activity='streaming'] .bot-antenna::before { background: var(--signal); box-shadow: 0 0 18px var(--signal); animation: beacon-pulse .9s ease-in-out infinite alternate; }
.bot-art[data-activity='error'] .bot-antenna::before { background: #e87e88; box-shadow: 0 0 14px #e87e88; }
.bot-blink, .bot-spark { position: absolute; display: block; width: 3%; aspect-ratio: 1; background: var(--bot-dot); border-radius: 50%; }
.bot-blink { left: 6%; top: 55%; opacity: .55; }
.bot-spark--one { right: 13%; top: 19%; }
.bot-spark--two { right: 8%; bottom: 21%; opacity: .5; }

/* Cohesive Companion Illustrations (Travel / City / Clocks / WeChat) */
.companion-art {
  position: absolute;
  right: 4%;
  top: 8%;
  width: clamp(230px, 39vw, 520px);
  aspect-ratio: 1;
  opacity: .56;
  transform: rotate(-7deg);
  animation: art-levitate 8s ease-in-out infinite;
  transition: opacity 280ms ease;
}
.app-shell--daylight .companion-art { opacity: .66; }
.companion-art--city { right: 3%; top: 10%; opacity: .44; }
.app-shell--daylight .companion-art--city { opacity: .52; }
.companion-art--wechat { right: 3%; top: 6%; opacity: .42; }
.app-shell--daylight .companion-art--wechat { opacity: .5; }

.art-orbit {
  position: absolute;
  inset: 7%;
  border: 1px dashed color-mix(in srgb, var(--line-art) 38%, transparent);
  border-radius: 50%;
  transition: border-color 300ms ease;
}
.companion-art[data-activity='thinking'] .art-orbit,
.companion-art[data-activity='streaming'] .art-orbit {
  border-color: color-mix(in srgb, var(--art-dot) 60%, transparent);
  animation: orbit-spin 20s linear infinite;
}
.companion-art[data-activity='thinking'] .art-accent-dot { fill: var(--waiting); }
.companion-art[data-activity='streaming'] .art-accent-dot { fill: var(--signal); }

.companion-art--alert .clock-face-ring {
  stroke: color-mix(in srgb, var(--waiting) 75%, var(--line-art));
  filter: drop-shadow(0 0 12px color-mix(in srgb, var(--waiting) 34%, transparent));
}

.art-svg {
  position: relative;
  display: block;
  width: 100%;
  height: 100%;
}
.art-spark {
  position: absolute;
  display: block;
  width: 3%;
  aspect-ratio: 1;
  border-radius: 50%;
  background: var(--art-dot);
}
.art-spark--a { right: 12%; top: 18%; }
.art-spark--b { left: 8%; top: 52%; opacity: .55; }
.art-spark--c { right: 9%; bottom: 20%; opacity: .48; }
.art-float-pin {
  animation: pin-bob 4.2s ease-in-out infinite alternate;
}

@keyframes bot-levitate {
  0%, 100% { transform: rotate(-9deg) translateY(0); }
  50% { transform: rotate(-7.5deg) translateY(-10px); }
}
@keyframes art-levitate {
  0%, 100% { transform: rotate(-7deg) translateY(0); }
  50% { transform: rotate(-5.5deg) translateY(-9px); }
}
@keyframes pin-bob {
  from { transform: translateY(2px); }
  to { transform: translateY(-5px); }
}
@keyframes bot-eye-blink {
  0%, 44%, 48%, 94%, 100% { scale: 1 1; }
  46% { scale: 1 .12; }
}
@keyframes orbit-spin { from { transform: rotate(0deg); } to { transform: rotate(360deg); } }
@keyframes beacon-pulse { from { opacity: .65; transform: scale(.92); } to { opacity: 1; transform: scale(1.16); } }

@media (max-width: 680px) {
  .bot-art,
  .companion-art {
    top: 16%;
    right: -4%;
    opacity: .4;
  }
  .companion-art--wechat,
  .companion-art--city {
    opacity: .3;
  }
}
@media (prefers-reduced-motion: reduce) {
  .bot-art,
  .bot-orbit,
  .bot-head i,
  .bot-antenna::before,
  .companion-art,
  .art-orbit,
  .art-float-pin {
    animation: none !important;
  }
}
</style>
