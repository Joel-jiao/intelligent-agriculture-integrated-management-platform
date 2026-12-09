<script setup lang="ts">
import {ref} from 'vue'
import {useRouter} from 'vue-router'
import {useAuth} from '@/composables/useAuth'

const router = useRouter()
const {login} = useAuth()
const account = ref('')
const password = ref('')
const loading = ref(false)
const error = ref('')

async function submit() {
  error.value = ''
  if (!account.value.trim()) {
    error.value = '请输入手机号或账号'
    return
  }
  if (password.value.length < 6) {
    error.value = '密码长度不能少于 6 位'
    return
  }
  loading.value = true
  const result = await login('app', account.value.trim(), password.value)
  if (!result.ok) {
    error.value = result.error ?? '登录失败'
    loading.value = false
    return
  }
  loading.value = false
  router.push('/app/home')
}
</script>

<template>
  <div class="mobile-login">
    <div class="mobile-login__card">
      <h1>智慧农业平台</h1>
      <p>农户移动端 · 农事任务与现场作业</p>

      <div v-if="error" class="login-error">{{ error }}</div>
      <label class="mobile-field">
        <span>手机号 / 账号</span>
        <input v-model="account" type="text" placeholder="请输入手机号或账号"/>
      </label>
      <label class="mobile-field">
        <span>登录密码</span>
        <input v-model="password" type="password" placeholder="请输入密码" @keyup.enter="submit"/>
      </label>
      <button class="mobile-btn mobile-btn--full" type="button" :disabled="loading" @click="submit">
        {{ loading ? '登录中…' : '登录' }}
      </button>
      <div class="mobile-login__hint">账号由系统管理员统一分配，登录校验由后端完成</div>
      <RouterLink to="/portals" class="mobile-login__link">返回业务端总览</RouterLink>
    </div>
  </div>
</template>

<style scoped>
.mobile-login {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  padding: 26px 20px;
  background: var(--bg-page);
}

.mobile-login__card {
  position: relative;
  z-index: 1;
  width: 100%;
  max-width: 360px;
  padding: 30px 24px 24px;
  border: 1px solid var(--border-card);
  border-radius: var(--radius-card);
  background: var(--bg-card-solid);
  box-shadow: none;
}

.mobile-login__card h1 {
  text-align: center;
  font-size: 21px;
  font-weight: 600;
  letter-spacing: -0.3px;
  color: var(--ink);
}

.mobile-login__card > p {
  margin: 3px 0 22px;
  text-align: center;
  font-size: 11.5px;
  color: var(--muted);
}

.mobile-login__hint {
  margin-top: 12px;
  text-align: center;
  font-size: 11px;
  color: var(--faint);
}

.mobile-login__link {
  display: block;
  margin-top: 16px;
  text-align: center;
  font-size: 11.5px;
  color: var(--brand);
}
</style>
