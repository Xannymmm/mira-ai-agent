<template>
  <form class="form-panel" @submit.prevent="submit">
    <div class="form-grid">
      <label>城市<input v-model.trim="form.city" required placeholder="例如：上海" /></label>
      <fieldset class="category-field">
        <legend>地点类别（可多选）</legend>
        <label v-for="category in categoryOptions" :key="category.value" class="category-option">
          <input v-model="categories" type="checkbox" :value="category.value" />{{ category.label }}
        </label>
      </fieldset>
      <label>推荐策略
        <select v-model="form.strategy">
          <option value="fair">公平优先</option>
          <option value="shortest">总耗时最短</option>
          <option value="balanced">综合</option>
        </select>
      </label>
      <label>出发时间<input v-model="form.departTime" type="datetime-local" /></label>
      <label>时间差上限（分钟）<input v-model.number="form.maxDiffMinutes" type="number" min="1" max="180" /></label>
      <label>最长路程上限（分钟）<input v-model.number="form.maxMinutes" type="number" min="1" max="300" /></label>
      <label v-if="categories.includes('美食')">人均预算上限（元）<input v-model.number="form.avgCostMax" type="number" min="0" placeholder="可不填" /></label>
    </div>

    <div class="participants-heading">
      <div><h2>参与者</h2><p>同城支持 2–6 人</p></div>
      <button type="button" class="secondary" :disabled="form.participants.length >= 6" @click="addParticipant">＋ 添加参与者</button>
    </div>

    <div class="participants">
      <fieldset v-for="(person, index) in form.participants" :key="person.id">
        <legend>参与者 {{ index + 1 }}</legend>
        <label>昵称<input v-model.trim="person.name" required placeholder="例如：小林" /></label>
        <label>出发地址<input v-model.trim="person.address" required placeholder="输入城市、区县和详细地点" /></label>
        <label>交通方式
          <select v-model="person.mode">
            <option value="transit">公交 / 地铁</option>
            <option value="driving">驾车</option>
            <option value="walking">步行</option>
            <option value="bicycling">骑行</option>
          </select>
        </label>
        <button v-if="form.participants.length > 2" type="button" class="remove" @click="removeParticipant(index)">移除</button>
      </fieldset>
    </div>

    <p v-if="formError" class="form-error" role="alert">{{ formError }}</p>
    <div class="actions">
      <span>路线耗时来自地图路线接口；可能随出发时段变化。</span>
      <button class="primary" type="submit" :disabled="loading">{{ loading ? '正在计算…' : '搜索会合地点' }}</button>
    </div>
  </form>
</template>

<script setup>
import { reactive, ref } from 'vue'

defineProps({ loading: { type: Boolean, default: false } })
const emit = defineEmits(['submit'])
let nextId = 3
const categoryOptions = [
  { value: '美食', label: '美食' },
  { value: '咖啡甜品', label: '咖啡 / 甜品' },
  { value: '景点公园', label: '景点 / 公园' },
  { value: '商场逛街', label: '商场 / 逛街' },
  { value: '电影娱乐', label: '电影 / 娱乐' },
]
const categories = ref(['美食'])
const formError = ref('')
const form = reactive({
  city: '', strategy: 'fair', departTime: '', maxDiffMinutes: 15, maxMinutes: 60, avgCostMax: null,
  participants: [newParticipant(1), newParticipant(2)],
})

function newParticipant(id) { return { id, name: '', address: '', mode: 'transit' } }
function addParticipant() { if (form.participants.length < 6) form.participants.push(newParticipant(nextId++)) }
function removeParticipant(index) { form.participants.splice(index, 1) }
function submit() {
  const cleanedCity = form.city.trim()
  const cities = form.participants.map(person => cityPrefix(person.address))
  if (cities.some(city => city && !matchesCity(cleanedCity, city))) {
    formError.value = '请确认所有出发地址都在所填城市内；暂不支持跨城会合。'
    return
  }
  formError.value = ''
  if (!categories.value.length) {
    formError.value = '请至少选择一种地点类别。'
    return
  }
  const departTime = form.departTime || 'now'
  const request = {
    city: cleanedCity,
    participants: form.participants.map(({ name, address, mode }) => ({ name, address, mode })),
    categories: [...categories.value], departTime, strategy: form.strategy,
    maxDiffMinutes: form.maxDiffMinutes, maxMinutes: form.maxMinutes, topN: 5,
  }
  if (categories.value.includes('美食') && Number.isFinite(form.avgCostMax)) request.avgCostMax = form.avgCostMax
  emit('submit', request)
}
function cityPrefix(address) {
  const match = address.match(/^(.{2,6}?(?:市|州|地区|盟))/)
  return match?.[1] || ''
}
function matchesCity(city, addressCity) {
  return city.replace(/市$/, '').includes(addressCity.replace(/市$/, '')) || addressCity.replace(/市$/, '').includes(city.replace(/市$/, ''))
}
</script>

<style scoped>
.form-panel { padding: 20px; border: 1px solid var(--line); border-radius: 20px; background: var(--panel); }
.form-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 14px; }
.category-field { display: flex; flex-wrap: wrap; gap: 8px 14px; min-width: 0; padding: 10px; border: 1px solid var(--line); border-radius: 10px; }
.category-option { display: flex; align-items: center; gap: 5px; }
.category-option input { width: auto; }
label { display: grid; gap: 7px; color: var(--muted); font-size: 13px; }
input, select { width: 100%; min-width: 0; padding: 11px 12px; color: var(--text); background: #11151d; border: 1px solid var(--line); border-radius: 10px; }
select option { background: #171b24; }
.participants-heading, .actions { display: flex; justify-content: space-between; align-items: center; gap: 16px; }
.participants-heading { margin: 24px 0 12px; }
h2 { margin: 0 0 4px; font-size: 18px; }
.participants-heading p, .actions span { margin: 0; color: var(--muted); font-size: 13px; }
.participants { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px; }
fieldset { position: relative; display: grid; grid-template-columns: 1fr 1fr; gap: 12px; min-width: 0; padding: 16px; border: 1px solid var(--line); border-radius: 14px; }
legend { padding: 0 6px; color: var(--text); }
fieldset label:nth-of-type(2) { grid-column: span 2; }
.secondary, .remove, .primary { border: 0; border-radius: 10px; cursor: pointer; }
.secondary { padding: 9px 12px; color: var(--text); background: #283344; }
.secondary:disabled, .primary:disabled { opacity: .55; cursor: wait; }
.remove { justify-self: start; padding: 5px 8px; color: #ffb8ad; background: transparent; }
.primary { padding: 12px 18px; color: #10211b; font-weight: 700; background: #8bbca7; }
.form-error { color: #ffb8ad; }
.actions { margin-top: 18px; }
@media (max-width: 820px) { .form-grid { grid-template-columns: repeat(2, 1fr); } }
@media (max-width: 600px) {
  .form-panel { padding: 14px; }
  .form-grid, .participants { grid-template-columns: 1fr; }
  fieldset { grid-template-columns: 1fr; }
  fieldset label:nth-of-type(2) { grid-column: auto; }
  .actions { align-items: stretch; flex-direction: column; }
  .primary { width: 100%; }
}
</style>
