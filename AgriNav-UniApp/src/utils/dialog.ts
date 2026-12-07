import { reactive } from 'vue'

export interface DialogOptions {
  title?: string
  content?: string
  confirmText?: string
  cancelText?: string
  /** 是否显示取消按钮，默认 true */
  showCancel?: boolean
  /** 确认按钮红色警示样式 */
  danger?: boolean
  /** 显示输入框 */
  editable?: boolean
  inputType?: 'text' | 'number' | 'digit'
  defaultValue?: string
  placeholder?: string
}

/** 非输入弹窗：true=确认 false=取消；输入弹窗：确认返回文本，取消返回 null */
export type DialogResult = boolean | string | null

interface DialogState extends Required<Omit<DialogOptions, 'content'>> {
  open: boolean
  content: string
  inputValue: string
}

const state = reactive<DialogState>({
  open: false,
  title: '',
  content: '',
  confirmText: '确认',
  cancelText: '取消',
  showCancel: true,
  danger: false,
  editable: false,
  inputType: 'text',
  defaultValue: '',
  placeholder: '',
  inputValue: ''
})

let resolver: ((v: DialogResult) => void) | null = null

export function dialogState(): DialogState {
  return state
}

/** 打开主题化弹窗；需页面模板中挂载 <SfDialog /> */
export function showDialog(opt: DialogOptions): Promise<DialogResult> {
  if (resolver) {
    resolver(null)
    resolver = null
  }
  state.open = true
  state.title = opt.title || '提示'
  state.content = opt.content || ''
  state.confirmText = opt.confirmText || '确认'
  state.cancelText = opt.cancelText || '取消'
  state.showCancel = opt.showCancel !== false
  state.danger = !!opt.danger
  state.editable = !!opt.editable
  state.inputType = opt.inputType || 'text'
  state.defaultValue = opt.defaultValue || ''
  state.placeholder = opt.placeholder || ''
  state.inputValue = opt.defaultValue || ''
  return new Promise<DialogResult>((resolve) => {
    resolver = resolve
  })
}

/** 由 SfDialog 组件调用，结束弹窗并回传结果 */
export function settleDialog(result: DialogResult): void {
  if (!resolver) {
    state.open = false
    return
  }
  const r = resolver
  resolver = null
  state.open = false
  r(result)
}
