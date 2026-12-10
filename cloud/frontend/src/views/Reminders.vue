<template>
  <CrudPage :cfg="cfg" />
</template>

<script setup>
import CrudPage from '../components/CrudPage.vue'

const cfg = {
  title: '提醒',
  endpoint: '/reminders',
  columns: [
    { key: 'title', label: '标题' },
    { key: 'repeat', label: '重复' },
    { key: 'date', label: '日期' },
    { key: 'time', label: '时间' },
    { key: 'member', label: '关联成员' }
  ],
  fields: [
    { key: 'id', label: '本地ID', type: 'number', numeric: true, placeholder: '留空自动' },
    { key: 'title', label: '标题', type: 'text', required: true },
    { key: 'note', label: '备注', type: 'textarea' },
    { key: 'date', label: '起始日期', type: 'text', placeholder: '如 2026年12月8日' },
    { key: 'time', label: '时间', type: 'text', placeholder: 'HH:mm' },
    { key: 'repeatIndex', label: '重复规则', type: 'select', numeric: true, options: [{ value: 0, label: '不重复' }, { value: 1, label: '每天' }, { value: 2, label: '每周' }, { value: 3, label: '自定义' }] },
    { key: 'repeatN', label: '自定义间隔', type: 'number', numeric: true },
    { key: 'repeatUnit', label: '间隔单位', type: 'select', numeric: true, options: [{ value: 0, label: '天' }, { value: 1, label: '周' }, { value: 2, label: '月' }, { value: 3, label: '年' }] },
    { key: 'aheadIdx', label: '提前提醒', type: 'select', numeric: true, options: [{ value: -1, label: '不提前' }, { value: 1, label: '提前1天' }, { value: 3, label: '提前3天' }, { value: 7, label: '提前7天' }] },
    { key: 'member', label: '关联成员', type: 'text' }
  ]
}
</script>
