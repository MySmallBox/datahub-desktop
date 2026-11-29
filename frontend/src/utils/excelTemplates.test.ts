import { describe, expect, it } from 'vitest'
import type { ExcelTemplateMeta } from '@/api/meta'
import {
  createLatestRequest,
  ensureTemplateSelection,
  findTemplate,
  resolveButtonTemplateCode,
  templateKey,
  templateOptionLabel,
  templatesForType
} from './excelTemplates'

const templates: ExcelTemplateMeta[] = [
  { id: 'import-default', templateCode: 'DEFAULT', templateName: '默认导入', templateType: 'IMPORT', isDefault: true, fieldCount: 2 },
  { id: 'export-default', templateCode: 'DEFAULT', templateName: '默认导出', templateType: 'EXPORT', isDefault: true, fieldCount: 3 },
  { id: 'import-short', templateCode: 'code02', templateName: '简要导入', templateType: 'IMPORT', isDefault: false, fieldCount: 1 },
  { id: 'export-short', templateCode: 'code02', templateName: '简要导出', templateType: 'EXPORT', isDefault: false, fieldCount: 2 }
]

describe('Excel template identity', () => {
  it('keeps import and export templates with the same code independent', () => {
    expect(templatesForType(templates, 'IMPORT').map(templateKey)).toEqual(['IMPORT:DEFAULT', 'IMPORT:code02'])
    expect(templatesForType(templates, 'EXPORT').map(templateKey)).toEqual(['EXPORT:DEFAULT', 'EXPORT:code02'])
    expect(findTemplate(templates, 'IMPORT', 'code02')?.id).toBe('import-short')
    expect(findTemplate(templates, 'EXPORT', 'code02')?.id).toBe('export-short')
  })

  it('shows both the template name and code while keeping same-code templates distinct', () => {
    expect(templateOptionLabel(templates[0])).toBe('默认导入（DEFAULT，默认）')
    expect(templateOptionLabel(templates[2])).toBe('简要导入（code02）')
    expect(templateOptionLabel(templates[3])).toBe('简要导出（code02）')
  })

  it('does not treat a code from the other type as the current selection', () => {
    expect(ensureTemplateSelection(templates, 'EXPORT', 'import_only')).toBe('DEFAULT')
    expect(ensureTemplateSelection(templates, 'EXPORT', 'code02')).toBe('code02')
  })

  it('preserves an existing button template and only falls back when it is unavailable', () => {
    expect(resolveButtonTemplateCode(templates, 'IMPORT', 'code02')).toBe('code02')
    expect(resolveButtonTemplateCode(templates, 'EXPORT', 'code02')).toBe('code02')
    expect(resolveButtonTemplateCode(templates, 'EXPORT', 'missing')).toBe('DEFAULT')
    expect(resolveButtonTemplateCode(templates, 'CREATE', null)).toBe('')
  })
})

describe('latest request guard', () => {
  it('ignores responses from superseded template requests', () => {
    const request = createLatestRequest()
    const oldVersion = request.begin()
    const newVersion = request.begin()

    expect(request.isCurrent(oldVersion)).toBe(false)
    expect(request.isCurrent(newVersion)).toBe(true)
    request.invalidate()
    expect(request.isCurrent(newVersion)).toBe(false)
  })
})
