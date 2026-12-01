<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'

withDefaults(defineProps<{ daylight: boolean; parallaxX?: number; parallaxY?: number }>(), {
  parallaxX: 0,
  parallaxY: 0,
})

const city = ref<HTMLDivElement>()
const towers = ref<HTMLDivElement>()
const nightCity = ref<HTMLCanvasElement>()
const dayCity = ref<HTMLCanvasElement>()
const windowLightsBase = ref<HTMLCanvasElement>()
const windowLightsA = ref<HTMLCanvasElement>()
const windowLightsB = ref<HTMLCanvasElement>()
const windowLightsC = ref<HTMLCanvasElement>()

// Each tuple is the facade width, roof height, and width of the raised roof.
const skyline = [
  [18, 28, 0], [20, 42, 9], [13, 32, 5], [27, 61, 13], [14, 24, 0],
  [17, 35, 6], [26, 50, 12], [14, 22, 0], [18, 37, 8], [22, 58, 10],
  [21, 39, 0], [14, 25, 6], [17, 42, 8], [24, 58, 12], [16, 33, 7],
  [25, 45, 11], [12, 27, 0], [21, 52, 9], [20, 36, 7], [20, 29, 0],
  [16, 42, 7], [26, 67, 14], [20, 52, 8], [17, 32, 0], [19, 44, 7],
  [29, 62, 14], [17, 37, 7], [21, 48, 0], [16, 28, 8], [24, 59, 12],
  [22, 48, 9], [17, 36, 6], [21, 55, 12], [23, 67, 10], [15, 33, 0],
] as const

const nightFacades = ['#131c31', '#172239', '#1a273d', '#141f34', '#1d2a40']
const dayFacades = ['#778ba0', '#8fa0af', '#697e94', '#8297a9', '#9caab6']
const lights = ['#bb7746', '#e2a456', '#f3c679', '#f8d7a1']
const skylineWidth = skyline.reduce((width, building) => width + building[0] + 1, 0)
let resizeObserver: ResizeObserver | undefined

function paintSkyline() {
  if (!city.value || !towers.value || !nightCity.value || !dayCity.value
    || !windowLightsBase.value || !windowLightsA.value || !windowLightsB.value || !windowLightsC.value) return

  const pixel = city.value.clientWidth > 680 ? 3 : 2
  const width = Math.ceil(city.value.clientWidth / pixel)
  const height = Math.ceil(towers.value.clientHeight / pixel)
  const night = prepareCanvas(nightCity.value, width, height, pixel)
  const day = prepareCanvas(dayCity.value, width, height, pixel)
  const lampsBase = prepareCanvas(windowLightsBase.value, width, height, pixel)
  const lampsA = prepareCanvas(windowLightsA.value, width, height, pixel)
  const lampsB = prepareCanvas(windowLightsB.value, width, height, pixel)
  const lampsC = prepareCanvas(windowLightsC.value, width, height, pixel)
  if (!night || !day || !lampsBase || !lampsA || !lampsB || !lampsC) return

  const heightScale = height / 72
  const centered = Math.floor((width - skylineWidth) / 2)
  const startX = centered - Math.ceil(centered / skylineWidth) * skylineWidth
  for (let x = startX; x < width; x += skylineWidth) paintBlock(x)

  function paintBlock(startX: number) {
    let x = startX
    skyline.forEach(([buildingWidth, logicalHeight, roofWidth], index) => {
      if (x + buildingWidth >= 0 && x < width && night && day && lampsBase && lampsA && lampsB && lampsC) {
        const roofHeight = Math.round(logicalHeight * heightScale)
        const top = height - roofHeight
        const colorIndex = (index * 3 + Math.floor(index / 4)) % nightFacades.length

        paintFacade(night, nightFacades[colorIndex], '#283347', '#0c1425')
        paintFacade(day, dayFacades[colorIndex], '#b0bcc5', '#667a8e')

        const windowSize = index % 3 === 0 ? 3 : 2
        const windowStep = windowSize + 2
        for (let row = 0, y = top + 5; y < height - 3; y += 5, row++) {
          for (let column = 0, windowX = x + 3; windowX + windowSize < x + buildingWidth - 1; windowX += windowStep, column++) {
            const pattern = (index * 13 + row * 17 + column * 7 + row * column) % 29
            night.fillStyle = pattern < 13 ? '#10192a' : '#1f2c42'
            night.fillRect(windowX, y, windowSize, windowSize)
            day.fillStyle = pattern < 12 ? '#6c8091' : '#acbcc6'
            day.fillRect(windowX, y, windowSize, windowSize)

            const slot = (index * 7 + row * 11 + column * 13) % 20
            if (pattern < 10 || (row > logicalHeight / 8 && pattern < 15)) {
              const target = slot < 9 ? lampsBase : slot < 13 ? lampsA : slot < 17 ? lampsB : lampsC
              target.fillStyle = lights[(pattern + row + index) % lights.length]
              target.fillRect(windowX, y, windowSize, windowSize)
            } else if (pattern >= 15 && pattern < 19) {
              const target = slot % 3 === 0 ? lampsA : slot % 3 === 1 ? lampsB : lampsC
              target.fillStyle = lights[(pattern + row + index) % lights.length]
              target.fillRect(windowX, y, windowSize, windowSize)
            }
          }
        }

        function paintFacade(context: CanvasRenderingContext2D, fill: string, trim: string, shade: string) {
          context.fillStyle = fill
          context.fillRect(x, top, buildingWidth, roofHeight)
          if (roofWidth) {
            const step = Math.floor((buildingWidth - roofWidth) / 2)
            context.fillRect(x + step, top - 3, roofWidth, 3)
            if (index % 4 === 1 || index % 7 === 0) {
              context.fillRect(x + step + 3, top - 7, 1, 4)
              context.fillRect(x + step + 1, top - 7, 5, 1)
            }
          }

          context.fillStyle = trim
          context.fillRect(x, top, buildingWidth - 1, 1)
          context.fillStyle = shade
          context.fillRect(x + buildingWidth - 1, top, 1, roofHeight)
          context.fillRect(x, height - 2, buildingWidth, 2)
        }
      }
      x += buildingWidth + 1
    })
  }
}

function prepareCanvas(canvas: HTMLCanvasElement, width: number, height: number, pixel: number) {
  canvas.width = width
  canvas.height = height
  canvas.style.setProperty('--canvas-width', `${width * pixel}px`)
  canvas.style.setProperty('--canvas-height', `${height * pixel}px`)
  return canvas.getContext('2d')
}

onMounted(() => {
  if (!city.value) return
  resizeObserver = new ResizeObserver(paintSkyline)
  resizeObserver.observe(city.value)
  paintSkyline()
})

onUnmounted(() => resizeObserver?.disconnect())
</script>

<template>
  <div
    ref="city"
    class="city-scene"
    :class="{ 'city-scene--day': daylight }"
    :style="{ '--px': parallaxX, '--py': parallaxY }"
    aria-hidden="true"
  >
    <div class="city-sky-day"></div>
    <div class="city-stars"></div>
    <div class="city-stars city-stars--twinkle"></div>
    <div class="city-clouds"><i></i><i></i><i></i></div>
    <div class="city-sun-path"><div class="city-sun"></div></div>
    <div class="city-horizon-haze"></div>
    <div ref="towers" class="city-towers">
      <canvas ref="nightCity" class="city-tower-layer"></canvas>
      <canvas ref="dayCity" class="city-tower-layer city-tower-layer--day"></canvas>
      <canvas ref="windowLightsBase" class="city-tower-layer city-tower-layer--lights"></canvas>
      <canvas ref="windowLightsA" class="city-tower-layer city-tower-layer--lights city-tower-layer--switch-a"></canvas>
      <canvas ref="windowLightsB" class="city-tower-layer city-tower-layer--lights city-tower-layer--switch-b"></canvas>
      <canvas ref="windowLightsC" class="city-tower-layer city-tower-layer--lights city-tower-layer--switch-c"></canvas>
    </div>
    <div class="city-ground"></div>
  </div>
</template>

<style scoped>
.city-scene {
  --scene-fade: 1100ms;
  --ground-height: clamp(36px, 7.5%, 70px);
  --tower-height: clamp(105px, 27%, 244px);
  --sun-x: 63%;
  --sun-y: 34%;
  --sun-size: clamp(54px, 7vw, 91px);
  position: absolute;
  inset: 0;
  overflow: hidden;
  background: linear-gradient(180deg, #080e1d 50%, #101525 82%, #201a25 100%);
  pointer-events: none;
}

.city-sky-day {
  position: absolute;
  inset: 0;
  opacity: 0;
  background: linear-gradient(180deg, #a8bdce 2%, #b7cad7 52%, #cbd5db 77%, #e2cfc5 100%);
  transition: opacity var(--scene-fade) ease 210ms;
}

.city-stars {
  position: absolute;
  inset: -8px;
  background:
    radial-gradient(circle at 9% 17%, #9eabc275 0 1px, transparent 1.4px),
    radial-gradient(circle at 16% 38%, #8497af68 0 1px, transparent 1.25px),
    radial-gradient(circle at 26% 10%, #aab6ce85 0 1px, transparent 1.4px),
    radial-gradient(circle at 37% 28%, #a9b6cb75 0 1px, transparent 1.4px),
    radial-gradient(circle at 53% 22%, #abb6cc50 0 1px, transparent 1.25px),
    radial-gradient(circle at 60% 12%, #c6d0df85 0 1px, transparent 1.4px),
    radial-gradient(circle at 69% 24%, #ced4df65 0 1px, transparent 1.4px),
    radial-gradient(circle at 84% 17%, #aabed985 0 1px, transparent 1.4px),
    radial-gradient(circle at 90% 33%, #91a3c85c 0 1px, transparent 1.35px),
    radial-gradient(circle at 95% 47%, #c5c5d080 0 1px, transparent 1.4px),
    radial-gradient(circle at 5% 54%, #a2a9bf75 0 1px, transparent 1.4px),
    radial-gradient(circle at 13% 66%, #c8c4d650 0 1px, transparent 1.4px),
    radial-gradient(circle at 39% 58%, #9eabc268 0 1px, transparent 1.4px),
    radial-gradient(circle at 56% 52%, #9eabc250 0 1px, transparent 1.4px),
    radial-gradient(circle at 83% 58%, #9eabc275 0 1px, transparent 1.4px);
  transform: translate(calc(var(--px, 0) * -5px), calc(var(--py, 0) * -4px));
  transition: opacity 800ms ease 610ms, transform 240ms ease-out;
}

.city-stars--twinkle {
  background:
    radial-gradient(circle at 21% 22%, #dce5f590 0 1.1px, transparent 1.6px),
    radial-gradient(circle at 46% 14%, #e5ebf890 0 1.1px, transparent 1.6px),
    radial-gradient(circle at 74% 19%, #dce5f585 0 1.1px, transparent 1.6px),
    radial-gradient(circle at 88% 43%, #c9d5ec80 0 1px, transparent 1.5px),
    radial-gradient(circle at 31% 45%, #d6e0f27a 0 1px, transparent 1.5px);
  animation: star-twinkle 5.4s ease-in-out infinite alternate;
}

.city-clouds {
  position: absolute;
  inset: -8px;
  opacity: 0;
  transform: translate(calc(var(--px, 0) * -6px), calc(var(--py, 0) * -4px));
  transition: opacity 640ms ease, transform 240ms ease-out;
}

.city-clouds i {
  position: absolute;
  inset: var(--y) auto auto var(--x);
  width: clamp(27px, 7vw, 102px);
  height: clamp(6px, 1.25vw, 16px);
  clip-path: polygon(0 64%, 17% 64%, 17% 45%, 34% 45%, 34% 20%, 48% 20%, 48% 0, 64% 0, 64% 26%, 75% 26%, 75% 52%, 92% 52%, 92% 68%, 100% 68%, 100% 83%, 0 83%);
  background: #edebdf;
  opacity: var(--cloud-opacity);
  animation: cloud-drift var(--cloud-speed, 64s) ease-in-out var(--cloud-delay, 0s) infinite alternate;
}

.city-clouds i:nth-child(1) { --x: 11%; --y: 37%; --cloud-opacity: .69; --cloud-speed: 58s; --cloud-delay: -12s; }
.city-clouds i:nth-child(2) { --x: 83%; --y: 50%; --cloud-opacity: .57; --cloud-speed: 72s; --cloud-delay: -28s; width: clamp(24px, 5vw, 71px); }
.city-clouds i:nth-child(3) { --x: 78%; --y: 14%; --cloud-opacity: .54; --cloud-speed: 84s; --cloud-delay: -41s; width: clamp(21px, 4vw, 56px); }

.city-sun-path {
  position: absolute;
  inset: 0;
  transform: translateY(61%);
  transition: transform 1550ms cubic-bezier(.32, .03, .24, 1);
}

.city-sun {
  position: absolute;
  inset: var(--sun-y) auto auto var(--sun-x);
  width: var(--sun-size);
  aspect-ratio: 1;
  clip-path: polygon(35% 0, 65% 0, 65% 4%, 77% 4%, 77% 11%, 88% 11%, 88% 22%, 95% 22%, 95% 34%, 100% 34%, 100% 66%, 95% 66%, 95% 78%, 88% 78%, 88% 89%, 77% 89%, 77% 96%, 65% 96%, 65% 100%, 35% 100%, 35% 96%, 23% 96%, 23% 89%, 12% 89%, 12% 78%, 5% 78%, 5% 66%, 0 66%, 0 34%, 5% 34%, 5% 22%, 12% 22%, 12% 11%, 23% 11%, 23% 4%, 35% 4%);
  background: linear-gradient(#fff0c8 40%, #ecd0a1);
  opacity: 0;
  transform: translate(-50%, -50%);
  translate: calc(var(--px, 0) * -4px) calc(var(--py, 0) * -3px);
  transition: opacity 320ms ease 880ms, translate 240ms ease-out;
}

.city-horizon-haze {
  position: absolute;
  inset: auto 0 calc(var(--ground-height) - 3%) 0;
  height: 27%;
  opacity: .54;
  background: radial-gradient(ellipse 48% 30% at 62% 96%, #9257379c, #734a3a26 61%, transparent 100%);
  transition: opacity 800ms ease;
}

.city-towers {
  position: absolute;
  inset: auto 0 var(--ground-height);
  height: var(--tower-height);
}

.city-tower-layer {
  position: absolute;
  bottom: 0;
  left: 0;
  display: block;
  width: var(--canvas-width, 100%);
  height: var(--canvas-height, 100%);
  image-rendering: pixelated;
}

.city-tower-layer--day {
  opacity: 0;
  transition: opacity var(--scene-fade) ease 190ms;
}

.city-tower-layer--lights {
  opacity: .92;
  transition: opacity 650ms ease 940ms;
}

.city-tower-layer--switch-a {
  animation: window-switch 10s ease-in-out 0s infinite;
}

.city-tower-layer--switch-b {
  animation: window-switch 12.5s ease-in-out -4.2s infinite;
}

.city-tower-layer--switch-c {
  animation: window-switch 15s ease-in-out -9.1s infinite;
}

.city-ground {
  position: absolute;
  inset: auto 0 0;
  height: var(--ground-height);
  border-top: 2px solid #443035;
  background:
    radial-gradient(ellipse 42% 36% at 61% 0%, #65412f3b, transparent 95%),
    linear-gradient(180deg, #131524 1px, #0b101c 29%, #080e1d);
  transition: border-color var(--scene-fade) ease;
}

.city-ground::before {
  position: absolute;
  inset: 0;
  opacity: 0;
  background: linear-gradient(#a5afb8, #b3c2ce);
  transition: opacity var(--scene-fade) ease 190ms;
  content: '';
}

.city-scene--day .city-sky-day,
.city-scene--day .city-tower-layer--day,
.city-scene--day .city-ground::before { opacity: 1; }

.city-scene--day .city-stars { opacity: 0; transition-delay: 0ms; }
.city-scene--day .city-clouds { opacity: 1; transition-delay: 430ms; }
.city-scene--day .city-sun-path { transform: none; }
.city-scene--day .city-sun { opacity: 1; transition-delay: 0ms; }
.city-scene--day .city-horizon-haze { opacity: .06; }
.city-scene--day .city-tower-layer--lights { opacity: 0; transition-delay: 0ms; }
.city-scene--day .city-tower-layer--switch-a,
.city-scene--day .city-tower-layer--switch-b,
.city-scene--day .city-tower-layer--switch-c { animation-play-state: paused; }
.city-scene--day .city-ground { border-color: #81909e; }

@keyframes window-switch {
  0%, 12% { opacity: 0; }
  22%, 56% { opacity: .96; }
  66%, 100% { opacity: 0; }
}

@keyframes star-twinkle {
  from { opacity: .35; }
  to { opacity: .95; }
}

@keyframes cloud-drift {
  from { transform: translateX(-24px); }
  to { transform: translateX(24px); }
}

@media (max-width: 680px) {
  .city-scene {
    --ground-height: clamp(38px, 8%, 58px);
    --tower-height: clamp(78px, 20%, 164px);
    --sun-x: 79%;
    --sun-y: 49%;
  }
}

@media (prefers-reduced-motion: reduce) {
  .city-scene *, .city-ground::before { transition: none; animation: none !important; }
}
</style>

