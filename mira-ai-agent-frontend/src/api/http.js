import axios from 'axios'

const API_PREFIX = import.meta.env.VITE_API_BASE_URL || '/api'

export const http = axios.create({
  baseURL: API_PREFIX,
  timeout: 120000,
})

export function getApiPrefix() {
  return API_PREFIX
}

export function buildQuery(params) {
  const search = new URLSearchParams()
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') {
      search.set(key, String(value))
    }
  })
  return search.toString()
}
