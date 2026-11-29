import { describe, expect, it } from 'vitest'
import {
  buildDesignerQueryItem,
  normalizeInValues,
  normalizeSearchColumns,
  restoreQuery,
  searchGridColumns,
  keywordSearchQuery,
  unrepresentedConditions,
  withQueryFieldRelation
} from './queryState'

describe('queryState', () => {
  it('normalizes search columns and builds a fixed row-major grid', () => {
    expect(normalizeSearchColumns(1)).toBe(1)
    expect(normalizeSearchColumns(4)).toBe(4)
    expect(normalizeSearchColumns(undefined)).toBe(2)
    expect(normalizeSearchColumns(2.5)).toBe(2)
    expect(normalizeSearchColumns(5)).toBe(2)
    expect(searchGridColumns(2)).toBe('repeat(2, minmax(0, 1fr))')
  })

  it('only includes keyword query parameters when keyword search is enabled', () => {
    expect(keywordSearchQuery(true, '合同', ['name', 'code'])).toEqual({
      keyword: '合同',
      keywordFields: ['name', 'code']
    })
    expect(keywordSearchQuery(true, '', [])).toEqual({ keyword: undefined, keywordFields: undefined })
    expect(keywordSearchQuery(false, '合同', ['name'])).toEqual({})
    expect(keywordSearchQuery(undefined, '合同', ['name'])).toEqual({})
  })

  it('does not reactivate saved keywords when keyword search is disabled', () => {
    const restored = restoreQuery({ keyword: '合同' }, [{ fieldCode: 'name' }], false)

    expect(restored.keyword).toBe('')
    expect(keywordSearchQuery(false, restored.keyword, ['name'])).toEqual({})
  })

  it('restores editable values and preserves conditions the current list cannot represent', () => {
    const restored = restoreQuery({
      keyword: '合同',
      sorts: [{ fieldCode: 'update_time', dir: 'DESC' }],
      conditions: [
        { fieldCode: 'amount', op: 'BETWEEN', value: [10, 20] },
        { fieldCode: 'state', op: 'IN', value: ['OPEN', 'CLOSED'] },
        { fieldCode: 'removed_field', op: 'EQ', value: 'kept' },
        { fieldCode: 'amount', op: 'GT', value: 100 }
      ]
    }, [
      { fieldCode: 'amount', queryOperator: 'BETWEEN' },
      { fieldCode: 'state', queryOperator: 'IN' }
    ])

    expect(restored.values).toEqual({ amount: [10, 20], state: 'OPEN, CLOSED' })
    expect(restored.hiddenConditions).toEqual([
      { fieldCode: 'removed_field', op: 'EQ', value: 'kept' },
      { fieldCode: 'amount', op: 'GT', value: 100 }
    ])
    expect(restored.keyword).toBe('合同')
    expect(restored.sorts).toEqual([{ fieldCode: 'update_time', dir: 'DESC' }])
  })

  it('restores related IN conditions as multiple select values', () => {
    const restored = restoreQuery({ conditions: [
      { fieldCode: 'customer_id', op: 'IN', value: ['A001', 'A002'], relationFieldCode: 'customer_code' }
    ] }, [{ fieldCode: 'customer_id', queryOperator: 'IN', relationFieldCode: 'customer_code' }])

    expect(restored.values).toEqual({ customer_id: ['A001', 'A002'] })
  })

  it('normalizes selected arrays and manually entered comma-separated values', () => {
    expect(normalizeInValues([' A001 ', 'A002，A003'])).toEqual(['A001', 'A002', 'A003'])
    expect(normalizeInValues('A001, A002')).toEqual(['A001', 'A002'])
    expect(normalizeInValues([])).toEqual([])
  })

  it('keeps hidden conditions active until an equivalent query item is available', () => {
    const hidden = [{ fieldCode: 'removed_field', op: 'EQ', value: 'kept' }]
    expect(unrepresentedConditions(hidden, [{ fieldCode: 'name' }])).toEqual(hidden)
    expect(unrepresentedConditions(hidden, [{ fieldCode: 'removed_field', queryOperator: 'EQ' }])).toEqual([])
  })

  it('returns an empty state when a saved filter is cleared or deleted', () => {
    expect(restoreQuery({}, [{ fieldCode: 'name' }])).toEqual({
      values: {},
      hiddenConditions: [],
      keyword: '',
      sorts: []
    })
  })

  it('only restores relation conditions for the configured target field', () => {
    const restored = restoreQuery({ conditions: [
      { fieldCode: 'customer_id', op: 'LIKE', value: 'A', relationFieldCode: 'customer_name' },
      { fieldCode: 'customer_id', op: 'LIKE', value: 'B', relationFieldCode: 'customer_code' }
    ] }, [{ fieldCode: 'customer_id', queryOperator: 'LIKE', relationFieldCode: 'customer_name' }])

    expect(restored.values).toEqual({ customer_id: 'A' })
    expect(restored.hiddenConditions).toEqual([
      { fieldCode: 'customer_id', op: 'LIKE', value: 'B', relationFieldCode: 'customer_code' }
    ])
  })

  it('keeps relation metadata when table fields become new search candidates', () => {
    const field = withQueryFieldRelation({
      field: { fieldCode: 'job_title_code', fieldName: '职位编码', fieldType: 'RELATION' },
      relation: {
        targetTableCode: 'JOB_TITLE',
        targetFieldCode: 'id',
        displayFieldCodes: ['code', 'name']
      }
    })
    const query = buildDesignerQueryItem(field, 'LIKE')

    expect(query.field.relation.targetTableCode).toBe('JOB_TITLE')
    expect(query.relationFieldCode).toBe('code')
    expect(query.queryOperator).toBe('LIKE')
  })

  it('uses the relation target field when no display field is configured', () => {
    const field = withQueryFieldRelation({
      field: { fieldCode: 'customer_id', fieldType: 'RELATION' },
      relation: { targetTableCode: 'CUSTOMER', targetFieldCode: 'no', displayFieldCodes: [] }
    })

    expect(buildDesignerQueryItem(field, 'EQ').relationFieldCode).toBe('no')
    expect(buildDesignerQueryItem({ fieldCode: 'name', fieldType: 'TEXT' }, 'LIKE').relationFieldCode).toBeNull()
  })
})
