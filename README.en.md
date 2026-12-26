# ELADMIN Cloud

English | [简体中文](README.md) · [Backend guide](eladmin-cloud/README.en.md) · [Frontend guide](eladmin-web/README.en.md)

ELADMIN Cloud is a Spring Cloud and Vue 3 starter for building microservice-based admin consoles. It includes user and permission management, system monitoring, file storage, job scheduling, and code generation.

The gateway, authentication service, and system service provide the core admin features. Start the storage, scheduler, and code generation services as needed.

## Technology stack

| Area | Technologies |
| --- | --- |
| Backend | JDK 17, Spring Boot 4.1.4, MyBatis-Plus 3.5.19, Jackson 3 |
| Microservices | Spring Cloud 2025.1.2, Spring Cloud Alibaba 2025.1.0.0, Nacos |
| Gateway and service calls | Spring Cloud Gateway WebFlux, LoadBalancer, Spring 7 `@HttpExchange` and `RestClient` |
| Data and storage | MySQL 8, Redis, S3 / MinIO |
| Frontend | Vue 3, Vite, Element Plus, Pinia |
| API documentation | Knife4j 5.0.0 |

## Repository layout

```text
eladmin-cloud/
├── eladmin-cloud/    # Multi-module Maven project
├── eladmin-web/      # Admin console
├── docker/           # Docker Compose and sample Nginx configuration
└── sql/              # Database initialization and upgrade scripts, Nacos templates
```

## Quick start

Local development requires JDK 17, Maven, Node.js 20+, and npm 10+. Run each command block from the repository root.

### 1. Start the infrastructure

Use Docker Compose to start MySQL, Redis, Nacos, and MinIO.

```bash
docker compose -f docker/docker-compose.yml up -d
```

On first startup with an empty data volume, MySQL initializes both the application and Quartz tables. If you manage MySQL separately, run [eladmin-cloud.sql](sql/eladmin-cloud.sql) to create and initialize a fresh database. For clustered scheduling, also run [quartz.sql](sql/quartz.sql).

> **Never run the initialization scripts against an existing database.** They drop and recreate tables. Back up your data and apply the relevant [upgrade scripts](sql/upgrade/) instead.

### 2. Import the Nacos configuration

Open the [Nacos console](http://localhost:8848/nacos/) and import the [configuration archive](sql/nacos/eladmin-cloud-nacos-import.zip) into the default `public` namespace. To create the entries individually, use the templates in [sql/nacos/](sql/nacos/). Set the group to `DEFAULT_GROUP` and use each filename as its Data ID.

| File | Settings |
| --- | --- |
| `eladmin-common.yml` | Redis, JWT, internal authentication, service timeouts, monitoring data masking |
| `eladmin-datasource.yml` | MySQL, Druid, MyBatis-Plus |
| `eladmin-auth.yml` | Login protection, CAPTCHA, RSA private key |
| `eladmin-system.yml` | Email, verification code lifetime, RSA private key |
| `eladmin-storage.yml` | S3 / MinIO connection and buckets |

The backend connects to `127.0.0.1:8848` by default. Set `NACOS_SERVER_ADDR` to use a different address. If Nacos authentication is enabled, also set `NACOS_USERNAME` and `NACOS_PASSWORD`.

### 3. Start the backend

Import [eladmin-cloud/pom.xml](eladmin-cloud/pom.xml) as a Maven project in your IDE. Run `EladminSystemApplication`, `EladminAuthApplication`, and `EladminGatewayApplication` in that order. Once the services are ready, open the [Knife4j API docs](http://localhost:8000/doc.html).

### 4. Start the frontend

```bash
cd eladmin-web
npm install
npm run dev
```

Open the [admin console](http://localhost:8013/) and sign in as `admin` with the initial password `123456`. Change the default password before deploying to production.

## Services and routes

| Service | Default port | Gateway path | Features |
| --- | ---: | --- | --- |
| `eladmin-gateway` | 8000 | `/api/**` | Routing, CORS, JWT validation, session renewal, aggregated API docs |
| `eladmin-auth` | 8010 | `/api/auth/**` | Sign-in and sign-out, CAPTCHA, login protection, JWT issuance, WebSocket tickets |
| `eladmin-system` | 8020 | `/api/system/**` | Organization and permissions, dictionaries, settings, announcements, logs, online users, monitoring, email, WebSocket |
| `eladmin-storage` | 8030 | `/api/storage/**` | Public and private buckets, file and avatar uploads, streaming downloads, presigned URLs |
| `eladmin-quartz` | 8040 | `/api/quartz/**` | Scheduled jobs, JDBC clustering, cross-service callbacks |
| `eladmin-gen` | 8050 | `/api/gen/**` | Code generation, preview, ZIP downloads |

Configure Nginx or Vite to proxy `/api/` to the gateway with WebSocket upgrade support. The gateway strips the `/api` prefix. For example, it forwards `/api/auth/login` to `/auth/login` on the authentication service.

The gateway passes usernames made up of visible ASCII characters in `X-Username`. For usernames containing spaces or non-ASCII characters, it sends a Base64URL-encoded value in `X-Username-Encoded`.

### Service-to-service calls

Node monitoring uses `/internal/monitor/node`. Other internal endpoints use `/{service}/internal/**`. The gateway blocks external access to these paths, and services use `@InnerAuth` to validate `X-Internal-Token`.

For internal HTTP calls, `eladmin.services.connect-timeout-ms` defaults to 3000 ms and `eladmin.services.read-timeout-ms` defaults to 15000 ms.

## Deployment and maintenance

### Profiles and secrets

- Use the default `dev` profile only for local development. Set `SPRING_PROFILES_ACTIVE=prod` in production and use `prod,quartz` for clustered scheduling.
- All services must share the same `JWT_BASE64_SECRET` and `INTERNAL_AUTH_SECRET`. Generate at least 64 random bytes for the JWT secret and encode them as a single Base64 line. Use a high-entropy random string of at least 32 characters for the internal secret. Rotating the JWT secret invalidates existing tokens.
- Only the authentication and system services need `RSA_PRIVATE_KEY`. Set the matching `VUE_APP_RSA_PUBLIC_KEY` when building the frontend. Use single-line Base64 for both keys and keep the private key on the server.
- During upgrades, merge Nacos settings for each environment. Preserve the actual database, Redis, email, and object storage settings. Remove `rsa.private_key` and development keys from the shared configuration.

### Gateway and sessions

- Route production traffic through the gateway. Enable `eladmin.security.allow-direct-token` only for local debugging with bearer tokens sent directly to downstream services.
- When using Nginx, follow the [sample configuration](docker/nginx/eladmin-cloud.conf) to overwrite forwarded client headers. Restrict the gateway port to trusted proxies and set `GATEWAY_TRUST_FORWARD_HEADERS=true`. Leave this setting disabled for direct connections.
- Set `GATEWAY_TRUSTED_PROXIES` to a comma-separated list of trusted proxy IP addresses. Use `127.0.0.1` when Nginx forwards requests over IPv4 loopback on the gateway host.
- The system service reads the account authorization version before fetching the password hash. The authentication service checks the version in a Redis Lua script when saving the session. The gateway, authentication service, and system service must share the same Redis database. The script accesses multiple keys, including the session and user index. It supports standalone Redis and Sentinel. It cannot operate across hash slots in Redis Cluster.
- Session keys default to `online_session:online_token:{sessionId}`. The `jwt.online-key` setting controls the `online_token:` segment. Use separate Redis databases for Cloud and the monolithic editions to keep their sessions isolated.
- This upgrade removes the version segment from session keys. Pause incoming traffic and update all system service instances first, followed by the authentication service and other downstream services. Update the gateway last, then resume traffic. Users must sign in again. Old sessions expire automatically, so there is no need to flush Redis.
- If a password change or bulk reset returns HTTP 503 with “密码已更新” (“Password updated”), the database transaction has committed. Some cached data or sessions may still be active. Once Redis recovers, use the user IDs in the logs to verify cache eviction and session removal. Repeat the bulk reset if you did not receive the generated passwords.

### Scheduled jobs and code generation

- To test Quartz clustering locally, set `SPRING_PROFILES_ACTIVE=dev,quartz` for the scheduler.
- If an existing Quartz database needs table names normalized, stop the scheduler instances and back up the database before applying the [Quartz upgrade script](sql/upgrade/20261225_统一Quartz集群表名大小写.sql). Verify that the table names match the `QRTZ_` prefix in `tablePrefix` before restarting.
- To test cross-service scheduling, create a job with the bean name `remoteServiceTask`, method `pingSystem`, and no arguments. Register new callbacks in `QuartzTasksConfig`. Job arguments cannot specify arbitrary service URLs.
- The generator defaults to the `eladmin-modules/eladmin-system` module and the `vip.eladmin.system` package. It strips `eladmin-` from the module name to form the route prefix. For example, `eladmin-system` maps to `/api/system/`. When adding a module, configure its gateway route, component scanning, and Mapper scanning.

## License

ELADMIN Cloud is licensed under the [Apache License 2.0](LICENSE).
