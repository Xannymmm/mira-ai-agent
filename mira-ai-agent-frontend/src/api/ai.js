import { buildQuery, getApiPrefix, http } from './http'

export function searchMeetup(request) {
  return http.post('/trip/meetup/search', request)
}

export function buildTripAppSseUrl(message, chatId) {
  const query = buildQuery({ message, chatId })
  return `${getApiPrefix()}/ai/trip_app/chat/sse?${query}`
}

export function buildTripManusSseUrl(message) {
  const query = buildQuery({ message })
  return `${getApiPrefix()}/ai/trip_manus/chat?${query}`
}

export function openSseStream(url, { onMessage, onDone, onError }) {
  const eventSource = new EventSource(url)
  let closed = false
  let received = false

  const finish = (failed = false) => {
    if (closed) return
    closed = true
    eventSource.close()
    if (failed && !received) {
      onError?.()
      return
    }
    onDone?.()
  }

  eventSource.onmessage = (event) => {
    const data = event.data
    if (data === '[DONE]' || data === 'DONE' || data === 'done') {
      finish()
      return
    }
    received = true
    onMessage?.(data)
  }

  eventSource.addEventListener('error', () => {
    finish(true)
  })

  return () => {
    closed = true
    eventSource.close()
  }
}
