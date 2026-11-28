import { describe, expect, it } from 'vitest'
import { restoreQuery, unrepresentedConditions } from './queryState'

describe('queryState', () => {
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
})
