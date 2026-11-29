import { describe, expect, it } from 'vitest'
import { resolveDefaultQueryValue, resolveTimeQueryDefault } from './timeQueryDefaults'

const now = new Date(2026, 10, 29, 15, 4, 5)

describe('timeQueryDefaults', () => {
  it('resolves current week, month and year ranges', () => {
    expect(resolveTimeQueryDefault('DATE', { preset: 'THIS_WEEK' }, now)).toEqual(['2026-11-23', '2026-11-29'])
    expect(resolveTimeQueryDefault('DATE', { preset: 'CURRENT_MONTH' }, now)).toEqual(['2026-11-01', '2026-11-30'])
    expect(resolveTimeQueryDefault('DATE', { preset: 'CURRENT_YEAR' }, now)).toEqual(['2026-01-01', '2026-12-31'])
    expect(resolveTimeQueryDefault('DATETIME', { preset: 'THIS_WEEK' }, now)).toEqual([
      '2026-11-23 00:00:00', '2026-11-29 23:59:59'
    ])
  })

  it('resolves today and custom relative points', () => {
    expect(resolveTimeQueryDefault('DATE', { preset: 'TODAY' }, now)).toBe('2026-11-29')
    expect(resolveTimeQueryDefault('DATETIME', { preset: 'TODAY' }, now)).toBe('2026-11-29 00:00:00')
    expect(resolveTimeQueryDefault('DATE', { preset: 'RELATIVE', amount: 7, unit: 'DAY' }, now)).toBe('2026-11-22')
    expect(resolveTimeQueryDefault('DATETIME', { preset: 'RELATIVE', amount: 2, unit: 'WEEK' }, now))
      .toBe('2026-11-15 15:04:05')
  })

  it('resolves custom relative ranges and clamps month shifts', () => {
    expect(resolveTimeQueryDefault('DATE', { preset: 'RELATIVE', amount: 7, unit: 'DAY' }, now, 'BETWEEN'))
      .toEqual(['2026-11-22', '2026-11-29'])
    expect(resolveTimeQueryDefault('DATETIME', { preset: 'RELATIVE', amount: 3, unit: 'DAY' }, now, 'BETWEEN'))
      .toEqual(['2026-11-26 15:04:05', '2026-11-29 15:04:05'])
    expect(resolveTimeQueryDefault('DATE', { preset: 'RELATIVE', amount: 1, unit: 'MONTH' }, new Date(2026, 0, 31)))
      .toBe('2025-12-31')
    expect(resolveTimeQueryDefault('DATE', { preset: 'RELATIVE', amount: 1, unit: 'MONTH' }, new Date(2026, 2, 31), 'BETWEEN'))
      .toEqual(['2026-02-28', '2026-03-31'])
    expect(resolveTimeQueryDefault('DATE', { preset: 'RELATIVE', amount: 1, unit: 'YEAR' }, now)).toBe('2025-11-29')
  })

  it('applies operator-compatible defaults and preserves fixed values', () => {
    expect(resolveDefaultQueryValue({
      field: { fieldType: 'DATE' }, queryOperator: 'BETWEEN',
      defaultQueryValue: JSON.stringify({ preset: 'CURRENT_MONTH' })
    }, now)).toEqual(['2026-11-01', '2026-11-30'])
    expect(resolveDefaultQueryValue({
      field: { fieldType: 'DATETIME' }, queryOperator: 'BETWEEN',
      defaultQueryValue: JSON.stringify({ preset: 'RELATIVE', amount: 3, unit: 'DAY' })
    }, now)).toEqual(['2026-11-26 15:04:05', '2026-11-29 15:04:05'])
    expect(resolveDefaultQueryValue({
      field: { fieldType: 'DATE' }, queryOperator: 'EQ',
      defaultQueryValue: JSON.stringify({ preset: 'RELATIVE', amount: 7, unit: 'DAY' })
    }, now)).toBe('2026-11-22')
    expect(resolveDefaultQueryValue({
      field: { fieldType: 'DATE' }, queryOperator: 'BETWEEN',
      defaultQueryValue: JSON.stringify({ preset: 'TODAY' })
    }, now)).toBeUndefined()
    expect(resolveDefaultQueryValue({
      field: { fieldType: 'DATE' }, queryOperator: 'EQ',
      defaultQueryValue: JSON.stringify({ preset: 'CURRENT_MONTH' })
    }, now)).toBeUndefined()
    expect(resolveDefaultQueryValue({
      field: { fieldType: 'DATE' }, queryOperator: 'BETWEEN', defaultQueryValue: '["2026-01-01","2026-01-31"]'
    }, now)).toEqual(['2026-01-01', '2026-01-31'])
    expect(resolveDefaultQueryValue({
      field: { fieldType: 'TEXT' }, queryOperator: 'EQ', defaultQueryValue: 'fixed'
    }, now)).toBe('fixed')
  })
})
