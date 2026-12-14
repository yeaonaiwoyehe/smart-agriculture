<script setup lang="ts">
import { onLaunch, onShow } from '@dcloudio/uni-app'
import { useAppStore } from '@/stores/app'
import { useUserStore } from '@/stores/user'
import { ensureLiveReporting } from '@/utils/liveSession'

onLaunch(() => {
  const user = useUserStore()
  const app = useAppStore()
  user.restore()
  app.initNetworkWatcher()
  app.refreshGpsState()
})

onShow(() => {
  useAppStore().refreshGpsState()
  // 只要还有进行中的作业，就恢复轨迹上报（页面切走/重进都不丢点）
  void ensureLiveReporting()
})
</script>

<style>
@import './styles/legacy.css';

/* #ifdef H5 */
/* 桌面浏览器预览时，把页面限制为手机宽度并居中，模拟 App 外观。
   uni-page 上的 transform 会成为 fixed 后代的定位基准，因此必须让 uni-page
   本身固定为 100vh 的"手机屏幕"，由 uni-page-body 内部滚动，
   否则 tabbar/dock 等 position:fixed 元素会随文档滚走 */
@media screen and (min-width: 640px) {
  body,
  uni-app {
    background: #0b1f18;
  }

  uni-page {
    max-width: 430px;
    margin: 0 auto;
    height: 100vh;
    overflow: hidden;
    position: relative;
    transform: translateZ(0);
    box-shadow: 0 0 90px rgba(0, 0, 0, 0.55);
  }

  uni-page-wrapper,
  uni-page-body {
    height: 100%;
  }

  uni-page-body {
    overflow-y: auto;
    scrollbar-width: none;
  }

  uni-page-body::-webkit-scrollbar {
    display: none;
  }
}
/* #endif */
</style>
