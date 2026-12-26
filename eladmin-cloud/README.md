# ELADMIN Cloud 后端

[English](README.en.md) | 简体中文 · [项目首页](../README.md) · [前端开发](../eladmin-web/README.md)

后端采用 JDK 17、Spring Boot、Spring Cloud 和 MyBatis-Plus，使用 Nacos 进行服务发现和配置管理。网关统一接收前端请求，认证服务处理登录，系统服务管理用户、角色和权限。

## 本地开发

1. 按[快速启动](../README.md#快速启动)准备 MySQL、Redis 和 Nacos，初始化新库并导入配置。使用文件存储时，还需准备 MinIO 或其他兼容 S3 的对象存储。
2. 在 IDE 中导入当前目录的 [pom.xml](pom.xml)，将项目 JDK 设为 17。默认启用 `dev` 环境。
3. 按下表顺序启动系统服务、认证服务和网关。服务注册完成后，打开 [Knife4j 接口文档](http://localhost:8000/doc.html)查看接口，或按[前端说明](../eladmin-web/README.md)启动管理后台。

| 服务 | 启动类 | 默认端口 | 启动条件 |
| --- | --- | ---: | --- |
| 系统 | [EladminSystemApplication](eladmin-modules/eladmin-system/src/main/java/vip/eladmin/system/EladminSystemApplication.java) | 8020 | 必需 |
| 认证 | [EladminAuthApplication](eladmin-auth/src/main/java/vip/eladmin/auth/EladminAuthApplication.java) | 8010 | 必需 |
| 网关 | [EladminGatewayApplication](eladmin-gateway/src/main/java/vip/eladmin/gateway/EladminGatewayApplication.java) | 8000 | 必需 |
| 存储 | [EladminStorageApplication](eladmin-modules/eladmin-storage/src/main/java/vip/eladmin/storage/EladminStorageApplication.java) | 8030 | 上传文件、图片或头像 |
| 调度 | [EladminQuartzApplication](eladmin-modules/eladmin-quartz/src/main/java/vip/eladmin/quartz/EladminQuartzApplication.java) | 8040 | 管理和执行定时任务 |
| 代码生成 | [EladminGenApplication](eladmin-modules/eladmin-gen/src/main/java/vip/eladmin/gen/EladminGenApplication.java) | 8050 | 预览或下载生成的代码 |

## Nacos 配置

默认连接 `127.0.0.1:8848`，使用 `public` 命名空间和 `DEFAULT_GROUP` 分组。使用其他环境时，通过 `NACOS_SERVER_ADDR`、`NACOS_NAMESPACE`（命名空间 ID）和 `NACOS_GROUP` 指定目标。开启鉴权后，设置 `NACOS_USERNAME` 和 `NACOS_PASSWORD`。

| Data ID | 使用服务 | 主要配置 |
| --- | --- | --- |
| [eladmin-common.yml](../sql/nacos/eladmin-common.yml) | 全部服务 | Redis、JWT、内部鉴权、请求超时 |
| [eladmin-datasource.yml](../sql/nacos/eladmin-datasource.yml) | 系统、存储、调度、代码生成 | MySQL、连接池、MyBatis-Plus |
| [eladmin-auth.yml](../sql/nacos/eladmin-auth.yml) | 认证 | 登录风控、图形验证码、RSA 私钥 |
| [eladmin-system.yml](../sql/nacos/eladmin-system.yml) | 系统 | 邮件、验证码有效期、RSA 私钥 |
| [eladmin-storage.yml](../sql/nacos/eladmin-storage.yml) | 存储 | S3 连接、公开桶和私有桶 |

认证服务通过 [SystemInternalClient](eladmin-api/eladmin-api-system/src/main/java/vip/eladmin/api/system/client/SystemInternalClient.java) 获取登录所需的用户信息和权限，无须单独配置数据源。网关、认证服务和系统服务须使用同一个 Redis 库。生产密钥、代理和升级顺序见[部署与维护](../README.md#部署与维护)。

## 模块与请求路径

| 模块 | 职责 |
| --- | --- |
| [eladmin-common](eladmin-common/) | 公共模型、Web、缓存、安全、数据访问、日志和接口文档 |
| [eladmin-api](eladmin-api/) | 系统与存储服务的内部 HTTP 客户端、数据传输对象和适配器 |
| [eladmin-gateway](eladmin-gateway/) | 路由转发、身份校验和接口文档聚合 |
| [eladmin-auth](eladmin-auth/) | 登录、令牌签发、登出和 WebSocket 票据 |
| [eladmin-modules](eladmin-modules/) | 系统、存储、调度和代码生成服务 |

以登录为例，前端请求 `POST /api/auth/login`，[网关路由](eladmin-gateway/src/main/resources/application.yml)移除 `/api`，再转发到认证服务的 [AuthController](eladmin-auth/src/main/java/vip/eladmin/auth/controller/AuthController.java)。新增接口时，控制器路径保留服务前缀，例如 `/auth/login`。内部接口仅供服务间调用。

## 按模块编译

从仓库根目录执行以下命令，编译三个核心服务及其依赖模块。

```bash
cd eladmin-cloud
mvn -pl eladmin-modules/eladmin-system,eladmin-auth,eladmin-gateway -am compile
```

仅修改单个服务时，可将 `-pl` 后的列表替换为对应模块路径。保留 `-am` 可同时编译该模块依赖的本地模块。
