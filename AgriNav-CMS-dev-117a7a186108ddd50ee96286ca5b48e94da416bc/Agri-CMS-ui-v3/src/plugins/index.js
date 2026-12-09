import auth from './auth'

export default {
  install(app) {
    // 认证对象
    app.config.globalProperties.$auth = auth
  }
}
