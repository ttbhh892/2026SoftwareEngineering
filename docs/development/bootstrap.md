# 技术框架Bootstrap说明

本Bootstrap只建立所有成员可以并行使用的编译、运行和测试入口，不实现具体业务用例。账号、动物、前端业务和DevOps任务应通过独立Issue继续完成。

## 环境要求

- JDK 17或更高版本；项目编译目标为Java 17；
- Node.js 24 LTS；
- Docker Desktop与Docker Compose；
- Git。

Maven通过仓库中的Wrapper运行，不要求本机预装。

## 启动依赖

```powershell
Copy-Item .env.example .env
.\scripts\dev.ps1 -Profile core
```

默认启动MySQL、Redis和MinIO。需要消息基础设施时：

```powershell
.\scripts\dev.ps1 -Profile messaging
```

完整容器环境：

```powershell
.\scripts\dev.ps1 -Profile full
```

只启动核心应用与网页（不启动通知服务）时使用 `-Profile apps`。此模式下网页的通知查询接口暂不可用，其余网页与核心 API 可启动和访问。CI 会检查 `apps` 模式的容器健康状态、网页入口及 API 路由，并验证 `full` 模式能启动。

本地对象存储默认使用 MinIO 2025-09-07 版本的第三方镜像副本，因为原 `minio/minio` 仓库已无法匿名拉取。可在 `.env` 中用 `MINIO_IMAGE` 指向团队自有镜像；对外部署前应由团队确认镜像来源。

`.env`只用于本机，不得提交。共享环境必须替换全部`change-me`值。

## 本地开发

后端：

```powershell
.\mvnw.cmd -pl backend spring-boot:run -Dspring-boot.run.profiles=local
```

通知服务：

```powershell
.\mvnw.cmd -pl notification-service spring-boot:run
```

前端：

```powershell
Set-Location frontend
npm ci
npm run dev
```

## 全量检查

```powershell
.\scripts\check.ps1
```

检查内容包括Maven测试、Spring Modulith边界验证、前端测试和生产构建。OpenAPI在GitHub Actions中额外校验。

## 并行开发接口

- 成员A在`auth`和`support/security`实现账号、安全及公共能力；
- 成员B在`animal`实现领域和核心API，可以用Fake端口测试；
- 成员C在`frontend`使用OpenAPI和Mock独立开发页面；
- 成员D维护`deploy`、CI和Testcontainers基础设施。

业务模块只能依赖`support.api`公开端口，不直接调用支撑模块的Repository或内部实现。
