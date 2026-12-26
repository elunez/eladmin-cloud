# ELADMIN Cloud

基于 `eladmin-mp`（`develop` 分支，JDK 17 + Spring Boot 4.1.4 + Jackson 3 + MyBatis-Plus 3.5.19）演进的微服务后台管理脚手架，集成 Spring Cloud `2025.1.2`（Gateway WebFlux + LoadBalancer）、Spring Cloud Alibaba `2025.1.0.0`（Nacos）、Spring 7 原生 `@HttpExchange + RestClient`、纯 S3/MinIO 对象存储与 Knife4j `5.0.0` 聚合文档。

## 目录结构

```text
eladmin-cloud/
├── eladmin-cloud/          # 后端 Maven 根工程（BOM + common + api + gateway + auth + modules）
├── eladmin-web/            # Vue 3 + Vite + Element Plus 前端
├── docker/                 # docker-compose.yml（MySQL / Redis / Nacos / MinIO）与 Nginx 示例
└── sql/                    # eladmin-cloud.sql、quartz.sql 与 Nacos 配置模板
```

## 服务端口与路由规范

Nginx / Vite 开发代理仅需代理单条 `/api/` 规则（含 WebSocket Upgrade），网关匹配 `/api/{service}/**` 后自动 `StripPrefix=1` 转发至对应微服务：

| 服务名 | 默认端口 | 网关对外前缀 | 下游 Controller 前缀 | 职责 |
| :--- | :---: | :--- | :--- | :--- |
| `eladmin-gateway` | `8000` | `/api/**` | — | 统一路由、CORS、JWT/在线会话校验与透传、内部路径屏蔽、Knife4j 聚合 |
| `eladmin-auth` | `8010` | `/api/auth/**` | `/auth/**` | 登录授权、验证码、JWT 签发续期、登出、登录风控、WS 票据（无数据库） |
| `eladmin-system` | `8020` | `/api/system/**` | `/system/**` | 组织权限、字典、参数、公告、日志、在线用户、监控、Redis Pub/Sub WebSocket、Nacos 邮件 |
| `eladmin-storage` | `8030` | `/api/storage/**` | `/storage/**` | 纯 S3 / MinIO 对象存储（公开/私有双桶、头像与图片上传、流式与预签名下载） |
| `eladmin-quartz` | `8040` | `/api/quartz/**` | `/quartz/**` | 分布式定时任务（支持 `dev,quartz` JDBC 集群与跨服务内部回调） |
| `eladmin-gen` | `8050` | `/api/gen/**` | `/gen/**` | 代码生成（预览与 ZIP 下载，模板默认生成微服务路由规范） |

节点监控使用通用的 `/internal/monitor/node`，其余内部服务间调用使用 `/{service}/internal/**`，网关屏蔽外部访问，服务侧通过 `@InnerAuth` 常量时间校验 `X-Internal-Token` 共享密钥头。

## 快速启动

1. **启动基础设施**（或连接已有 MySQL 8 / Redis / Nacos / MinIO）：
   ```bash
   cd docker && docker compose up -d
   ```
   若使用已有 MySQL，直接导入 `sql/eladmin-cloud.sql`（自动创建并初始化 `eladmin-cloud` 库）及可选的 `sql/quartz.sql`。

2. **导入 Nacos 配置**（必做，Redis / MySQL / JWT / 邮件 / S3 均统一托管于 Nacos）：
   在 Nacos 控制台默认命名空间 `public`、分组 `DEFAULT_GROUP` 下导入 `sql/nacos/` 中的 5 份 YAML 配置：
   - `eladmin-common.yml`（共享 Redis、JWT、内部鉴权、服务调用超时与监控脱敏）
   - `eladmin-datasource.yml`（共享 MySQL / Druid 与 MyBatis-Plus，供 `system`/`storage`/`quartz`/`gen` 加载）
   - `eladmin-auth.yml`（登录风控、图形验证码与 RSA 私钥配置）
   - `eladmin-system.yml`（邮件 SMTP、验证码有效期与 RSA 私钥）
   - `eladmin-storage.yml`（S3 / MinIO 对象存储配置）

   也可以直接导入同目录的 `eladmin-cloud-nacos-import.zip`。升级时按环境合并配置，保留实际数据库、Redis、邮件和对象存储参数，移除共享配置中的 `rsa.private_key` 和开发密钥。

   若 Nacos 开启了服务端鉴权（如 Nacos 3.3+ 默认开启），启动微服务时需配置环境变量 `NACOS_USERNAME` 与 `NACOS_PASSWORD`（或在本地开发环境将 Nacos 的 `nacos.core.auth.enabled` 设为 `false`）。

3. **启动后端服务**：
   - 最小核心集：`eladmin-gateway` + `eladmin-auth` + `eladmin-system`
   - 按需启动：`eladmin-storage`（文件与头像上传）、`eladmin-quartz`、`eladmin-gen`
   - 聚合接口文档：`http://localhost:8000/doc.html`

4. **启动前端**：
   ```bash
   cd eladmin-web
   npm install
   npm run dev
   ```
   默认登录账号：`admin` / `123456`。

## 部署与升级

- 默认 `dev` 配置仅供本机开发。正式部署显式设置 `SPRING_PROFILES_ACTIVE=prod`，Quartz 集群使用 `prod,quartz`。新模板默认关闭 Bearer Token 直连下游，仅本地调试时可开启 `eladmin.security.allow-direct-token`。
- 全部服务使用相同的 `JWT_BASE64_SECRET` 和 `INTERNAL_AUTH_SECRET`。前者为至少 64 个随机字节的单行 Base64，后者为至少 32 个字符的高熵随机字符串。仅 Auth 与 System 需要 `RSA_PRIVATE_KEY`，前端构建时设置匹配的 `VUE_APP_RSA_PUBLIC_KEY`。沿用现有单行 Base64 格式，私钥不要写入前端。切换 JWT 密钥会使旧令牌失效。
- Nginx 与 Gateway 同机时，按 `docker/nginx/eladmin-cloud.conf` 覆盖来源头，网关设置 `GATEWAY_TRUST_FORWARD_HEADERS=true` 和 `GATEWAY_TRUSTED_PROXIES=127.0.0.1`。跨机时填写真实代理出口 IP，多个地址以逗号分隔。仅对可信代理开放网关端口。直接访问网关时保留默认关闭状态。
- 先升级下游，再升级网关。普通 ASCII 用户名沿用 `X-Username`，其他用户名使用 `X-Username-Encoded`。单点登录保留现有在线会话键，增加按用户 ID 管理的 `online_index:` 索引。新旧 Auth 实例请勿混跑。原子会话写入适用于本项目的单机和 Sentinel Redis，多键脚本不适用于跨槽的 Redis Cluster。
- 本次登录会话修复先升级全部 System，再升级 Auth。System 在读取密码前获取账号授权版本，Auth 在写入会话的 Lua 脚本中核对版本。二者须使用同一 Redis 库。无需修改数据库或清空既有会话。
- 自助改密或批量重置返回 HTTP 503 且提示“密码已更新”时，数据库已提交，部分缓存或会话可能仍然有效。请检查日志中对应的用户 ID，待 Redis 恢复后核实缓存清理和账号下线情况。若未收到批量重置生成的密码，需重新执行重置。
- 内部 HTTP 调用的连接和读取超时由 `eladmin.services.connect-timeout-ms` 和 `eladmin.services.read-timeout-ms` 指定，默认 3000 和 15000 毫秒。
- 新库使用 `sql/quartz.sql`。已有 Quartz 库先停止调度节点，备份后在目标库执行 `sql/upgrade/20261225_统一Quartz集群表名大小写.sql`，确认表名与 `QRTZ_` 前缀一致后再启动。初始化脚本包含删表语句，不可用于升级。
- 验证跨服务定时任务时，在任务管理中使用 Bean 名称 `remoteServiceTask`、方法 `pingSystem`，参数留空。此任务只调用固定的 System 内部端点。新增回调需在 `QuartzTasksConfig` 注册，任务参数不能指定任意服务地址。
- 生成器默认使用 `eladmin-modules/eladmin-system` 和 `vip.eladmin.system`，生成接口走 `/api/system/`。添加自定义业务模块时，确保模块名最后一级去掉 `eladmin-` 后与路由前缀一致，并配置对应网关路由、组件和 Mapper 扫描范围。
