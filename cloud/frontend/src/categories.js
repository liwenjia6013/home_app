// 同步类别键 -> 中文显示名（Settings 勾选、Sync 状态、Home 概览共用一份字典）
export const CATEGORY_LABELS = {
  members: '成员',
  notes: '备忘',
  bills: '账单',
  reminders: '提醒',
  contracts: '合同',
  certs: '证件',
  welfare_cards: '福利卡',
  property: '房产',
  me: '昵称',
  settings: '设置'
}

export function categoryLabel(key) {
  return CATEGORY_LABELS[key] || key
}
