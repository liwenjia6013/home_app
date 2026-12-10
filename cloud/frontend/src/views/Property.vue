<template>
  <div class="page" style="max-width: 640px">
    <h1>房产信息</h1>
    <div class="card">
      <div class="form-row"><label>小区名称</label><input v-model="form.name" /></div>
      <div class="form-row"><label>房号</label><input v-model="form.room" /></div>
      <div class="form-row"><label>面积(㎡)</label><input v-model="form.area" /></div>
      <div class="form-row"><label>户型</label><input v-model="form.layout" /></div>
      <div class="form-row"><label>住址</label><input v-model="form.address" /></div>
      <p v-if="error" class="error">{{ error }}</p>
      <p v-if="saved" class="muted">已保存</p>
      <button class="btn" @click="save">保存</button>
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { api } from '../api'

const form = reactive({ name: '', room: '', area: '', layout: '', address: '' })
const error = ref('')
const saved = ref(false)

onMounted(async () => {
  try {
    const r = await api.get('/property')
    Object.assign(form, { name: '', room: '', area: '', layout: '', address: '' }, r.data || {})
  } catch (e) { error.value = e.message }
})

async function save() {
  error.value = ''
  saved.value = false
  try {
    await api.put('/property', { ...form })
    saved.value = true
  } catch (e) { error.value = e.message }
}
</script>
