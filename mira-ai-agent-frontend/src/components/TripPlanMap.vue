<template>
  <section class="map-panel">
    <div v-if="mapError" class="map-fallback">{{ mapError }}</div>
    <div v-else ref="mapElement" class="map-canvas"></div>
  </section>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { loadAmap } from '../composables/useAmap'

const props = defineProps({ items: { type: Array, default: () => [] } })
const mapElement = ref(null)
const mapError = ref('')
let map
let markers = []

onMounted(async () => {
  try {
    const AMap = await loadAmap()
    map = new AMap.Map(mapElement.value, { zoom: 11, viewMode: '2D' })
    renderMarkers(AMap)
  } catch (error) {
    mapError.value = error.message || '地图暂不可用。'
  }
})

watch(() => props.items, async () => {
  if (!map) return
  try { renderMarkers(await loadAmap()) } catch (error) { mapError.value = error.message || '地图暂不可用。' }
}, { deep: true })

function renderMarkers(AMap) {
  markers.forEach(marker => marker.setMap(null))
  markers = props.items.filter(item => Number.isFinite(Number(item.lng)) && Number.isFinite(Number(item.lat)))
    .map((item, index) => {
      const marker = new AMap.Marker({
        position: [Number(item.lng), Number(item.lat)],
        title: item.name || `地点 ${index + 1}`,
        label: { content: `${index + 1}. ${item.name || '地点待确认'}`, direction: 'top' },
      })
      marker.setMap(map)
      return marker
    })
  if (markers.length) map.setFitView(markers, false, [48, 48, 48, 48])
}

onBeforeUnmount(() => {
  markers.forEach(marker => marker.setMap(null))
  map?.destroy()
})
</script>

<style scoped>
.map-panel { position: sticky; top: 16px; min-height: 460px; overflow: hidden; border: 1px solid var(--line); border-radius: 16px; background: var(--panel); }
.map-canvas { width: 100%; height: min(68vh, 680px); min-height: 460px; }
.map-fallback { display: grid; min-height: 460px; padding: 28px; place-items: center; color: var(--muted); text-align: center; }
@media (max-width: 900px) { .map-panel { position: static; } .map-canvas { height: 40vh; min-height: 320px; } .map-fallback { min-height: 220px; } }
</style>
