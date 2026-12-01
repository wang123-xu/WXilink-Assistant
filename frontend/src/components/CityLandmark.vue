<script setup lang="ts">
defineProps<{ slug: string }>()
</script>

<template>
  <div class="city-landmark" :class="'city-landmark--' + slug" aria-hidden="true">
    <i class="landmark-sun"></i><i class="landmark-foot"></i>
    <i class="landmark-main"></i><i class="landmark-top"></i><i class="landmark-extra"></i>
  </div>
</template>

<style scoped>
.city-landmark { --landmark: #aa8fbb; --trim: #e4bf98; position: relative; isolation: isolate; height: 116px; overflow: hidden; background: color-mix(in srgb, var(--landmark) 24%, var(--paper)); }
.city-landmark i { position: absolute; display: block; transition: transform 320ms cubic-bezier(.22, .72, .24, 1), opacity 260ms ease; }
.landmark-sun { left: 62%; bottom: 26%; width: 49px; aspect-ratio: 1; border-radius: 50%; background: color-mix(in srgb, var(--trim) 68%, var(--paper)); opacity: .8; }
.landmark-foot { inset: auto 0 0; height: 14%; background: color-mix(in srgb, var(--landmark) 61%, var(--paper)); }
.landmark-main, .landmark-top, .landmark-extra { background: var(--landmark); left: 50%; transform: translateX(-50%); }
:global(.city-card:hover) .landmark-sun,
:global(.city-card:focus-visible) .landmark-sun {
  transform: translateY(-6px) scale(1.08);
  opacity: .96;
}
:global(.city-card:hover) .landmark-main,
:global(.city-card:hover) .landmark-top,
:global(.city-card:hover) .landmark-extra,
:global(.city-card:focus-visible) .landmark-main,
:global(.city-card:focus-visible) .landmark-top,
:global(.city-card:focus-visible) .landmark-extra {
  transform: translateX(-50%) scale(1.045);
}
.city-landmark--beijing { --landmark: #626ba1; --trim: #cda276; }
.city-landmark--beijing .landmark-main { inset: 21% auto 11% 50%; width: 62%; clip-path: polygon(50% 0,66% 23%,60% 23%,78% 49%,69% 49%,93% 75%,78% 75%,78% 91%,100% 91%,100% 100%,0 100%,0 91%,22% 91%,22% 75%,7% 75%,31% 49%,22% 49%,40% 23%,34% 23%); }
.city-landmark--shanghai { --landmark: #a36187; --trim: #d2a16f; }
.city-landmark--shanghai .landmark-main { bottom: 10%; width: 9%; height: 79%; clip-path: polygon(47% 0,53% 0,54% 22%,68% 23%,63% 65%,100% 100%,0 100%,37% 65%,32% 23%,46% 22%); }
.city-landmark--shanghai .landmark-top, .city-landmark--shanghai .landmark-extra { bottom: 37%; width: 28px; aspect-ratio: 1; border-radius: 50%; }
.city-landmark--shanghai .landmark-extra { bottom: 64%; width: 18px; }
.city-landmark--nanjing { --landmark: #8b886d; --trim: #d2af86; }
.city-landmark--nanjing .landmark-main { bottom: 10%; width: 78%; height: 53%; clip-path: polygon(0 12%,10% 12%,10% 0,20% 0,20% 12%,30% 12%,30% 0,40% 0,40% 12%,60% 12%,60% 0,70% 0,70% 12%,80% 12%,80% 0,90% 0,90% 12%,100% 12%,100% 100%,61% 100%,61% 69%,56% 58%,44% 58%,39% 69%,39% 100%,0 100%); }
.city-landmark--chengdu { --landmark: #9c7666; --trim: #e3bd85; }
.city-landmark--chengdu .landmark-main { bottom: 8%; width: 78%; height: 35%; clip-path: polygon(0 0,100% 0,100% 100%,85% 100%,85% 54%,76% 30%,64% 47%,64% 100%,59% 100%,59% 54%,50% 30%,40% 54%,40% 100%,35% 100%,35% 47%,24% 30%,15% 54%,15% 100%,0 100%); }
.city-landmark--chengdu .landmark-top { bottom: 42%; width: 63%; height: 29%; clip-path: polygon(13% 28%,41% 28%,50% 0,59% 28%,87% 28%,100% 64%,93% 64%,93% 100%,7% 100%,7% 64%,0 64%); }
.city-landmark--wuhan { --landmark: #936d87; --trim: #e0bd78; }
.city-landmark--wuhan .landmark-main { bottom: 10%; width: 63%; height: 73%; clip-path: polygon(50% 0,54% 8%,72% 21%,63% 20%,63% 31%,80% 44%,70% 43%,70% 55%,89% 69%,77% 68%,77% 79%,100% 92%,83% 90%,83% 100%,17% 100%,17% 90%,0 92%,23% 79%,23% 68%,11% 69%,30% 55%,30% 43%,20% 44%,37% 31%,37% 20%,28% 21%,46% 8%); }
.city-landmark--tianjin { --landmark: #698f97; --trim: #e3ac95; }
.city-landmark--tianjin .landmark-main { bottom: 14%; width: 60px; aspect-ratio: 1; height: auto; border: 3px solid var(--landmark); border-radius: 50%; background: repeating-conic-gradient(var(--landmark) 0deg 3deg, transparent 3deg 45deg); }
.city-landmark--tianjin .landmark-top { bottom: 9%; width: 32px; height: 34%; clip-path: polygon(48% 0,52% 0,100% 100%,86% 100%,50% 22%,14% 100%,0 100%); }
.city-landmark--shenzhen { --landmark: #687baa; --trim: #d6b59a; }
.city-landmark--shenzhen .landmark-main { bottom: 10%; width: 19%; height: 83%; clip-path: polygon(44% 3%,62% 0,73% 21%,100% 100%,0 100%,27% 21%); }
.city-landmark--shenzhen .landmark-extra { bottom: 10%; width: 49%; height: 31%; clip-path: polygon(0 15%,26% 15%,26% 100%,80% 100%,80% 0,100% 0,100% 100%,0 100%); }
</style>
