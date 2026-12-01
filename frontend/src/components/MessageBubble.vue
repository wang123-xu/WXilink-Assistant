<script setup lang="ts">
import { BookOpen, Check, ChevronRight, Copy, Orbit } from '@lucide/vue'
import MarkdownIt from 'markdown-it'
import { computed, onUnmounted, ref } from 'vue'
import type { Citation, Message } from '../api'
import ItineraryCard from './ItineraryCard.vue'

const props = defineProps<{ message: Message; streaming?: boolean; replyLabel?: string; activeTravel?: boolean; busy?: boolean; authorLabel?: string }>()
defineEmits<{ citation: [value: Citation]; travelReply: [value: string] }>()

const copied = ref(false)
const canCopy = typeof navigator.clipboard?.writeText === 'function'
let copyTimer: number | undefined
const codeCopyTimers = new WeakMap<HTMLButtonElement, number>()

const markdown = new MarkdownIt({ html: false, breaks: true }).disable('image')
markdown.renderer.rules.link_open = (tokens, index, options, _env, renderer) => {
  tokens[index].attrSet('target', '_blank')
  tokens[index].attrSet('rel', 'noopener noreferrer')
  return renderer.renderToken(tokens, index, options)
}
markdown.renderer.rules.fence = (tokens, index) => {
  const token = tokens[index]
  const lang = token.info.trim().split(/\s+/)[0] ?? ''
  const escapedCode = markdown.utils.escapeHtml(token.content)
  const escapedLang = markdown.utils.escapeHtml(lang || 'code')
  const copyAction = canCopy ? '<button type="button" class="code-copy-btn" data-copy-code>复制代码</button>' : ''
  return `<div class="code-block"><div class="code-block-header"><span class="code-lang">${escapedLang}</span>${copyAction}</div><pre><code>${escapedCode}</code></pre></div>`
}

const formatted = computed(() => props.streaming ? '' : markdown.render(props.message.content ?? ''))
const legacyConfirmation = computed(() => props.activeTravel && !props.message.travel && props.message.content.includes('「确认」'))

async function copyMessage() {
  if (!canCopy || !props.message.content) return
  try {
    await navigator.clipboard.writeText(props.message.content)
    copied.value = true
    window.clearTimeout(copyTimer)
    copyTimer = window.setTimeout(() => { copied.value = false }, 2000)
  } catch {
    // Clipboard access may be blocked by browser permissions.
  }
}

async function handleMarkdownClick(event: MouseEvent) {
  const target = event.target as HTMLElement | null
  const button = target?.closest<HTMLButtonElement>('[data-copy-code]')
  if (!button || !canCopy) return
  const codeText = button.closest('.code-block')?.querySelector('pre code')?.textContent ?? ''
  if (!codeText) return
  try {
    await navigator.clipboard.writeText(codeText)
    button.textContent = '已复制'
    window.clearTimeout(codeCopyTimers.get(button))
    codeCopyTimers.set(button, window.setTimeout(() => { button.textContent = '复制代码' }, 2000))
  } catch {
    // Ignore clipboard permission errors.
  }
}

onUnmounted(() => {
  window.clearTimeout(copyTimer)
})
</script>

<template>
  <article v-if="message.role.toUpperCase() === 'USER'" class="message message--user">
    <p class="message-content">{{ replyLabel ?? message.content }}</p>
  </article>
  <article v-else class="message message--assistant">
    <span class="message-avatar" aria-hidden="true"><Orbit :size="17" /></span>
    <div class="message-main">
      <div class="message-header">
        <div class="message-author">{{ authorLabel ?? '模型回复' }}</div>
        <button
          v-if="!streaming && message.content && canCopy"
          type="button"
          class="message-copy-btn"
          :data-copied="copied || undefined"
          :aria-label="copied ? '已复制回复' : '复制回复'"
          @click="copyMessage"
        >
          <Check v-if="copied" :size="13" aria-hidden="true" />
          <Copy v-else :size="13" aria-hidden="true" />
          <span>{{ copied ? '已复制' : '复制回复' }}</span>
        </button>
      </div>
      <div v-if="!streaming && formatted" class="message-markdown" v-html="formatted" @click="handleMarkdownClick"></div>
      <p v-else-if="message.content" class="message-content">{{ message.content }}<span v-if="streaming" class="stream-caret" aria-hidden="true"></span></p>
      <p v-else-if="streaming" class="thinking"><span></span><span></span><span></span><span class="sr-only">正在生成回复</span></p>
      <ItineraryCard v-if="message.plan" :plan="message.plan" />
      <ol v-if="message.travel?.options?.length" class="travel-options" aria-label="旅行规划选项">
        <li v-for="(label, index) in message.travel.options" :key="index">
          <button v-if="activeTravel" type="button" :disabled="busy" @click="$emit('travelReply', String(index + 1))">
            <span class="travel-option-index">{{ index + 1 }}</span><span>{{ label }}</span>
          </button>
          <span v-else class="travel-option-history"><span class="travel-option-index">{{ index + 1 }}</span>{{ label }}</span>
        </li>
      </ol>
      <div v-if="activeTravel && (legacyConfirmation || (message.travel && !['COMPLETE', 'CANCELLED'].includes(message.travel.phase)))" class="travel-prompt-actions">
        <button v-if="legacyConfirmation" type="button" class="text-button" :disabled="busy" @click="$emit('travelReply', '确认')">确认生成</button>
        <button type="button" class="text-button" :disabled="busy" @click="$emit('travelReply', '/取消')">取消规划</button>
      </div>
      <section v-if="message.citations?.length" class="citations" aria-label="引用资料">
        <p>引用资料</p>
        <div class="citation-list">
          <button v-for="(citation, index) in message.citations" :key="`${citation.id}-${index}`" type="button" class="citation-button" @click="$emit('citation', citation)">
            <BookOpen :size="15" /> <span>{{ citation.title }}</span> <ChevronRight :size="14" />
          </button>
        </div>
      </section>
    </div>
  </article>
</template>
