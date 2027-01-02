# 校园流浪动物信息协作平台

## 项目简介

校园流浪动物信息协作平台面向关注校园及周边流浪动物的学生、志愿者、领养者和管理人员，解决动物信息分散、重复投喂、救助任务难协调、领养过程缺乏跟踪以及领养后近况难以持续分享等问题。平台以可信动物档案为中心，连接线索核实、喂养、救助、试养回访和社区分享，并通过权限、内容审核和审计机制保护动物位置与用户隐私。

## 当前进度

当前进入课程第15周详细设计阶段。在需求基线 V2.1 和概要设计 V1.0 上，已形成模块与分层设计、数据库详细设计、当前33条核心API的实现映射以及第16周首个可运行版本迭代计划；部署图和关键设计类图将在文字材料评审后补充。

本轮动物模块已实现公开档案查询与区域端口，并准备线索核实/管理员批准逻辑。接口、媒体接入边界见[成员 B 对接说明](docs/development/member-b-animal-mvp.md)，本地 MySQL 8.4 验证结果见[验收记录](docs/development/member-b-animal-verification.md)。

### 第15周文字材料入口

- [详细设计说明书](docs/design/detailed-design.md)
- [数据库详细设计](docs/design/database-detailed-design.md)
- [接口实现设计](docs/design/interface-implementation.md)
- [部署详细设计](docs/design/deployment-design.md)
- [实现迭代计划](docs/planning/iteration-plan.md)
- [第15周详细设计评审记录](docs/design/week15-detailed-design-review.md)
- [第15周部署图与设计类图](models/design/README.md)

### 第14周材料入口

- [概要设计材料总览](docs/design/README.md)
- [概要设计说明书](docs/design/overview-design.md)
- [API 契约说明](docs/design/api-contract.md)
- [OpenAPI 3.0 源文件](api/openapi.yaml)
- [ADR-001：采用模块化单体架构](docs/adr/ADR-001-modular-monolith.md)
- [ADR-002：Outbox 与通知微服务](docs/adr/ADR-002-outbox-notification-service.md)
- [系统架构图](models/architecture-overview.mmd)
- [数据库 ER 图](models/database-er.mmd)

### 第13周材料入口

- [需求规格说明 V2.1](docs/requirements/SRS-v2.md)
- [需求基线与变更记录](docs/requirements/baseline-and-change-log.md)
- [需求追溯矩阵 V2.1](docs/requirements/traceability-v2.md)
- [详细用例说明](docs/analysis/detailed-use-cases.md)
- [分析类 CRC 卡](docs/analysis/crc-cards.md)
- [分析模型说明](docs/analysis/class-modeling-notes.md)
- [第13周分析模型评审记录](docs/analysis/week13-analysis-review.md)
- [模型源文件与预览说明](models/README.md)

## 目标用户

- 校园流浪动物志愿者
- 有意愿参与喂养、救助或领养的师生
- 负责审核信息的学生组织或校园管理人员

## 核心功能

- 建立和维护流浪动物档案
- 记录动物的大致活动区域及健康状况
- 制定喂养计划，避免重复或不合理投喂
- 发布、认领和跟踪救助任务
- 记录救助评估、医疗、资源和临时安置过程
- 提交和审核领养申请，跟踪交接、试养、回访与退养
- 发布动物动态和经过身份校验的领养日记
- 评论、点赞、收藏和关注动物
- 举报和审核违规内容，管理禁言与发布限制

## 项目落地方式

项目选择一个校区作为试点，通过访谈志愿者、普通学生、领养者和管理人员确认真实流程。系统按四个增量交付：可信动物档案，喂养与救助协作，领养试养与回访，动物社区与内容治理。系统不依赖学校内部平台或硬件设备，首版可接入地图区域展示、外部通知和对象存储中的至少一种服务，因此开发范围可控，也能形成真实可运行的课程成果。

## 技术路线

核心业务采用 Vue 3、Spring Boot 3、Spring Security、Spring Modulith、MySQL 和 Flyway，以模块化单体保证领域边界与本地事务；Redis 用于可重建缓存和接口限流，MinIO 保存图片。核心闭环稳定后，通过事务 Outbox、RabbitMQ 和独立通知服务实现异步通知、幂等消费、重试与死信处理。项目使用 Testcontainers、Docker Compose、GitHub Actions 和 OpenTelemetry 完成集成测试、持续集成、一键启动和跨服务观测。

### 开发环境快速开始

当前技术骨架采用 Vue 3 前端、Spring Boot 模块化单体核心服务，并预留独立通知微服务。MySQL、Redis、MinIO 和 RabbitMQ 通过 Docker Compose 统一管理，各业务成员可以在模块边界内并行开发。

```powershell
Copy-Item .env.example .env
.\scripts\dev.ps1 -Profile core
.\mvnw.cmd --batch-mode verify
```

完整目录说明、启动方式和协作约束见[技术框架 Bootstrap 说明](docs/development/bootstrap.md)。

成员C最新Issue状态、#25/#26真实带图复核及后续条件见[2027-01-01核对记录](docs/development/member-c-issue-review-20270101.md)；按当前main规约补齐的#51社区见[社区实现与边界](docs/development/community-51.md)。同步main后的`npm run test:real-pages`已通过16组检查，原#26附件404阻塞解除；`npm run test:community`分别验证真实依赖保护与独立契约页面，不代表B/D真实全链路通过。旧[前端交付清单](docs/development/frontend-issue-acceptance.md)及[原PR概述](docs/development/pr-25-26.md)保留为历史记录。

## 隐私与安全说明

为防止动物受到伤害，平台原则上不公开动物的精确实时位置，只展示经过模糊处理的活动区域；用户的联系方式等个人信息也不直接公开。涉及受伤动物、领养人信息和敏感救助记录的内容应经过审核，并根据用户角色控制访问权限。

动物线索媒体核实与救助功能当前开发记录：[animalquery：#22/#39](docs/development/animalquery-ready-issues.md)。

PR #74本轮同步main、迁移编号修正与最新验收见[同步记录](docs/development/pr74-main-sync.md)。

#26在当前main上的专项验收（含资格409、失败重试、附件保护和手机详情）见[验收与提交记录](docs/development/issue26-acceptance.md)。
