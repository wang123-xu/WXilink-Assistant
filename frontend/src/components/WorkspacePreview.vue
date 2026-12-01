<script setup lang="ts">
withDefaults(defineProps<{ destination: 'CHAT' | 'TRAVEL' | 'CITY' | 'SCHEDULE' | 'WECHAT'; daylight?: boolean }>(), {
  daylight: false,
})
</script>

<template>
  <span class="preview" :class="[`preview--${destination.toLowerCase()}`, { 'preview--day': daylight }]">
    <span class="preview-top">
      <i></i><i></i><i></i>
    </span>
    <span v-if="destination === 'CHAT'" class="mini-chat">
      <span class="mini-chat-rail">
        <strong>模型聊天</strong>
        <i></i><i></i><i></i>
      </span>
      <span class="mini-chat-body">
        <span class="mini-chat-question">给我一个灵感</span>
        <span class="mini-chat-answer"><i></i><i></i><i></i></span>
        <span class="mini-chat-input">发送消息 <b>↑</b></span>
      </span>
    </span>
    <span v-else-if="destination === 'TRAVEL'" class="mini-travel">
      <span class="mini-travel-title">旅行规划</span>
      <span class="mini-travel-picture">
        <i class="mini-travel-sun"></i>
        <i class="mini-travel-ranges"></i>
        <i class="mini-travel-field"></i>
        <i class="mini-travel-walker"></i>
      </span>
      <span class="mini-travel-route"><b>出发</b><i></i><b>到达</b></span>
    </span>
    <span v-else-if="destination === 'CITY'" class="mini-city">
      <strong>城市认知</strong>
      <span class="mini-city-grid">
        <span><i></i>城楼</span>
        <span><i></i>跨江桥</span>
        <span><i></i>博物馆</span>
        <span><i></i>街区</span>
      </span>
    </span>
    <span v-else-if="destination === 'SCHEDULE'" class="mini-schedule">
      <strong>定时提醒</strong>
      <span><b>08:00</b><i></i>晨间阅读</span>
      <span><b>16:30</b><i></i>出门散步</span>
      <span><b>20:00</b><i></i>晚间记录</span>
    </span>
    <span v-else class="mini-wechat">
      <strong>微信连接</strong>
      <span class="mini-wechat-code"><i></i><i></i><i></i></span>
      <span>扫码绑定</span>
    </span>
  </span>
</template>

<style scoped>
.preview {
  position: absolute;
  inset: 11% -3% 6%;
  display: block;
  overflow: hidden;
  border: 1px solid #415173;
  border-radius: 7px;
  background: #141d34;
  color: #e6ecfb;
  font: 500 clamp(5px, calc(var(--size) * .058), 10px)/1.2 'Microsoft YaHei UI', 'PingFang SC', sans-serif;
  text-align: start;
  transform: rotate(-5deg);
  box-shadow: 0 8px 28px #0006;
}

.preview-top {
  display: flex;
  height: 11%;
  align-items: center;
  gap: 3px;
  padding-inline: 21%;
  border-bottom: 1px solid #4d5f8655;
  background: #1c2845;
}

.preview-top i {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: #7f95be;
}

.preview--day {
  border-color: #9eb0cb;
  background: #f6f8fc;
  color: #222c49;
  box-shadow: 0 6px 24px #1d2e5426;
}

.preview--day .preview-top {
  border-bottom-color: #8c939840;
  background: #e1e8f5;
}

.preview--day .preview-top i { background: #5a7096; }

.preview--chat {
  background: #141e33;
  color: #e6ecfb;
}

.preview--day.preview--chat {
  background: #f5f8fe;
  color: #222c49;
}

.preview--day.preview--chat .mini-chat-rail {
  border-right-color: #c7d4ea;
  background: #e9effa;
}

.preview--day.preview--chat .mini-chat-rail i,
.preview--day.preview--chat .mini-chat-answer i {
  background: #98abc9;
}

.preview--day.preview--chat .mini-chat-question {
  background: #33598a;
  color: #fff;
}

.preview--day.preview--chat .mini-chat-input {
  border-color: #aebfd9;
  background: #fff;
}

.preview--day.preview--chat .mini-chat-input b {
  background: #33598a;
  color: #fff;
}

.mini-chat {
  display: grid;
  width: 100%;
  height: 82%;
  grid-template-columns: 35% 65%;
}

.mini-chat-rail {
  display: grid;
  align-content: start;
  gap: 9%;
  padding: 12% 13% 0 19%;
  border-right: 1px solid #5360756b;
  background: #121b28;
}

.mini-chat-rail strong { margin-bottom: 9%; white-space: nowrap; }
.mini-chat-rail i,
.mini-chat-answer i { display: block; height: .42em; border-radius: 1px; background: #a2afbc7d; }
.mini-chat-rail i:nth-of-type(2) { width: 75%; }
.mini-chat-rail i:nth-of-type(3) { width: 49%; }

.mini-chat-body {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: start;
  gap: 9%;
  padding: 9% 17% 0 10%;
}

.mini-chat-question {
  align-self: end;
  padding: .48em .58em;
  border-radius: .55em .55em 0 .55em;
  background: #344a61;
  white-space: nowrap;
}

.mini-chat-answer { display: grid; width: 79%; gap: .42em; }
.mini-chat-answer i:nth-child(2) { width: 91%; }
.mini-chat-answer i:last-child { width: 54%; }

.mini-chat-input {
  display: flex;
  width: 100%;
  min-width: max-content;
  align-items: center;
  justify-content: space-between;
  padding: .42em .5em .42em .7em;
  border: 1px solid #5d6b7f;
  border-radius: .5em;
  background: #212e3d;
  white-space: nowrap;
}

.mini-chat-input b { padding-inline: .5em; border-radius: .25em; background: #b7c9de; color: #1a334e; }
.mini-travel { display: grid; height: 83%; grid-template-rows: auto 1fr auto; gap: 6%; padding: 4% 15% 7%; }
.mini-travel-title { padding-inline: 4%; color: #c7d6f2; font-size: 1.23em; font-weight: 750; }
.preview--day .mini-travel-title { color: #354144; }

.mini-travel-picture {
  position: relative;
  display: block;
  overflow: hidden;
  border-radius: .48em;
  background: #1e3346;
}
.preview--day .mini-travel-picture { background: #b9d1d2; }

.mini-travel-picture i { position: absolute; display: block; }
.mini-travel-sun { top: 17%; left: 59%; width: 11%; aspect-ratio: 1; border-radius: 50%; background: #f5d29b; }

.mini-travel-ranges {
  inset: 22% 0 0 0;
  background: #36635a;
  clip-path: polygon(0 66%, 23% 4%, 40% 46%, 53% 16%, 71% 71%, 86% 39%, 100% 68%, 100% 100%, 0 100%);
}
.preview--day .mini-travel-ranges { background: #5d8a7d; }

.mini-travel-field { inset: 69% -4% -42%; border-radius: 50% 28% 0 0; background: #2d5141; }
.preview--day .mini-travel-field { background: #91a66b; }

.mini-travel-walker {
  inset: 41% 21% 9% auto;
  width: 16%;
  background: linear-gradient(#584334 24%, #e8bb83 24% 40%, #b85839 40% 73%, #374244 73%);
  clip-path: polygon(38% 0, 69% 0, 78% 13%, 66% 37%, 81% 47%, 96% 75%, 72% 76%, 78% 100%, 59% 100%, 49% 79%, 35% 100%, 17% 100%, 30% 71%, 5% 74%, 15% 43%, 34% 37%, 25% 18%);
}

.mini-travel-route { display: flex; align-items: center; gap: .4em; padding: 0 4%; white-space: nowrap; }
.mini-travel-route i { flex: 1; border-top: 1px dashed #6b8896; }

.mini-city { display: grid; gap: .5em; padding: 5% 19%; }
.mini-city strong { font-size: 1.2em; }
.mini-city-grid { display: grid; grid-template-columns: repeat(2, 1fr); gap: .5em; }

.mini-city-grid span {
  display: grid;
  justify-items: center;
  min-width: 0;
  gap: .24em;
  padding: .16em .2em .34em;
  border: 1px solid #3c4d73;
  border-radius: .45em;
  background: #1c2947;
  white-space: nowrap;
}
.preview--day .mini-city-grid span {
  border-color: #b8bab1;
  background: #f9f6ed;
}

.mini-city-grid i { width: 100%; height: 1.75em; border-radius: .24em; background: #2b3f5b; }
.preview--day .mini-city-grid i { background: #bacece; }
.mini-city-grid i::before { display: block; width: 65%; height: 70%; margin: .4em auto 0; background: #89a5ce; clip-path: polygon(0 72%, 20% 72%, 20% 45%, 10% 45%, 50% 0, 90% 45%, 80% 45%, 80% 72%, 100% 72%, 100% 100%, 0 100%); content: ''; }
.preview--day .mini-city-grid i::before { background: #6c5b53; }
.mini-city-grid span:nth-child(2) i { background: #26434c; }
.preview--day .mini-city-grid span:nth-child(2) i { background: #d3dac8; }
.mini-city-grid span:nth-child(2) i::before { background: #89d7d2; clip-path: polygon(0 75%, 18% 75%, 18% 0, 23% 0, 23% 51%, 77% 51%, 77% 0, 82% 0, 82% 75%, 100% 75%, 100% 100%, 0 100%); }
.preview--day .mini-city-grid span:nth-child(2) i::before { background: #627b77; }
.mini-city-grid span:nth-child(3) i { background: #3f3856; }
.preview--day .mini-city-grid span:nth-child(3) i { background: #d8c6aa; }
.mini-city-grid span:nth-child(3) i::before { background: #d2b68a; clip-path: polygon(0 37%, 50% 0, 100% 37%, 100% 47%, 88% 47%, 88% 89%, 100% 89%, 100% 100%, 0 100%, 0 89%, 14% 89%, 14% 47%, 0 47%); }
.preview--day .mini-city-grid span:nth-child(3) i::before { background: #7d6852; }
.mini-city-grid span:nth-child(4) i { background: #2c3858; }
.preview--day .mini-city-grid span:nth-child(4) i { background: #bdc7d1; }
.mini-city-grid span:nth-child(4) i::before { background: #9eb6e4; clip-path: polygon(0 65%, 17% 65%, 17% 41%, 32% 41%, 32% 12%, 52% 12%, 52% 50%, 68% 50%, 68% 36%, 84% 36%, 84% 75%, 100% 75%, 100% 100%, 0 100%); }
.preview--day .mini-city-grid span:nth-child(4) i::before { background: #586c82; }

.mini-schedule { display: grid; gap: .55em; padding: 11% 16% 0; }
.mini-schedule strong { font-size: 1.26em; margin-bottom: .3em; }
.mini-schedule span { display: flex; align-items: center; gap: .45em; padding: .48em .6em; border: 1px solid #3c4d73; border-radius: .4em; background: #1c2947; white-space: nowrap; }
.preview--day .mini-schedule span { border-color: #c1baaa; background: #fcf7ed; }
.mini-schedule b { color: #ffd49c; font-family: Consolas, monospace; }
.preview--day .mini-schedule b { color: #775941; }
.mini-schedule i { width: .34em; aspect-ratio: 1; border-radius: 50%; background: #89d7d2; }
.preview--day .mini-schedule i { background: #b97e42; }

.mini-wechat { display: grid; justify-items: center; gap: .66em; padding-top: 8%; }
.mini-wechat strong { font-size: 1.2em; }
.mini-wechat-code { position: relative; display: block; width: 29%; aspect-ratio: 1; border: .45em solid #f9f7ed; background: repeating-conic-gradient(#2c493f 0 25%, #e6ede0 25% 50%) 0 0 / 27% 25%; box-shadow: 0 0 0 1px #52688f; }
.preview--day .mini-wechat-code { box-shadow: 0 0 0 1px #a4b3a6; }
.mini-wechat-code i { position: absolute; width: 33%; aspect-ratio: 1; border: 1px solid #28443b; background: #355145; box-shadow: inset 0 0 0 1px #e6ede0; }
.mini-wechat-code i:nth-child(2) { top: 0; right: 0; }
.mini-wechat-code i:nth-child(3) { bottom: 0; left: 0; }
</style>

