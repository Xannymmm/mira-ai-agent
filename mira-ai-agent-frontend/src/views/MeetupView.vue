<template>
  <main class="page">
    <header class="page-header">
      <router-link to="/" class="back">← 首页</router-link>
      <p class="eyebrow">功能一 · 同城会合</p>
      <h1>找个中间点</h1>
      <p class="lead">填写每个人的出发地点和交通方式，按真实路线耗时推荐碰面地点。</p>
    </header>

    <ParticipantForm :loading="loading" @submit="findMeetup" />

    <p v-if="error" class="notice error" role="alert">{{ error }}</p>
    <section v-if="result" class="results">
      <div class="results-heading">
        <div>
          <h2>推荐地点</h2>
          <p v-if="result.notice" class="notice">{{ result.notice }}</p>
        </div>
        <span v-if="result.candidates?.length">{{ result.candidates.length }} 个候选</span>
      </div>

      <p v-if="!result.candidates?.length" class="empty">暂时没有找到候选地点，请调整类别或搜索条件后重试。</p>
      <div v-else class="result-grid">
        <div class="candidate-list">
          <MeetupResultCard
            v-for="(candidate, index) in result.candidates"
            :key="candidate.poi.id || `${candidate.poi.name}-${index}`"
            :candidate="candidate"
            :index="index"
            :selected="selectedIndex === index"
            @select="selectedIndex = index"
          />
        </div>
        <AmapView
          :candidates="result.candidates"
          :selected-index="selectedIndex"
          @select="selectedIndex = $event"
        />
      </div>
    </section>
  </main>
</template>

<script setup>
import { ref } from 'vue'
import ParticipantForm from '../components/ParticipantForm.vue'
import MeetupResultCard from '../components/MeetupResultCard.vue'
import AmapView from '../components/AmapView.vue'
import { searchMeetup } from '../api/ai'

const loading = ref(false)
const error = ref('')
const result = ref(null)
const selectedIndex = ref(0)

async function findMeetup(request) {
  loading.value = true
  error.value = ''
  result.value = null
  selectedIndex.value = 0
  try {
    const response = await searchMeetup(request)
    result.value = response.data
  } catch (cause) {
    error.value = cause.response?.data?.error || cause.message || '查询失败，请稍后重试。'
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.page { max-width: 1240px; margin: 0 auto; padding: 32px 24px 64px; }
.page-header { margin-bottom: 24px; }
.back { color: var(--muted); }
.eyebrow { margin: 36px 0 8px; color: #8bbca7; font-size: 13px; letter-spacing: .08em; }
h1 { margin: 0; font-size: clamp(30px, 5vw, 42px); }
.lead, .notice { color: var(--muted); }
.results { margin-top: 28px; }
.results-heading { display: flex; justify-content: space-between; align-items: start; gap: 16px; margin-bottom: 14px; }
.results-heading h2 { margin: 0 0 6px; }
.results-heading p { margin: 0; }
.results-heading > span { color: var(--muted); white-space: nowrap; }
.result-grid { display: grid; grid-template-columns: minmax(300px, .85fr) minmax(360px, 1.15fr); gap: 16px; align-items: start; }
.candidate-list { display: grid; gap: 12px; }
.notice { padding: 12px 14px; border-radius: 12px; background: var(--panel); }
.error { color: #ffb8ad; border: 1px solid rgba(255, 110, 90, .32); }
.empty { color: var(--muted); padding: 24px; background: var(--panel); border-radius: 16px; }
@media (max-width: 800px) {
  .page { padding: 22px 16px 40px; }
  .result-grid { grid-template-columns: 1fr; }
}
</style>
