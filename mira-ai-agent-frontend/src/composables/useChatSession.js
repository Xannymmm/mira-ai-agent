import { onBeforeUnmount, ref } from 'vue'
import { openSseStream } from '../api/ai'

export function useChatSession({ buildUrl }) {
  const messages = ref([])
  const input = ref('')
  const sending = ref(false)
  let closeStream = null

  const send = () => {
    const text = input.value.trim()
    if (!text || sending.value) return

    messages.value.push({
      id: `user-${Date.now()}`,
      role: 'user',
      content: text,
    })

    const aiMessage = {
      id: `ai-${Date.now()}`,
      role: 'ai',
      content: '',
      streaming: true,
    }
    messages.value.push(aiMessage)
    const ai = messages.value[messages.value.length - 1]
    input.value = ''
    sending.value = true

    try {
      closeStream = openSseStream(buildUrl(text), {
        onMessage: (chunk) => {
          ai.content += chunk
        },
        onDone: () => {
          ai.streaming = false
          sending.value = false
          if (!ai.content) {
            ai.content = '（本次没有返回内容）'
          }
        },
        onError: () => {
          ai.streaming = false
          sending.value = false
          if (!ai.content) {
            ai.content = '连接中断，请确认后端服务已启动。'
          }
        },
      })
    } catch (error) {
      ai.streaming = false
      ai.content = error?.message || '发送失败'
      sending.value = false
    }
  }

  onBeforeUnmount(() => {
    closeStream?.()
  })

  return {
    messages,
    input,
    sending,
    send,
  }
}
