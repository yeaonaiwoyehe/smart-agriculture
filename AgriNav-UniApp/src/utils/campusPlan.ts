// 与管理端 Monitor.vue 的本地计划一致。只绘制几何路线，不生成定位记录。
export const campusOrderId = 'WO-20261230-B92D1D'
export function isCampusPlot(plotId?: string | number) {
  return import.meta.env.DEV && String(plotId) === '2137744603845054465'
}

export const campusPlan = [
  { longitude: 114.513004, latitude: 37.997064 },
  { longitude: 114.516576, latitude: 37.997064 },
  { longitude: 114.516576, latitude: 37.996166 },
  { longitude: 114.513004, latitude: 37.996166 },
  { longitude: 114.513004, latitude: 37.997064 }
]

// 和 Web 端一样按边长分配动画帧，只将经过的拐角和播放头传给地图。
const longitudeScale = Math.cos(campusPlan[0].latitude * Math.PI / 180)
const steps = campusPlan.slice(1).map((end, i) => {
  const start = campusPlan[i]
  const dx = (end.longitude - start.longitude) * longitudeScale
  return Math.ceil(Math.hypot(dx, end.latitude - start.latitude) * 111320 / 4)
})
export const lastPlanFrame = steps.reduce((sum, count) => sum + count, 0)

export function planPathAt(frame: number) {
  if (frame <= 0) return [campusPlan[0]]
  for (let i = 0; i < steps.length; i++) {
    if (frame <= steps[i]) {
      const from = campusPlan[i]
      const to = campusPlan[i + 1]
      const ratio = frame / steps[i]
      return [...campusPlan.slice(0, i + 1), {
        longitude: from.longitude + (to.longitude - from.longitude) * ratio,
        latitude: from.latitude + (to.latitude - from.latitude) * ratio
      }]
    }
    frame -= steps[i]
  }
  return campusPlan
}
