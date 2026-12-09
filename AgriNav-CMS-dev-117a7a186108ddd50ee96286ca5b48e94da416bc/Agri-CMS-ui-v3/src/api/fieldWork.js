import { get, del } from '@/utils/request'

// 保留 request 返回的完整响应对象，不在 API 层解包 data。

// 查询 FieldWork 列表；与 /fieldWork/listUnique 的 WorkType 数据不同源。
export function listFieldWorks() {
  return get('/fieldWork/list')
}

// 按作物查询关联的作业项，cropId 是必填 URL query 参数。
export function listFieldWorkOptions(cropId) {
  return get('/fieldWork/getWork', { cropId })
}

/**
 * 暂不可安全调用：POST /fieldWork/updateWork。
 * FieldWorkServiceImpl.updateWork 在 isDeleted=false 时会把该作业项在 crop_work 的关联
 * 全部置为不可用（破坏性副作用），且 isDeleted 为 null 时会在 `!work.getIsDeleted()` 处空指针。
 * 后端修复前保持 fail-closed：不发送 HTTP 请求，避免其他入口误用。
 */
export async function updateFieldWork() {
  const error = new Error('POST /fieldWork/updateWork 暂不可调用：后端会停用该作业项的全部作物关联，等待后端修复')
  error.code = 'BACKEND_SIDE_EFFECT_PENDING'
  throw error
}

// 删除作业项，workId 按后端 @RequestParam 契约放在 URL query 中。
export function deleteFieldWork(workId) {
  return del('/fieldWork/deleteWork', { workId })
}
