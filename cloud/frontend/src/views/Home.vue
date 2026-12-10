<template>
  <div class="page">
    <h1>概览</h1>
    <p class="muted" style="margin-bottom:20px">
      数据最近更新：{{ lastSync }}
    </p>
    <div class="grid">
      <div v-for="c in cats" :key="c.path" class="card" style="cursor:pointer" @click="$router.push(c.path)">
        <div style="font-weight:600; font-size:15px">{{ c.label }}</div>
        <div class="muted" style="margin-top:6px">{{ c.count ?? '…' }} 条</div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { api } from '../api'

const cats = [
  { path: '/members', label: '成员', endpoint: '/members' },
  { path: '/notes', label: '备忘', endpoint: '/notes' },
  { path: '/bills', label: '账单', endpoint: '/bills' },
  { path: '/reminders', label: '提醒', endpoint: '/reminders' },
  { path: '/contracts', label: '合同', endpoint: '/contracts' },
  { path: '/certs', label: '证件', endpoint: '/certs' },
  { path: '/welfare', label: '福利卡', endpoint: '/welfare_cards' },
  { path: '/property', label: '房产', endpoint: null },
  { path: '/settings', label: '设置', endpoint: null },
  { path: '/sync', label: '同步', endpoint: null }
]

const lastSync = ref('—')

function fmt(ms) {
  if (!ms) return '—'
  const d = new Date(ms)
  return d.toLocaleString('zh-CN', { hour12: false })
}

onMounted(async () => {
  await Promise.all(cats.filter(c => c.endpoint).map(async (c) => {
    try {
      const r = await api.get(c.endpoint)
      c.count = (r.data || []).length
    } catch (e) { c.count = '—' }
  }))
  try {
    const s = await api.get('/sync/status')
    const vals = Object.values(s.data || {}).filter(Number)
    lastSync.value = vals.length ? fmt(Math.max(...vals)) : '—'
  } catch (e) { /* 忽略 */ }
})
</script>
