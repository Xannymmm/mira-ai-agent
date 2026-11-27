import { onBeforeUnmount, ref } from 'vue'
import { buildTripManusSseUrl } from '../api/ai'

export function useAgentStream() {
  const events = ref([])
  const sending = ref(false)
  const status = ref('idle')
  const finalContent = ref('')
  const finalData = ref(null)
  const error = ref('')
  let eventSource

  function start(message) {
    const prompt = message?.trim()
    if (!prompt || sending.value) return
    closeStream()
    events.value = []
    finalContent.value = ''
    finalData.value = null
    error.value = ''
    sending.value = true
    status.value = 'running'

    try {
      eventSource = new EventSource(buildTripManusSseUrl(prompt))
      eventSource.onmessage = (messageEvent) => {
        let event
        try {
          event = JSON.parse(messageEvent.data)
        } catch {
          event = { type: 'thought', step: 0, content: messageEvent.data }
        }
        events.value.push(event)

        if (event.type === 'final') {
          finalContent.value = event.content || ''
          finalData.value = parseFinalData(event.data)
          status.value = 'done'
          finish()
        } else if (event.type === 'error') {
          error.value = event.content || 'Agent 执行失败。'
          status.value = 'error'
          finish()
        }
      }
      eventSource.onerror = () => {
        if (status.value === 'running') {
          error.value = '连接中断，行程规划可能未完成。请确认后端状态后重试。'
          status.value = 'error'
          finish()
        }
      }
    } catch (cause) {
      error.value = cause?.message || '无法建立 Agent 流连接。'
      status.value = 'error'
      finish()
    }
  }

  function finish() {
    sending.value = false
    closeStream()
  }

  function closeStream() {
    eventSource?.close()
    eventSource = null
  }

  function cancel() {
    if (sending.value) {
      error.value = '已停止接收当前行程规划结果。'
      status.value = 'cancelled'
      finish()
    }
  }

  onBeforeUnmount(closeStream)
  return { events, sending, status, finalContent, finalData, error, start, cancel }
}

function parseFinalData(data) {
  if (typeof data !== 'string') return data
  try { return JSON.parse(data) } catch { return data }
}
