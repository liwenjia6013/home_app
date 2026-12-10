<template>
  <CrudPage :cfg="cfg" />
</template>

<script setup>
import CrudPage from '../components/CrudPage.vue'

const cfg = {
  title: '账单',
  endpoint: '/bills',
  columns: [
    { key: 'name', label: '名称' },
    { key: 'status', label: '状态' },
    { key: 'due', label: '到期' },
    { key: 'day', label: '每月日' },
    { key: 'method', label: '缴费方式' },
    { key: 'paid', label: '已付' }
  ],
  fields: [
    { key: 'name', label: '名称', type: 'text', required: true },
    { key: 'status', label: '状态', type: 'text' },
    { key: 'due', label: '到期说明', type: 'text' },
    { key: 'day', label: '每月缴费日', type: 'number', numeric: true },
    { key: 'method', label: '缴费方式', type: 'text' },
    { key: 'paid', label: '已付', type: 'boolean', hint: '勾选表示已缴费' }
  ]
}
</script>
