<template>
  <div class="page" style="max-width: 640px">
    <h1>设置</h1>

    <div class="card">
      <h2 style="font-size:15px; margin-bottom:14px">昵称</h2>
      <div class="form-row"><label>昵称</label><input v-model="meName" placeholder="我" /></div>
      <button class="btn" @click="saveMe">保存昵称</button>
    </div>

    <div class="card">
      <h2 style="font-size:15px; margin-bottom:14px">同步类别</h2>
      <p class="muted" style="margin-bottom:10px">云端记录的同步范围建议；App 端实际以各设备「同步设置」勾选为准。</p>
      <label v-for="c in syncCats" :key="c" class="form-row" style="display:flex; align-items:center; gap:8px">
        <input type="checkbox" :value="c" v-model="syncSelected" /> {{ categoryLabel(c) }}
      </label>
      <button class="btn" @click="saveSync">保存同步类别</button>
    </div>

    <div class="card">
      <h2 style="font-size:15px; margin-bottom:14px">修改密码</h2>
      <div class="form-row"><label>旧密码</label><input v-model="oldPwd" type="password" /></div>
      <div class="form-row"><label>新密码</label><input v-model="newPwd" type="password" /></div>
      <p v-if="error" class="error">{{ error }}</p>
      <p v-if="okMsg" class="muted">{{ okMsg }}</p>
      <button class="btn" @click="changePwd">修改密码</button>
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { api } from '../api'
import { categoryLabel } from '../categories'

const meName = ref('')
const oldPwd = ref('')
const newPwd = ref('')
const error = ref('')
const okMsg = ref('')

const syncCats = ['members', 'notes', 'bills', 'reminders', 'contracts', 'certs', 'welfare_cards', 'property']
const syncSelected = ref([])

onMounted(async () => {
  try {
    const r = await api.get('/me')
    meName.value = r.data?.name || ''
  } catch (e) { error.value = e.message }
  try {
    const r = await api.get('/settings')
    syncSelected.value = r.data?.syncCategories || [...syncCats]
  } catch (e) { /* 忽略 */ }
})

async function saveMe() {
  error.value = ''
  try {
    await api.put('/me', { name: meName.value })
    okMsg.value = '昵称已保存'
  } catch (e) { error.value = e.message }
}

async function saveSync() {
  error.value = ''
  try {
    const cur = await api.get('/settings')
    await api.put('/settings', { ...(cur.data || {}), syncCategories: syncSelected.value })
    okMsg.value = '同步类别已保存'
  } catch (e) { error.value = e.message }
}

async function changePwd() {
  error.value = ''
  okMsg.value = ''
  if (newPwd.value.length < 6) { error.value = '新密码至少 6 位'; return }
  try {
    await api.post('/auth/change-password', { oldPassword: oldPwd.value, newPassword: newPwd.value })
    okMsg.value = '密码已修改'
    oldPwd.value = ''
    newPwd.value = ''
  } catch (e) { error.value = e.message }
}
</script>
