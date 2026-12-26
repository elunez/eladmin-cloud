# ELADMIN Cloud Frontend

English | [简体中文](README.md) · [Project overview](../README.en.md) · [Backend guide](../eladmin-cloud/README.en.md)

The ELADMIN Cloud admin console uses Vue 3, Vite, Element Plus, and Pinia. It calls backend services through the gateway and receives live notifications over WebSocket.

## Local development

1. Follow the [quick start](../README.en.md#quick-start) to set up the infrastructure and Nacos, then start the system service, authentication service, and gateway. If you already have a backend running, point the frontend at its gateway.
2. Use Node.js 20+ and npm 10+. The [.nvmrc](.nvmrc) file selects Node.js 22. If you use nvm, run `nvm use` in `eladmin-web/`.
3. Run these commands from the repository root.

```bash
cd eladmin-web
npm install
npm run dev
```

Open [http://localhost:8013](http://localhost:8013/). On a fresh installation, sign in as `admin` with the password `123456`.

## Gateway and environment variables

In development, [Vite](vite.config.js) proxies `/api` requests to `http://localhost:8000` by default. The frontend already includes `/api` in its request paths, so leave it out of the gateway URL.

| Variable | Purpose |
| --- | --- |
| `VUE_APP_BASE_API` | The gateway URL in [development](.env.development). The [production](.env.production) default is `/` for same-origin deployments. For a separate API domain, use the gateway URL that browsers can reach. |
| `VUE_APP_WS_API` | Optional. The console derives `ws://` or `wss://` from the API URL. To use a separate endpoint for notifications, set the WebSocket base URL including the scheme. |
| `VUE_APP_RSA_PUBLIC_KEY` | Single-line Base64 public key for login encryption. It must match the private key used by the authentication and system services. Keep the private key on the server. |

Use `.env.development.local` for local overrides and restart Vite after editing it. Vite embeds production settings in the built assets, so rebuild after changing them.

## Common commands

Run these in `eladmin-web/`. See [package.json](package.json) for the full list of scripts.

| Command | Purpose |
| --- | --- |
| `npm run dev` | Start the development server |
| `npm run lint` | Run ESLint on `src/` |
| `npm run build:prod` | Write the production build to `dist/` |
| `npm run preview` | Preview the build locally |

For same-origin deployments, serve the contents of `dist/` from the site root. Follow the [Nginx example](../docker/nginx/eladmin-cloud.conf) to fall back to `index.html` for client-side routes and proxy `/api/` to the gateway with WebSocket upgrade headers.

## Source layout

- [src/views/](src/views/) contains pages and [src/components/](src/components/) contains shared components.
- [src/api/](src/api/) groups API calls by feature. [request.js](src/utils/request.js) handles requests and responses.
- [src/router/](src/router/) defines routes and [src/store/](src/store/) holds the Pinia stores.

## Credits and community

Thanks to [JetBrains](https://www.jetbrains.com/) for non-commercial open source development licenses, [PanJiaChen](https://github.com/PanJiaChen/vue-element-admin) for the frontend template, [Moxun](https://github.com/moxun1639) for the reusable CRUD components, and [j.yao.SUSE](https://github.com/everhopingandwaiting) for anonymous endpoints and Redis rate limiting.

[Template guide in Chinese](https://panjiachen.github.io/vue-element-admin-site/zh/guide/) · QQ groups 891137268, 947578238, 659622532
