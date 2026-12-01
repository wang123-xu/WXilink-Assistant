<script setup lang="ts">
import { ChevronLeft, ChevronRight, RefreshCw, Users } from '@lucide/vue'
import { onMounted, ref } from 'vue'
import { api, errorText } from '../api'

interface UserPage {
  items: { id: number; username?: string | null; guest: boolean; createdAt: string; lastSeenAt?: string | null; conversations: number; messages: number }[]
  page: number
  pageSize: number
  total: number
}

const view = ref<UserPage>()
const busy = ref(false)
const error = ref('')
const date = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })

function formatTime(value?: string | null) {
  if (!value) return '—'
  const timestamp = new Date(/(?:Z|[+-]\d{2}:\d{2})$/i.test(value) ? value : value + 'Z')
  return Number.isNaN(timestamp.getTime()) ? '—' : date.format(timestamp)
}

async function load(page = 0) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    view.value = await api<UserPage>(`/admin/users?page=${page}`)
  } catch (failure) {
    error.value = errorText(failure)
  } finally {
    busy.value = false
  }
}

onMounted(() => load())
</script>

<template>
  <main class="operator-page" aria-labelledby="users-title">
    <div class="operator-page-title">
      <div><h1 id="users-title"><Users :size="24" /> 用户信息</h1><p>查看访客与账号的最近访问和会话统计。</p></div>
      <button type="button" class="secondary-button" :disabled="busy" @click="load(view?.page)"><RefreshCw :size="16" /> 刷新</button>
    </div>
    <p v-if="error" class="form-error" role="alert">{{ error }}</p>
    <p v-if="busy" class="loading-note" role="status">正在加载用户数据…</p>
    <p v-else-if="view && !view.items.length" class="settings-empty">暂无用户。</p>
    <section v-if="view?.items.length" class="settings-card">
      <div class="operator-table-wrap">
        <table class="operator-table">
          <caption class="sr-only">用户访问与会话统计</caption>
          <thead>
            <tr><th scope="col">用户编号</th><th scope="col">账号</th><th scope="col">首次访问</th><th scope="col">最近访问</th><th scope="col">会话</th><th scope="col">消息</th></tr>
          </thead>
          <tbody>
            <tr v-for="row in view.items" :key="row.id">
              <td>{{ row.id }}</td><td>{{ row.guest ? '访客' : row.username || '已有账号' }}</td>
              <td>{{ formatTime(row.createdAt) }}</td><td>{{ formatTime(row.lastSeenAt) }}</td>
              <td>{{ row.conversations }}</td><td>{{ row.messages }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <div class="operator-pages">
        <span>共 {{ view.total }} 位用户 · 第 {{ view.page + 1 }} 页</span>
        <button type="button" class="icon-button" aria-label="上一页" :disabled="busy || view.page === 0" @click="load(view.page - 1)"><ChevronLeft :size="19" /></button>
        <button type="button" class="icon-button" aria-label="下一页" :disabled="busy || (view.page + 1) * view.pageSize >= view.total" @click="load(view.page + 1)"><ChevronRight :size="19" /></button>
      </div>
    </section>
  </main>
</template>
