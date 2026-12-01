<script setup lang="ts">
import { Settings2 } from '@lucide/vue'
import { onMounted, ref } from 'vue'
import { api, errorText, post } from '../api'

interface ModelStatus { model: string; keyConfigured: boolean; secretStorageAvailable: boolean }
const settings = ref<ModelStatus>()
const model = ref('')
const key = ref('')
const busy = ref<'load' | 'save' | 'test'>()
const error = ref('')
const notice = ref('')

function apply(view: ModelStatus) {
  settings.value = view
  model.value = view.model
}

async function run(action: 'load' | 'save' | 'test') {
  if (busy.value) return
  error.value = ''
  notice.value = ''
  if (action === 'save' && !model.value.trim()) {
    error.value = '请输入模型 ID。'
    return
  }
  busy.value = action
  try {
    if (action === 'load') {
      apply(await api<ModelStatus>('/admin/model'))
    } else if (action === 'save') {
      apply(await post<ModelStatus>('/admin/model', { model: model.value.trim(), apiKey: key.value.trim() }))
      key.value = ''
      notice.value = '模型配置已生效。'
    } else {
      const result = await post<{ message: string }>('/admin/model/test')
      notice.value = result.message
    }
  } catch (failure) {
    error.value = errorText(failure)
  } finally {
    busy.value = undefined
  }
}

onMounted(() => run('load'))
</script>

<template>
  <main class="operator-page" aria-labelledby="model-title">
    <div class="operator-page-title"><div><h1 id="model-title"><Settings2 :size="24" /> 模型 API</h1><p>配置阿里云百炼模型和 API 密钥，并测试连接。</p></div></div>
    <p v-if="busy === 'load'" class="loading-note" role="status">正在读取模型配置…</p>
    <p v-if="error" class="form-error" role="alert">{{ error }}</p>
    <button v-if="!settings && error" type="button" class="secondary-button" @click="run('load')">重新读取</button>
    <form v-if="settings" class="settings-card operator-model-form auth-form" novalidate @submit.prevent="run('save')">
      <label>模型 ID<input v-model="model" name="model" maxlength="128" autocomplete="off" spellcheck="false" required /></label>
      <label>API 密钥<input v-model="key" type="password" name="apiKey" maxlength="500" autocomplete="off" :disabled="!settings.secretStorageAvailable" aria-describedby="key-status" /></label>
      <p id="key-status" class="settings-note">{{ settings.secretStorageAvailable ? (settings.keyConfigured ? '已配置。留空会继续使用现有密钥。' : '待配置。保存后可测试连接。') : '本机密钥存储未启用。' }}</p>
      <div class="card-actions">
        <button type="submit" class="primary-button" :disabled="!!busy">{{ busy === 'save' ? '正在保存…' : '保存配置' }}</button>
        <button type="button" class="secondary-button" :disabled="!!busy || !settings.keyConfigured" @click="run('test')">{{ busy === 'test' ? '正在测试…' : '测试已保存配置' }}</button>
      </div>
      <p v-if="notice" class="form-notice" role="status">{{ notice }}</p>
    </form>
  </main>
</template>
