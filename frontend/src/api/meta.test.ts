import { File as NodeFile } from 'node:buffer'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { excelApi } from './meta'
import { http } from './http'

class TestFormData {
  private values = new Map<string, unknown>()

  append(name: string, value: unknown) {
    this.values.set(name, value)
  }

  get(name: string) {
    return this.values.get(name) ?? null
  }
}

beforeEach(() => {
  vi.stubGlobal('File', NodeFile)
  vi.stubGlobal('FormData', TestFormData)
})

afterEach(() => {
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})

describe('excelApi', () => {
  it('builds an import template URL with the selected template', () => {
    expect(excelApi.templateUrl('EMPLOYEE', 'short')).toBe(
      '/api/excel/EMPLOYEE/template?templateCode=short'
    )
    expect(excelApi.templateUrl('EMPLOYEE')).toBe('/api/excel/EMPLOYEE/template')
  })

  it('sends the selected import template with the multipart file', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({} as any)
    const file = new File(['content'], 'employees.xlsx')

    await excelApi.importData('EMPLOYEE', file, 'PARTIAL', 'short')

    expect(post).toHaveBeenCalledTimes(1)
    const [url, form] = post.mock.calls[0]
    expect(url).toBe('/api/excel/EMPLOYEE/import?strategy=PARTIAL&templateCode=short')
    expect(form).toBeInstanceOf(FormData)
    expect((form as FormData).get('file')).toBe(file)
  })

  it('keeps the default template request when no template is selected', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({} as any)
    const file = new File(['content'], 'employees.xlsx')

    await excelApi.importData('EMPLOYEE', file, 'ALL')

    expect(post.mock.calls[0][0]).toBe('/api/excel/EMPLOYEE/import?strategy=ALL')
  })
})
