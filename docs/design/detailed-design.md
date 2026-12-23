# 校园流浪动物信息协作平台详细设计说明书

- **版本：** V1.0
- **日期：** 2026-12-23
- **状态：** 第15周评审稿
- **设计基线：** `DESIGN-BASELINE-V1.0`
- **需求输入：** [需求规格说明 V2.1](../requirements/SRS-v2.md)
- **接口输入：** [OpenAPI 3.0 契约](../../api/openapi.yaml)

## 1. 目的与适用范围

本文把第14周概要设计进一步细化为可直接指导编码的模块、类职责、事务、权限、状态迁移和异常处理方案。核心系统采用 Spring Boot 3 与 Spring Modulith，通知能力通过 Outbox、RabbitMQ 和独立通知服务实现。

当前 OpenAPI 定义的是首批核心接口，不等于需求规格中的全部用例。本文对已经进入 OpenAPI 的功能给出可实现到类和事务边界的设计；喂养代班、资源申请、医疗安置、领养回访退养、社区互动、文件上传和账号禁用等未展开接口列入后续迭代，不在本文中虚构 HTTP 契约。

### 1.1 文档优先级

1. 已生效的需求基线决定系统应实现的业务能力。
2. OpenAPI 决定当前核心 HTTP 接口的路径、请求和响应格式。
3. 本文决定代码组织、事务边界和内部协作方式。
4. 如果三者存在冲突，先记录需求变更，不在实现中静默选择一种解释。

动物线索管理员最终批准、救助任务验收和取消属于第14周设计细化，目前应在实现前同步到需求变更记录。

## 2. 代码与部署单元

仓库建议采用前后端与通知服务分目录组织：

```text
frontend/                 Vue 3 用户端和管理后台
backend/                  Spring Modulith 核心系统
notification-service/     独立通知服务
deploy/                   Docker Compose、Nginx和观测配置
docs/                     需求、设计和计划
models/                   Mermaid模型源文件
```

核心系统包结构：

```text
com.campus.animal
├── CampusAnimalApplication
├── auth
├── animal
├── feeding
├── rescue
├── adoption
├── community
└── support
```

每个业务模块内部采用相同结构：

```text
<module>/
├── api/              允许其他模块依赖的接口、命令和事件
├── web/              Controller和HTTP DTO
├── application/      用例编排、事务入口和权限检查
├── domain/           聚合、状态规则、领域服务和仓储接口
└── infrastructure/   MyBatis映射、外部网关和技术实现
```

`domain` 和 `application` 不依赖 `web`；其他业务模块不能引用本模块的 `infrastructure`。Spring Modulith 或 ArchUnit 测试负责检查这些依赖规则。

## 3. 分层职责

| 层次 | 允许的职责 | 禁止的职责 |
|---|---|---|
| Controller | 参数绑定、Bean Validation、读取当前用户、调用一个应用服务、映射HTTP状态 | 编写状态迁移、直接调用Mapper、拼接敏感字段 |
| Application Service | 权限与对象归属检查、用例编排、事务控制、幂等、审计和Outbox写入 | 保存框架请求对象、绕过领域规则修改状态 |
| Domain | 聚合不变量、状态迁移、冲突判断和领域计算 | 依赖Spring MVC、数据库或消息中间件 |
| Repository | 按聚合读写、乐观锁和查询投影 | 承担权限判断或跨模块业务编排 |
| Gateway/Adapter | Redis、MinIO、地图、RabbitMQ和邮件的技术适配 | 决定核心业务是否成功 |

所有修改状态的用例必须从 Application Service 进入事务。Controller 不接收任意目标 `status`，而是调用 `review`、`approve`、`start`、`pause`、`complete` 等业务动作。

## 4. 模块详细设计

### 4.1 账号与权限模块 `auth`

| 组件 | 类型 | 职责 |
|---|---|---|
| `AuthController` | Controller | `/auth/register`、`/auth/login` |
| `VolunteerApplicationController` | Controller | 志愿者申请和管理员审核入口 |
| `AuthApplicationService` | Application Service | 注册、登录、密码验证、令牌签发 |
| `VolunteerApplicationService` | Application Service | 申请提交、补充、通过和拒绝 |
| `User` | 聚合 | 账号状态、昵称、联系方式密文和版本 |
| `VolunteerApplication` | 聚合 | 能力标签、审核状态和审核人 |
| `PasswordEncoder` | Domain Port | 自适应密码哈希接口 |
| `TokenService` | Domain Port | 访问令牌与刷新令牌签发、校验和撤销 |

注册时先按规范化用户名查询唯一性，再保存密码哈希。登录失败只返回统一认证错误，不暴露账号是否存在。账号禁用后通过 Redis 会话版本或撤销集合使现有令牌失效。

权限采用“RBAC + 对象归属 + 状态前置条件”三层检查：角色允许进入用例，对象归属决定是否能查看或修改该记录，状态机决定当前是否允许执行动作。

### 4.2 动物档案模块 `animal`

| 组件 | 类型 | 职责 |
|---|---|---|
| `AnimalClueController` | Controller | 线索提交、列表、核实和管理员批准 |
| `AnimalController` | Controller | 公开档案查询和档案合并 |
| `AnimalClueApplicationService` | Application Service | 提交、核实建议、最终批准和审计 |
| `AnimalMergeApplicationService` | Application Service | 合并重复档案并保存可恢复记录 |
| `AnimalClue` | 聚合 | 线索状态、核实建议、目标档案和版本 |
| `Animal` | 聚合 | 动物公开信息、活动区域和生命周期状态 |
| `DuplicateCandidateService` | Domain Service | 依据区域、时间、外观生成疑似重复候选 |
| `AnimalPublicQuery` | Query Service | 生成移除敏感字段的公开查询投影 |

公开档案只返回模糊区域名称，不加载或序列化精确坐标。重复候选只作为人工判断依据，不能自动合并。档案合并保存来源档案、目标档案、字段取舍、原因和操作者；恢复功能以后续专用接口实现。

### 4.3 喂养模块 `feeding`

| 组件 | 类型 | 职责 |
|---|---|---|
| `FeedingPlanController` | Controller | 创建计划、登记完成结果 |
| `FeedingPlanApplicationService` | Application Service | 资格校验、冲突检查、计划创建和完成 |
| `FeedingPlan` | 聚合 | 计划时间、食物、数量、负责人、周期规则和状态 |
| `FeedingConflictService` | Domain Service | 检查动物时间重叠、人员冲突和食物禁忌 |
| `FeedingRecord` | 实体 | 每次实际执行的时间、食物、数量、状态和说明 |

一个周期计划可产生多条执行记录。完成接口按计划版本执行乐观锁，执行人必须是负责人或已确认代班人。发现健康异常时先保存喂养记录，再由应用事件触发后续救助线索，不能因为后续流程失败而丢失执行记录。

### 4.4 救助模块 `rescue`

| 组件 | 类型 | 职责 |
|---|---|---|
| `RescueCaseController` | Controller | 建立救助事件、创建子任务 |
| `RescueTaskController` | Controller | 加入、开始、进度、退出、暂停和提交结果 |
| `AdminRescueTaskController` | Controller | 安排接手人、恢复、验收和取消 |
| `RescueCaseApplicationService` | Application Service | 事件创建、任务拆分和事件状态汇总 |
| `RescueTaskApplicationService` | Application Service | 任务全生命周期编排 |
| `RescueCase` | 聚合 | 紧急程度、负责人和事件状态 |
| `RescueTask` | 聚合 | 类型、能力要求、负责人、状态和版本 |
| `TaskParticipant` | 实体 | 加入、退出时间和贡献记录 |
| `RescueProgress` | 实体 | 进度内容、附件、作者和时间 |
| `VolunteerCapabilityPolicy` | Domain Service | 判断志愿者是否满足任务能力要求 |

任务聚合负责状态迁移，参与者和进度不能绕过任务聚合单独改变任务状态。事件是否可以结案由所有必要任务的结果共同决定。

### 4.5 领养模块 `adoption`

| 组件 | 类型 | 职责 |
|---|---|---|
| `AdoptionApplicationController` | Controller | 提交申请、审核、交接和试养决定 |
| `AdoptionApplicationService` | Application Service | 审核、交接、关闭竞争申请、建立试养 |
| `AdoptionApplication` | 聚合 | 申请资料密文、审核过程、状态和版本 |
| `TrialAdoption` | 聚合 | 试养开始、预计结束、决定和问题记录 |
| `AdoptionEligibilityPolicy` | Domain Service | 检查动物状态、申请人资格和重复申请 |

审核通过不等于完成领养。交接事务同时创建试养、更新申请和动物状态，并关闭同一动物的其他未完成申请；相关通知写入 Outbox。任何一步失败都回滚整个本地事务。

### 4.6 社区模块 `community`

| 组件 | 类型 | 职责 |
|---|---|---|
| `CommunityPostController` | Controller | 发布动态、发表评论和举报内容 |
| `ModerationController` | Controller | 审核员作出处置决定 |
| `CommunityPostApplicationService` | Application Service | 发帖、日记资格、可见范围和附件校验 |
| `ModerationApplicationService` | Application Service | 举报受理、隐藏、恢复和用户限制 |
| `CommunityPost` | 聚合 | 类型、动物关联、内容、可见范围和状态 |
| `ContentReport` | 聚合 | 举报目标、原因、状态和审核结果 |
| `ContentVisibilityPolicy` | Domain Service | 按用户身份与关系过滤帖子 |

`ADOPTION_DIARY` 必须校验作者和动物存在有效领养关系。公开内容不能出现精确位置；图片进入业务记录前由文件模块校验MIME、大小并清除EXIF。内容删除采用业务状态隐藏，审计证据继续保留。

### 4.7 支撑模块 `support`

| 组件 | 职责 |
|---|---|
| `IdempotencyService` | 以用户、接口和幂等键定位首次请求，校验请求摘要并复用结果 |
| `AuditService` | 记录操作者、对象、动作、结果、原因和请求ID |
| `OutboxService` | 在业务事务中写入版本化事件 |
| `OutboxPublisher` | 锁定待发布事件、发送RabbitMQ、记录发布结果和重试 |
| `FileStorageGateway` | MinIO上传、授权访问和删除接口 |
| `AreaMapGateway` | 地图与活动区域适配，不向公共DTO暴露精确位置 |
| `RequestContext` | 保存当前用户、角色、请求ID和Trace ID |

### 4.8 通知服务 `notification-service`

通知服务独立部署，不连接核心业务数据库。`NotificationConsumer` 消费版本化事件，先按 `eventId` 查询消费记录，已处理则直接确认；未处理时在本地事务中生成通知和消费记录。邮件发送失败不删除站内通知，进入重试队列；超过阈值进入死信队列并保留人工补发入口。

## 5. 核心用例实现流程

### 5.1 提交、核实并批准动物线索

#### 提交 `POST /animal-clues`

1. Controller校验 `areaId`、`appearance`、`foundAt` 和最多9个 `mediaIds`。
2. `IdempotencyService` 以“当前用户 + 路径 + Idempotency-Key”读取记录。
3. 若同一键请求摘要不同，返回 `409 DUPLICATE_REQUEST`；相同则返回首次结果。
4. 校验活动区域存在、附件归当前用户且已完成安全检查。
5. 创建 `AnimalClue(PENDING_VERIFICATION)` 并保存。
6. 写审计记录和通知Outbox，提交事务后返回 `201 ResourceRef`。

#### 核实建议 `POST /animal-clues/{id}/review`

1. 校验操作者为志愿者或管理员，线索处于允许核实的状态。
2. 按请求 `version` 执行乐观锁。
3. `REQUEST_MORE_INFO` 进入待补充；`REJECT` 进入拒绝；`MARK_EXPIRED` 进入失效。
4. `RECOMMEND_CREATE_ANIMAL` 或 `RECOMMEND_LINK_ANIMAL` 只保存建议，不建立正式档案。
5. 关联建议必须提供存在且未归档的 `targetAnimalId`。

#### 最终批准 `POST /admin/animal-clues/{id}/approve`

1. 只允许管理员操作，并再次读取最新线索版本。
2. `APPROVE_CREATE_ANIMAL` 创建新动物档案并关联线索。
3. `APPROVE_LINK_ANIMAL` 校验目标档案后建立关联。
4. `RETURN_FOR_REVIEW` 退回核实并保存原因。
5. 业务记录、审计和Outbox在同一本地事务内提交。

### 5.2 救助任务生命周期

| 当前状态 | 接口动作 | 目标状态 | 关键校验 |
|---|---|---|---|
| `WAITING` | `join` | `CLAIMED` | 志愿者能力满足，任务未结束 |
| `CLAIMED` | `start` | `IN_PROGRESS` | 当前用户为负责人，版本一致 |
| `CLAIMED` | 最后一人`leave` | `WAITING` | 保存退出时间，不删除参与历史 |
| `IN_PROGRESS` | `progress` | 不变 | 当前用户为有效参与者 |
| `IN_PROGRESS` | `pause` | `PAUSED` | 负责人提交非空原因 |
| `IN_PROGRESS` | 最后一人`leave` | `PAUSED` | 等待管理员协调接手 |
| `PAUSED` | `assign`或`resume` | `IN_PROGRESS` | 管理员操作，存在符合能力的接手人 |
| `IN_PROGRESS` | `submit-result` | `PENDING_REVIEW` | 已有结果或进度，版本一致 |
| `PENDING_REVIEW` | `review-result: APPROVE` | `COMPLETED` | 管理员验收并记录理由 |
| `PENDING_REVIEW` | `review-result: RETURN_FOR_WORK` | `IN_PROGRESS` | 管理员说明退回原因 |
| 任一未结束状态 | `cancel` | `CANCELLED` | 管理员说明原因，保留历史 |

所有动作先按主键和版本读取任务，再校验角色、参与关系和状态。更新语句包含 `WHERE id = ? AND version = ?`；影响行数为0时返回 `409 STATE_CONFLICT`。完成或取消后禁止加入、退出和修改进度。

### 5.3 领养交接与试养决定

交接接口要求申请处于审核通过/待交接状态，管理员提供开始时间、预计结束时间和版本。事务内依次锁定申请、动物和竞争申请，创建 `TrialAdoption`，更新动物为试养中，关闭其他未完成申请并写Outbox。试养结束接口按 `FORMAL_ADOPTION`、`EXTEND` 或 `RETURN`执行；延长必须提供新结束时间，退回必须恢复动物可继续救助或领养的合理状态。

### 5.4 社区发布与举报处置

发布动态前校验用户未被限制、动物存在、附件安全和内容可见范围。领养日记额外校验领养关系。举报使用举报人、目标类型和目标ID控制重复提交。审核决定写入 `ModerationRecord`，内容处置和用户限制分别保存，便于只恢复内容而不错误解除其他限制。

## 6. 事务、一致性与并发

| 场景 | 事务边界 | 并发策略 |
|---|---|---|
| 线索批准建档/关联 | 线索、动物、审计、Outbox | 线索版本乐观锁；创建/关联结果唯一约束 |
| 档案合并 | 来源档案、目标档案、合并记录、审计 | 固定ID顺序加锁，防止相互合并死锁 |
| 喂养完成 | 计划、执行记录、审计、Outbox | 计划版本锁；单次计划完成记录唯一 |
| 救助任务动作 | 任务、参与记录/进度、审计、Outbox | 任务版本锁；有效参与关系唯一 |
| 领养交接 | 申请、试养、动物、竞争申请、Outbox | 申请版本锁；同一动物仅一个有效试养 |
| 内容处置 | 举报、处置记录、帖子/评论、用户限制 | 举报版本锁；同一举报只允许一次当前结论 |

核心业务不使用跨服务分布式事务。通知采用事务Outbox和至少一次投递，消费者必须幂等。缓存更新失败不回滚业务事务，提交后删除缓存；下一次读取回源数据库。

## 7. HTTP、错误和幂等实现

- 所有错误使用 `Error(code, message, requestId, details)`。
- 参数格式错误返回400，未登录401，权限或对象归属失败403，不可感知资源返回404。
- 版本或状态冲突返回409，业务规则不满足返回422，限流返回429。
- 列表只接受 `createdAt,asc` 和 `createdAt,desc`，默认倒序；`size`最大100。
- 幂等记录至少保存用户ID、接口、幂等键、请求摘要、响应状态、响应体和过期时间。
- 日志记录请求ID、接口、耗时和结果码，不记录密码、JWT、完整联系方式和隐私材料。

完整端点到实现组件的对应关系见 [接口实现设计](interface-implementation.md)。

## 8. 缓存、文件和外部服务

Redis只缓存公开动物档案、活动区域投影和短期权限信息，键建议使用 `animal:public:{id}:v1`、`area:public:{id}:v1`。写操作提交后删除相关键，不把Redis作为审核结论或状态事实来源。登录和发帖等限流键包含用户或IP及时间窗口。

MinIO对象默认私有。上传接口完成格式、MIME、大小、病毒/脚本风险和EXIF清理后才返回可关联的 `mediaId`；公开访问通过短期签名URL或受控代理实现。

地图、邮件和对象存储都通过Gateway隔离。外部服务失败时保留核心业务结果并记录可重试任务；只有无法保存核心必需文件时才拒绝业务提交。

## 9. 测试设计

| 测试层级 | 目标 | 示例 |
|---|---|---|
| 领域单元测试 | 每条状态规则至少正常和异常各一条 | 已完成救助任务不能再次加入 |
| 模块测试 | 验证单模块用例和公开接口 | `@ApplicationModuleTest`核实线索审批 |
| 数据集成测试 | 使用真实MySQL验证索引、事务和乐观锁 | 两个管理员并发批准同一线索只有一个成功 |
| 消息集成测试 | 使用RabbitMQ Testcontainer验证Outbox消费 | 同一事件重复投递只生成一条通知 |
| API契约测试 | 验证实现响应符合OpenAPI | 错误格式、必填字段、分页和枚举 |
| 权限测试 | 覆盖角色、对象归属和字段过滤 | 普通用户不能看到精确位置 |

CI至少执行编译、单元测试、模块边界验证、集成测试、OpenAPI校验和镜像构建。首个可运行版本不以覆盖全部接口为条件，但选定的端到端闭环必须通过自动化测试。

## 10. 首批实现范围与后续范围

### 首批必须实现

- 注册登录和志愿者申请基础流程；
- 动物线索提交、核实建议、管理员批准和公开档案查询；
- 救助事件、任务创建、加入、开始、进度、退出、暂停、恢复、结果验收与取消；
- 统一错误、JWT/RBAC、乐观锁、审计和Outbox基础设施；
- Flyway、Docker Compose、健康检查和GitHub Actions。

### 后续按迭代实现

- 喂养代班、错过与重新排期；
- 救助资源、医疗记录和临时安置；
- 领养回访、协助和退养；
- 点赞、收藏、关注和完整社区查询；
- 文件上传、账号禁用和通知已读接口；
- RabbitMQ通知服务、死信补发和完整可观测性。

## 11. 详细设计追溯

| 需求范围 | 当前API | 实现模块/服务 | 核心数据 | 主要验证 |
|---|---|---|---|---|
| FR-AUTH-01～04、07 | `/auth/*`、`/volunteer-applications*` | `auth`、`AuthApplicationService`、`VolunteerApplicationService` | `users`、`roles`、`user_roles`、`volunteer_applications` | 密码、JWT、角色和审核版本冲突 |
| FR-ANIMAL-01～06、09～10 | `/animal-clues*`、`/animals*` | `animal`、`AnimalClueApplicationService`、`AnimalMergeApplicationService` | `animal_clues`、`animals`、`animal_merge_records` | 幂等、管理员批准、合并审计、位置过滤 |
| FR-FEED-01～03、06、08 | `/feeding-plans*` | `feeding`、`FeedingPlanApplicationService` | `feeding_plans`、`feeding_assignments`、`feeding_records` | 能力、冲突、多次执行记录 |
| FR-RESCUE-02～07 | `/rescue-cases*`、`/rescue-tasks*` | `rescue`、`RescueTaskApplicationService` | `rescue_cases`、`rescue_tasks`、`task_participants`、`rescue_progress` | 加入/退出、暂停接手、验收、乐观锁 |
| FR-ADOPT-02～07、11 | `/adoption-applications*`、`/trial-adoptions*` | `adoption`、`AdoptionApplicationService`、`TrialAdoptionService` | `adoption_applications`、`trial_adoptions` | 交接事务、竞争申请关闭、试养决定 |
| FR-COMM-01～04、08～10 | `/community*`、`/moderation*` | `community`、`CommunityPostApplicationService`、`ModerationApplicationService` | `community_posts`、`content_reports`、`moderation_records` | 日记资格、可见范围、举报处置 |
| FR-SYS-01～05、SEC-01～07 | `/notifications`及全部写接口 | `support`、通知服务 | `audit_logs`、`notification_outbox`、`notifications`、`idempotency_records` | 审计、消息幂等、敏感数据、重复请求 |

未列入当前API的需求仍保留在SRS中，并已在[接口实现设计](interface-implementation.md)的覆盖边界和[迭代计划](../planning/iteration-plan.md)中安排后续契约补充。

## 12. 待确认事项

1. 将管理员最终批准线索、救助任务验收和取消规则写入需求变更记录。
2. 确定线索补充超时、试养默认时长和内容自动隐藏阈值。
3. 确认首个可运行版本是否必须包含通知微服务；本文默认先实现Outbox接口，通知服务在核心闭环稳定后接入。
4. 确定生产部署使用单MySQL实例的不同Schema，还是核心库和通知库两个实例。

上述事项未确认前通过配置或接口保留扩展点，不在代码中写死无法追踪的临时值。
