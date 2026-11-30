export const API_BASE = import.meta.env.VITE_API_BASE_URL || '/api'

export async function apiRequest(path, options = {}) {
  const token = localStorage.getItem('syncboard-token')
  const headers = {
    'Content-Type': 'application/json',
    ...(options.headers || {}),
  }
  if (token) headers.Authorization = `Bearer ${token}`

  const response = await fetch(`${API_BASE}${path}`, { ...options, headers })
  let data = null
  if (response.status !== 204) data = await response.json().catch(() => null)
  if (!response.ok) {
    const message = data?.fieldErrors
      ? Object.values(data.fieldErrors)[0]
      : data?.message || `Request failed (${response.status})`
    throw new Error(message)
  }
  return data
}
