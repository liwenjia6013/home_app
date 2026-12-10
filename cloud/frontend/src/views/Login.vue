<template>
  <div class="page" style="max-width: 400px; padding-top: 80px">
    <h1 style="text-align:center; color:var(--brand)">家庭小管家 · 云端</h1>
    <p class="muted" style="text-align:center; margin-bottom:24px">内网管理 · 账号密码登录</p>
    <div class="card">
      <div class="form-row">
        <label>账号</label>
        <input v-model="username" placeholder="admin" @keyup.enter="login" />
      </div>
      <div class="form-row">
        <label>密码</label>
        <input v-model="password" type="password" placeholder="密码" @keyup.enter="login" />
      </div>
      <p v-if="error" class="error">{{ error }}</p>
      <button class="btn" style="width:100%" :disabled="loading" @click="login">
        {{ loading ? '登录中…' : '登录' }}
      </button>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { api, setToken } from '../api'

const router = useRouter()
const username = ref('')
const password = ref('')
const error = ref('')
const loading = ref(false)

async function login() {
  if (!username.value || !password.value) {
    error.value = '请输入账号和密码'
    return
  }
  loading.value = true
  error.value = ''
  try {
    const r = await api.post('/auth/login', { username: username.value, password: password.value })
    setToken(r.token)
    router.push('/')
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}
</script>
