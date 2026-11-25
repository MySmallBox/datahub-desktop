// 演示数据初始化脚本：通过 API 构建完整业务场景
const BASE = 'http://127.0.0.1:18080'
const TOKEN = 'dev-token'

async function api(method, path, body) {
  const res = await fetch(BASE + path, {
    method,
    headers: { 'Content-Type': 'application/json', 'X-Auth-Token': TOKEN },
    body: body === undefined ? undefined : JSON.stringify(body)
  })
  const json = await res.json()
  if (!json.success) {
    console.error(`FAIL ${method} ${path}: ${json.message}`)
    return null
  }
  console.log(`OK ${method} ${path}`)
  return json.data
}

// 1. 字典
await api('POST', '/api/dictionaries', { dictName: '是否', dictCode: 'YESNO', description: '通用是否' })
await api('POST', '/api/dictionaries/YESNO/items', { itemName: '是', itemCode: '1' })
await api('POST', '/api/dictionaries/YESNO/items', { itemName: '否', itemCode: '0' })

// 2. 客户表字段
await api('POST', '/api/tables/CUSTOMER/fields', { fieldName: '客户名称', fieldCode: 'customer_name', fieldType: 'TEXT', required: true })
await api('POST', '/api/tables/CUSTOMER/fields', { fieldName: '联系电话', fieldCode: 'phone', fieldType: 'TEXT', config: { maxLength: 20, regex: '^[0-9\\-+]*$', regexMessage: '电话只能含数字和-+' } })
await api('POST', '/api/tables/CUSTOMER/fields', { fieldName: '是否有效', fieldCode: 'is_active', fieldType: 'ENUM', config: { dictCode: 'YESNO' }, defaultValue: '1' })

// 3. 合同表
await api('POST', '/api/tables', {
  tableName: '合同管理', tableCode: 'CONTRACT', description: '销售合同',
  fields: [
    { fieldName: '合同编号', fieldCode: 'contract_no', fieldType: 'SERIAL', serial: { prefix: 'HT', dateFormat: 'yyyyMMdd', seqDigits: 4, resetRule: 'DAILY' } },
    { fieldName: '客户', fieldCode: 'customer_id', fieldType: 'RELATION', required: true, relation: { targetTableCode: 'CUSTOMER', displayFieldCodes: ['customer_name', 'customer_code'], searchFieldCodes: ['customer_name', 'customer_code'], onDelete: 'RESTRICT' } },
    { fieldName: '合同金额', fieldCode: 'amount', fieldType: 'NUMBER', required: true, config: { scale: 2, allowNegative: false, min: 0 } },
    { fieldName: '签订日期', fieldCode: 'sign_date', fieldType: 'DATE', required: true },
    { fieldName: '是否归档', fieldCode: 'archived', fieldType: 'ENUM', config: { dictCode: 'YESNO' }, defaultValue: '0' }
  ]
})

// 4. 菜单
const tables = await api('GET', '/api/tables')
const customer = tables.find(t => t.tableCode === 'CUSTOMER')
const contract = tables.find(t => t.tableCode === 'CONTRACT')
const dir = await api('POST', '/api/menus', { menuName: '业务管理', menuCode: 'menu_biz', menuType: 'DIR' })
await api('POST', '/api/menus', { menuName: '客户信息', menuCode: 'menu_customer', menuType: 'DATA', targetType: 'TABLE', targetId: customer.id, parentId: dir.id })
await api('POST', '/api/menus', { menuName: '合同管理', menuCode: 'menu_contract', menuType: 'DATA', targetType: 'TABLE', targetId: contract.id, parentId: dir.id })

// 5. 示例数据
const c1 = await api('POST', '/api/data/CUSTOMER', { customer_code: 'C001', customer_name: 'A公司', phone: '13800000001', is_active: '1' })
const c2 = await api('POST', '/api/data/CUSTOMER', { customer_code: 'C002', customer_name: 'B公司', phone: '13800000002', is_active: '1' })
const c3 = await api('POST', '/api/data/CUSTOMER', { customer_code: 'C003', customer_name: 'C公司', is_active: '0' })

const sales = [
  [c1.id, 1000, '2024-01-10'], [c1.id, 2000, '2024-02-10'],
  [c2.id, 3000, '2025-01-10'], [c1.id, 4000, '2025-02-10'],
  [c2.id, 1500, '2025-03-15'], [c3.id, 800, '2024-06-20']
]
for (const [cid, amount, date] of sales) {
  await api('POST', '/api/data/CONTRACT', { customer_id: cid, amount, sign_date: date, archived: '0' })
}

console.log('演示数据初始化完成')