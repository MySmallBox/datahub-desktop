import { describe, expect, it } from 'vitest'
import { actionsForZone, isActionAllowed } from './buttonActions'

describe('custom button actions', () => {
  it('offers create, import and export only in the list header', () => {
    expect(actionsForZone('TOP').map(item => item.value)).toEqual(['CREATE', 'IMPORT', 'EXPORT'])
    expect(isActionAllowed('TOP', 'CREATE')).toBe(true)
    expect(isActionAllowed('TOP', 'IMPORT')).toBe(true)
    expect(isActionAllowed('TOP', 'EXPORT')).toBe(true)
    expect(isActionAllowed('TOP', 'EDIT')).toBe(false)
    expect(isActionAllowed('TOP', 'DETAIL')).toBe(false)
  })

  it('offers edit and detail only in list rows', () => {
    expect(actionsForZone('ROW').map(item => item.value)).toEqual(['EDIT', 'DETAIL'])
    expect(isActionAllowed('ROW', 'EDIT')).toBe(true)
    expect(isActionAllowed('ROW', 'DETAIL')).toBe(true)
    expect(isActionAllowed('ROW', 'CREATE')).toBe(false)
    expect(isActionAllowed('ROW', 'IMPORT')).toBe(false)
    expect(isActionAllowed('ROW', 'EXPORT')).toBe(false)
  })
})
