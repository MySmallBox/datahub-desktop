export type ButtonZone = 'TOP' | 'ROW'
export type CustomAction = 'CREATE' | 'EDIT' | 'DETAIL' | 'IMPORT' | 'EXPORT'

export const CUSTOM_ACTIONS: Record<ButtonZone, Array<{ value: CustomAction; label: string }>> = {
  TOP: [
    { value: 'CREATE', label: '打开新增表单' },
    { value: 'IMPORT', label: '指定模板导入' },
    { value: 'EXPORT', label: '指定模板导出' }
  ],
  ROW: [
    { value: 'EDIT', label: '打开修改表单' },
    { value: 'DETAIL', label: '打开详情' }
  ]
}

export function actionsForZone(zone: ButtonZone) {
  return CUSTOM_ACTIONS[zone]
}

export function isActionAllowed(zone: ButtonZone, action: string) {
  return CUSTOM_ACTIONS[zone].some(item => item.value === action)
}
