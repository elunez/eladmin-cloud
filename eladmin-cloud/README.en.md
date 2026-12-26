# ELADMIN Cloud Backend

English | [简体中文](README.md) · [Project overview](../README.en.md) · [Frontend guide](../eladmin-web/README.en.md)

The backend runs on JDK 17 and uses Spring Boot, Spring Cloud, and MyBatis-Plus. Nacos provides service discovery and configuration. The gateway handles incoming requests, the authentication service handles sign-in, and the system service manages users, roles, and permissions.

## Local development

1. Follow the [quick start](../README.en.md#quick-start) to set up MySQL, Redis, and Nacos, initialize a fresh database, and import the configuration. File storage also requires MinIO or another S3-compatible object store.
2. Import [pom.xml](pom.xml) from this directory into your IDE and select JDK 17. The default profile is `dev`.
3. Start the system service, authentication service, and gateway in the order shown below. Once they register with Nacos, open the [Knife4j API docs](http://localhost:8000/doc.html) or follow the [frontend guide](../eladmin-web/README.en.md) to start the admin console.

| Service | Main class | Default port | When to start |
| --- | --- | ---: | --- |
| System | [EladminSystemApplication](eladmin-modules/eladmin-system/src/main/java/vip/eladmin/system/EladminSystemApplication.java) | 8020 | Required |
| Authentication | [EladminAuthApplication](eladmin-auth/src/main/java/vip/eladmin/auth/EladminAuthApplication.java) | 8010 | Required |
| Gateway | [EladminGatewayApplication](eladmin-gateway/src/main/java/vip/eladmin/gateway/EladminGatewayApplication.java) | 8000 | Required |
| Storage | [EladminStorageApplication](eladmin-modules/eladmin-storage/src/main/java/vip/eladmin/storage/EladminStorageApplication.java) | 8030 | Uploading files, images, or avatars |
| Scheduler | [EladminQuartzApplication](eladmin-modules/eladmin-quartz/src/main/java/vip/eladmin/quartz/EladminQuartzApplication.java) | 8040 | Managing and running scheduled jobs |
| Code generator | [EladminGenApplication](eladmin-modules/eladmin-gen/src/main/java/vip/eladmin/gen/EladminGenApplication.java) | 8050 | Previewing or downloading generated code |

## Nacos configuration

Services connect to `127.0.0.1:8848` in the `public` namespace and `DEFAULT_GROUP` group by default. Override these settings with `NACOS_SERVER_ADDR`, `NACOS_NAMESPACE` (namespace ID), and `NACOS_GROUP`. If Nacos authentication is enabled, set `NACOS_USERNAME` and `NACOS_PASSWORD`.

| Data ID | Used by | Settings |
| --- | --- | --- |
| [eladmin-common.yml](../sql/nacos/eladmin-common.yml) | All services | Redis, JWT, internal authentication, request timeouts |
| [eladmin-datasource.yml](../sql/nacos/eladmin-datasource.yml) | System, storage, scheduler, code generator | MySQL, connection pool, MyBatis-Plus |
| [eladmin-auth.yml](../sql/nacos/eladmin-auth.yml) | Authentication | Login protection, CAPTCHA, RSA private key |
| [eladmin-system.yml](../sql/nacos/eladmin-system.yml) | System | Email, verification code lifetime, RSA private key |
| [eladmin-storage.yml](../sql/nacos/eladmin-storage.yml) | Storage | S3 connection, public and private buckets |

The authentication service uses [SystemInternalClient](eladmin-api/eladmin-api-system/src/main/java/vip/eladmin/api/system/client/SystemInternalClient.java) to retrieve user details and permissions at sign-in. It needs no separate data source. The gateway, authentication service, and system service must share the same Redis database. See [deployment and maintenance](../README.en.md#deployment-and-maintenance) for production secrets, proxy settings, and the upgrade order.

## Modules and request paths

| Module | Responsibility |
| --- | --- |
| [eladmin-common](eladmin-common/) | Shared models, web support, caching, security, data access, logging, and API docs |
| [eladmin-api](eladmin-api/) | Internal HTTP clients, data transfer objects, and adapters for system and storage services |
| [eladmin-gateway](eladmin-gateway/) | Routing, authentication checks, and API documentation aggregation |
| [eladmin-auth](eladmin-auth/) | Sign-in, token issuance, sign-out, and WebSocket tickets |
| [eladmin-modules](eladmin-modules/) | System, storage, scheduler, and code generation services |

When the frontend sends `POST /api/auth/login`, the [gateway](eladmin-gateway/src/main/resources/application.yml) strips `/api` and forwards the request to [AuthController](eladmin-auth/src/main/java/vip/eladmin/auth/controller/AuthController.java). Keep the service prefix in controller paths, as in `/auth/login`. Reserve internal endpoints for calls between services.

## Compile selected modules

Run these commands from the repository root to compile the three core services and their dependencies.

```bash
cd eladmin-cloud
mvn -pl eladmin-modules/eladmin-system,eladmin-auth,eladmin-gateway -am compile
```

To compile a single service, replace the list after `-pl` with its module path. Keep `-am` to compile the local modules it depends on.
