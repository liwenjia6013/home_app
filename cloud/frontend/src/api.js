// API 封装：fetch + token + 统一错误处理 + 401 跳登录
const BASE = '/api/v1'
const TOKEN_KEY = 'home_cloud_token'

export function getToken() {
  return localStorage.getItem(TOKEN_KEY) || ''
}

export function setToken(t) {
  localStorage.setItem(TOKEN_KEY, t)
}

export function clearToken() {
  localStorage.removeItem(TOKEN_KEY)
}

async function request(method, path, body, isForm = false) {
  const headers = {}
  const token = getToken()
  if (token) headers['Authorization'] = 'Bearer ' + token
  let payload
  if (isForm) {
    payload = body // FormData
  } else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  const res = await fetch(BASE + path, { method, headers, body: payload })
  if (res.status === 401) {
    clearToken()
    if (location.hash !== '#/login') location.hash = '#/login'
    throw new Error('登录已过期，请重新登录')
  }
  const data = await res.json().catch(() => ({}))
  // 业务错误：后端 CRUD 返回 {code, message}，code!=0 即失败
  if (data.code !== undefined && data.code !== 0) {
    throw new Error(data.message || '请求失败')
  }
  // HTTP 错误：4xx/5xx（登录失败等）
  if (res.status >= 400) {
    throw new Error(data.detail || data.message || '请求失败 (' + res.status + ')')
  }
  return data
}

// 下载二进制（带 Bearer header），返回 blob URL
export async function downloadBlob(path) {
  const res = await fetch(BASE + path, { headers: { Authorization: 'Bearer ' + getToken() } })
  if (res.status === 401) {
    clearToken()
    location.hash = '#/login'
    throw new Error('登录已过期')
  }
  if (!res.ok) throw new Error('下载失败 (' + res.status + ')')
  const blob = await res.blob()
  return URL.createObjectURL(blob)
}

export const api = {
  get: (p) => request('GET', p),
  post: (p, b) => request('POST', p, b),
  put: (p, b) => request('PUT', p, b),
  del: (p) => request('DELETE', p),
  upload: (file) => {
    const fd = new FormData()
    fd.append('file', file)
    return request('PUT', '/files', fd, true)
  },
  download: (sha) => downloadBlob('/files/' + sha)
}
