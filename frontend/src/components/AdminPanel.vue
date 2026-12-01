<script setup lang="ts">
import { confirmAction } from '../confirmAction'
import { Database, FileText, RefreshCw, Trash2, Upload } from '@lucide/vue'
import { onMounted, onUnmounted, ref } from 'vue'
import { api, errorText, post, type KnowledgeDocument } from '../api'
import { shortDate } from '../workspace'

const statuses: Record<KnowledgeDocument['status'], string> = { QUEUED: '排队中', PROCESSING: '处理中', READY: '可检索', FAILED: '处理失败' }
const documents = ref<KnowledgeDocument[]>([])
const loading = ref(false)
const uploadInput = ref<HTMLInputElement>()
const uploading = ref(false)
const workingId = ref<KnowledgeDocument['id']>()
const documentError = ref('')
let poll: ReturnType<typeof setInterval> | undefined

async function load(silent = false) {
  if (loading.value) return
  loading.value = true
  if (!silent) documentError.value = ''
  try {
    documents.value = await api<KnowledgeDocument[]>('/admin/documents')
  } catch (failure) {
    if (!silent) documentError.value = errorText(failure)
  } finally {
    loading.value = false
  }
}

async function upload(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file || uploading.value) return
  const form = new FormData()
  form.set('file', file)
  uploading.value = true
  documentError.value = ''
  try {
    const document = await api<KnowledgeDocument>('/admin/documents', { method: 'POST', body: form })
    if (document) documents.value = [document, ...documents.value.filter((item) => item.id !== document.id)]
    await load(true)
  } catch (failure) {
    documentError.value = errorText(failure)
  } finally {
    input.value = ''
    uploading.value = false
  }
}

async function changeDocument(document: KnowledgeDocument, remove = false) {
  if (workingId.value !== undefined) return
  if (remove && !await confirmAction('删除文档', `确认删除「${document.title}」？`, '删除')) return
  workingId.value = document.id
  documentError.value = ''
  const path = `/admin/documents/${encodeURIComponent(document.id)}`
  try {
    if (remove) {
      await api(path, { method: 'DELETE' })
      documents.value = documents.value.filter((item) => item.id !== document.id)
    } else {
      const updated = await post<KnowledgeDocument>(`${path}/retry`)
      if (updated) documents.value = documents.value.map((item) => item.id === updated.id ? updated : item)
    }
    await load(true)
  } catch (failure) {
    documentError.value = errorText(failure)
  } finally {
    workingId.value = undefined
  }
}

onMounted(() => {
  void load()
  poll = setInterval(() => {
    if (!uploading.value && workingId.value === undefined && documents.value.some((item) => ['QUEUED', 'PROCESSING'].includes(item.status))) void load(true)
  }, 3000)
})
onUnmounted(() => clearInterval(poll))
</script>

<template>
  <main class="panel-page" aria-labelledby="admin-title">
    <div class="panel-page-title"><span class="panel-icon"><Database :size="23" /></span><h1 id="admin-title">知识库管理</h1><p>管理工作台可检索的共享文档。</p></div>
    <section class="settings-card" aria-labelledby="admin-documents">
      <div class="settings-card-heading">
        <div class="settings-card-icon"><FileText :size="22" /></div>
        <div><h2 id="admin-documents">知识库文档</h2><p>文档处理完成后，成员就可以在知识问答中检索。</p></div>
        <div class="settings-heading-actions">
          <button title="刷新文档" aria-label="刷新文档" class="icon-button" type="button" :disabled="loading" @click="load()"><RefreshCw :size="17" :class="{ spin: loading }" /></button>
          <input ref="uploadInput" type="file" hidden @change="upload" />
          <button class="primary-button" type="button" :disabled="uploading" @click="uploadInput?.click()"><Upload :size="17" /> {{ uploading ? '上传中…' : '上传文档' }}</button>
        </div>
      </div>
      <p v-if="documentError" class="form-error" role="alert">{{ documentError }}</p>
      <ul v-if="documents.length" class="documents-list">
        <li v-for="document in documents" :key="document.id">
          <FileText :size="18" class="document-icon" aria-hidden="true" />
          <div class="document-name"><strong>{{ document.title }}</strong><small>{{ shortDate(document.updatedAt) }}</small><small v-if="document.error" class="document-error">{{ document.error }}</small></div>
          <span class="status-pill" :class="`status-${document.status.toLowerCase()}`"><i></i>{{ statuses[document.status] }}</span>
          <button v-if="document.status === 'FAILED'" class="icon-button" type="button" :title="`重试 ${document.title}`" :aria-label="`重试 ${document.title}`" :disabled="workingId !== undefined" @click="changeDocument(document)"><RefreshCw :size="16" /></button>
          <button class="icon-button danger-button" type="button" :title="`删除 ${document.title}`" :aria-label="`删除 ${document.title}`" :disabled="workingId !== undefined" @click="changeDocument(document, true)"><Trash2 :size="17" /></button>
        </li>
      </ul>
      <p v-else class="settings-empty" role="status">{{ loading ? '正在加载文档…' : '知识库还没有文档。' }}</p>
    </section>
  </main>
</template>
