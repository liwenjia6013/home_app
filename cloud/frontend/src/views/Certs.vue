<template>
  <div class="page">
    <h1>证件</h1>
    <button class="btn" @click="openCreate">新建</button>
    <p v-if="error" class="error">{{ error }}</p>

    <div class="card" style="margin-top:14px">
      <table>
        <thead><tr><th>名称</th><th>日期</th><th>关联成员</th><th>文件</th><th>操作</th></tr></thead>
        <tbody>
          <tr v-for="d in rows" :key="d.cloudId">
            <td>{{ d.name || '—' }}</td>
            <td>{{ d.date || '—' }}</td>
            <td>{{ (d.members || []).join('、') || '—' }}</td>
            <td>
              <button v-if="d.file" class="btn ghost" style="padding:2px 10px" @click="download(d)">下载</button>
              <span v-else class="muted">无</span>
            </td>
            <td class="actions">
              <button @click="openEdit(d)">编辑</button>
              <button class="danger" @click="remove(d)">删除</button>
            </td>
          </tr>
          <tr v-if="!rows.length"><td colspan="5" class="muted">暂无证件</td></tr>
        </tbody>
      </table>
    </div>

    <div v-if="editing" class="modal-mask" @click.self="close">
      <div class="modal">
        <h2>{{ form.cloudId ? '编辑' : '新建' }}证件</h2>
        <div class="form-row"><label>名称</label><input v-model="form.name" /></div>
        <div class="form-row"><label>备注</label><textarea v-model="form.note"></textarea></div>
        <div class="form-row"><label>日期</label><input v-model="form.date" placeholder="yyyy-MM-dd" /></div>
        <div class="form-row">
          <label>关联成员</label>
          <div class="tags" style="margin-bottom:6px">
            <span v-for="(m, i) in form.members" :key="i" class="tag">{{ m }}<button @click="form.members.splice(i, 1)">×</button></span>
          </div>
          <input v-model="memberInput" @keyup.enter.prevent="addMember" placeholder="输入成员名后回车" />
        </div>
        <div class="form-row">
          <label>文件</label>
          <div v-if="form.file" class="muted" style="margin-bottom:6px">已上传：{{ form.fileName || form.file.slice(0, 8) + '…' }}</div>
          <input type="file" @change="upload" />
        </div>
        <p v-if="error" class="error">{{ error }}</p>
        <div class="form-actions">
          <button class="btn" :disabled="busy" @click="save">保存</button>
          <button class="btn ghost" @click="close">取消</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { api } from '../api'

const rows = ref([])
const error = ref('')
const editing = ref(false)
const busy = ref(false)
const memberInput = ref('')
const form = reactive({})

async function load() {
  try {
    const r = await api.get('/certs')
    rows.value = r.data || []
  } catch (e) { error.value = e.message }
}

function openCreate() {
  Object.assign(form, { name: '', note: '', date: '', members: [], file: null, fileName: '' })
  error.value = ''
  editing.value = true
}

function openEdit(d) {
  Object.assign(form, {
    cloudId: d.cloudId, name: d.name || '', note: d.note || '', date: d.date || '',
    members: [...(d.members || [])], file: d.file || null, fileName: d.name || ''
  })
  error.value = ''
  editing.value = true
}

function close() { editing.value = false }

function addMember() {
  const v = memberInput.value.trim()
  if (!v) return
  if (!form.members.includes(v)) form.members.push(v)
  memberInput.value = ''
}

async function upload(ev) {
  const file = ev.target.files[0]
  if (!file) return
  busy.value = true
  error.value = ''
  try {
    const r = await api.upload(file)
    form.file = r.data.sha256
    form.fileName = file.name
    if (!form.name) form.name = file.name
    if (!form.date) form.date = new Date().toISOString().slice(0, 10)
  } catch (e) { error.value = e.message }
  finally { busy.value = false; ev.target.value = '' }
}

async function download(d) {
  try {
    const url = await api.download(d.file)
    const link = document.createElement('a')
    link.href = url
    link.download = d.name || d.file
    link.click()
  } catch (e) { error.value = e.message }
}

async function save() {
  error.value = ''
  try {
    const payload = { name: form.name, note: form.note, date: form.date, members: form.members, file: form.file || null }
    if (form.cloudId) await api.put('/certs/' + form.cloudId, payload)
    else await api.post('/certs', payload)
    editing.value = false
    await load()
  } catch (e) { error.value = e.message }
}

async function remove(d) {
  if (!confirm('确定删除「' + (d.name || '证件') + '」？')) return
  try {
    await api.del('/certs/' + d.cloudId)
    await load()
  } catch (e) { error.value = e.message }
}

onMounted(load)
</script>
