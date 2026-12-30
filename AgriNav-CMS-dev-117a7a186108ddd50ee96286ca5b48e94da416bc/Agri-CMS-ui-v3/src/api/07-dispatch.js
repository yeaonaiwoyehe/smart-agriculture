/**
 * 07-作业调度（10 个真实接口）
 * 依据后端 DispatchController.java（Agri-CMS-admin/.../web/controller/dispatch/DispatchController.java）
 * 逐条核对，类级 @RequestMapping("/dispatch") 下共 10 个端点（括号内为实际鉴权方式）：
 *
 *   POST   /dispatch                 单选派单（@PreAuthorize hasAnyRoles admin,company_admin,team_leader）
 *   POST   /dispatch/batch           批量派单（同上三角色）
 *   GET    /dispatch/list            列表查询（无 @PreAuthorize，登录态即可；读触发写，见下）
 *   GET    /dispatch/{id}            派单详情（无 @PreAuthorize，Service 直取，无所有权与数据范围校验）
 *   PUT    /dispatch/{id}/accept     接单（无 @PreAuthorize，Service 校验状态为待接单且为 assigneeId 本人）
 *   PUT    /dispatch/{id}/complete   完成（无 @PreAuthorize，Service 校验状态为进行中且为 assigneeId 本人）
 *   PUT    /dispatch/{id}/cancel     取消（@PreAuthorize 同上三角色；已完成/已取消不可再取消）
 *   POST   /dispatch/timeout         刷新超时（无 @PreAuthorize，任意登录用户可调用；前端仅向 admin 展示入口）
 *   GET    /dispatch/stats           全局统计（无 @PreAuthorize，全表口径不按数据范围过滤；读触发写）
 *   GET    /dispatch/suggestion      调度建议（@PreAuthorize 同上三角色；内部同样先刷新超时）
 *
 * 注意：
 *   - 不是 11 个端点，也不存在 /dispatch/my、/dispatch/export 等路径；
 *   - GET /dispatch/list、/dispatch/stats、/dispatch/suggestion 都会先执行 Service.markTimeout()，
 *     属“读触发写”，前端不做轮询，仅在切页签与写操作后按需加载；
 *   - /dispatch/list 的 Controller 虽调用 startPage()，但 Service.selectList() 先执行的
 *     markTimeout() 内部查询会消费掉 PageHelper 分页参数，实际返回全量行、total 为全量行数，
 *     前端不得把返回行数当作分页结果；
 *   - 所有写操作仍需后端鉴权，前端按钮显隐不构成权限保障；
 *   - 雪花 ID 一律按字符串处理，禁止 Number 化。
 */
import { get, post, put } from '@/utils/request'

export const postDispatch = (...args) => post('/dispatch', ...args)
export const getDispatchById = (id, ...rest) => get(`/dispatch/${encodeURIComponent(id)}`, ...rest)
export const putDispatchAcceptById = (id, ...rest) => put(`/dispatch/${encodeURIComponent(id)}/accept`, ...rest)
export const putDispatchCancelById = (id, ...rest) => put(`/dispatch/${encodeURIComponent(id)}/cancel`, ...rest)
export const putDispatchCompleteById = (id, ...rest) => put(`/dispatch/${encodeURIComponent(id)}/complete`, ...rest)
export const postDispatchBatch = (...args) => post('/dispatch/batch', ...args)
export const getDispatchList = (...args) => get('/dispatch/list', ...args)
export const getDispatchStats = (...args) => get('/dispatch/stats', ...args)
export const postDispatchTimeout = (...args) => post('/dispatch/timeout', ...args)
  export const getDispatchSuggestion = (...args) => get('/dispatch/suggestion', ...args)
  export const getDispatchMachineOptions = (...args) => get('/dispatch/machine-options', ...args)

export const dispatchApi = {
  postDispatch,
  getDispatchById,
  putDispatchAcceptById,
  putDispatchCancelById,
  putDispatchCompleteById,
  postDispatchBatch,
  getDispatchList,
  getDispatchStats,
  postDispatchTimeout,
    getDispatchSuggestion,
    getDispatchMachineOptions,
  }
export default dispatchApi
