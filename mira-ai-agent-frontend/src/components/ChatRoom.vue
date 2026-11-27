<template>
  <div class="chat-page" :class="theme">
    <header class="chat-header">
      <router-link class="back" to="/">返回主页</router-link>
      <div>
        <h1>{{ title }}</h1>
        <p>{{ subtitle }}</p>
      </div>
      <div v-if="chatId" class="chat-id" :title="chatId">会话 {{ chatId }}</div>
    </header>

    <main ref="listEl" class="chat-list">
      <div v-if="!messages.length" class="empty">发送一条消息，开始对话</div>
      <article
        v-for="item in messages"
        :key="item.id"
        class="bubble-row"
        :class="item.role"
      >
        <div class="avatar">{{ item.role === 'user' ? '我' : 'AI' }}</div>
        <div class="bubble">
          <pre>{{ item.content }}<span v-if="item.streaming" class="cursor">▍</span></pre>
        </div>
      </article>
    </main>

    <form class="composer" @submit.prevent="emit('send')">
      <textarea
        :value="input"
        :disabled="sending"
        rows="2"
        :placeholder="placeholder"
        @input="emit('update:input', $event.target.value)"
        @keydown.enter.exact.prevent="emit('send')"
      />
      <button type="submit" :disabled="sending || !input.trim()">
        {{ sending ? '生成中' : '发送' }}
      </button>
    </form>
  </div>
</template>

<script setup>
import { nextTick, ref, watch } from 'vue'

const props = defineProps({
  title: { type: String, required: true },
  subtitle: { type: String, default: '' },
  chatId: { type: String, default: '' },
  theme: { type: String, default: 'love' },
  placeholder: { type: String, default: '输入消息，Enter 发送' },
  messages: { type: Array, required: true },
  input: { type: String, required: true },
  sending: { type: Boolean, default: false },
})

const emit = defineEmits(['update:input', 'send'])
const listEl = ref(null)

watch(
  () => props.messages.map((item) => item.content + String(item.streaming)),
  async () => {
    await nextTick()
    if (listEl.value) {
      listEl.value.scrollTop = listEl.value.scrollHeight
    }
  },
)
</script>

<style scoped>
.chat-page {
  min-height: 100vh;
  display: grid;
  grid-template-rows: auto 1fr auto;
  max-width: 920px;
  margin: 0 auto;
  padding: 20px;
  gap: 16px;
}

.chat-header {
  display: grid;
  grid-template-columns: auto 1fr auto;
  gap: 16px;
  align-items: center;
  background: var(--panel);
  border: 1px solid var(--line);
  border-radius: var(--radius);
  padding: 16px 20px;
  backdrop-filter: blur(16px);
}

.chat-header h1 {
  margin: 0;
  font-size: 22px;
}

.chat-header p,
.chat-id,
.back {
  margin: 4px 0 0;
  color: var(--muted);
  font-size: 13px;
}

.back {
  padding: 8px 12px;
  border: 1px solid var(--line);
  border-radius: 999px;
}

.chat-id {
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.chat-list {
  overflow: auto;
  background: var(--panel);
  border: 1px solid var(--line);
  border-radius: var(--radius);
  padding: 20px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.empty {
  margin: auto;
  color: var(--muted);
}

.bubble-row {
  display: flex;
  gap: 10px;
  max-width: 80%;
}

.bubble-row.user {
  margin-left: auto;
  flex-direction: row-reverse;
}

.avatar {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  font-size: 12px;
  flex-shrink: 0;
}

.love .bubble-row.ai .avatar,
.love .composer button {
  background: var(--love);
  color: #1b0f14;
}

.agent .bubble-row.ai .avatar,
.agent .composer button {
  background: var(--agent);
  color: #0c1524;
}

.bubble-row.user .avatar {
  background: var(--user);
  color: #2b2418;
}

.bubble {
  border-radius: 16px;
  padding: 10px 14px;
  border: 1px solid var(--line);
}

.bubble-row.ai .bubble {
  background: rgba(255, 255, 255, 0.04);
}

.love .bubble-row.user .bubble {
  background: var(--love-soft);
}

.agent .bubble-row.user .bubble {
  background: var(--agent-soft);
}

pre {
  margin: 0;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: inherit;
  line-height: 1.6;
}

.cursor {
  animation: blink 1s steps(1) infinite;
}

.composer {
  display: grid;
  grid-template-columns: 1fr auto;
  gap: 12px;
  background: var(--panel);
  border: 1px solid var(--line);
  border-radius: var(--radius);
  padding: 12px;
}

textarea {
  resize: none;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--text);
}

button {
  border: 0;
  border-radius: 12px;
  padding: 0 18px;
  cursor: pointer;
}

button:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

@keyframes blink {
  50% { opacity: 0; }
}

@media (max-width: 720px) {
  .chat-header {
    grid-template-columns: 1fr;
  }
  .bubble-row {
    max-width: 92%;
  }
}
</style>
