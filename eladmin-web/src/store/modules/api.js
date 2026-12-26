import { defineStore } from 'pinia'

const rawBaseApi = import.meta.env.VUE_APP_BASE_API || import.meta.env.VITE_APP_BASE_API || '/'
// 适配 Nginx 单条 /api 反向代理
const baseUrl = rawBaseApi === '/' ? '' : rawBaseApi

export const useApiStore = defineStore('api', {
  state: () => ({
    // 富文本/公开图片上传（S3 公开桶）
    imagesUploadApi: baseUrl + '/api/storage/pictures',
    // 修改头像（通过 system 委派 storage 上传 S3）
    updateAvatarApi: baseUrl + '/api/system/users/updateAvatar',
    // S3 云存储文件上传
    s3UploadApi: baseUrl + '/api/storage',
    // Knife4j 网关聚合接口文档
    swaggerApi: baseUrl + '/doc.html',
    // 统一文件上传
    fileUploadApi: baseUrl + '/api/storage',
    // 基础接口前缀
    baseApi: baseUrl
  })
})
