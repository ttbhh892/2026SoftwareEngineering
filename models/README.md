# 模型源文件

本目录保存校园流浪动物信息协作平台的分析模型和概要设计模型。模型依据 [需求规约 V2.1](../docs/requirements/SRS-v2.md) 编写；所有源文件使用 Mermaid 文本格式，便于版本比较、PR 评审和重新生成图片。

## 第15周详细设计模型

详细部署图和设计类图见 [models/design](design/README.md)，包括：

- 部署节点、容器、网络、协议和端口；
- 动物线索核实与最终批准的代码组件；
- 救助任务状态机与协作组件；
- Outbox、RabbitMQ、通知幂等和死信处理组件。

## 第14周概要设计模型

| 文件 | 内容 |
|---|---|
| [architecture-overview.mmd](architecture-overview.mmd) | Spring Modulith 核心系统、通知微服务、RabbitMQ、数据层与工程设施关系 |
| [database-er.mmd](database-er.mmd) | 核心领域、Outbox、通知幂等记录和审计数据的 ER 关系 |

以下文件为第13周需求分析模型。

## 总用例图

| 文件 | 内容 |
|---|---|
| [use-case-overview.mmd](use-case-overview.mmd) | 游客、注册用户、志愿者、领养者、审核员、管理员与UC-01～UC-26的完整关系 |

## 活动图

| 文件 | 对应用例 |
|---|---|
| [activity-uc03-animal-clue-review.mmd](activity-uc03-animal-clue-review.mmd) | UC-03 提交并审核动物线索 |
| [activity-uc04-create-feeding-plan.mmd](activity-uc04-create-feeding-plan.mmd) | UC-04 创建喂养计划并检查冲突 |
| [activity-uc07-rescue-collaboration.mmd](activity-uc07-rescue-collaboration.mmd) | UC-07 多名志愿者协同完成救助任务 |

## 类图

| 文件 | 内容 |
|---|---|
| [class-model.mmd](class-model.mmd) | 全局领域总览，覆盖账号、动物、喂养、救助、领养和社区之间的主关系 |
| [class-animal-feeding.mmd](class-animal-feeding.mmd) | 动物线索核实、重复候选、档案合并、观察记录和喂养分工 |
| [class-rescue.mmd](class-rescue.mmd) | 救助事件、评估、子任务、参与者、资源、医疗和临时安置 |
| [class-adoption.mmd](class-adoption.mmd) | 领养申请、沟通、环境核验、交接、试养、回访和退养 |
| [class-community.mmd](class-community.mmd) | 动态、评论、互动、话题、领养日记、举报、审核和用户限制 |

## 状态图

| 文件 | 对象生命周期 |
|---|---|
| [state-animal-clue.mmd](state-animal-clue.mmd) | 动物线索核实、补充、重复识别、建档或关联 |
| [state-animal-profile.mmd](state-animal-profile.mmd) | 动物从关注、救助、康复、试养到领养、失联或归档 |
| [state-volunteer-application.mmd](state-volunteer-application.mmd) | 志愿者申请、培训、启用、暂停和资格撤销 |
| [state-feeding-plan.mmd](state-feeding-plan.mmd) | 喂养计划冲突检查、确认、代班、执行、错过和取消 |
| [state-rescue-case.mmd](state-rescue-case.mmd) | 救助事件核实、评估、分派、医疗、康复、解决和重开 |
| [state-rescue-task.mmd](state-rescue-task.mmd) | 单个救助任务认领、暂停、完成和取消 |
| [state-adoption-application.mmd](state-adoption-application.mmd) | 领养申请从草稿到审核、交接、试养和正式领养 |
| [state-trial-adoption.mmd](state-trial-adoption.mmd) | 试养、回访、延长、正式领养和退养 |
| [state-community-post.mmd](state-community-post.mmd) | 社区动态发布、举报、隐藏、修改、恢复和下架 |
| [state-content-report.mmd](state-content-report.mmd) | 举报受理、证据补充、裁决、申诉和完成 |

## 顺序图

| 文件 | 用例 |
|---|---|
| [seq-uc01-register-login.mmd](seq-uc01-register-login.mmd) | UC-01 用户注册与登录 |
| [seq-uc02-volunteer-application.mmd](seq-uc02-volunteer-application.mmd) | UC-02 志愿者身份申请与审核 |
| [seq-uc03-animal-clue-review.mmd](seq-uc03-animal-clue-review.mmd) | UC-03 动物线索提交与审核 |
| [seq-uc04-create-feeding-plan.mmd](seq-uc04-create-feeding-plan.mmd) | UC-04 创建喂养计划并检查冲突 |
| [seq-uc05-complete-feeding.mmd](seq-uc05-complete-feeding.mmd) | UC-05 完成喂养并登记记录 |
| [seq-uc06-rescue-clue-to-case.mmd](seq-uc06-rescue-clue-to-case.mmd) | UC-06 救助线索核实并建立救助事件 |
| [seq-uc07-rescue-collaboration.mmd](seq-uc07-rescue-collaboration.mmd) | UC-07 多名志愿者协同完成救助任务 |
| [seq-uc08-adoption-review.mmd](seq-uc08-adoption-review.mmd) | UC-08 提交并完成领养评估 |
| [seq-uc09-adoption-handover.mmd](seq-uc09-adoption-handover.mmd) | UC-09 确认交接并开始试养 |
| [seq-uc10-admin-user-management.mmd](seq-uc10-admin-user-management.mmd) | UC-10 禁用或恢复用户账号 |
| [seq-uc11-animal-dedup-merge.mmd](seq-uc11-animal-dedup-merge.mmd) | UC-11 重复动物识别和档案合并 |
| [seq-uc12-rescue-medical-foster.mmd](seq-uc12-rescue-medical-foster.mmd) | UC-12 救助评估、医疗和临时安置 |
| [seq-uc13-trial-adoption-followup.mmd](seq-uc13-trial-adoption-followup.mmd) | UC-13 试养、正式领养、回访和退养 |
| [seq-uc14-community-post.mmd](seq-uc14-community-post.mmd) | UC-14 发布社区动态 |
| [seq-uc15-adoption-diary.mmd](seq-uc15-adoption-diary.mmd) | UC-15 发布经过身份校验的领养日记 |
| [seq-uc16-community-interaction.mmd](seq-uc16-community-interaction.mmd) | UC-16 评论、点赞、收藏和关注动物 |
| [seq-uc17-content-moderation.mmd](seq-uc17-content-moderation.mmd) | UC-17 举报并审核社区内容 |

## 建模约定

- 类标识符、字段名和方法名使用英文，显示名称与字段说明使用中文。
- 总类图只表达跨模块主关系；专题类图补充关联类和业务细节，避免一张图过度拥挤。
- 状态图必须包含正常路径、取消或拒绝路径以及可以恢复的异常路径。
- 顺序图每张对应一个用例，包含权限校验、失败分支、事务边界或通知联动。
- 类图停留在分析层，不直接等同于数据库表、Controller 或 ORM 实体。
- 需求、用例与模型对应关系见 [追溯矩阵 V2.1](../docs/requirements/traceability-v2.md)。
- 分析类职责和协作者见 [CRC卡](../docs/analysis/crc-cards.md)，三个核心流程正文见 [详细用例](../docs/analysis/detailed-use-cases.md)。
- 第13周检查结论和问题关闭情况见 [分析模型评审记录](../docs/analysis/week13-analysis-review.md)。

## 预览

使用支持 Mermaid 的编辑器打开 `.mmd`，或使用 Mermaid CLI 导出 SVG：

```sh
npx @mermaid-js/mermaid-cli -i models/use-case-overview.mmd -o models/rendered/use-case-overview.svg
npx @mermaid-js/mermaid-cli -i models/activity-uc03-animal-clue-review.mmd -o models/rendered/activity-uc03-animal-clue-review.svg
npx @mermaid-js/mermaid-cli -i models/class-model.mmd -o models/rendered/class-model.svg
npx @mermaid-js/mermaid-cli -i models/state-rescue-case.mmd -o models/rendered/state-rescue-case.svg
npx @mermaid-js/mermaid-cli -i models/seq-uc17-content-moderation.mmd -o models/rendered/seq-uc17-content-moderation.svg
```
