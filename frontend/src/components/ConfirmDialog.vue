<script setup lang="ts">
import { ref, watch } from 'vue'
import { pendingDecision, settleDecision } from '../confirmAction'

const dialog = ref<HTMLDialogElement>()

watch(pendingDecision, (decision) => {
  if (decision && !dialog.value?.open) dialog.value?.showModal()
  if (!decision && dialog.value?.open) dialog.value.close()
}, { flush: 'post' })
</script>

<template>
  <dialog ref="dialog" class="citation-dialog decision-dialog" aria-labelledby="decision-title" aria-describedby="decision-message" @cancel.prevent="settleDecision(false)" @click.self="settleDecision(false)">
    <div v-if="pendingDecision" class="citation-dialog-content">
      <h2 id="decision-title">{{ pendingDecision.title }}</h2>
      <p id="decision-message">{{ pendingDecision.message }}</p>
      <div class="decision-actions">
        <button type="button" class="secondary-button" autofocus @click="settleDecision(false)">取消</button>
        <button type="button" class="decision-confirm" @click="settleDecision(true)">{{ pendingDecision.action }}</button>
      </div>
    </div>
  </dialog>
</template>
