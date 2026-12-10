/**
 * 地块内往复（蛇形）作业路径规划。
 *
 * 用途：没有车载终端 / 网络定位在电脑上跑偏时，用当前任务的地块边界生成一条
 * 真实贴地的作业路线（幅宽行距、地块内测），按行进速度等间距取点上报，
 * 与设备定位走的是**同一个上报接口**（POST /trajectory/live/report）。
 *
 * 计算口径：以地块质心为原点做等距墨卡托近似（米），用扫描线求每行与地块的交集，
 * 逐行往复取点。不生成地块外的点。
 */
export type LatLngPoint = { latitude: number; longitude: number }

const M_PER_DEG_LAT = 110540

function metresPerDegLng(lat: number): number {
  return 111320 * Math.cos((lat * Math.PI) / 180)
}

export interface RouteOptions {
  /** 作业幅宽（米），决定行距 */
  widthMetres?: number
  /** 行尾/边界内缩（米），避免压边界被判越界 */
  insetMetres?: number
  /** 相邻采样点间距（米），= 速度 × 采样间隔 */
  stepMetres?: number
}

export function planSerpentineRoute(boundary: LatLngPoint[], options: RouteOptions = {}): LatLngPoint[] {
  const pts = (boundary || []).filter(
    (p) => Number.isFinite(p?.latitude) && Number.isFinite(p?.longitude) && !(p.latitude === 0 && p.longitude === 0)
  )
  if (pts.length < 3) return []

  const lat0 = pts.reduce((s, p) => s + p.latitude, 0) / pts.length
  const lng0 = pts.reduce((s, p) => s + p.longitude, 0) / pts.length
  const kx = metresPerDegLng(lat0)
  const ky = M_PER_DEG_LAT

  const local = pts.map((p) => ({ x: (p.longitude - lng0) * kx, y: (p.latitude - lat0) * ky }))
  const minX = Math.min(...local.map((p) => p.x))
  const maxX = Math.max(...local.map((p) => p.x))
  const minY = Math.min(...local.map((p) => p.y))
  const maxY = Math.max(...local.map((p) => p.y))

  const width = Math.max(2, options.widthMetres ?? 6)
  const step = Math.max(1, options.stepMetres ?? 5)
  const inset = Math.max(0, options.insetMetres ?? Math.min(4, width * 0.6))

  const out: LatLngPoint[] = []
  let rowIndex = 0
  for (let y = minY + inset; y <= maxY - inset; y += width) {
    // 扫描线：求这一行与地块边的所有交点，排序后两两成对即地块内部区间
    const xs: number[] = []
    for (let i = 0; i < local.length; i++) {
      const a = local[i]
      const b = local[(i + 1) % local.length]
      if ((a.y <= y && b.y > y) || (b.y <= y && a.y > y)) {
        const t = (y - a.y) / (b.y - a.y)
        xs.push(a.x + t * (b.x - a.x))
      }
    }
    xs.sort((m, n) => m - n)
    const forward = rowIndex % 2 === 0
    for (let k = 0; k + 1 < xs.length; k += 2) {
      // 两端各内缩 inset：交点正好落在地块边上，压线点会被判成界外，内缩后保证点严格在地块内
      const from = Math.max(xs[k] + inset, minX + inset)
      const to = Math.min(xs[k + 1] - inset, maxX - inset)
      if (to - from < step / 2) continue
      const count = Math.floor((to - from) / step)
      for (let s = 0; s <= count; s++) {
        const x = forward ? from + s * step : to - s * step
        out.push({
          longitude: lng0 + x / kx,
          latitude: lat0 + y / ky
        })
      }
    }
    rowIndex++
    if (out.length > 20000) break // 超大地块兜底，避免生成过长的点序列
  }
  return out
}
