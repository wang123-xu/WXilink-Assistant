<script setup lang="ts">
import { ArrowRight, Eye, EyeOff, KeyRound, Orbit } from '@lucide/vue'
import { nextTick, ref } from 'vue'
import SignalField from './SignalField.vue'
import { api, ApiError, errorText, post, resetCsrf, type User } from '../api'

const props = defineProps<{ operator?: boolean }>()
const emit = defineEmits<{ login: [user: User] }>()
const inviteQuery = props.operator ? '' : new URLSearchParams(window.location.search).get('invite') ?? ''
const registering = ref(Boolean(inviteQuery))
const username = ref('')
const password = ref('')
const inviteCode = ref(inviteQuery)
const busy = ref(false)
const error = ref('')
const notice = ref('')
const showPassword = ref(false)
const invalid = ref<'username' | 'password' | 'invite'>()
const form = ref<HTMLFormElement>()

function switchForm() {
  registering.value = !registering.value
  error.value = ''
  invalid.value = undefined
  showPassword.value = false
  notice.value = ''
}

async function submit() {
  if (busy.value) return
  const credentials = { username: username.value.trim(), password: password.value }
  const missing = !credentials.username ? 'username' : !credentials.password ? 'password' : registering.value && !inviteCode.value.trim() ? 'invite' : undefined
  invalid.value = missing
  if (missing) {
    error.value = { username: '请输入用户名。', password: '请输入密码。', invite: '请输入管理员发放的邀请码。' }[missing]
    await nextTick()
    form.value?.querySelector<HTMLInputElement>(`[name=${missing}]`)?.focus()
    return
  }
  busy.value = true
  error.value = ''
  notice.value = ''
  try {
    if (registering.value) {
      await post('/auth/register', { ...credentials, inviteCode: inviteCode.value.trim() })
      resetCsrf()
      try {
        const user = await api<User>('/auth/me')
        finish(user)
        return
      } catch (failure) {
        if (!(failure instanceof ApiError && failure.status === 401)) throw failure
      }
      registering.value = false
      notice.value = '账号已创建，请登录。'
      return
    }
    await post('/auth/login', credentials)
    resetCsrf()
    finish(await api<User>('/auth/me'))
  } catch (failure) {
    error.value = errorText(failure)
  } finally {
    busy.value = false
  }
}

function finish(user: User) {
  if (inviteQuery) {
    const url = new URL(location.href)
    url.searchParams.delete('invite')
    history.replaceState(null, '', url)
  }
  emit('login', user)
}
</script>

<template>
  <main class="auth-layout">
    <section class="auth-editorial">
      <div class="brand brand--auth"><span class="brand-mark"><Orbit :size="22" /></span><span>模型工作台</span></div>
      <div class="auth-story">
        <h1>把问题交给模型。</h1>
        <p>从写作、分析和对话开始，也可以查询共享资料。</p>
      </div>
      <SignalField class="auth-signal" />
    </section>
    <section class="auth-content" aria-labelledby="auth-heading">
      <div class="auth-card">
        <span class="auth-icon"><KeyRound :size="22" /></span>
        <h2 id="auth-heading">{{ registering ? '创建账号' : operator ? '管理员登录' : '登录工作台' }}</h2>
        <p>{{ registering ? '使用管理员提供的邀请码创建账号。' : operator ? '使用管理员账号查看运行状态和配置模型 API。' : '登录后开始对话，或继续之前的会话。' }}</p>
        <form ref="form" class="auth-form" novalidate @submit.prevent="submit">
          <label>用户名<input v-model="username" autocomplete="username" autocapitalize="none" spellcheck="false" name="username" :aria-invalid="invalid === 'username'" :aria-describedby="invalid === 'username' ? 'auth-error' : undefined" required maxlength="32" placeholder="输入用户名" /></label>
          <div class="auth-password"><label for="auth-password-input">密码</label><div class="auth-password-control"><input id="auth-password-input" v-model="password" :type="showPassword ? 'text' : 'password'" :autocomplete="registering ? 'new-password' : 'current-password'" name="password" :aria-invalid="invalid === 'password'" :aria-describedby="invalid === 'password' ? 'auth-error' : undefined" required placeholder="输入密码" /><button type="button" class="icon-button password-reveal" :aria-label="showPassword ? '隐藏密码' : '显示密码'" @click="showPassword = !showPassword"><EyeOff v-if="showPassword" :size="17" /><Eye v-else :size="17" /></button></div></div>
          <label v-if="registering">邀请码<input v-model="inviteCode" autocomplete="off" name="invite" :aria-invalid="invalid === 'invite'" :aria-describedby="invalid === 'invite' ? 'auth-error' : undefined" required placeholder="输入邀请码" /></label>
          <p v-if="error" id="auth-error" class="form-error" role="alert">{{ error }}</p>
          <p v-if="notice" class="form-notice" role="status">{{ notice }}</p>
          <button class="primary-button auth-submit" type="submit" :disabled="busy">{{ busy ? '请稍候…' : registering ? '注册' : '登录' }} <ArrowRight :size="17" /></button>
        </form>
        <button v-if="!operator" type="button" class="text-button auth-switch" :disabled="busy" @click="switchForm">{{ registering ? '已有账号？去登录' : '有邀请码？注册账号' }}</button>
      </div>
    </section>
  </main>
</template>
