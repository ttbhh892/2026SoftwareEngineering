# 分析类 CRC 卡

CRC（Class–Responsibility–Collaborator）卡用于从业务职责出发校验分析类，不等同于数据库表或框架中的实体类。本文件选择22个核心分析类，超过课程要求的15个分析类。

## 账号与权限

| 类（英文/中文） | 主要职责 | 主要协作者 |
|---|---|---|
| `UserAccount` 用户账号 | 保存身份与账号状态；完成认证；提供角色和对象归属判断；维护公开资料 | `VolunteerApplication`、`UserRestriction`、`AuditLog` |
| `VolunteerApplication` 志愿者申请 | 记录申请材料、能力标签和审核过程；处理补充、通过与拒绝 | `UserAccount`、`AuditLog`、`Notification` |
| `UserRestriction` 用户限制 | 表示禁言、禁发或账号限制；判断限制是否生效与到期 | `UserAccount`、`ModerationRecord`、`AuditLog` |

## 动物档案与喂养

| 类（英文/中文） | 主要职责 | 主要协作者 |
|---|---|---|
| `AnimalClue` 动物线索 | 保存未经确认的发现信息；驱动补充、拒绝、建档或关联流程 | `VerificationTask`、`DuplicateCandidate`、`Animal` |
| `VerificationTask` 线索核实任务 | 分配核实人；记录现场核实、补充要求和结论 | `AnimalClue`、`UserAccount`、`AuditLog` |
| `DuplicateCandidate` 疑似重复候选 | 保存匹配对象、依据与置信信息；供人工判断，不自动合并 | `AnimalClue`、`Animal`、`AnimalMergeRecord` |
| `Animal` 动物档案 | 维护可信身份、健康和生命周期状态；作为喂养、救助、领养和社区的共同对象 | `AnimalObservation`、`FeedingPlan`、`RescueCase`、`AdoptionListing` |
| `AnimalMergeRecord` 档案合并记录 | 记录来源档案、目标档案、字段取舍与原因；支持错误合并恢复 | `Animal`、`AuditLog` |
| `AnimalObservation` 动物观察记录 | 保存健康、绝育、出没和异常事实；必要时触发救助线索 | `Animal`、`ActivityArea`、`RescueClue` |
| `ActivityArea` 活动区域 | 保存模糊区域和授权级别；避免公开精确实时位置 | `Animal`、`AnimalClue`、`FeedingPlan` |
| `FeedingPlan` 喂养计划 | 管理单次/周期安排；检测时间、人员和食物冲突；维护计划状态 | `Animal`、`FeedingAssignment`、`FeedingRecord`、`Notification` |
| `FeedingAssignment` 喂养分工 | 保存负责人、代班人与确认关系；处理请假和代班 | `FeedingPlan`、`UserAccount` |
| `FeedingRecord` 喂养记录 | 保存实际执行结果、数量、照片和动物状态；触发异常观察 | `FeedingPlan`、`AnimalObservation`、`MediaFile` |

## 救助协作

| 类（英文/中文） | 主要职责 | 主要协作者 |
|---|---|---|
| `RescueCase` 救助事件 | 表示完整救助目标；汇总评估、任务、医疗、安置和最终结论 | `Animal`、`RescueAssessment`、`RescueTask`、`MedicalRecord` |
| `RescueTask` 救助任务 | 表示可分派工作；控制认领、执行、暂停、恢复、验收和取消 | `RescueCase`、`TaskParticipant`、`RescueProgress`、`ResourceRequest` |
| `TaskParticipant` 任务参与 | 保存负责人/参与者、加入退出时间和贡献；校验能力要求 | `RescueTask`、`UserAccount` |
| `ResourceRequest` 救助资源申请 | 描述车辆、笼具、药品等需求；记录审批和实际使用 | `RescueTask`、`UserAccount`、`AuditLog` |
| `MedicalRecord` 医疗记录 | 保存机构、检查事实、专业建议和康复状态，不生成自动诊断 | `RescueCase`、`Animal`、`MediaFile` |
| `FosterPlacement` 临时安置 | 记录照料人、起止时间、交接和结束原因 | `RescueCase`、`UserAccount`、`Animal` |

## 领养与社区

| 类（英文/中文） | 主要职责 | 主要协作者 |
|---|---|---|
| `AdoptionApplication` 领养申请 | 管理申请、补充、沟通、环境核验、审批和关闭状态 | `AdoptionListing`、`AdoptionInterview`、`HomeAssessment`、`Notification` |
| `TrialAdoption` 试养记录 | 在实际交接后管理试养、延期、正式领养或终止 | `AdoptionHandover`、`AdoptionFollowUp`、`ReturnRecord`、`Animal` |
| `CommunityPost` 社区动态 | 管理正文、媒体、话题、可见范围和发布状态；关联动物/救助/领养 | `UserAccount`、`Animal`、`Comment`、`ContentReport` |
| `AdoptionDiary` 领养日记 | 校验有效领养关系；记录领养后日常并控制可见范围 | `CommunityPost`、`TrialAdoption`、`Animal` |
| `ContentReport` 内容举报 | 接收不实、隐私或伤害风险举报；维护受理、补证、裁决和申诉状态 | `CommunityPost`、`Comment`、`ModerationRecord`、`UserAccount` |
| `ModerationRecord` 内容审核记录 | 保存审核人、证据、决定与理由；触发内容恢复/隐藏及用户限制 | `ContentReport`、`CommunityPost`、`UserRestriction`、`AuditLog` |

## 跨模块支撑类

| 类（英文/中文） | 主要职责 | 主要协作者 |
|---|---|---|
| `Notification` 业务通知 | 保存站内通知；通过网关发送外部通知；失败时重试且不回滚主业务 | 各领域类、`UserAccount` |
| `AuditLog` 操作日志 | 记录关键操作的主体、对象、时间、结果和原因；提供事后追溯 | `UserAccount`、各受审计领域类 |
| `MediaFile` 媒体文件 | 校验类型和大小；删除EXIF定位；按权限生成访问地址 | `AnimalClue`、`FeedingRecord`、`CommunityPost` |

## CRC 一致性检查

- 每个类只有清晰的业务职责，没有出现“万能管理类”。
- 救助事件与可分派任务、领养申请与实际试养、普通动态与领养日记均已分离。
- `Notification`、`AuditLog`、`MediaFile` 是跨模块支撑类，但不拥有领域状态决策权。
- CRC 卡中的类均可在总类图或专题类图中找到；后续若删除/新增分析类，必须同步修改本表和追溯矩阵。
