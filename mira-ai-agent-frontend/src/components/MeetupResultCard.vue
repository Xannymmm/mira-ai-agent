<template>
  <article class="candidate" :class="{ selected }" @click="$emit('select')">
    <button class="select-button" type="button" @click.stop="$emit('select')">{{ selected ? '已选' : `候选 ${index + 1}` }}</button>
    <h3>{{ candidate.poi.name || '地点名称待确认' }}</h3>
    <p class="address">{{ candidate.poi.address || '地址待确认' }}</p>
    <div class="facts">
      <span>{{ candidate.poi.category || '类别待确认' }}</span>
      <span v-if="candidate.poi.rating != null">评分 {{ candidate.poi.rating }}</span>
      <span v-if="candidate.poi.avgCost != null">人均约 ¥{{ candidate.poi.avgCost }}</span>
      <span v-if="candidate.poi.openHours">营业时间 {{ candidate.poi.openHours }}</span>
    </div>
    <TravelTimeBar :travels="candidate.travels" />
    <div class="summary">
      <span>最长 {{ candidate.maxMinutes }} 分钟</span>
      <span>最短 {{ candidate.minMinutes }} 分钟</span>
      <strong>时间差 {{ candidate.diffMinutes }} 分钟</strong>
    </div>
  </article>
</template>

<script setup>
import TravelTimeBar from './TravelTimeBar.vue'
defineProps({ candidate: { type: Object, required: true }, index: { type: Number, required: true }, selected: Boolean })
defineEmits(['select'])
</script>

<style scoped>
.candidate { position: relative; padding: 18px; border: 1px solid var(--line); border-radius: 16px; background: var(--panel); cursor: pointer; }
.candidate.selected { border-color: #8bbca7; box-shadow: 0 0 0 1px rgba(139,188,167,.25); }
h3 { margin: 0 76px 6px 0; font-size: 19px; }
.address { margin: 0 0 10px; color: var(--muted); font-size: 13px; }
.select-button { position: absolute; top: 14px; right: 14px; padding: 6px 9px; color: var(--text); background: #283344; border: 0; border-radius: 8px; cursor: pointer; }
.facts { display: flex; flex-wrap: wrap; gap: 6px; }
.facts span { padding: 4px 7px; color: var(--muted); background: rgba(255,255,255,.05); border-radius: 7px; font-size: 12px; }
.summary { display: flex; flex-wrap: wrap; gap: 12px; margin-top: 13px; padding-top: 11px; border-top: 1px solid var(--line); font-size: 12px; }
.summary strong { color: #a8d6c0; }
</style>
