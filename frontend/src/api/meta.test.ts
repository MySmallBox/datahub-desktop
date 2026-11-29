import { File as NodeFile } from 'node:buffer'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { appPackageApi, dataApi, excelApi } from './meta'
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

  it('sends the selected template when importing related records', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({} as any)
    const file = new File(['content'], 'performance.xlsx')

    await dataApi.importRelationRecord('EMPLOYEE', 'employee-1', 'relation-1', file, 'ALL', 'short')

    expect(post.mock.calls[0][0]).toBe(
      '/api/data/EMPLOYEE/employee-1/relations/relation-1/import?strategy=ALL&templateCode=short'
    )
    expect((post.mock.calls[0][1] as FormData).get('file')).toBe(file)
  })
})

describe('relation options', () => {
  it('requests values from the configured related search field', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue([] as any)

    await dataApi.relationOptions('CONTRACT', 'customer_id', 'A001', 'customer_code')

    expect(get).toHaveBeenCalledWith('/api/data/CONTRACT/relation-options/customer_id', {
      params: { keyword: 'A001', limit: 20, valueFieldCode: 'customer_code' },
      silent: false
    })
  })
})

describe('saved filters', () => {
  it('scopes filter requests to the selected list layout', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue([] as any)
    const post = vi.spyOn(http, 'post').mockResolvedValue({} as any)
    const remove = vi.spyOn(http, 'delete').mockResolvedValue({} as any)
    const query = { keyword: '张三', conditions: [], sorts: [] }

    await dataApi.filters('EMPLOYEE', 'compact')
    await dataApi.saveFilter('EMPLOYEE', '在职员工', query, 'compact')
    await dataApi.deleteFilter('EMPLOYEE', 'filter-1')

    expect(get).toHaveBeenCalledWith('/api/data/EMPLOYEE/filters', {
      params: { listCode: 'compact' },
      silent: false
    })
    expect(post).toHaveBeenCalledWith('/api/data/EMPLOYEE/filters?listCode=compact', {
      name: '在职员工',
      ...query
    })
    expect(remove).toHaveBeenCalledWith('/api/data/EMPLOYEE/filters/filter-1', {
      params: undefined
    })
  })
})

describe('appPackageApi', () => {
  it('requests application package export as a blob', () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({} as any)

    appPackageApi.export()

    expect(get).toHaveBeenCalledWith('/api/app-packages/export', { responseType: 'blob' })
  })

  it('sends the selected file and conflict policy for import', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({} as any)
    const file = new File(['content'], 'application.dhapp')

    await appPackageApi.import(file, 'RENAME')

    expect(post).toHaveBeenCalledTimes(1)
    const [url, form] = post.mock.calls[0]
    expect(url).toBe('/api/app-packages/import?conflict=RENAME')
    expect(form).toBeInstanceOf(FormData)
    expect((form as FormData).get('file')).toBe(file)
  })

  it('encodes built-in template codes when installing', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({} as any)

    await appPackageApi.install('customer/contract')

    expect(post).toHaveBeenCalledWith(
      '/api/app-packages/templates/customer%2Fcontract/install?conflict=FAIL',
      undefined
    )
  })
})
