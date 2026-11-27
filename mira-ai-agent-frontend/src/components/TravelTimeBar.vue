<template>
  <div class="travel-list">
    <div v-for="travel in travels" :key="travel.name" class="travel-row">
      <div class="travel-label"><span>{{ travel.name }}</span><strong>{{ travel.minutes }} 分钟</strong></div>
      <div class="track"><span :style="{ width: `${width(travel.minutes)}%` }"></span></div>
      <small>{{ modeLabel(travel.mode) }} · {{ distanceLabel(travel.distanceM) }}<template v-if="travel.routeSummary"> · {{ travel.routeSummary }}</template></small>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
const props = defineProps({ travels: { type: Array, default: () => [] } })
const maxMinutes = computed(() => Math.max(1, ...props.travels.map(item => item.minutes || 0)))
function width(minutes) { return Math.max(4, Math.round((minutes / maxMinutes.value) * 100)) }
function modeLabel(mode) { return ({ driving: '驾车', transit: '公交 / 地铁', walking: '步行', bicycling: '骑行' })[mode] || mode }
function distanceLabel(meters) { return meters >= 1000 ? `${(meters / 1000).toFixed(1)} 公里` : `${meters || 0} 米` }
</script>

<style scoped>
.travel-list { display: grid; gap: 10px; margin-top: 14px; }
.travel-row { display: grid; gap: 5px; }
.travel-label { display: flex; justify-content: space-between; gap: 10px; font-size: 13px; }
.travel-label strong { white-space: nowrap; }
.track { height: 6px; overflow: hidden; border-radius: 99px; background: rgba(255,255,255,.08); }
.track span { display: block; height: 100%; border-radius: inherit; background: #8bbca7; }
small { color: var(--muted); line-height: 1.5; }
</style>
