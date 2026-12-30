export const ROOT_PAGES = [
  '/pages/home/index',
  '/pages/task/index',
  '/pages/settlement/index',
  '/pages/mine/index'
]

/** 根页面用 reLaunch（相当于切换 Tab），其余用 navigateTo */
export function go(url: string): void {
  const path = url.split('?')[0]
  if (ROOT_PAGES.includes(path)) {
    if (url.includes('?')) {
      // 根页面带参数时以参数形式重新进入
      uni.reLaunch({ url })
    } else {
      uni.reLaunch({ url })
    }
    return
  }
  uni.navigateTo({ url })
}

export function goBack(fallback = '/pages/home/index'): void {
  const pages = getCurrentPages()
  if (pages.length > 1) {
    uni.navigateBack({ delta: 1 })
  } else {
    uni.reLaunch({ url: fallback })
  }
}

export function goAgent(question?: string): void {
  if (question) {
    uni.setStorageSync('agent.pendingQuestion', question)
  } else {
    // 不带问题时清掉上一次残留的待发送内容，保证是干净的新会话界面
    uni.removeStorageSync('agent.pendingQuestion')
  }
  uni.navigateTo({ url: '/pages/agent/index' })
}

export interface NavigationTarget {
  latitude: number
  longitude: number
  name?: string
  address?: string
}

/**
 * 打开地图导航到指定坐标。
 *
 * App 端走系统地图（uni.openLocation）；
 * H5（浏览器）里 uni.openLocation 依赖容器/地图 App，桌面浏览器点下去常常没反应，
 * 所以 H5 改为打开高德地图网页版导航（uri.amap.com），保证网页端也能用。
 */
export function openNavigation(target: NavigationTarget): void {
  const longitude = Number(target.longitude)
  const latitude = Number(target.latitude)
  if (!Number.isFinite(longitude) || !Number.isFinite(latitude)) {
    uni.showToast({ title: '暂无地块位置信息', icon: 'none' })
    return
  }

  // #ifdef H5
  const name = encodeURIComponent(target.name || target.address || '地块')
  const url =
    `https://uri.amap.com/navigation?to=${longitude},${latitude},${name}` +
    `&mode=car&policy=1&coordinate=gaode&callnative=1&src=agrinav`
  const opened = window.open(url, '_blank')
  if (!opened) window.location.href = url
  return
  // #endif

  // #ifndef H5
  uni.openLocation({
    latitude,
    longitude,
    name: target.name || target.address || '地块',
    address: target.address || '',
    fail: () => uni.showToast({ title: '当前环境不支持地图导航', icon: 'none' })
  })
  // #endif
}
