/**
 * S3 协议对象存储接口模块（eladmin-storage）
 */
import request from '@/utils/request'

/** 获取临时预签名下载链接 */
export function download(id) {
  return request({
    url: 'api/storage/presign/' + id,
    method: 'get'
  })
}

/** 批量删除记录 */
export function del(ids) {
  return request({
    url: 'api/storage',
    method: 'delete',
    data: ids
  })
}

/** 修改文件名称 */
export function edit(data) {
  return request({
    url: 'api/storage',
    method: 'put',
    data
  })
}

export default { edit, del, download }
