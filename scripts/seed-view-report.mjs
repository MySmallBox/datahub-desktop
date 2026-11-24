// 视图与报表演示数据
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

const tables = await api('GET', '/api/tables')
const contract = tables.find(t => t.tableCode === 'CONTRACT')

// 合同明细视图（合同 + 客户）
await api('POST', '/api/views', {
  viewName: '合同明细视图', viewCode: 'V_CONTRACT',
  description: '合同关联客户名称',
  sqlText: "SELECT s.id AS contract_id, s.contract_no AS contract_no, c.customer_name AS customer_name, s.amount AS amount, s.sign_date AS sign_date FROM data_contract s JOIN data_customer c ON s.customer_id = c.id WHERE s.is_deleted = 0"
})
await api('POST', '/api/views/V_CONTRACT/detect-fields')
await api('PUT', '/api/views/V_CONTRACT/fields', [
  { fieldCode: 'contract_id', fieldName: '合同ID', visible: 0 },
  { fieldCode: 'contract_no', fieldName: '合同编号' },
  { fieldCode: 'customer_name', fieldName: '客户名称' },
  { fieldCode: 'amount', fieldName: '合同金额', fieldType: 'NUMBER' },
  { fieldCode: 'sign_date', fieldName: '签订日期', fieldType: 'DATE' }
])

// 年度销售统计报表（PRD 示例）
await api('POST', '/api/reports', {
  reportName: '年度销售统计', reportCode: 'R_YEAR',
  description: '按年度汇总合同金额',
  sourceType: 'TABLE', sourceId: contract.id,
  groupConfig: [{ fieldCode: 'sign_date', granularity: 'YEAR' }],
  metricConfig: [{ fieldCode: 'amount', agg: 'SUM', alias: '销售总额' }],
  chartType: 'BAR'
})

// 客户销售排行
await api('POST', '/api/reports', {
  reportName: '客户销售排行', reportCode: 'R_CUSTOMER',
  sourceType: 'TABLE', sourceId: contract.id,
  groupConfig: [{ fieldCode: 'customer_id' }],
  metricConfig: [{ fieldCode: 'amount', agg: 'SUM', alias: '销售额' }, { agg: 'COUNT', alias: '合同数' }],
  chartType: 'HBAR'
})

// 报表与视图菜单
const menus = await api('GET', '/api/menus/tree')
const dir = menus.find(m => m.menuCode === 'menu_biz')
const views = await api('GET', '/api/views')
const reports = await api('GET', '/api/reports')
await api('POST', '/api/menus', { menuName: '合同明细视图', menuCode: 'menu_v_contract', menuType: 'DATA', targetType: 'VIEW', targetId: views.find(v => v.viewCode === 'V_CONTRACT').id, parentId: dir.id })
const rdir = await api('POST', '/api/menus', { menuName: '统计报表', menuCode: 'menu_reports', menuType: 'DIR' })
await api('POST', '/api/menus', { menuName: '年度销售统计', menuCode: 'menu_r_year', menuType: 'REPORT', targetType: 'REPORT', targetId: reports.find(r => r.reportCode === 'R_YEAR').id, parentId: rdir.id })
await api('POST', '/api/menus', { menuName: '客户销售排行', menuCode: 'menu_r_cust', menuType: 'REPORT', targetType: 'REPORT', targetId: reports.find(r => r.reportCode === 'R_CUSTOMER').id, parentId: rdir.id })

// 验证年度统计结果
const yearData = await api('GET', '/api/reports/R_YEAR/data')
console.log('年度统计结果:', JSON.stringify(yearData.rows))
console.log('视图报表演示初始化完成')