import { defineStore } from 'pinia'
import type { WorkOrder } from '@/types'
import * as workApi from '@/api/work'
import { errorMessage } from '@/utils/ui'

interface WorkState {
  current: WorkOrder | null
  history: WorkOrder[]
  loading: boolean
  error: string
  stats: workApi.WorkStats
}

export const useWorkStore = defineStore('work', {
  state: (): WorkState => ({
    current: null,
    history: [],
    loading: false,
    error: '',
    stats: { todayArea: 0, todayOrders: 0, monthArea: 0 }
  }),
  getters: {
    isWorking: (state) => state.current?.status === 1,
    isSettling: (state) => state.current?.status === 2
  },
  actions: {
    async refresh() {
      this.loading = true
      this.error = ''
      try {
        this.current = await workApi.fetchCurrentWork()
        this.stats = await workApi.fetchWorkStats()
      } catch (e) {
        this.error = errorMessage(e)
      } finally {
        this.loading = false
      }
    },
    async refreshHistory() {
      this.loading = true
      this.error = ''
      try {
        this.history = await workApi.fetchWorkHistory()
      } catch (e) {
        this.error = errorMessage(e)
        this.history = []
      } finally {
        this.loading = false
      }
    },
    async start(taskOrInput: string | workApi.StartWorkInput) {
      const order = await workApi.startWork(taskOrInput)
      this.current = order
      // 开工后不要立刻 refresh 覆盖（后端列表可能有写入延迟），先直接用开工结果
      try {
        this.stats = await workApi.fetchWorkStats()
      } catch {
        // 统计失败不影响开工结果
      }
      return order
    },
    async finish(orderId: string) {
      const order = await workApi.finishWork(orderId)
      this.current = order
      return order
    },
    /** 暂停作业：作业单保留，停止计时与上报；刷新当前作业拿到 paused 状态 */
    async pause(orderId: string) {
      await workApi.pauseWork(orderId)
      await this.refresh()
      return this.current
    },
    /** 继续作业：恢复计时与上报，继续累加同一张作业单 */
    async resume(orderId: string) {
      await workApi.resumeWork(orderId)
      await this.refresh()
      return this.current
    },
    async settle(orderId: string) {
      const order = await workApi.confirmSettlement(orderId)
      this.current = order
      await this.refresh()
      return order
    },
    async sync(orderId: string) {
      const count = await workApi.syncPendingPoints(orderId)
      if (this.current) this.current.pendingPoints = 0
      return count
    }
  }
})
