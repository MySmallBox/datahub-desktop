import { describe, expect, it } from 'vitest'
import { validateSearchDefault, validateSearchDefaultValue } from './searchDefaultValidation'

const numberField = {
  fieldName: '年龄', fieldCode: 'age', fieldType: 'NUMBER',
  config: JSON.stringify({ scale: 0, allowNegative: false, min: 18, max: 65 })
}

describe('searchDefaultValidation', () => {
  it('validates numbers, ranges, negatives and scale', () => {
    expect(validateSearchDefaultValue(numberField, '25')).toBeNull()
    expect(validateSearchDefaultValue(numberField, 'ax')).toContain('必须是数值')
    expect(validateSearchDefaultValue(numberField, '17')).toContain('不能小于')
    expect(validateSearchDefaultValue(numberField, '66')).toContain('不能大于')
    expect(validateSearchDefaultValue(numberField, '-1')).toContain('不允许负数')
    expect(validateSearchDefaultValue({ ...numberField, config: '{"scale":0}' }, '1.5')).toContain('必须是整数')
    expect(validateSearchDefaultValue({ ...numberField, config: '{"scale":2}' }, '1.234')).toContain('小数位数')
  })

  it('validates text regex and date formats', () => {
    const field = { fieldName: '编码', fieldType: 'TEXT', config: '{"regex":"^[A-Z]+$","regexMessage":"只能输入大写字母"}' }
    expect(validateSearchDefaultValue(field, 'ABC')).toBeNull()
    expect(validateSearchDefaultValue(field, 'abc')).toBe('只能输入大写字母')
    expect(validateSearchDefaultValue({ fieldName: '日期', fieldType: 'DATE' }, '2026-02-30')).toContain('格式')
    expect(validateSearchDefaultValue({ fieldName: '时间', fieldType: 'TIME' }, '25:00:00')).toContain('格式')
  })

  it('validates serial prefix, date and exact sequence digits', () => {
    const field = {
      fieldName: '单号', fieldType: 'SERIAL',
      serial: { prefix: 'ORD-', dateFormat: 'yyyyMMdd', seqDigits: 4 }
    }
    expect(validateSearchDefaultValue(field, 'ORD-202611290001')).toBeNull()
    expect(validateSearchDefaultValue(field, 'BAD-202611290001')).toContain('前缀')
    expect(validateSearchDefaultValue(field, 'ORD-202602300001')).toContain('日期无效')
    expect(validateSearchDefaultValue(field, 'ORD-20261129001')).toContain('4 位数字')
  })

  it('validates every IN and BETWEEN value and skips time presets', () => {
    expect(validateSearchDefault({ field: numberField, queryOperator: 'IN', defaultRaw: '20,ax,30' })).toContain('必须是数值')
    expect(validateSearchDefault({ field: numberField, queryOperator: 'IN', defaultRaw: '20,30' })).toBeNull()
    expect(validateSearchDefault({ field: numberField, queryOperator: 'BETWEEN', defaultRange: ['20', 'ax'] })).toContain('必须是数值')
    expect(validateSearchDefault({
      field: { fieldName: '日期', fieldType: 'DATE' }, queryOperator: 'BETWEEN',
      defaultPreset: 'CURRENT_MONTH', defaultRange: ['bad', 'bad']
    })).toBeNull()
    expect(validateSearchDefault({ field: numberField, queryOperator: 'IS_NULL', defaultRaw: 'bad' })).toBeNull()
  })

  it('validates relation defaults against the selected target field', () => {
    const query = {
      field: { fieldName: '关联', fieldType: 'RELATION' }, relationFieldCode: 'age',
      queryOperator: 'EQ', defaultRaw: 'ax'
    }
    expect(validateSearchDefault(query, [numberField])).toContain('必须是数值')
    expect(validateSearchDefault(query, [{ ...numberField, fieldCode: 'name' }])).toContain('请选择关联搜索字段')
    expect(validateSearchDefault({ ...query, defaultRaw: '' })).toBeNull()
  })
})
