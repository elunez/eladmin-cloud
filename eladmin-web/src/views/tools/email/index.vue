<template>
  <el-tabs v-model="activeName" style="padding: 8px 20px 16px;">
    <el-tab-pane label="发送邮件" name="first">
      <el-alert
        :type="mailStatus.configured ? 'success' : 'warning'"
        :title="mailStatus.configured
          ? `邮件服务已就绪（发件人：${mailStatus.from}）`
          : '邮件服务尚未配置，请联系管理员'"
        :closable="false"
        show-icon
        style="margin-bottom: 16px;"
      />
      <Send />
    </el-tab-pane>
    <el-tab-pane label="Nacos 配置说明" name="second">
      <div class="email-guide">
        <el-alert
          type="info"
          title="SMTP 配置已统一托管至 Nacos 配置中心"
          :closable="false"
          show-icon
          class="guide-alert"
        >
          <template #default>
            <span class="guide-alert-text">
              微服务版不再将 SMTP 账号与授权码存入业务数据库，请在 Nacos
              <code class="guide-code">eladmin-system.yml</code>
              中配置标准 <code class="guide-code">spring.mail.*</code> 参数，配置变更后实时生效。
            </span>
          </template>
        </el-alert>

        <div class="guide-section">
          <div class="guide-title">常见端口速查</div>
          <el-table :data="protocolRows" size="small" border class="guide-table">
            <el-table-column label="加密方式" width="130">
              <template #default="{ row }">
                <el-tag :type="row.tagType" size="small">{{ row.label }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="常用端口" width="100" align="center">
              <template #default="{ row }">
                <code class="guide-code">{{ row.port }}</code>
              </template>
            </el-table-column>
            <el-table-column prop="providers" label="常见服务商" min-width="240" />
            <el-table-column prop="remark" label="说明" min-width="230" />
          </el-table>
        </div>
      </div>
    </el-tab-pane>
  </el-tabs>
</template>

<script>
import Send from './send'
import { getStatus } from '@/api/tools/email'

export default {
  name: 'Email',
  components: { Send },
  data() {
    return {
      activeName: 'first',
      mailStatus: {
        configured: false,
        host: '',
        port: 465,
        from: ''
      },
      protocolRows: [
        {
          label: 'SSL（推荐）',
          tagType: 'success',
          port: '465',
          providers: 'QQ 邮箱、163 邮箱、阿里云企业邮、腾讯云企业邮',
          remark: '隐式 SSL/TLS 连接，国内主流邮箱首选'
        },
        {
          label: 'STARTTLS',
          tagType: 'primary',
          port: '587',
          providers: 'Gmail、Outlook / Microsoft 365、SendGrid、AWS SES',
          remark: '明文握手后强制升级 TLS 1.2 / 1.3'
        }
      ]
    }
  },
  created() {
    getStatus().then(res => {
      if (res) {
        this.mailStatus = res
      }
    }).catch(() => {})
  }
}
</script>

<style scoped>
.email-guide {
  max-width: 920px;
  padding: 8px 4px 16px;
}
.guide-alert {
  margin-bottom: 18px;
}
.guide-alert-text {
  font-size: 13px;
  line-height: 1.65;
  color: #334155;
}
.guide-section {
  margin-bottom: 18px;
}
.guide-title {
  position: relative;
  padding-left: 10px;
  margin-bottom: 10px;
  font-size: 14px;
  font-weight: 600;
  color: #1f2937;
  line-height: 20px;
}
.guide-title::before {
  content: '';
  position: absolute;
  left: 0;
  top: 3px;
  width: 3px;
  height: 14px;
  border-radius: 2px;
  background-color: #1677ff;
}
.guide-table {
  width: 100%;
}
.guide-code {
  display: inline-block;
  padding: 1px 6px;
  margin: 0 2px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
  color: #0f172a;
  background-color: #f1f5f9;
  border: 1px solid #e2e8f0;
  border-radius: 4px;
}
</style>
