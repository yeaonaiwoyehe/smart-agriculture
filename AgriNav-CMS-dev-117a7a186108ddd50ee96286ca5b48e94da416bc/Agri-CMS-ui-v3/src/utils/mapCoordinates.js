// 同步 App 的坐标换算口径，仅用于高德地图显示。
const PI = Math.PI
const A = 6378245.0
const EE = 0.00669342162296594323

function transformLat(x, y) {
  let offset = -100 + 2 * x + 3 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * Math.sqrt(Math.abs(x))
  offset += (20 * Math.sin(6 * x * PI) + 20 * Math.sin(2 * x * PI)) * 2 / 3
  offset += (20 * Math.sin(y * PI) + 40 * Math.sin(y / 3 * PI)) * 2 / 3
  offset += (160 * Math.sin(y / 12 * PI) + 320 * Math.sin(y / 30 * PI)) * 2 / 3
  return offset
}

function transformLng(x, y) {
  let offset = 300 + x + 2 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * Math.sqrt(Math.abs(x))
  offset += (20 * Math.sin(6 * x * PI) + 20 * Math.sin(2 * x * PI)) * 2 / 3
  offset += (20 * Math.sin(x * PI) + 40 * Math.sin(x / 3 * PI)) * 2 / 3
  offset += (150 * Math.sin(x / 12 * PI) + 300 * Math.sin(x / 30 * PI)) * 2 / 3
  return offset
}

export function wgs84ToGcj02([lng, lat]) {
  if (lng <= 72.004 || lng >= 137.8347 || lat <= 0.8293 || lat >= 55.8271) return [lng, lat]
  const radLat = lat / 180 * PI
  const sinLat = Math.sin(radLat)
  const magic = 1 - EE * sinLat * sinLat
  const sqrtMagic = Math.sqrt(magic)
  const dLat = transformLat(lng - 105, lat - 35) * 180 / (A * (1 - EE) / (magic * sqrtMagic) * PI)
  const dLng = transformLng(lng - 105, lat - 35) * 180 / (A / sqrtMagic * Math.cos(radLat) * PI)
  return [lng + dLng, lat + dLat]
}

/**
 * GCJ-02（高德底图）→ WGS-84（平台存储 / 面积核算）。
 * 偏移量本身很小，用不动点迭代 3 次即可把反变换误差压到厘米级，
 * 避免在"边界微调 / 拆分"里把点拖偏 1–3 米。
 */
export function gcj02ToWgs84([lng, lat]) {
  let wgs = [lng, lat]
  for (let i = 0; i < 3; i += 1) {
    const [gLng, gLat] = wgs84ToGcj02(wgs)
    wgs = [wgs[0] + (lng - gLng), wgs[1] + (lat - gLat)]
  }
  return wgs
}
