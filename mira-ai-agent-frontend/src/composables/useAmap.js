let amapPromise

export function loadAmap() {
  if (window.AMap) return Promise.resolve(window.AMap)
  if (amapPromise) return amapPromise

  const key = import.meta.env.VITE_AMAP_KEY
  const securityCode = import.meta.env.VITE_AMAP_SECURITY_CODE
  if (!key) return Promise.reject(new Error('未配置 VITE_AMAP_KEY，暂时无法显示地图。'))

  if (securityCode) window._AMapSecurityConfig = { securityJsCode: securityCode }
  amapPromise = new Promise((resolve, reject) => {
    const existing = document.querySelector('script[data-amap-sdk]')
    if (existing) {
      existing.addEventListener('load', () => resolve(window.AMap), { once: true })
      existing.addEventListener('error', () => reject(new Error('高德地图加载失败，请检查 Key 和安全密钥。')), { once: true })
      return
    }
    const script = document.createElement('script')
    script.dataset.amapSdk = 'true'
    script.src = `https://webapi.amap.com/maps?v=2.0&key=${encodeURIComponent(key)}`
    script.async = true
    script.onload = () => window.AMap ? resolve(window.AMap) : reject(new Error('高德地图 SDK 初始化失败。'))
    script.onerror = () => reject(new Error('高德地图加载失败，请检查 Key 和安全密钥。'))
    document.head.appendChild(script)
  }).catch(error => {
    amapPromise = null
    throw error
  })
  return amapPromise
}
