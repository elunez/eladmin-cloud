# ELADMIN Cloud 前端

[English](README.en.md) | 简体中文 · [项目首页](../README.md) · [后端开发](../eladmin-cloud/README.md)

ELADMIN Cloud 管理后台使用 Vue 3、Vite、Element Plus 和 Pinia。前端通过网关访问各个服务，并通过 WebSocket 接收实时通知。

## 本地开发

1. 按照[快速启动](../README.md#快速启动)完成基础服务和 Nacos 配置，启动系统服务、认证服务和网关。已有运行中的后端时，可以直接配置网关地址。
2. 准备 Node.js 20+ 和 npm 10+。项目的 [.nvmrc](.nvmrc) 指定了 Node.js 22，使用 nvm 时可在 `eladmin-web/` 下运行 `nvm use`。
3. 从仓库根目录执行以下命令。

```bash
cd eladmin-web
npm install
npm run dev
```

打开 [http://localhost:8013](http://localhost:8013/)。新安装的系统可使用初始账号 `admin` 和密码 `123456` 登录。

## 网关与环境变量

[Vite](vite.config.js) 默认将开发环境的 `/api` 请求代理到 `http://localhost:8000`。前端接口路径已包含 `/api`，配置网关地址时无须再加此前缀。

| 变量 | 用途 |
| --- | --- |
| `VUE_APP_BASE_API` | [开发环境](.env.development)填写网关地址。[生产环境](.env.production)默认使用 `/` 与前端同域部署，独立部署时填写浏览器可访问的网关地址。 |
| `VUE_APP_WS_API` | 可选。默认根据接口地址选择 `ws://` 或 `wss://`。使用独立通知服务地址时，填写带协议的 WebSocket 基础地址。 |
| `VUE_APP_RSA_PUBLIC_KEY` | 登录加密使用的单行 Base64 公钥，须与认证服务和系统服务的私钥配套。私钥仅保存在服务端。 |

本地可在 `.env.development.local` 中覆盖开发配置。修改后重启 Vite。生产环境变量在构建时写入前端资源，修改后需要重新构建。

## 常用命令

在 `eladmin-web/` 目录执行。完整脚本见 [package.json](package.json)。

| 命令 | 用途 |
| --- | --- |
| `npm run dev` | 启动开发服务器 |
| `npm run lint` | 使用 ESLint 检查 `src/` |
| `npm run build:prod` | 构建生产资源并输出到 `dist/` |
| `npm run preview` | 在本地预览构建结果 |

同域部署时，将 `dist/` 的内容放到站点根目录。参考 [Nginx 配置](../docker/nginx/eladmin-cloud.conf)，将前端路由回退到 `index.html`，并将 `/api/` 转发到网关，保留 WebSocket 升级请求头。

## 源码导航

- [src/views/](src/views/) 和 [src/components/](src/components/) 存放业务页面和公共组件。
- [src/api/](src/api/) 按业务模块组织接口，[request.js](src/utils/request.js) 统一处理请求和响应。
- [src/router/](src/router/) 和 [src/store/](src/store/) 分别管理页面路由和 Pinia 状态。

## 致谢与交流

感谢 [JetBrains](https://www.jetbrains.com/) 提供非商业开源开发授权，感谢 [PanJiaChen](https://github.com/PanJiaChen/vue-element-admin) 提供前端模板、[Moxun](https://github.com/moxun1639) 提供通用 CRUD 组件、[j.yao.SUSE](https://github.com/everhopingandwaiting) 贡献匿名接口和 Redis 限流功能。

[模板文档](https://panjiachen.github.io/vue-element-admin-site/zh/guide/) · QQ 交流群 891137268、947578238、659622532
