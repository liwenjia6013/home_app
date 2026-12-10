<template>
  <CrudPage :cfg="cfg" />
</template>

<script setup>
import CrudPage from '../components/CrudPage.vue'

const cfg = {
  title: '福利卡',
  endpoint: '/welfare_cards',
  columns: [
    { key: 'name', label: '名称' },
    { key: 'link', label: '链接' },
    { key: 'cardNo', label: '卡号', mask: true },
    { key: 'password', label: '密码', mask: true, maskFull: true }
  ],
  fields: [
    { key: 'name', label: '名称', type: 'text', required: true },
    { key: 'link', label: '链接/说明', type: 'text' },
    { key: 'cardNo', label: '卡号', type: 'text' },
    { key: 'password', label: '密码', type: 'text' }
  ]
}
</script>
