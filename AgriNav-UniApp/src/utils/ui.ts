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

/** 开工前确认实际幅宽，返回厘米；取消或输入无效时返回 null */
export async function askWorkWidth(defaultValue = 200): Promise<number | null> {
  const input = await showDialog({
    title: '确认作业幅宽（厘米）',
    editable: true,
    inputType: 'number',
    defaultValue: String(defaultValue),
    placeholder: '请输入幅宽，如 200',
    confirmText: '确认开工'
  })
  if (typeof input !== 'string' || !input) return null
  const width = Number(input)
  if (!Number.isInteger(width) || width < 1 || width > 10000) {
    toast('幅宽须为 1 至 10000 厘米的整数')
    return null
  }
  return width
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
