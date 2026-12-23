# 部署详细设计

- **版本：** V1.0
- **日期：** 2026-12-23
- **适用范围：** 本地开发、CI和课程演示环境
- **部署模型：** [第15周部署图](../../models/design/deployment-overview.mmd)

## 1. 部署目标

部署方案需要满足：新成员可以一条命令启动依赖；第16周演示环境可以重复部署；核心数据库和对象数据持久化；通知服务故障不影响核心业务提交；除Nginx外的基础设施默认不直接暴露到公网。

项目使用Docker Compose描述本地和演示环境。首个`v0.1.0`允许不启动RabbitMQ和通知服务，但核心系统必须能写入Outbox并保持业务完整；启用通知Profile后再启动消息链路。

## 2. 节点与容器

以下端口是建议默认值，实际配置通过环境变量覆盖。

| 节点/容器 | 镜像或进程 | 内部端口 | 对外暴露 | 作用 |
|---|---|---:|---|---|
| `nginx` | Nginx | 80/443 | 80/443 | HTTPS终止、前端静态文件、API路由和基础限流 |
| `frontend` | Vue构建产物 | - | 通过Nginx | 用户端和管理后台静态资源 |
| `core-api` | Spring Boot核心系统 | 8080 | 否 | 账号、动物、喂养、救助、领养、社区和支撑模块 |
| `notification-service` | Spring Boot通知服务 | 8081 | 否 | 本人通知查询、消息消费和邮件适配 |
| `mysql-core` | MySQL 8 | 3306 | 仅开发机可选 | 核心业务、审计、幂等和Outbox |
| `mysql-notification` | MySQL 8或独立Schema | 3306 | 否 | 通知和消费幂等记录 |
| `redis` | Redis | 6379 | 否 | 公开数据缓存、限流和令牌撤销 |
| `rabbitmq` | RabbitMQ | 5672 | 否 | 通知领域事件与死信队列 |
| `rabbitmq-management` | RabbitMQ管理端 | 15672 | 仅开发/管理员 | 查看队列、积压和死信 |
| `minio` | MinIO | 9000 | 通过受控访问 | 私有图片对象存储 |
| `minio-console` | MinIO控制台 | 9001 | 仅开发/管理员 | 对象存储管理 |
| `otel-collector` | OpenTelemetry Collector | 4317/4318 | 否 | 接收Trace和指标 |
| `prometheus` | Prometheus | 9090 | 仅管理员 | 指标存储与查询 |
| `grafana` | Grafana | 3000 | 仅管理员 | 指标和链路仪表盘入口 |

## 3. 请求路由

```text
/                         -> Vue静态页面
/api/v1/notifications     -> notification-service:8081
/api/v1/**                -> core-api:8080
/actuator/**              -> 不对公网开放，仅内部健康检查
```

Nginx生成或透传`X-Request-Id`，保留`traceparent`。登录、发帖、评论和举报设置比普通查询更严格的频率限制。上传大小在Nginx和后端使用一致上限，避免代理接受但应用拒绝的大文件。

## 4. 网络分区

| 网络 | 成员 | 规则 |
|---|---|---|
| `edge` | Nginx、核心系统、通知服务 | 只有Nginx绑定宿主机公网端口 |
| `app` | 核心系统、通知服务、Redis、RabbitMQ、MinIO | 服务按容器名访问，不使用固定IP |
| `data` | 核心系统、通知服务、MySQL | 数据库只允许对应应用访问 |
| `observability` | 两个应用、Collector、Prometheus、Grafana | 观测组件与业务数据库隔离 |

生产环境不暴露MySQL、Redis、RabbitMQ管理端和MinIO控制台。开发环境需要宿主机访问时，通过仅绑定`127.0.0.1`的覆盖文件开放。

## 5. 配置和密钥

配置分为`local`、`test`和`prod` Profile。仓库只提交变量名和无敏感默认值，真实密码、JWT密钥、对象存储密钥和邮件凭据由GitHub Secrets或服务器密钥文件注入。

建议环境变量：

```text
SPRING_PROFILES_ACTIVE
CORE_DB_URL / CORE_DB_USER / CORE_DB_PASSWORD
NOTIFICATION_DB_URL / NOTIFICATION_DB_USER / NOTIFICATION_DB_PASSWORD
REDIS_HOST / REDIS_PASSWORD
RABBITMQ_HOST / RABBITMQ_USER / RABBITMQ_PASSWORD
MINIO_ENDPOINT / MINIO_ACCESS_KEY / MINIO_SECRET_KEY
JWT_SIGNING_KEY
OTEL_EXPORTER_OTLP_ENDPOINT
MAIL_PROVIDER_*
```

应用启动日志只输出配置是否存在，不输出实际密钥。生产环境JWT签名密钥不能使用示例值，数据库账号按最小权限分别创建。

## 6. 数据卷与持久化

| 卷 | 保存内容 | 恢复要求 |
|---|---|---|
| `mysql-core-data` | 核心业务、审计、Outbox | 每日备份，恢复后校验Flyway版本 |
| `mysql-notification-data` | 通知和消费记录 | 可独立恢复，不影响核心业务事实 |
| `minio-data` | 动物、救助和领养图片 | 与数据库媒体清单核对孤立对象 |
| `prometheus-data` | 指标历史 | 课程环境可以按保留周期清理 |
| `grafana-data` | 仪表盘配置 | 仪表盘JSON同时纳入版本控制 |

Redis缓存和RabbitMQ临时消息不能代替数据库事实。RabbitMQ使用持久化队列和持久化消息，Outbox负责在Broker数据丢失或暂时离线后重新发布。

## 7. 健康检查和启动顺序

1. MySQL、Redis、MinIO和RabbitMQ先通过容器健康检查。
2. 核心系统启动，Flyway校验并执行未应用迁移。
3. 通知服务启动并验证通知库与RabbitMQ连接。
4. Nginx仅在应用Readiness通过后转发流量。
5. Prometheus抓取内部Actuator指标，Collector接收Trace。

`liveness`只判断进程是否需要重启；`readiness`判断数据库和必要依赖是否可用。邮件供应商、地图和通知消费者故障不应使核心系统Liveness失败。

## 8. 故障与降级

| 故障 | 系统行为 |
|---|---|
| Redis不可用 | 核心查询回源MySQL，限流采用保守本地策略并告警 |
| RabbitMQ不可用 | 核心业务照常提交，Outbox保留待发布事件并重试 |
| 通知服务不可用 | 不影响核心状态，恢复后继续消费积压消息 |
| MinIO不可用 | 无附件业务可继续；必须附件的提交明确失败，不保存半完成引用 |
| 地图服务不可用 | 使用已保存的活动区域名称，不展示实时地图 |
| 邮件服务不可用 | 站内通知保留，邮件任务重试或进入死信 |
| 核心MySQL不可用 | 核心写操作停止并返回受控错误，不切换到缓存写入 |

## 9. CI与镜像发布

PR阶段执行OpenAPI校验、前后端构建、模块边界测试和Testcontainers集成测试。Tag阶段构建不可变镜像：

```text
ghcr.io/<owner>/campus-animal-core:<tag>
ghcr.io/<owner>/campus-animal-notification:<tag>
ghcr.io/<owner>/campus-animal-web:<tag>
```

部署文件引用明确Tag，不在演示和生产环境使用`latest`。镜像构建记录Git提交SHA，健康接口可返回版本、提交和构建时间，但不能暴露环境变量。

## 10. 本地与演示Profile

| Profile | 启动内容 | 用途 |
|---|---|---|
| `core` | MySQL、Redis、MinIO、核心系统 | 迭代1最小闭环 |
| `messaging` | RabbitMQ、通知库、通知服务 | 迭代4消息链路 |
| `observability` | Collector、Prometheus、Grafana | 演示指标和Trace |
| `full` | 全部组件 | 最终集成演示 |

README应提供`core`和`full`两种启动命令。课程现场优先使用事先验证的版本Tag和准备好的测试数据，不依赖临时下载不固定版本的镜像。

## 11. 部署验收

- [ ] 全新环境按README可以启动`core` Profile；
- [ ] 只有Nginx对外提供业务端口；
- [ ] 核心系统和通知服务拥有独立数据库权限；
- [ ] Flyway可以从空数据库迁移到当前版本；
- [ ] 重启容器后MySQL和MinIO数据仍存在；
- [ ] RabbitMQ关闭时核心业务仍能写入Outbox；
- [ ] 通知服务恢复后能消费积压且不产生重复通知；
- [ ] 日志和健康接口不泄露密钥或隐私字段；
- [ ] Tag镜像和数据库迁移版本可以对应到Git提交。
