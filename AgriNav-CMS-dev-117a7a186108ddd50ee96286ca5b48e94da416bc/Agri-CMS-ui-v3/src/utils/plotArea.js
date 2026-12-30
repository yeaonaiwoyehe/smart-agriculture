/**
 * 地块面积估算工具（WGS84 经纬度）。
 * 后端 Excel/GeoJSON 导入按 PostGIS geography 计算；手动表单/地图描边在前端按球面多边形近似，
 * 用于自动回填“亩数”，误差在演示/小地块场景可接受；正式权属面积仍以测绘/复核为准。
 */

const EARTH_RADIUS_M = 6378137
const SQUARE_METERS_PER_MU = 666.6666667

/** 由经纬度环（[[lng,lat], ...]）计算球面多边形面积（亩）。 */
export function ringAreaMu(points) {
  if (!Array.isArray(points) || points.length < 3) return null
  let total = 0
  for (let i = 0; i < points.length; i++) {
    const [lon1, lat1] = points[i]
    const [lon2, lat2] = points[(i + 1) % points.length]
    if (![lon1, lat1, lon2, lat2].every((v) => typeof v === 'number' && Number.isFinite(v))) return null
    const rad = Math.PI / 180
    total += (lon2 - lon1) * rad * (2 + Math.sin(lat1 * rad) + Math.sin(lat2 * rad))
  }
  const areaM2 = Math.abs(total) * EARTH_RADIUS_M * EARTH_RADIUS_M / 2
  return areaM2 / SQUARE_METERS_PER_MU
}

/**
 * 从 WKT POLYGON((lng lat, lng lat, ...)) 解析外环并计算面积（亩）。
 * 无效/非 POLYGON 返回 null。
 */
export function areaMuFromWkt(wkt) {
  if (typeof wkt !== 'string') return null
  const match = wkt.trim().match(/^POLYGON\s*\(\(\s*([\s\S]*?)\s*\)\)/i)
  if (!match) return null
  const ring = match[1]
    .split(',')
    .map((part) => part.trim().split(/\s+/).slice(0, 2).map(Number))
    .filter((p) => p.length === 2 && p.every((v) => Number.isFinite(v)))
  if (ring.length < 3) return null
  const area = ringAreaMu(ring)
  return area == null ? null : Number(area.toFixed(2))
}
