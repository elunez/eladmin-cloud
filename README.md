# ELADMIN Cloud

[English](README.en.md) | 简体中文 · [后端开发](eladmin-cloud/README.md) · [前端开发](eladmin-web/README.md)

ELADMIN Cloud 是一套基于 Spring Cloud 和 Vue 3 的微服务后台管理脚手架，提供用户与权限管理、系统监控、文件存储、定时任务和代码生成等功能。

网关、认证服务和系统服务提供基础管理功能。文件存储、定时任务和代码生成服务可按需启动。

## 技术栈

| 模块 | 技术 |
| --- | --- |
| 后端 | JDK 17、Spring Boot 4.1.4、MyBatis-Plus 3.5.19、Jackson 3 |
| 微服务 | Spring Cloud 2025.1.2、Spring Cloud Alibaba 2025.1.0.0、Nacos |
| 网关与服务调用 | Spring Cloud Gateway WebFlux、LoadBalancer、Spring 7 `@HttpExchange` 与 `RestClient` |
| 数据与存储 | MySQL 8、Redis、S3 / MinIO |
| 前端 | Vue 3、Vite、Element Plus、Pinia |
| 接口文档 | Knife4j 5.0.0 |

## 目录结构

```text
eladmin-cloud/
├── eladmin-cloud/    # 后端 Maven 多模块工程
├── eladmin-web/      # 前端管理系统
├── docker/           # Docker Compose 和 Nginx 配置示例
└── sql/              # 数据库初始化脚本、升级脚本和 Nacos 配置模板
```

## 快速启动

本地开发需要 JDK 17、Maven、Node.js 20+ 和 npm 10+。以下命令均从仓库根目录执行。

### 1. 启动基础服务

使用 Docker Compose 启动 MySQL、Redis、Nacos 和 MinIO。

```bash
docker compose -f docker/docker-compose.yml up -d
```

使用空数据卷首次启动时，MySQL 会自动初始化业务表和 Quartz 表。自行部署 MySQL 时，执行 [eladmin-cloud.sql](sql/eladmin-cloud.sql) 创建并初始化新库。如需启用 Quartz 集群调度，再执行 [quartz.sql](sql/quartz.sql)。

> **已有数据库请勿重复执行初始化脚本**，脚本会删除并重建相关表。升级前请备份数据，并按需执行 [增量脚本](sql/upgrade/)。

### 2. 导入 Nacos 配置

打开 [Nacos 控制台](http://localhost:8848/nacos/)，在默认命名空间 `public` 下导入[配置压缩包](sql/nacos/eladmin-cloud-nacos-import.zip)。也可以根据 [sql/nacos/](sql/nacos/) 中的模板逐项创建配置，分组统一使用 `DEFAULT_GROUP`，Data ID 与文件名一致。

| 配置文件 | 主要内容 |
| --- | --- |
| `eladmin-common.yml` | Redis、JWT、内部鉴权、服务调用超时、监控脱敏 |
| `eladmin-datasource.yml` | MySQL、Druid、MyBatis-Plus |
| `eladmin-auth.yml` | 登录风控、图形验证码、RSA 私钥 |
| `eladmin-system.yml` | 邮件服务、验证码有效期、RSA 私钥 |
| `eladmin-storage.yml` | S3 / MinIO 连接和存储桶配置 |

后端默认连接 `127.0.0.1:8848`。使用其他地址时设置 `NACOS_SERVER_ADDR`。如果 Nacos 已开启鉴权，还需设置 `NACOS_USERNAME` 和 `NACOS_PASSWORD`。

### 3. 启动后端

将 [eladmin-cloud/pom.xml](eladmin-cloud/pom.xml) 作为 Maven 工程导入 IDE，依次运行 `EladminSystemApplication`、`EladminAuthApplication` 和 `EladminGatewayApplication`。启动完成后，可访问 [Knife4j 接口文档](http://localhost:8000/doc.html)。

### 4. 启动前端

```bash
cd eladmin-web
npm install
npm run dev
```

打开 [管理后台](http://localhost:8013/)，使用初始账号 `admin` 和密码 `123456` 登录。正式部署前请修改默认密码。

## 服务与路由

| 服务 | 默认端口 | 网关路径 | 主要功能 |
| --- | ---: | --- | --- |
| `eladmin-gateway` | 8000 | `/api/**` | 路由转发、跨域处理、JWT 校验、会话续期、接口文档聚合 |
| `eladmin-auth` | 8010 | `/api/auth/**` | 登录、登出、验证码、登录风控、JWT 签发、WebSocket 票据 |
| `eladmin-system` | 8020 | `/api/system/**` | 组织与权限、字典、参数、公告、日志、在线用户、监控、邮件和 WebSocket |
| `eladmin-storage` | 8030 | `/api/storage/**` | 公开与私有存储桶、文件与头像上传、流式下载、预签名下载 |
| `eladmin-quartz` | 8040 | `/api/quartz/**` | 定时任务、JDBC 集群调度、跨服务回调 |
| `eladmin-gen` | 8050 | `/api/gen/**` | 代码生成、在线预览、ZIP 下载 |

Nginx 和 Vite 只需将 `/api/` 转发到网关，并支持 WebSocket 升级。网关移除路径中的 `/api` 前缀，例如 `/api/auth/login` 会转发到认证服务的 `/auth/login`。

用户名仅包含可见 ASCII 字符时，网关通过 `X-Username` 传递。含中文、空格等字符的用户名经 Base64URL 编码后，通过 `X-Username-Encoded` 传递。

### 服务间调用

节点监控使用 `/internal/monitor/node`，其他内部接口使用 `/{service}/internal/**`。网关禁止外部访问这些路径，服务端通过 `@InnerAuth` 校验 `X-Internal-Token`。

内部 HTTP 调用的连接超时和读取超时分别由 `eladmin.services.connect-timeout-ms` 和 `eladmin.services.read-timeout-ms` 配置，默认值为 3000 毫秒和 15000 毫秒。

## 部署与维护

### 环境与密钥

- 默认的 `dev` 配置仅供本地开发。生产环境设置 `SPRING_PROFILES_ACTIVE=prod`，启用 Quartz 集群时使用 `prod,quartz`。
- 所有服务使用相同的 `JWT_BASE64_SECRET` 和 `INTERNAL_AUTH_SECRET`。前者使用至少 64 个随机字节的单行 Base64 编码，后者使用至少 32 个字符的高熵随机字符串。更换 JWT 密钥会使已签发的令牌失效。
- 仅认证服务和系统服务需要 `RSA_PRIVATE_KEY`。前端构建时通过 `VUE_APP_RSA_PUBLIC_KEY` 配置配套公钥。密钥使用单行 Base64 格式，私钥仅保存在服务端。
- 升级时按环境合并 Nacos 配置，保留实际的数据库、Redis、邮件和对象存储参数，移除共享配置中的 `rsa.private_key` 和开发密钥。

### 网关与会话

- 生产环境统一通过网关访问后端。仅在本地调试时开启 `eladmin.security.allow-direct-token`，允许使用 Bearer Token 直连下游服务。
- 使用 Nginx 时，参考 [Nginx 配置示例](docker/nginx/eladmin-cloud.conf) 覆盖客户端来源头，仅对可信代理开放网关端口。网关设置 `GATEWAY_TRUST_FORWARD_HEADERS=true`。直接访问网关时保持默认关闭状态。
- `GATEWAY_TRUSTED_PROXIES` 填写可信代理的出口 IP，多个地址用逗号分隔。Nginx 与网关同机部署且通过本机回环地址转发时，填写 `127.0.0.1`。
- 系统服务读取密码前获取账号授权版本，认证服务写入会话时通过 Redis Lua 脚本校验版本。网关、认证服务和系统服务须使用同一 Redis 库。脚本同时操作会话、用户索引等多个键，适用于单机和 Sentinel 模式，不支持跨槽的 Redis Cluster。
- 会话键默认为 `online_session:online_token:{sessionId}`，其中 `online_token:` 由 `jwt.online-key` 配置。Cloud 与单体版请使用不同的 Redis 库，避免会话互相影响。
- 本次升级移除了会话键中的版本号。请暂停入口流量，先更新全部系统服务实例，再更新认证服务和其他下游服务，最后更新网关并恢复流量。用户需重新登录，旧会话会自然过期，无须清空 Redis。
- 改密或批量重置返回 HTTP 503 且提示“密码已更新”时，数据库已提交，部分缓存或会话可能仍然有效。Redis 恢复后，按日志中的用户 ID 核实缓存和会话是否已清理。若未收到批量重置生成的密码，请重新执行重置。

### 定时任务与代码生成

- 本地调试 Quartz 集群时，为调度服务设置 `SPRING_PROFILES_ACTIVE=dev,quartz`。
- 已有 Quartz 库需要统一表名大小写时，先停止调度节点并备份数据库，再执行 [Quartz 升级脚本](sql/upgrade/20261225_统一Quartz集群表名大小写.sql)，确认表名与 `tablePrefix` 的 `QRTZ_` 前缀一致后再启动。
- 验证跨服务调度时，在任务管理中填写 Bean 名称 `remoteServiceTask`、方法名 `pingSystem`，参数留空。新增回调需在 `QuartzTasksConfig` 注册，任务参数不能指定任意服务地址。
- 代码生成器默认使用目标模块 `eladmin-modules/eladmin-system` 和基础包名 `vip.eladmin.system`。生成器去掉模块名中的 `eladmin-` 前缀后生成接口路径，例如 `eladmin-system` 对应 `/api/system/`。新增业务模块时，请同步配置网关路由、组件扫描和 Mapper 扫描。

## 开源许可

ELADMIN Cloud 采用 [Apache License 2.0](LICENSE) 开源。
