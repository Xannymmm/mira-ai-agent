<template>
  <main class="page">
    <router-link to="/" class="back">← 首页</router-link>
    <p class="eyebrow">功能二 · 智能行程</p>
    <h1>规划旅行</h1>
    <p class="lead">描述目的地、天数和偏好，TripManus 会调用地图工具规划路线。</p>

    <form class="prompt-panel" @submit.prevent="submit">
      <label for="trip-request">你的行程需求</label>
      <textarea id="trip-request" v-model="prompt" rows="4" :disabled="sending"
                placeholder="例如：帮我规划杭州 3 天旅行，偏好人文和美食，节奏适中。"></textarea>
      <div class="form-footer">
        <span>缺少目的地或天数时，请在描述中补充；未确认的信息会明确标出。</span>
        <div class="actions">
          <button v-if="sending" type="button" class="secondary" @click="cancel">停止</button>
          <button type="submit" class="primary" :disabled="sending || !prompt.trim()">{{ sending ? '正在规划…' : '生成行程' }}</button>
        </div>
      </div>
    </form>

    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <div class="workspace">
      <AgentProgress :events="events" :status="status" />
      <section v-if="finalContent || finalData" class="final-panel">
        <p class="eyebrow">RESULT</p>
        <h2>{{ plan?.title || '行程结果' }}</h2>
        <template v-if="plan">
          <p class="plan-meta">{{ plan.city || '目的地待确认' }} · {{ plan.days || plan.planDays.length }} 天</p>
          <div v-if="plan.assumptions?.length" class="notice"><strong>规划假设</strong><ul><li v-for="(item, index) in plan.assumptions" :key="index">{{ item }}</li></ul></div>
          <div class="plan-layout">
            <div class="days-column">
              <nav class="day-tabs" aria-label="选择行程日期">
                <button v-for="day in plan.planDays" :key="day.day" type="button" :class="{ active: selectedDay === day.day }" @click="selectedDay = day.day">第 {{ day.day }} 天</button>
              </nav>
              <section v-for="day in visibleDays" :key="day.day" class="day-card">
                <h3>{{ day.date || `第 ${day.day} 天` }}<span v-if="day.theme"> · {{ day.theme }}</span></h3>
                <p v-if="day.weatherNote" class="weather">天气：{{ day.weatherNote }}</p>
                <ol class="itinerary">
                  <li v-for="(item, index) in day.items || []" :key="`${item.name}-${index}`">
                    <span class="timeline-dot">{{ index + 1 }}</span>
                    <div class="item-body">
                      <div class="item-title"><strong>{{ item.name || '地点待确认' }}</strong><span v-if="item.startTime">{{ item.startTime }}</span></div>
                      <p v-if="item.address" class="muted">{{ item.address }}</p>
                      <p v-if="item.transitFromPrev" class="transit">交通：{{ item.transitFromPrev }}</p>
                      <p v-if="item.tips" class="muted">{{ item.tips }}</p>
                      <p v-if="item.cost != null" class="muted">费用参考：¥{{ item.cost }}</p>
                    </div>
                  </li>
                </ol>
                <p v-if="!day.items?.length" class="muted">当天行程待补充。</p>
              </section>
            </div>
            <TripPlanMap :items="selectedItems" />
          </div>
          <p v-if="plan.budgetEstimate != null" class="budget">预算参考：¥{{ plan.budgetEstimate }}</p>
          <p v-if="plan.sources?.length" class="sources">数据来源：{{ plan.sources.join('、') }}</p>
        </template>
        <pre v-else>{{ finalContent || JSON.stringify(finalData, null, 2) }}</pre>
        <details v-if="plan"><summary>查看原始结果</summary><pre>{{ finalContent || JSON.stringify(finalData, null, 2) }}</pre></details>
      </section>
    </div>
  </main>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import AgentProgress from '../components/AgentProgress.vue'
import TripPlanMap from '../components/TripPlanMap.vue'
import { useAgentStream } from '../composables/useAgentStream'

const prompt = ref('')
const selectedDay = ref(null)
const { events, sending, status, finalContent, finalData, error, start, cancel } = useAgentStream()
const plan = computed(() => normalizePlan(finalData.value) || extractPlan(finalContent.value))
const visibleDays = computed(() => plan.value?.planDays?.filter(day => day.day === selectedDay.value) || [])
const selectedItems = computed(() => visibleDays.value.flatMap(day => day.items || []))

watch(() => plan.value?.planDays, days => {
  selectedDay.value = days?.[0]?.day ?? null
}, { immediate: true })

function submit() { start(prompt.value) }

function extractPlan(content) {
  if (!content) return null
  const candidates = [...content.matchAll(/```(?:json)?\s*([\s\S]*?)```/gi)].map(match => match[1])
  candidates.push(content)
  for (const candidate of candidates) {
    const start = candidate.indexOf('{')
    const end = candidate.lastIndexOf('}')
    if (start < 0 || end <= start) continue
    try {
      const parsed = JSON.parse(candidate.slice(start, end + 1))
      const normalized = normalizePlan(parsed)
      if (normalized) return normalized
    } catch { /* Keep trying other JSON blocks; raw response remains visible as fallback. */ }
  }
  return null
}

function normalizePlan(value) {
  if (typeof value === 'string') {
    try { return normalizePlan(JSON.parse(value)) } catch { return null }
  }
  if (!value || typeof value !== 'object') return null
  const candidate = value.tripPlan || value.trip_plan || value
  const days = candidate.planDays || candidate.plan_days
  if (!Array.isArray(days)) return null
  const planDays = days.map((day, index) => ({
    ...day,
    day: Number(day.day ?? index + 1),
    items: Array.isArray(day.items) ? day.items.map(item => ({ ...item })) : [],
  }))
  return { ...candidate, planDays }
}
</script>

<style scoped>
.page { max-width: 1200px; margin: 0 auto; padding: 36px 24px 64px; }
.back { color: var(--muted); }
.eyebrow { margin: 34px 0 7px; color: #8bbca7; font-size: 12px; letter-spacing: .1em; }
h1 { margin: 0; font-size: clamp(30px, 5vw, 42px); }
.lead { margin: 10px 0 24px; color: var(--muted); }
.prompt-panel, .final-panel { padding: 20px; border: 1px solid var(--line); border-radius: 18px; background: var(--panel); }
.prompt-panel label { display: block; margin-bottom: 9px; font-weight: 600; }
textarea { width: 100%; resize: vertical; padding: 13px; color: var(--text); background: #11151d; border: 1px solid var(--line); border-radius: 12px; font: inherit; line-height: 1.6; }
.form-footer { display: flex; justify-content: space-between; align-items: center; gap: 16px; margin-top: 12px; }
.form-footer > span, .muted, .sources { color: var(--muted); font-size: 12px; }
.actions { display: flex; gap: 8px; }
button { min-height: 40px; padding: 0 15px; border: 0; border-radius: 10px; cursor: pointer; }
.primary { color: #10211b; background: #8bbca7; font-weight: 700; }
.secondary { color: var(--text); background: #303747; }
button:disabled { opacity: .55; cursor: not-allowed; }
.error { padding: 12px 14px; color: #ffb8ad; border: 1px solid rgba(255,110,90,.32); border-radius: 12px; background: var(--panel); }
.workspace { display: grid; grid-template-columns: minmax(280px, .75fr) minmax(420px, 1.25fr); gap: 16px; margin-top: 18px; align-items: start; }
.final-panel { min-width: 0; }
.final-panel > .eyebrow { margin-top: 0; }
.final-panel h2 { margin: 0 0 6px; }
.plan-meta, .budget { color: #a8d6c0; }
.notice { margin: 16px 0; padding: 12px 14px; border-radius: 12px; background: rgba(239,210,156,.08); color: #efd29c; }
.notice ul { margin: 6px 0 0; padding-left: 20px; }
.plan-layout { display: grid; grid-template-columns: minmax(260px, 1fr) minmax(280px, .9fr); gap: 14px; align-items: start; margin-top: 16px; }
.days-column { min-width: 0; }
.day-tabs { display: flex; gap: 8px; overflow-x: auto; margin-bottom: 12px; }
.day-tabs button { flex: 0 0 auto; color: var(--muted); background: #242b38; }
.day-tabs button.active { color: #10211b; background: #8bbca7; font-weight: 700; }
.day-card { padding: 16px; border: 1px solid var(--line); border-radius: 14px; background: rgba(0,0,0,.12); }
.day-card h3 { margin: 0; font-size: 17px; }
.day-card h3 span, .weather { color: var(--muted); font-size: 13px; }
.itinerary { list-style: none; margin: 14px 0 0; padding: 0; }
.itinerary li { position: relative; display: grid; grid-template-columns: 28px 1fr; gap: 9px; padding-bottom: 16px; }
.itinerary li:not(:last-child)::before { position: absolute; top: 26px; bottom: 0; left: 13px; width: 1px; background: var(--line); content: ''; }
.timeline-dot { z-index: 1; display: grid; width: 27px; height: 27px; place-items: center; border: 1px solid var(--line); border-radius: 50%; background: #171b24; color: #a8d6c0; font-size: 12px; }
.item-body { min-width: 0; }
.item-title { display: flex; flex-wrap: wrap; justify-content: space-between; gap: 8px; }
.item-title span { color: #a8d6c0; font-size: 12px; }
.item-body p { margin: 5px 0 0; line-height: 1.5; }
.transit { color: #efd29c; font-size: 12px; }
.sources { margin-top: 14px; }
pre { max-height: 65vh; overflow: auto; margin: 12px 0 0; color: var(--text); white-space: pre-wrap; overflow-wrap: anywhere; font: inherit; line-height: 1.65; }
details { margin-top: 14px; color: var(--muted); }
details pre { padding: 12px; background: rgba(0,0,0,.2); border-radius: 10px; font-size: 12px; }
@media (max-width: 900px) { .workspace, .plan-layout { grid-template-columns: 1fr; } }
@media (max-width: 800px) { .page { padding: 24px 16px 40px; } .form-footer { align-items: stretch; flex-direction: column; } .actions { justify-content: flex-end; } }
</style>
