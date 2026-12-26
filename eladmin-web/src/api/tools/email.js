/**
 * 系统邮件状态查询与发信接口模块（SMTP 参数托管于 Nacos）
 */
import request from '@/utils/request'

/** 查询 Nacos 邮件配置状态 */
export function getStatus() {
  return request({
    url: 'api/system/email/status',
    method: 'get'
  })
}

/** 发送 HTML 邮件 */
export function send(data) {
  return request({
    url: 'api/system/email',
    data,
    method: 'post'
  })
}
