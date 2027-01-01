# 项目设计材料

本目录保存校园流浪动物信息协作平台第14周概要设计和第15周详细设计材料。设计输入为 `REQ-BASELINE-V2.1`；概要设计基线为 `DESIGN-BASELINE-V1.0`，详细设计在团队PR审核后形成 `DETAILED-DESIGN-V1.0`。

## 第15周详细设计文字材料

| 材料 | 内容 |
|---|---|
| [详细设计说明书](detailed-design.md) | 包结构、分层、模块组件、核心流程、事务、安全、缓存、消息与测试 |
| [数据库详细设计](database-detailed-design.md) | 表职责、字段、索引、唯一约束、状态、Flyway迁移和数据保留 |
| [接口实现设计](interface-implementation.md) | 当前33条OpenAPI核心路径到Controller、应用服务、权限和事务的映射 |
| [部署详细设计](deployment-design.md) | 节点、端口、网络、配置、数据卷、健康检查、故障降级和镜像发布 |
| [实现迭代计划](../planning/iteration-plan.md) | 第16周首个运行版本以及后续救助、领养、社区和通知迭代 |
| [第15周详细设计评审记录](week15-detailed-design-review.md) | 一致性结论、待确认问题、评审顺序和基线条件 |
| [第15周详细设计模型](../../models/design/README.md) | 部署图、动物线索设计类图、救助任务设计类图和通知链路设计类图 |

图形材料已依据上述文字设计生成；评审时应同时核对图中的组件、端口和方法与文字材料是否一致。

## 第14周概要设计材料

| 材料 | 内容 |
|---|---|
| [概要设计说明书](overview-design.md) | 技术栈、总体架构、模块划分、数据设计、安全、外部集成、非功能设计和需求追溯 |
| [API 接口契约](api-contract.md) | 接口约定、权限、错误码、幂等、分页及核心接口清单 |
| [图片与公开区域接口约定](media-area-contract.md) | #28 上传、访问、绑定及区域隐私规则 |
| [OpenAPI 源文件](../../api/openapi.yaml) | 可被 Swagger Editor、IDE 和代码生成工具读取的接口定义 |
| [ADR-001](../adr/ADR-001-modular-monolith.md) | 选择 Spring Modulith 模块化核心系统的背景、备选方案和影响 |
| [ADR-002](../adr/ADR-002-outbox-notification-service.md) | 使用 Outbox、RabbitMQ 和通知微服务的决策与约束 |
| [系统架构图](../../models/architecture-overview.mmd) | 客户端、业务模块、数据层和外部服务关系 |
| [数据库 ER 图](../../models/database-er.mmd) | 账号、动物、喂养、救助、领养、社区及支撑表关系 |
| [复核记录](review-notes.md) | 已修正的不一致、基线前待确认事项和评审顺序 |

## 评审重点

1. 架构和模块是否覆盖需求规格中的六个业务领域。
2. 数据关系能否支持审核、暂停、恢复、试养、退养和审计等关键路径。
3. API 是否明确身份、权限、状态前置条件、错误响应和幂等要求。
4. 精确位置、联系方式、领养材料和医疗信息是否按最小权限处理。
5. 外部地图、通知和对象存储失败时，核心业务能否继续完成。
6. Spring Modulith、Redis、RabbitMQ 和可观测性是否都有明确场景和分期实现计划。

## 预览

Mermaid 文件可以在 VS Code Mermaid 插件或 Mermaid Live Editor 中查看，也可以使用 Mermaid CLI 导出：

```sh
npx @mermaid-js/mermaid-cli -i models/architecture-overview.mmd -o models/rendered/architecture-overview.svg
npx @mermaid-js/mermaid-cli -i models/database-er.mmd -o models/rendered/database-er.svg
```
