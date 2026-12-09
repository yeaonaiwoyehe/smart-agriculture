import { defineStore } from 'pinia'
import type { Task } from '@/types'
import * as taskApi from '@/api/task'
import type { TaskFilter } from '@/api/task'
import { errorMessage } from '@/utils/ui'
import { useWorkStore } from './work'

interface TaskState {
  list: Task[]
  filter: TaskFilter
  loading: boolean
  error: string
  counts: taskApi.TaskCounts
  loadedOnce: boolean
}

export const useTaskStore = defineStore('task', {
  state: (): TaskState => ({
    list: [],
    filter: 'all',
    loading: false,
    error: '',
    counts: { pending: 0, claimed: 0, working: 0, done: 0, timeout: 0 },
    loadedOnce: false
  }),
  getters: {
    claimedTasks: (state) => state.list.filter((t) => t.status === 'claimed'),
    activeTask: (state) =>
      state.list.find((t) => t.status === 'working') ||
      state.list.find((t) => t.status === 'claimed')
  },
  actions: {
    /** 根据当前进行中的作业修正任务状态：claimed + 对应 taskId + workOrder.status===1 → working */
    _applyWorkStatus(tasks: Task[]): Task[] {
      const workStore = useWorkStore()
      const cur = workStore.current
      if (!cur || cur.status !== 1) return tasks
      return tasks.map((t) => {
        if (t.id === cur.taskId && t.status === 'claimed') {
          return { ...t, status: 'working' }
        }
        return t
      })
    },
    async fetchList(filter?: TaskFilter) {
      if (filter) this.filter = filter
      this.loading = true
      this.error = ''
      try {
        let raw = await taskApi.fetchTaskList(this.filter)
        raw = this._applyWorkStatus(raw)
        this.list = raw
        this.loadedOnce = true
      } catch (e) {
        this.error = errorMessage(e)
        this.list = []
      } finally {
        this.loading = false
      }
    },
    async fetchCounts() {
      try {
        const raw = await taskApi.fetchTaskCounts()
        const workStore = useWorkStore()
        const cur = workStore.current
        if (cur && cur.status === 1) {
          // 如果有 claimed 的任务正在作业，把计数从 claimed 转到 working
          const adjusted = { ...raw }
          if (adjusted.claimed > 0) adjusted.claimed -= 1
          adjusted.working += 1
          this.counts = adjusted
        } else {
          this.counts = raw
        }
      } catch (e) {
        // 真实模式暂不支持，保持默认
      }
    },
    async claim(id: string) {
      return taskApi.claimTask(id)
    },
    async detail(id: string) {
      return taskApi.fetchTaskDetail(id)
    }
  }
})
