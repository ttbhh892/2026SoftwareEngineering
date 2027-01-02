# 需求追溯矩阵 V2.1

本矩阵建立“需求 → 用例 → 分析类 → 行为模型”的第13周端到端追溯关系。设计阶段继续增加架构/接口编号，测试阶段继续增加测试用例编号。模型文件均位于 `models/`，类职责见 [CRC卡](../analysis/crc-cards.md)，三个核心用例的正文见 [详细用例说明](../analysis/detailed-use-cases.md)。

## 1. 功能需求追溯

| 需求范围 | 对应用例 | 主要分析类 | 活动/状态模型 | 顺序/结构模型 |
|---|---|---|---|---|
| FR-AUTH-01～02 | UC-01 | `UserAccount` | 总用例图 | `seq-uc01-register-login.mmd`、`class-model.mmd` |
| FR-AUTH-03～04 | UC-02 | `VolunteerApplication`、`UserAccount` | `state-volunteer-application.mmd` | `seq-uc02-volunteer-application.mmd` |
| FR-AUTH-05 | UC-10 | `UserAccount`、`AuditLog` | 总用例图 | `seq-uc10-admin-user-management.mmd`、[#34 实现和测试](../development/account-workflow.md) |
| FR-AUTH-06～07 | UC-17、UC-25 | `UserRestriction`、`ModerationRecord` | `state-content-report.mmd` | `seq-uc17-content-moderation.mmd`、`class-community.mmd` |
| FR-ANIMAL-01～03 | UC-03 | `AnimalClue`、`VerificationTask` | `activity-uc03-animal-clue-review.mmd`、`state-animal-clue.mmd` | `seq-uc03-animal-clue-review.mmd` |
| FR-ANIMAL-04～07 | UC-11、UC-19 | `DuplicateCandidate`、`AnimalMergeRecord`、`Animal` | `state-animal-clue.mmd` | `seq-uc11-animal-dedup-merge.mmd`、`class-animal-feeding.mmd` |
| FR-ANIMAL-08～10 | UC-18 | `AnimalObservation`、`Animal`、`ActivityArea` | `state-animal-profile.mmd` | `class-animal-feeding.mmd` |
| FR-FEED-01～04 | UC-04、UC-21 | `FeedingPlan`、`FeedingAssignment` | `activity-uc04-create-feeding-plan.mmd`、`state-feeding-plan.mmd` | `seq-uc04-create-feeding-plan.mmd` |
| FR-FEED-05～08 | UC-05、UC-22 | `FeedingPlan`、`FeedingRecord`、`AnimalObservation` | `state-feeding-plan.mmd` | `seq-uc05-complete-feeding.mmd`、`class-animal-feeding.mmd` |
| FR-RESCUE-01～03 | UC-06 | `RescueClue`、`RescueCase`、`RescueAssessment` | `state-rescue-case.mmd` | `seq-uc06-rescue-clue-to-case.mmd` |
| FR-RESCUE-04～07 | UC-07 | `RescueTask`、`TaskParticipant`、`RescueProgress` | `activity-uc07-rescue-collaboration.mmd`、`state-rescue-task.mmd` | `seq-uc07-rescue-collaboration.mmd` |
| FR-RESCUE-08 | UC-20 | `ResourceRequest`、`RescueCase` | 总用例图 | `class-rescue.mmd` |
| FR-RESCUE-09～11 | UC-12 | `MedicalRecord`、`FosterPlacement`、`RescueCase` | `state-rescue-case.mmd` | `seq-uc12-rescue-medical-foster.mmd` |
| FR-ADOPT-01～04 | UC-08 | `AdoptionListing`、`AdoptionApplication`、`AdoptionInterview`、`HomeAssessment` | `state-adoption-application.mmd` | `seq-uc08-adoption-review.mmd` |
| FR-ADOPT-05～06 | UC-09 | `AdoptionHandover`、`TrialAdoption` | `state-adoption-application.mmd` | `seq-uc09-adoption-handover.mmd` |
| FR-ADOPT-07～10 | UC-13、UC-23 | `TrialAdoption`、`AdoptionFollowUp`、`ReturnRecord` | `state-trial-adoption.mmd` | `seq-uc13-trial-adoption-followup.mmd`、`class-adoption.mmd` |
| FR-ADOPT-11 | UC-09、UC-13 | `AdoptionApplication`、`AdoptionListing` | `state-adoption-application.mmd` | `seq-uc09-adoption-handover.mmd`、`seq-uc13-trial-adoption-followup.mmd` |
| FR-COMM-01～02 | UC-14、UC-24 | `CommunityPost`、`PostMedia`、`Topic`、`Animal` | `state-community-post.mmd` | `seq-uc14-community-post.mmd` |
| FR-COMM-03～04 | UC-15 | `AdoptionDiary`、`TrialAdoption`、`CommunityPost` | `state-community-post.mmd` | `seq-uc15-adoption-diary.mmd` |
| FR-COMM-05～07 | UC-16 | `Comment`、`PostReaction`、`Favorite`、`AnimalFollow` | 总用例图 | `seq-uc16-community-interaction.mmd` |
| FR-COMM-08～11 | UC-17、UC-25 | `ContentReport`、`ModerationRecord`、`UserRestriction` | `state-content-report.mmd`、`state-community-post.mmd` | `seq-uc17-content-moderation.mmd`、`class-community.mmd` |
| FR-SYS-01～02 | UC-26 | `Notification` | 各关键状态变化 | 各核心顺序图中的通知参与者、`class-model.mmd` |
| FR-SYS-03 | UC-18及各业务查询 | `Animal`、`ActivityArea`、各领域聚合 | 总用例图 | 5张类图 |
| FR-SYS-04 | UC-02～25的关键操作 | `AuditLog`、各领域类 | 各状态图 | 总类图及关键顺序图 |
| FR-SYS-05 | UC-01～26 | 各领域聚合根 | 各状态图中的合法迁移 | 17张顺序图中的校验/事务分支 |

## 2. 非功能与安全需求追溯

| 需求 | 分析阶段落实方式 | 主要证据 | 后续验证方式 |
|---|---|---|---|
| SEC-01 | 密码只以哈希表示，认证职责归属账号类 | `class-model.mmd`、UC-01顺序图 | 代码审查、登录安全测试 |
| SEC-02 | 敏感位置、联系方式和材料按角色/对象过滤 | SRS业务规则4/14、UC-03/07详细用例 | 越权接口测试 |
| SEC-03 | 媒体类负责类型、大小、文件头和EXIF处理 | CRC卡`MediaFile`、UC-03顺序图 | 恶意文件与EXIF测试 |
| SEC-04 | 对高频入口提出限流约束 | SRS安全要求 | 接口限流测试 |
| SEC-05～06 | 关键操作与删除行为保留独立审计证据 | CRC卡`AuditLog`、内容审核模型 | 审计完整性测试 |
| SEC-07 | 密钥和隐私不得进入仓库或AI提示词 | SRS安全要求 | 仓库扫描、人工检查 |
| NFR-01 | 核心流程限制页面层级并给出明确失败原因 | 3个详细用例及活动图 | 可用性走查 |
| NFR-02 | 系统形式明确为响应式Web | SRS文档头与范围 | Chrome/Edge/移动端兼容测试 |
| NFR-03 | 普通列表响应目标≤2秒 | SRS NFR-03 | 性能测试报告 |
| NFR-04 | 关键迁移、并发与幂等异常均有明确处理 | 详细用例异常流程、状态图、顺序图 | 并发与故障测试 |
| NFR-05 | 六个领域模块及支撑能力边界清楚 | 总类图、4张专题类图、CRC卡 | 架构评审 |
| NFR-06 | 关键实体保留状态历史和审计记录 | CRC卡、状态图、`AuditLog` | 追溯抽查 |
| NFR-07 | 业务规则同时描述正常和异常路径 | 详细用例、活动图和状态图 | 测试追溯矩阵 |
| NFR-08 | 通知重试、档案恢复、救助重开 | SRS外部集成、档案/救助状态图 | 恢复性测试 |

## 3. 用例覆盖检查

| 用例范围 | 覆盖证据 |
|---|---|
| UC-01～UC-17 | 均有对应顺序图；UC-03/04/07另有详细用例和活动图 |
| UC-18～UC-26 | 总用例图、专题类图、相关状态图以及上表对应需求行 |
| UC-01～UC-26 | 全部出现在 `models/use-case-overview.mmd`，且每个用例至少关联一名参与者 |

## 4. 维护规则

1. 新增或修改FR/NFR时，必须在同一PR中更新本矩阵。
2. 模型文件重命名时，必须修复本矩阵、模型README和详细用例中的链接。
3. 第14周加入“架构组件、数据库实体、API编号”列；测试阶段加入“测试用例编号、测试结果”列。
4. 任何无法追溯到需求或用例的模型元素应删除、解释或补充需求来源。

## 5. 动物模块初始实现追溯（#21，#22/#23准备，历史记录）

| 需求/用例 | 本轮实现与证据 | 边界 |
|---|---|---|
| FR-ANIMAL-09/10、UC-18、#21 | AnimalPublicQuery、AnimalController、AreaQuery、V1503；AnimalIntegrationTests公开过滤/分页/字段白名单 | 观察历史、健康绝育和内部维护仍属#33 |
| FR-ANIMAL-01～03、UC-03、#22 | 线索创建、MINE/VERIFICATION/PENDING_APPROVAL查询、五种核实决定；幂等、角色/归属和版本测试 | 媒体真实实现待#28；独立领取/重提/超期属#32 |
| FR-ANIMAL-05、FR-SYS-04/05、#23 | 管理员新建/关联/退回、species显式确认、V1504审核证据、并发批准/失败回滚测试 | 完整真实图片闭环等待#22/#28，不据测试替身关闭Issue |

本轮对接及验收命令见[成员B动物模块对接说明](../development/member-b-animal-mvp.md)。代码存在不等于GitHub人工评审完成，验收状态以测试记录和PR为准。

## #22/#39 当前实现补充（2027-01-01）

| 需求/任务 | 实现与测试 | 验收边界 |
|---|---|---|
| FR-ANIMAL-01～03、UC-03、#22 | 真实媒体绑定，核实人/管理员授权图片读取；MediaIntegrationTests、RealMediaWorkflowTests | 真实MySQL/MinIO链路通过；独立领取/重提仍属#32，批准仍属#23 |
| FR-RESCUE-01～03、UC-06、#39 | V1507、RescueService、RescueAnimalPort、救助提交/评估/事件页面；RescueIntegrationTests与浏览器记录 | #40～#43未展开；#39待远端CI和非作者评审合并后关闭 |

交付范围、角色与测试结果见[#22/#39验收记录](../development/animalquery-ready-issues.md)。

## 成员 B 救助与社区联调补充（2027-01-02）

| 需求与用例 | 实现及验收证据 |
|---|---|
| FR-RESCUE-04～06、UC-07、#40 | V1510、RescueTaskService、救助事件任务看板。验证资格、并发认领、退出、接手、参与历史与任务现场信息授权。 |
| FR-RESCUE-07、UC-07、#41 | 开始、暂停、恢复、取消已实现。进度、结果验收与事件聚合待开发。 |
| FR-RESCUE-08、UC-20、#43 | V1511、RescueResourceService、救助资源面板。验证申请、管理员审批、出入记录、结算和事务审计。 |
| FR-COMM-01/02/06/11、UC-14、#76/#77 | 动物及救助生产公开引用端口、真实数据库和 Redis 的社区发布、编辑、关注及回滚测试。 |

复跑条件及浏览器证据见[本轮验收记录](../development/member-b-acceptance-20270102.md)。
