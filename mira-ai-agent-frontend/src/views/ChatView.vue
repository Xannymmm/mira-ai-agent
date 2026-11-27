<template>
  <div>
    <ChatRoom
      title="行程顾问"
      subtitle="行程规划问答 · 实时流式对话"
      theme="agent"
      :chat-id="chatId"
      placeholder="描述你的出行计划或问题..."
      :messages="messages"
      v-model:input="input"
      :sending="sending"
      @send="send"
    />
  </div>
</template>

<script setup>
import { ref } from 'vue'
import ChatRoom from '../components/ChatRoom.vue'
import { buildTripAppSseUrl } from '../api/ai'
import { useChatSession } from '../composables/useChatSession'
import { createChatId } from '../utils/id'

const chatId = ref(createChatId())
const { messages, input, sending, send } = useChatSession({
  buildUrl: (message) => buildTripAppSseUrl(message, chatId.value),
})
</script>
