<script setup lang="ts">
import { Activity, BookOpen, Database, Layers3, RefreshCw } from '@lucide/vue'
import { onMounted, ref } from 'vue'
import { api, errorText } from '../api'

type StoreStatus = 'UP' | 'DOWN'
type CityStatus = 'READY' | 'PENDING' | 'FAILED' | 'UNCONFIGURED'

interface Overview {
  mysql: StoreStatus
  redis: StoreStatus
  checkedAt: string
  knowledge: {
    shared: { total: number; ready: number; pending: number; failed: number }
    cities: { name: string; status: CityStatus }[]
  } | null
}

const cityLabels: Record<CityStatus, string> = {
  READY: '可检索',
  PENDING: '索引准备中',
  FAILED: '索引失败',
  UNCONFIGURED: '待配置模型',
}
const storeLabels: Record<StoreStatus, string> = { UP: '连接正常', DOWN: '暂不可用' }
const snapshot = ref<Overview>()
const busy = ref(false)
const error = ref('')
const time = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'medium' })

async function refresh() {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    snapshot.value = await api<Overview>('/admin/overview')
  } catch (failure) {
    error.value = errorText(failure)
  } finally {
    busy.value = false
  }
}

onMounted(refresh)
</script>

<template>
  <main class="operator-page" aria-labelledby="overview-title">
    <div class="operator-page-title">
      <div>
        <h1 id="overview-title"><Activity :size="24" aria-hidden="true" /> 运行状态</h1>
        <p v-if="snapshot">检测于 <time :datetime="snapshot.checkedAt">{{ time.format(new Date(snapshot.checkedAt)) }}</time></p>
      </div>
      <button type="button" class="secondary-button" :disabled="busy" @click="refresh">
        <RefreshCw :size="16" aria-hidden="true" /> {{ busy ? '检测中…' : '刷新状态' }}
      </button>
    </div>
    <p v-if="error" class="form-error" role="alert">{{ error }}<span v-if="snapshot"> 当前显示上一次的结果。</span></p>
    <p v-if="busy && !snapshot" class="loading-note" role="status">正在检测数据库与知识库…</p>
    <template v-if="snapshot">
      <section class="operator-store-grid" aria-label="数据库">
        <article class="settings-card operator-status-card">
          <span class="settings-card-icon"><Database :size="22" aria-hidden="true" /></span>
          <div><h2>MySQL</h2><p>账号、会话与文档</p></div>
          <span class="operator-state" :data-state="snapshot.mysql">{{ storeLabels[snapshot.mysql] }}</span>
        </article>
        <article class="settings-card operator-status-card">
          <span class="settings-card-icon"><Layers3 :size="22" aria-hidden="true" /></span>
          <div><h2>Redis</h2><p>登录会话与向量索引</p></div>
          <span class="operator-state" :data-state="snapshot.redis">{{ storeLabels[snapshot.redis] }}</span>
        </article>
      </section>
      <section class="settings-card operator-knowledge" aria-labelledby="overview-knowledge-title">
        <h2 id="overview-knowledge-title"><BookOpen :size="20" aria-hidden="true" /> 知识库状态</h2>
        <template v-if="snapshot.knowledge">
          <h3>共享文档</h3>
          <dl class="operator-stat-grid">
            <div><dt>全部文档</dt><dd>{{ snapshot.knowledge.shared.total }}</dd></div>
            <div><dt>可检索</dt><dd>{{ snapshot.knowledge.shared.ready }}</dd></div>
            <div><dt>处理中</dt><dd>{{ snapshot.knowledge.shared.pending }}</dd></div>
            <div><dt>导入失败</dt><dd>{{ snapshot.knowledge.shared.failed }}</dd></div>
          </dl>
          <h3>城市知识库</h3>
          <ul class="operator-city-grid">
            <li v-for="city in snapshot.knowledge.cities" :key="city.name">
              <strong>{{ city.name }}</strong>
              <span class="operator-state" :data-state="city.status">{{ cityLabels[city.status] }}</span>
            </li>
          </ul>
        </template>
        <p v-else class="settings-note">暂时无法读取知识库。数据库恢复后可刷新状态。</p>
      </section>
    </template>
  </main>
</template>
