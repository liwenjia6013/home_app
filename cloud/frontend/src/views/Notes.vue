<template>
  <div class="page">
    <h1>备忘</h1>
    <button class="btn" @click="openCreate">新建</button>
    <p v-if="error" class="error">{{ error }}</p>

    <div class="card" style="margin-top:14px">
      <table>
        <thead><tr><th>标题</th><th>作者</th><th>时间</th><th>附件</th><th>操作</th></tr></thead>
        <tbody>
          <tr v-for="n in rows" :key="n.cloudId">
            <td>{{ n.title }}</td>
            <td>{{ n.author || '—' }}</td>
            <td>{{ n.time || '—' }}</td>
            <td>{{ (n.attachments || []).length }}</td>
            <td class="actions">
              <button @click="openEdit(n)">编辑</button>
              <button class="danger" @click="remove(n)">删除</button>
            </td>
          </tr>
          <tr v-if="!rows.length"><td colspan="5" class="muted">暂无备忘</td></tr>
        </tbody>
      </table>
    </div>

    <div v-if="editing" class="modal-mask" @click.self="close">
      <div class="modal">
        <h2>{{ form.cloudId ? '编辑' : '新建' }}备忘</h2>
        <div class="form-row"><label>标题 *</label><input v-model="form.title" /></div>
        <div class="form-row"><label>作者</label><input v-model="form.author" /></div>
        <div v-if="form.hasBlocks" class="form-row">
          <p class="muted" style="color:#c0533f">⚠ 这条笔记含富文本内容（表格/待办/图片等），Web 端仅支持编辑标题和附件，正文请在 App 内编辑。</p>
        </div>
        <div class="form-row"><label>正文（纯文本）</label><textarea v-model="form.body" :disabled="form.hasBlocks" style="min-height:140px"></textarea></div>
        <div class="form-row">
          <label>附件（blocks 结构原样保留，此处仅编辑附件与正文）</label>
          <div class="tags" style="margin-bottom:8px">
            <span v-for="a in form.attachments" :key="a.id" class="tag">
              <a :href="a._url" :download="a.name" @click.prevent="download(a)">{{ a.name }}</a>
              <button @click="detach(a)">×</button>
            </span>
          </div>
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
const form = reactive({})

function blank() {
  return { title: '', author: '', body: '', attachments: [], hasBlocks: false }
}

async function load() {
  try {
    const r = await api.get('/notes')
    rows.value = r.data || []
  } catch (e) { error.value = e.message }
}

function openCreate() {
  Object.assign(form, blank())
  error.value = ''
  editing.value = true
}

function openEdit(n) {
  Object.assign(form, {
    cloudId: n.cloudId,
    title: n.title,
    author: n.author || '',
    body: n.body || '',
    attachments: (n.attachments || []).map(a => ({ ...a })),
    hasBlocks: !!(n.blocks && n.blocks.length)
  })
  error.value = ''
  editing.value = true
}

function close() { editing.value = false }

async function upload(ev) {
  const file = ev.target.files[0]
  if (!file) return
  busy.value = true
  error.value = ''
  try {
    const r = await api.upload(file)
    const today = new Date().toISOString().slice(0, 10)
    form.attachments.push({
      id: Math.random().toString(36).slice(2, 10),
      name: file.name, note: '', date: today,
      size: r.data.size, file: r.data.sha256
    })
  } catch (e) { error.value = e.message }
  finally { busy.value = false; ev.target.value = '' }
}

async function download(a) {
  try {
    const url = await api.download(a.file)
    const link = document.createElement('a')
    link.href = url
    link.download = a.name
    link.click()
  } catch (e) { error.value = e.message }
}

function detach(a) {
  form.attachments = form.attachments.filter(x => x.id !== a.id)
}

async function save() {
  error.value = ''
  if (!form.title) { error.value = '标题不能为空'; return }
  try {
    const payload = {
      title: form.title, author: form.author,
      attachments: form.attachments.map(({ _url, ...a }) => a)
    }
    // 含富文本块时不提交 body，避免正文被 Web 纯文本覆盖（blocks 以 App 为准）
    if (!form.hasBlocks) payload.body = form.body
    if (form.cloudId) await api.put('/notes/' + form.cloudId, payload)
    else await api.post('/notes', payload)
    editing.value = false
    await load()
  } catch (e) { error.value = e.message }
}

async function remove(n) {
  if (!confirm('确定删除「' + n.title + '」？')) return
  try {
    await api.del('/notes/' + n.cloudId)
    await load()
  } catch (e) { error.value = e.message }
}

onMounted(load)
</script>
