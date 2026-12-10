<template>
  <div class="page">
    <h1>{{ cfg.title }}</h1>
    <button class="btn" @click="openCreate">新建</button>
    <p v-if="error" class="error">{{ error }}</p>

    <div class="card" style="margin-top:14px">
      <table>
        <thead>
          <tr><th v-for="c in cfg.columns" :key="c.key">{{ c.label }}</th><th>操作</th></tr>
        </thead>
        <tbody>
          <tr v-for="row in rows" :key="row.cloudId || row.clientId || row.id">
            <td v-for="c in cfg.columns" :key="c.key">
              <MaskedText v-if="c.mask && c.maskFull" :value="cell(row, c)" type="full" />
              <MaskedText v-else-if="c.mask" :value="cell(row, c)" />
              <template v-else>{{ cell(row, c) }}</template>
            </td>
            <td class="actions">
              <button @click="openEdit(row)">编辑</button>
              <button class="danger" @click="remove(row)">删除</button>
            </td>
          </tr>
          <tr v-if="!rows.length"><td :colspan="cfg.columns.length + 1" class="muted">暂无数据</td></tr>
        </tbody>
      </table>
    </div>

    <div v-if="editing" class="modal-mask" @click.self="close">
      <div class="modal">
        <h2>{{ form.cloudId ? '编辑' : '新建' }}{{ cfg.title }}</h2>
        <div v-for="f in cfg.fields" :key="f.key" class="form-row">
          <label>{{ f.label }}{{ f.required ? ' *' : '' }}</label>
          <select v-if="f.type === 'select'" v-model="form[f.key]">
            <option v-for="o in normOptions(f.options)" :key="o.value" :value="o.value">{{ o.label }}</option>
          </select>
          <textarea v-else-if="f.type === 'textarea'" v-model="form[f.key]" :placeholder="f.placeholder"></textarea>
          <label v-else-if="f.type === 'boolean'" class="muted">
            <input type="checkbox" v-model="form[f.key]" /> {{ f.hint || '' }}
          </label>
          <div v-else-if="f.type === 'tags'">
            <div class="tags" style="margin-bottom:6px">
              <span v-for="(t,i) in (form[f.key]||[])" :key="i" class="tag">
                {{ t }}<button @click="removeTag(f.key, i)">×</button>
              </span>
            </div>
            <input v-model="tagInputs[f.key]" @keyup.enter.prevent="addTag(f.key)"
                   :placeholder="f.placeholder || '输入后回车添加'" />
          </div>
          <input v-else :type="f.type === 'number' ? 'number' : 'text'"
                 v-model="form[f.key]" :placeholder="f.placeholder" />
        </div>
        <p v-if="error" class="error">{{ error }}</p>
        <div class="form-actions">
          <button class="btn" @click="save">保存</button>
          <button class="btn ghost" @click="close">取消</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { api } from '../api'
import MaskedText from './MaskedText.vue'

const props = defineProps({ cfg: { type: Object, required: true } })

const rows = ref([])
const error = ref('')
const editing = ref(false)
const form = reactive({})
const tagInputs = reactive({})

function addTag(key) {
  const v = (tagInputs[key] || '').trim()
  if (!v) return
  if (!Array.isArray(form[key])) form[key] = []
  if (!form[key].includes(v)) form[key].push(v)
  tagInputs[key] = ''
}

function removeTag(key, i) {
  form[key].splice(i, 1)
}

function normOptions(opts) {
  if (!opts) return []
  if (Array.isArray(opts) && opts.length && typeof opts[0] === 'string') {
    return opts.map(s => ({ value: s, label: s }))
  }
  return opts
}

function cell(row, c) {
  const v = row[c.key]
  if (c.join && Array.isArray(v)) return v.join('、')
  if (v === null || v === undefined || v === '') return '—'
  if (typeof v === 'boolean') return v ? '是' : '否'
  return v
}

async function load() {
  try {
    const r = await api.get(cfg.endpoint)
    rows.value = r.data || []
  } catch (e) { error.value = e.message }
}

function blankForm() {
  const o = {}
  for (const f of cfg.fields) {
    if (f.type === 'boolean') o[f.key] = false
    else if (f.type === 'tags') o[f.key] = []
    else o[f.key] = ''
  }
  return o
}

function openCreate() {
  Object.assign(form, blankForm())
  error.value = ''
  editing.value = true
}

function openEdit(row) {
  const o = {}
  for (const f of cfg.fields) {
    const v = row[f.key]
    if (f.type === 'boolean') o[f.key] = !!v
    else if (f.type === 'tags') o[f.key] = Array.isArray(v) ? [...v] : (v ? [v] : [])
    else o[f.key] = v ?? ''
  }
  o.cloudId = row.cloudId
  o.clientId = row.clientId
  Object.assign(form, o)
  error.value = ''
  editing.value = true
}

function close() { editing.value = false }

async function save() {
  error.value = ''
  try {
    const payload = {}
    for (const f of cfg.fields) {
      const v = form[f.key]
      if (f.type === 'tags') payload[f.key] = Array.isArray(v) ? v.filter(x => x && String(x).trim()) : []
      else if (f.type === 'boolean') payload[f.key] = !!v
      else if (f.numeric) payload[f.key] = (v === '' || v === null || v === undefined) ? null : Number(v)
      else payload[f.key] = (v === '' || v === null) ? null : v
    }
    if (form.cloudId) {
      await api.put(cfg.endpoint + '/' + form.cloudId, payload)
    } else {
      await api.post(cfg.endpoint, payload)
    }
    editing.value = false
    await load()
  } catch (e) { error.value = e.message }
}

async function remove(row) {
  if (!confirm('确定删除这条' + cfg.title + '？')) return
  try {
    await api.del(cfg.endpoint + '/' + row.cloudId)
    await load()
  } catch (e) { error.value = e.message }
}

onMounted(load)
</script>
