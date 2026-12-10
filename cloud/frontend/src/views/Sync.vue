<template>
  <div class="page">
    <h1>同步状态</h1>
    <p class="muted" style="margin-bottom:14px">
      展示各类别数据游标（最近更新时间）与条数。同步动作由 App 端发起；此处「刷新」重新拉取状态。
    </p>
    <button class="btn" @click="load" style="margin-bottom:14px">刷新</button>
    <div class="card">
      <table>
        <thead><tr><th>类别</th><th>条数</th><th>最近更新</th></tr></thead>
        <tbody>
          <tr v-for="c in listCats" :key="c.key">
            <td>{{ categoryLabel(c.key) }}</td>
            <td>{{ counts[c.key] ?? '—' }}</td>
            <td>{{ fmt(status[c.key]) }}</td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { api } from '../api'
import { categoryLabel } from '../categories'

const listCats = [
  { key: 'members' }, { key: 'notes' }, { key: 'bills' }, { key: 'reminders' },
  { key: 'contracts' }, { key: 'certs' }, { key: 'welfare_cards' }
]
const status = reactive({})
const counts = reactive({})

function fmt(ms) {
  if (!ms) return '—'
  return new Date(ms).toLocaleString('zh-CN', { hour12: false })
}

async function load() {
  try {
    const s = await api.get('/sync/status')
    Object.assign(status, s.data || {})
  } catch (e) { /* 忽略 */ }
  await Promise.all(listCats.map(async (c) => {
    try {
      const r = await api.get('/' + c.key)
      counts[c.key] = (r.data || []).length
    } catch (e) { counts[c.key] = '—' }
  }))
}

onMounted(load)
</script>
