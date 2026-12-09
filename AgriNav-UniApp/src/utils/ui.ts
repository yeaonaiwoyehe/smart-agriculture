import { showDialog } from './dialog'

export function toast(title: string, icon: 'none' | 'success' | 'error' = 'none'): void {
  uni.showToast({ title, icon, duration: 2000 })
}

export function showLoading(title = '加载中'): void {
  uni.showLoading({ title, mask: true })
}

export function hideLoading(): void {
  uni.hideLoading()
}

export interface ConfirmOptions {
  title?: string
  content: string
  confirmText?: string
  cancelText?: string
  danger?: boolean
}

/** 写操作二次确认（主题化弹窗，页面需挂载 <SfDialog />） */
export function confirmAction(opt: ConfirmOptions): Promise<boolean> {
  return showDialog({
    title: opt.title || '请确认',
    content: opt.content,
    confirmText: opt.confirmText || '确认',
    cancelText: opt.cancelText || '取消',
    danger: opt.danger
  }).then((v) => v === true)
}

/** 开工参数，取消时不创建作业单。 */
export async function askWorkStartOptions(defaultWidth = 200): Promise<{
  widthCm: number
  reportedAreaMu?: number
} | null> {
  const input = await showDialog({
    title: '确认作业幅宽（厘米）',
    editable: true,
    inputType: 'number',
    defaultValue: String(defaultWidth),
    placeholder: '请输入幅宽，如 200',
    confirmText: '下一步'
  })
  if (typeof input !== 'string' || !input) return null
  const width = Number(input)
  if (!Number.isInteger(width) || width < 1 || width > 10000) {
    toast('幅宽须为 1 至 10000 厘米的整数')
    return null
  }
  const area = await showDialog({
    title: '上报作业面积（亩）',
    content: '填写本次作业的上报面积，供完工后与 GPS 实际面积比较。留空也可以开工。',
    editable: true,
    inputType: 'digit',
    placeholder: '选填，例如 12.50',
    confirmText: '确认开工'
  })
  if (typeof area !== 'string') return null
  if (!area) return { widthCm: width }
  if (!/^\d{1,10}(?:\.\d{1,2})?$/.test(area) || Number(area) <= 0) {
    toast('请输入大于 0 的亩数，最多两位小数')
    return null
  }
  return { widthCm: width, reportedAreaMu: Number(area) }
}

export function errorMessage(err: unknown, fallback = '操作失败，请稍后重试'): string {
  if (err instanceof Error && err.message) return err.message
  if (typeof err === 'string' && err) return err
  return fallback
}

export function navigate(url: string): void {
  uni.navigateTo({ url })
}

export function back(): void {
  uni.navigateBack({ delta: 1 })
}
