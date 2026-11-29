import type { ExcelTemplateMeta } from '@/api/meta'

export type TemplateType = 'IMPORT' | 'EXPORT'

export function templatesForType(templates: ExcelTemplateMeta[], type: TemplateType) {
  return templates.filter(template => template.templateType === type)
}

export function findTemplate(templates: ExcelTemplateMeta[], type: TemplateType, code: string) {
  return templates.find(template => template.templateType === type && template.templateCode === code)
}

export function templateKey(template: ExcelTemplateMeta) {
  return `${template.templateType}:${template.templateCode}`
}

export function templateOptionLabel(template: ExcelTemplateMeta) {
  return `${template.templateName}（${template.templateCode}${template.isDefault ? '，默认' : ''}）`
}

export function defaultTemplateCode(templates: ExcelTemplateMeta[], type: TemplateType) {
  const options = templatesForType(templates, type)
  return options.find(template => template.isDefault)?.templateCode
    || options.find(template => template.templateCode === 'DEFAULT')?.templateCode
    || options[0]?.templateCode
    || 'DEFAULT'
}

export function ensureTemplateSelection(templates: ExcelTemplateMeta[], type: TemplateType, selected: string) {
  return findTemplate(templates, type, selected) ? selected : defaultTemplateCode(templates, type)
}

export function resolveButtonTemplateCode(templates: ExcelTemplateMeta[], action: string, selected?: string | null) {
  if (action !== 'IMPORT' && action !== 'EXPORT') return selected || ''
  const type: TemplateType = action
  return selected && findTemplate(templates, type, selected)
    ? selected
    : defaultTemplateCode(templates, type)
}

export function createLatestRequest() {
  let version = 0
  return {
    begin() {
      version += 1
      return version
    },
    isCurrent(requestVersion: number) {
      return requestVersion === version
    },
    invalidate() {
      version += 1
    }
  }
}
