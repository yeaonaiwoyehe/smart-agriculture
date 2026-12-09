import type { AjaxResult, LoginResult, UserProfile } from '@/types'
import { isMockEnabled } from '@/config'
import request from './request'
import * as mockAuth from '@/mock/auth'

export interface CaptchaResult {
  mockCode?: string
  expireIn: number
}

/** 发送短信验证码：GET /captcha?phoneNumber= */
export async function sendCaptcha(phoneNumber: string): Promise<CaptchaResult> {
  if (isMockEnabled()) {
    const res = await mockAuth.sendCaptcha(phoneNumber)
    return { mockCode: res.mockCode, expireIn: res.expireIn }
  }
  const res = await request<AjaxResult>({
    url: '/captcha',
    method: 'GET',
    query: { phoneNumber },
    auth: false
  })
  const mockCode = (res.mockCode || (res.data as any)?.mockCode) as string | undefined
  return { mockCode, expireIn: 180 }
}

/**
 * 手机号登录（登录即注册）。
 * 后端使用 @RequestParam，必须用 query / 表单，不能 JSON。
 */
export async function login(phoneNumber: string, captcha?: string): Promise<LoginResult> {
  if (isMockEnabled()) {
    return mockAuth.login(phoneNumber, captcha)
  }
  const res = await request<AjaxResult & LoginResult>({
    url: '/login',
    method: 'POST',
    query: captcha ? { phoneNumber, captcha } : { phoneNumber },
    auth: false
  })
  if (!res.token) {
    throw new Error(res.msg || '登录失败：后端未返回 token')
  }
  return { token: res.token, rsa_public_key: res.rsa_public_key }
}

export interface ImageCaptcha {
  uuid: string
  /** base64 图片，不含 data:image 前缀 */
  img: string
}

/** 获取登录图形验证码：GET /captchaImage（匿名访问，返回 uuid 与 base64 图） */
export async function fetchImageCaptcha(): Promise<ImageCaptcha> {
  const res = await request<AjaxResult & Record<string, any>>({
    url: '/captchaImage',
    method: 'GET',
    auth: false
  })
  const uuid = (res.uuid || res.data?.uuid) as string
  const img = (res.img || res.data?.img) as string
  if (!uuid || !img) throw new Error('图形验证码获取失败')
  return { uuid, img }
}

/**
 * 手机号+密码+图形验证码登录：POST /loginByPassword。
 * 后端使用 @RequestParam，必须用 query / 表单，不能 JSON。
 */
export async function loginByPassword(
  phoneNumber: string,
  password: string,
  code: string,
  uuid: string
): Promise<LoginResult> {
  const res = await request<AjaxResult & LoginResult>({
    url: '/loginByPassword',
    method: 'POST',
    query: { phoneNumber, password, code, uuid },
    auth: false
  })
  if (!res.token) {
    throw new Error(res.msg || '登录失败：请检查账号、密码或验证码')
  }
  return { token: res.token, rsa_public_key: res.rsa_public_key }
}

/**
 * 注册农机手账号：POST /register（若依标准注册）。
 * username=手机号，后端校验：用户名 2-20 位、密码 5-20 位、图形验证码。
 * 注册成功不返回 token，需要用户再手动登录。
 */
export async function registerByCaptcha(
  phoneNumber: string,
  password: string,
  code: string,
  uuid: string
): Promise<void> {
  if (isMockEnabled()) return
  await request<AjaxResult>({
    url: '/register',
    method: 'POST',
    data: { username: phoneNumber, password, code, uuid },
    auth: false
  })
}

/** 用户信息：GET /getInfo */
export async function getInfo(): Promise<UserProfile> {
  if (isMockEnabled()) {
    return mockAuth.getInfo()
  }
  const res = await request<AjaxResult>({ url: '/getInfo', method: 'GET' })
  const user = (res.user || res.data?.user || res.data) as any
  if (!user) throw new Error(res.msg || '获取用户信息失败')
  return {
    userId: user.userId,
    userName: user.userName,
    nickName: user.nickName || user.userName || '机手',
    phoneNumber: user.phonenumber || user.phoneNumber || '',
    avatar: user.avatar,
    deptName: user.dept?.deptName || user.deptName,
    roles: res.roles || user.roles || [],
    permissions: res.permissions || user.permissions || []
  }
}

export async function updateProfile(patch: Partial<UserProfile>): Promise<UserProfile> {
  if (isMockEnabled()) {
    return mockAuth.updateProfile(patch)
  }
  // 只提交本次要改的字段，未传的字段不发给后端，避免误清空手机号/邮箱
  const data: Record<string, any> = {}
  if (patch.nickName !== undefined) data.nickName = patch.nickName
  if (patch.phoneNumber) data.phonenumber = patch.phoneNumber
  if ((patch as any).email) data.email = (patch as any).email
  await request<AjaxResult>({
    url: '/system/user/profile',
    method: 'PUT',
    data
  })
  return getInfo()
}

export async function logout(): Promise<void> {
  if (isMockEnabled()) {
    await mockAuth.logout()
  }
}

/** 换绑手机号：PUT /system/user/profile/phoneNumber（图形验证码校验） */
export async function changePhone(phoneNumber: string, code: string, uuid: string): Promise<void> {
  if (isMockEnabled()) {
    const res = await mockAuth.updateProfile({ phoneNumber, userName: phoneNumber })
    if (!res) throw new Error('换绑失败')
    return
  }
  await request<AjaxResult>({
    url: '/system/user/profile/phoneNumber',
    method: 'PUT',
    query: { phoneNumber, code, uuid }
  })
}

/** 更新所属作业队：PUT /system/user/profile/dept */
export async function updateProfileDept(deptId: number): Promise<void> {
  await request<AjaxResult>({
    url: '/system/user/profile/dept',
    method: 'PUT',
    data: { deptId }
  })
}

export interface TeamOption {
  deptId: number
  deptName: string
}

/** 可选作业队（公司下启用的片区）：GET /system/user/profile/teams */
export async function fetchTeams(): Promise<TeamOption[]> {
  const res = await request<AjaxResult>({
    url: '/system/user/profile/teams',
    method: 'GET'
  })
  return (res.data as TeamOption[]) || []
}

/** 修改密码：PUT /system/user/profile/updatePwd */
export async function changePassword(oldPassword: string, newPassword: string): Promise<void> {
  if (isMockEnabled()) {
    await mockAuth.logout()
    return
  }
  await request<AjaxResult>({
    url: '/system/user/profile/updatePwd',
    method: 'PUT',
    query: { oldPassword, newPassword }
  })
}
