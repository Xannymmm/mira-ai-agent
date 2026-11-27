<template>
  <section class="progress-panel" aria-live="polite">
    <header>
      <div>
        <p class="eyebrow">TRIP MANUS</p>
        <h2>规划过程</h2>
      </div>
      <span class="status" :class="status">{{ statusLabel }}</span>
    </header>
    <ol v-if="events.length" class="event-list">
      <li v-for="(event, index) in events" :key="`${event.step}-${event.type}-${index}`" :class="event.type">
        <span class="event-icon">{{ icon(event.type) }}</span>
        <div class="event-body">
          <div class="event-heading">
            <strong>{{ label(event.type) }}</strong>
            <span v-if="event.step">第 {{ event.step }} 步</span>
          </div>
          <p v-if="event.tool" class="tool-name">{{ event.tool }}</p>
          <p v-if="event.content" class="event-content">{{ event.content }}</p>
        </div>
      </li>
    </ol>
    <p v-else class="empty">提交行程需求后，这里会显示 Agent 的执行进度。</p>
  </section>
</template>

<script setup>
import { computed } from 'vue'
const props = defineProps({ events: { type: Array, default: () => [] }, status: { type: String, default: 'idle' } })
const statusLabel = computed(() => ({ idle: '待开始', running: '规划中', done: '已完成', error: '遇到问题', cancelled: '已停止' })[props.status] || props.status)
function label(type) { return ({ thought: '思考', tool_call: '调用工具', tool_result: '工具结果', final: '最终结果', error: '错误' })[type] || '进度' }
function icon(type) { return ({ thought: '◌', tool_call: '↗', tool_result: '✓', final: '✦', error: '!' })[type] || '·' }
</script>

<style scoped>
.progress-panel { padding: 20px; border: 1px solid var(--line); border-radius: 18px; background: var(--panel); }
header, .event-heading { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.eyebrow { margin: 0 0 5px; color: #8bbca7; font-size: 11px; letter-spacing: .12em; }
h2 { margin: 0; font-size: 20px; }
.status { padding: 6px 10px; border-radius: 99px; background: rgba(255,255,255,.07); color: var(--muted); font-size: 12px; }
.status.running { color: #a8d6c0; background: rgba(139,188,167,.13); }
.status.error { color: #ffb8ad; background: rgba(255,110,90,.12); }
.status.done { color: #a8d6c0; }
.event-list { display: grid; gap: 0; list-style: none; margin: 18px 0 0; padding: 0; }
.event-list li { position: relative; display: grid; grid-template-columns: 30px 1fr; gap: 10px; padding: 0 0 18px; }
.event-list li:not(:last-child)::before { position: absolute; top: 26px; bottom: 0; left: 14px; width: 1px; background: var(--line); content: ''; }
.event-icon { z-index: 1; display: grid; width: 29px; height: 29px; place-items: center; border: 1px solid var(--line); border-radius: 50%; background: #171b24; color: #a8d6c0; }
.event-body { min-width: 0; padding-top: 5px; }
.event-heading strong { font-size: 13px; }
.event-heading span, .tool-name { color: var(--muted); font-size: 12px; }
.event-content { margin: 6px 0 0; color: var(--muted); font-size: 13px; line-height: 1.6; white-space: pre-wrap; overflow-wrap: anywhere; }
.tool-name { margin: 5px 0 0; color: #a8d6c0; }
.event-list li.error .event-icon { color: #ffb8ad; }
.event-list li.final .event-icon { color: #efd29c; }
.empty { margin: 20px 0 0; color: var(--muted); font-size: 13px; }
</style>
