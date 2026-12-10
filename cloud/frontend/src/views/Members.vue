<template>
  <CrudPage :cfg="cfg" />
</template>

<script setup>
import CrudPage from '../components/CrudPage.vue'

const cfg = {
  title: '成员',
  endpoint: '/members',
  columns: [
    { key: 'name', label: '姓名' },
    { key: 'role', label: '角色' },
    { key: 'id', label: '身份证号', mask: true },
    { key: 'phones', label: '手机号', mask: true, join: true }
  ],
  fields: [
    { key: 'name', label: '姓名', type: 'text', required: true },
    { key: 'role', label: '角色', type: 'select', options: ['户主', '家属', '子女', '长辈'] },
    { key: 'birth', label: '出生日期(公历)', type: 'text', placeholder: 'yyyy-MM-dd' },
    { key: 'birthCal', label: '生日日历', type: 'select', options: [{ value: '', label: '公历' }, { value: 'lunar', label: '农历' }] },
    { key: 'birthLunar', label: '农历生日', type: 'text', placeholder: 'yyyy-MM-dd' },
    { key: 'birthLeap', label: '闰月', type: 'select', options: [{ value: '', label: '平月' }, { value: '1', label: '闰月' }] },
    { key: 'birthAheadIdx', label: '提前提醒', type: 'select', numeric: true, options: [{ value: -1, label: '不提前' }, { value: 1, label: '提前1天' }, { value: 3, label: '提前3天' }, { value: 7, label: '提前7天' }] },
    { key: 'id', label: '身份证号', type: 'text' },
    { key: 'note', label: '备注', type: 'textarea' },
    { key: 'phones', label: '手机号', type: 'tags', placeholder: '输入手机号后回车' }
  ]
}
</script>
