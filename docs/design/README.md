# 第14周概要设计材料

本目录保存校园流浪动物信息协作平台第14周概要设计交付物。设计输入为 `REQ-BASELINE-V2.1`，设计方案在本分支 PR 获得非作者成员批准后成为 `DESIGN-BASELINE-V1.0`。

## 交付物

| 材料 | 内容 |
|---|---|
| [概要设计说明书](overview-design.md) | 技术栈、总体架构、模块划分、数据设计、安全、外部集成、非功能设计和需求追溯 |
| [API 接口契约](api-contract.md) | 接口约定、权限、错误码、幂等、分页及核心接口清单 |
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
