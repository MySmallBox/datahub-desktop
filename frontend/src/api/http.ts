import axios, { type AxiosInstance } from 'axios'
import { ElMessage } from 'element-plus'

export interface ApiResponse<T = any> {
  success: boolean
  code: string
  message: string
  data: T
}

export interface PageResult<T = any> {
  records: T[]
  total: number
  page: number
  size: number
}

let apiBase = ''
let token = 'dev-token'
let initialized = false

export async function initApi(): Promise<void> {
  if (initialized) return
  if (window.datahub) {
    const info = await window.datahub.getBackendInfo()
    apiBase = info.apiBase
    token = info.token
  } else {
    apiBase = import.meta.env.VITE_API_BASE || ''
    token = import.meta.env.VITE_TOKEN || 'dev-token'
  }
  initialized = true
}

export function getToken(): string {
  return token
}

export function getApiBase(): string {
  return apiBase
}

export const http: AxiosInstance = axios.create({
  timeout: 60000
})

http.interceptors.request.use((config) => {
  config.baseURL = apiBase
  config.headers.set('X-Auth-Token', token)
  return config
})

http.interceptors.response.use(
  (response) => {
    const body = response.data as ApiResponse
    if (body && typeof body === 'object' && 'success' in body) {
      if (!body.success) {
        if (!(response.config as any).silent) {
          ElMessage.error(body.message || '操作失败')
        }
        return Promise.reject(new Error(body.message))
      }
      return body.data
    }
    return response.data
  },
  (error) => {
    const body = error.response?.data as ApiResponse | undefined
    const msg = body?.message || error.message || '网络请求失败'
    if (error.response?.status !== 401 && !(error.config as any)?.silent) {
      ElMessage.error(msg)
    }
    return Promise.reject(error)
  }
)

export async function get<T = any>(url: string, params?: any, silent = false): Promise<T> {
  return http.get(url, { params, ...({ silent } as any) }) as Promise<T>
}

export async function post<T = any>(url: string, data?: any): Promise<T> {
  return http.post(url, data) as Promise<T>
}

export async function put<T = any>(url: string, data?: any): Promise<T> {
  return http.put(url, data) as Promise<T>
}

export async function del<T = any>(url: string, params?: any): Promise<T> {
  return http.delete(url, { params }) as Promise<T>
}