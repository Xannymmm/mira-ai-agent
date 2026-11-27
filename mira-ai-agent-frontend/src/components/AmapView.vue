<template>
  <section class="map-panel">
    <div v-if="mapError" class="map-fallback">{{ mapError }}</div>
    <div ref="mapElement" class="map-canvas" :class="{ hidden: mapError }"></div>
  </section>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { loadAmap } from '../composables/useAmap'

const props = defineProps({ candidates: { type: Array, default: () => [] }, selectedIndex: { type: Number, default: 0 } })
const emit = defineEmits(['select'])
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

watch(() => [props.candidates, props.selectedIndex], async () => {
  if (!map) return
  const AMap = await loadAmap()
  renderMarkers(AMap)
}, { deep: true })

function renderMarkers(AMap) {
  markers.forEach(marker => marker.setMap(null))
  markers = props.candidates.map((candidate, index) => {
    const poi = candidate.poi
    const marker = new AMap.Marker({
      position: [poi.lng, poi.lat],
      title: poi.name || `候选 ${index + 1}`,
      label: { content: `${index + 1}`, direction: 'top' },
      zIndex: index === props.selectedIndex ? 120 : 100,
    })
    marker.on('click', () => emit('select', index))
    marker.setMap(map)
    return marker
  })
  if (markers.length) map.setFitView(markers, false, [48, 48, 48, 48])
}

watch(() => props.selectedIndex, index => {
  markers.forEach((marker, markerIndex) => marker.setzIndex(markerIndex === index ? 120 : 100))
})

onBeforeUnmount(() => {
  markers.forEach(marker => marker.setMap(null))
  map?.destroy()
})
</script>

<style scoped>
.map-panel { position: sticky; top: 16px; min-height: 460px; overflow: hidden; border: 1px solid var(--line); border-radius: 16px; background: var(--panel); }
.map-canvas { width: 100%; height: min(68vh, 680px); min-height: 460px; }
.map-canvas.hidden { display: none; }
.map-fallback { display: grid; min-height: 460px; padding: 28px; place-items: center; color: var(--muted); text-align: center; }
@media (max-width: 800px) { .map-panel { position: static; min-height: 40vh; } .map-canvas { height: 40vh; min-height: 320px; } .map-fallback { min-height: 220px; } }
</style>
