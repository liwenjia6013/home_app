<template>
  <span class="mask" :title="show ? '点击隐藏' : '点击显示'" @click="show = !show">
    {{ display }}
  </span>
</template>

<script setup>
import { computed, ref } from 'vue'

const props = defineProps({
  value: { type: [String, Number], default: '' },
  type: { type: String, default: 'partial' } // partial=部分打码 full=全打码
})

const show = ref(false)

function maskPartial(v) {
  const s = String(v ?? '')
  if (!s) return ''
  if (s.length <= 7) return s.slice(0, 1) + '****'
  return s.slice(0, 3) + '****' + s.slice(-4)
}

const display = computed(() => {
  const v = props.value
  if (v === null || v === undefined || v === '') return '—'
  if (show.value) return String(v)
  return props.type === 'full' ? '••••••' : maskPartial(v)
})
</script>
