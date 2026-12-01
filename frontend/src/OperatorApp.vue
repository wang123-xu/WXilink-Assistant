<script setup lang="ts">
import { Activity, Database, LogOut, Moon, Orbit, Settings2, Sun, Users } from '@lucide/vue'
import { onMounted, ref } from 'vue'
import { api, ApiError, errorText, post, resetCsrf, type User } from './api'
import AdminPanel from './components/AdminPanel.vue'
import AuthView from './components/AuthView.vue'
import ConfirmDialog from './components/ConfirmDialog.vue'
import OperatorModel from './components/OperatorModel.vue'
import OperatorOverview from './components/OperatorOverview.vue'
import OperatorUsers from './components/OperatorUsers.vue'

const operator = ref<User>()
const loading = ref(true)
const signingOut = ref(false)
const error = ref('')
const page = ref<'overview' | 'users' | 'models' | 'documents'>('overview')
const operatorThemeKey = 'wxassistant.operator-mode'
const dark = ref(readOperatorTheme())

function readOperatorTheme() {
  try {
    return localStorage.getItem(operatorThemeKey) === 'dark'
  } catch {
    return false
  }
}

function toggleOperatorTheme() {
  dark.value = !dark.value
  try {
    localStorage.setItem(operatorThemeKey, dark.value ? 'dark' : 'light')
  } catch {
    // Ignore storage unavailability.
  }
}

function enter(user: User) {
  operator.value = user.role === 'ADMIN' ? user : undefined
  if (!operator.value) error.value = '需要管理员权限。'
}

async function checkSession() {
  loading.value = true
  error.value = ''
  try {
    enter(await api<User>('/auth/me'))
  } catch (failure) {
    if (!(failure instanceof ApiError && failure.status === 401)) error.value = errorText(failure)
  } finally {
    loading.value = false
  }
}

async function leave() {
  signingOut.value = true
  error.value = ''
  try {
    await post('/auth/logout')
    resetCsrf()
    operator.value = undefined
    page.value = 'overview'
  } catch (failure) {
    error.value = errorText(failure)
  } finally {
    signingOut.value = false
  }
}

onMounted(checkSession)
</script>

<template>
  <main v-if="loading" class="bootstrap" role="status">正在打开管理台…</main>
  <AuthView v-else-if="!operator" operator @login="enter" />
  <div v-else class="operator-shell" :class="{ 'operator-shell--dark': dark }">
    <header class="operator-heading">
      <div class="brand"><span class="brand-mark"><Orbit :size="22" /></span><span>本机管理台</span></div>
      <div class="operator-account">
        <span :title="operator.username">{{ operator.username }}</span>
        <button
          type="button"
          class="secondary-button operator-theme-btn"
          :aria-label="dark ? '切换为浅色模式' : '切换为深色模式'"
          :aria-pressed="dark"
          @click="toggleOperatorTheme"
        >
          <Sun v-if="dark" :size="16" aria-hidden="true" />
          <Moon v-else :size="16" aria-hidden="true" />
        </button>
        <button type="button" class="secondary-button" :disabled="signingOut" @click="leave"><LogOut :size="16" /> 退出登录</button>
      </div>
    </header>
    <nav class="operator-nav" aria-label="管理员模块">
      <button type="button" :aria-pressed="page === 'overview'" @click="page = 'overview'"><Activity :size="17" /> 运行状态</button>
      <button type="button" :aria-pressed="page === 'documents'" @click="page = 'documents'"><Database :size="17" /> 知识库</button>
      <button type="button" :aria-pressed="page === 'users'" @click="page = 'users'"><Users :size="17" /> 用户信息</button>
      <button type="button" :aria-pressed="page === 'models'" @click="page = 'models'"><Settings2 :size="17" /> 模型 API</button>
    </nav>
    <p v-if="error" class="form-error operator-error" role="alert">{{ error }}</p>
    <Transition name="stage" mode="out-in">
      <OperatorOverview v-if="page === 'overview'" key="overview" />
      <OperatorUsers v-else-if="page === 'users'" key="users" />
      <OperatorModel v-else-if="page === 'models'" key="models" />
      <AdminPanel v-else key="documents" />
    </Transition>
    <ConfirmDialog />
  </div>
</template>
