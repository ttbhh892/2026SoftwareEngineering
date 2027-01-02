# 校园流浪动物信息协作平台详细设计说明书

- **版本：** V2.0（实现指导稿）
- **状态：** 待团队评审；描述目标实现，不代表业务代码已经完成
- **需求输入：** [SRS V2.1](../requirements/SRS-v2.md)、[需求追溯矩阵](../requirements/traceability-v2.md)
- **接口输入：** [OpenAPI](../../api/openapi.yaml)、[接口实现设计](interface-implementation.md)
- **数据输入：** [数据库详细设计](database-detailed-design.md)、仓库现有 Flyway 迁移
- **执行计划：** [.github/issue-plan.json](../../.github/issue-plan.json)、[全量任务 #30](https://github.com/ttbhh892/2026SoftwareEngineering/issues/30)
- **部署输入：** [部署详细设计](deployment-design.md)、[部署图](../../models/design/deployment-overview.mmd)

## 1. 阅读方式、范围与约束

本文回答每个模块“做哪些功能、写哪些方法、怎样实现、怎样验证”。实现顺序是：核对需求和状态规则 → 补齐接口契约 → 编写领域规则及测试 → 数据迁移和适配 → 页面联调 → 异常与并发验收。

### 1.1 三种设计标记

- **已有契约：** HTTP 路径、请求和响应已经出现在 OpenAPI；实现必须遵守现有定义。
- **待补契约：** 功能在 SRS 和执行 Issue 中，但尚无完整 HTTP 定义。本文给出内部方法和行为，不虚构一个已经生效的新端点；编码前在同一功能 PR 中补 OpenAPI。
- **实现建议：** 本文提出的内部类、方法、新增字段及约束。除明确列为“现有”的内容外，都应视为待开发，不能作为已经存在的代码调用。

文中方法采用 Java 风格签名。通用参数 `actor: CurrentUser` 表示真实认证用户，`cmd` 表示经过类型转换的业务命令；返回值使用 DTO 或业务结果，不返回持久化实体。为了便于阅读，方法表省略包名及部分泛型。

### 1.2 需求与设计冲突的处理

SRS 决定业务范围，OpenAPI 决定已定义的公开契约，本文决定内部实现方式。三者不一致时先登记变更并评审，不能靠某段伪代码默默修改需求。特别注意：

1. 核实建议与管理员最终批准是两个动作；最终批准、救助任务验收和取消等细化规则须同步到需求基线。
2. 旧分析状态图没有完整区分线索“待批准”；本文按当前设计补出该状态，实现时须同步图源。
3. 志愿者培训、资格撤销、举报申诉等出现在部分分析图中，但 SRS/API 尚未完整规定；它们是待确认扩展，不能当作已经确定的新增交付要求。
4. 本文覆盖全部 26 个用例。MVP 是其中一个功能切片，不等于全部用例完成。
5. 不开发支付募捐、聊天直播、推荐算法、精确实时定位、自动诊断或自动领养决策。

### 1.3 现有代码与待实现部分

| 已有骨架 | 当前可复用内容 | 仍需实现或完善 |
|---|---|---|
| 核心服务 | 启动入口、七个模块包、JWT、登录会话、公开动物接口放行 | 动物等业务模块实现 |
| `support.api` | `CurrentUser`、`AuditPort`、`IdempotencyPort`、`OutboxPort` | 身份和事务已接入，媒体及其他领域端口待对接 |
| Web 支撑 | `ErrorResponse`、`BusinessException`、请求 ID、异常处理 | 已处理401/403和参数错误，其他业务冲突按模块补充 |
| 核心数据库 | `V1000__create_auth_tables.sql`、`V1500__create_support_tables.sql`、`V1501__identity_sessions.sql` | 其他领域表和增量索引 |
| 通知服务 | `EventEnvelope`、通知/消费/死信基础表 | 消费者、发送任务、收件箱鉴权、重试与实际投递 |
| 前端 | 路由、会话状态、请求客户端、示例页面 | 真实页面、类型、Mock/真实切换及业务联调 |

数据库设计中的旧 `V1/V2/…` 命名是历史规划，不能直接添加到已经执行 `V1500` 的共享库中。新增脚本必须高于当前所有已共享版本，并协调并行 PR 的合并顺序。不得修改已执行的历史迁移。

## 2. 工程组织与方法实现约定

### 2.1 目录与分层

```text
backend/src/main/java/com/campus/animal/
  auth/ animal/ feeding/ rescue/ adoption/ community/ support/
  各模块内部：
    api/             跨模块公开接口、事件与只读DTO
    web/             Controller、请求/响应DTO、转换器
    application/     用例服务、事务入口、查询服务
    domain/          聚合、状态、领域规则、仓储接口
    infrastructure/  MyBatis、外部存储、网关适配
frontend/src/features/<业务>/  页面、组件、业务API封装
notification-service/         通知独立应用与独立数据库
```

| 层次 | 具体实现要求 |
|---|---|
| Controller | Bean Validation 校验格式；从安全上下文获取用户；组装 Command；调用一个用例入口；映射 HTTP 结果 |
| Application Service | 权限/归属/状态检查；安排执行顺序；事务；审计与 Outbox；不能接受浏览器自报的操作者身份 |
| Domain | 使用业务方法改变状态；不依赖 HTTP、MyBatis、Redis 或 RabbitMQ；禁止公开任意 `setStatus` |
| Repository | 领域对象和数据库对象转换；按 ID/版本更新；返回受影响行数；不自行判断页面权限 |
| Query Service | 在 SQL 层加入可见范围、排序、分页和字段投影；不能先分页再过滤越权结果 |
| Gateway | 封装 MinIO、地图、邮件等外部调用；定义超时、失败结果和重试边界 |
| Scheduler | 分页获取到期任务；调用应用服务；同样执行状态、唯一约束和事务，不能直接批量覆盖业务状态 |

通过 Spring Modulith 的命名接口暴露 `api` 包（例如 `@NamedInterface("api")`），模块依赖声明到允许的接口。现有只有 `@ApplicationModule`，并不自动使任意嵌套 `api` 包成为可跨模块访问的命名接口；添加能力后必须跑边界测试。

### 2.2 公共类型与入参

| 类型/字段 | 使用约定 |
|---|---|
| `CurrentUser(userId, roles)` | 复用现有 record；能力标签不在该 record 内，通过账号公开查询端口获得 |
| `CreateXxxCommand` / `XxxActionCommand` | 创建与动作分开；版本写在需要保护的修改命令中；上传二进制不放入领域命令 |
| `PageQuery` | `page >= 0`，`1 <= size <= 100`，仅允许约定的排序字段 |
| `ResourceRef` / `StatusResult` | 与 OpenAPI 保持一致；状态变更成功返回新的 `version` |
| `Clock` | 注入时钟；到期、试养、回访等测试不直接依赖系统当前时间 |
| `IdGenerator` | 应用侧生成 BIGINT 主键；数据库唯一约束兜底；不将不可猜测性当作权限控制 |
| `version` | 更新条件含旧版本，成功后加一；0 行更新映射为409，不静默覆盖 |
| 时间 | API 使用 UTC ISO 8601；数据库 UTC `DATETIME(3)`；周期计划额外保存明确的业务时区 |

现有 API 的 ID 为 `integer/int64`。JavaScript 对超出安全整数范围的 BIGINT 会丢精度：生成 TypeScript 类型前必须确认使用无损 JSON 解析，或评审后将所有相关 ID 契约统一为字符串。不能只在前端 `String(已丢精度的number)`。

### 2.3 一个写用例的固定顺序

1. 认证和请求格式校验，确定请求 ID、真实用户与目标资源。
2. 关键创建动作进入幂等执行器；其他动作按版本或业务唯一键防重。
3. 在事务中读取必要数据；涉及竞争关系时按既定锁顺序加锁。
4. 校验角色、对象关系、能力和当前状态。
5. 调用领域方法，保存聚合和必要关联；检查更新行数。
6. 同事务写成功审计和最小 Outbox 事件，不在事务里发邮件或调用 Broker。
7. 提交成功后返回 DTO，再失效缓存；提交失败不能返回成功。
8. 权限拒绝等失败日志在脱敏后独立记录，不能为了保留失败审计而提交半完成业务。

`@Transactional` 放在经 Spring 代理调用的公开入口；同一对象内部自调用不会自动开启新的事务。需要动态事务边界时使用 `TransactionTemplate`。禁止在持有数据库锁期间等待外部 HTTP/文件扫描。

## 3. 账号、身份与权限模块 `auth`

**范围：** UC-01、UC-02、UC-10；FR-AUTH-01～05/07。社区发帖限制在 community，领养者是关系身份，不新增一个可以任意授予的“领养者角色”。

**任务：** MVP #18/#19；后续 #31/#34/#59。负责人 A；首版前端 #24/#26 由 C 配合。

### 3.1 功能与组件

| 功能 | 组件 | 数据/权限 |
|---|---|---|
| 注册、登录、刷新、退出 | `AuthController`、`AuthApplicationService`、`TokenService` | users、会话记录；公开入口仍有参数校验与限流 |
| 本人资料、头像与联系方式 | `ProfileApplicationService` | 仅本人修改；公开 DTO 不含联系方式 |
| 志愿者申请、补充与审核 | `VolunteerApplicationService` | 申请人维护材料；管理员审核；禁止自审 |
| 能力标签 | `VolunteerCapabilityQuery` | 从已通过资格读取 FEEDING/TRANSPORT 等能力，不相信客户端传值 |
| 禁用、恢复、会话撤销 | `UserAdministrationService` | 仅管理员，原因和版本必填，恢复不复活旧会话 |
| 跨模块身份读取 | `CurrentUserProvider`（新增建议）、`UserAccessQuery` | 只暴露用户状态、角色、能力等最小 DTO |

### 3.2 应实现的方法

| 方法（建议签名） | 返回 | 实现步骤 |
|---|---|---|
| `register(RegisterCommand cmd)` | UserResponse | 规范化用户名 → 格式/长度校验 → BCrypt编码 → 插入用户及USER角色；以用户名唯一索引兜底并发，冲突409 |
| `login(LoginCommand cmd)` | TokenResponse | 限流 → 查询用户 → 成熟编码器校验密码 → 检查ACTIVE → 创建会话 → 签发访问/刷新凭据；错误不泄露账号是否存在 |
| `refresh(RefreshCommand cmd)` | TokenResponse | 验证刷新凭据、数据库会话状态与用户状态 → 原子轮换凭据 → 撤销旧刷新凭据；重放拒绝 |
| `logout(CurrentUser actor, SessionCommand cmd)` | void | 只撤销当前用户指定会话；根据撤销策略使访问令牌即时失效；前端同步清理本地状态 |
| `updateProfile(actor, UpdateProfileCommand cmd)` | ProfileResponse | 仅允许昵称/头像/联系方式等白名单字段 → 校验头像归属 → 联系方式保护存储 → 按版本更新 |
| `submit(actor, VolunteerApplyCommand cmd)` | ResourceRef | 锁定申请人记录 → 检查没有处理中申请 → 保存能力申请和原因，进入待审核 |
| `supplement(actor, SupplementCommand cmd)` | StatusResult | 本人且待补充 → 校验新材料归属 → 追加材料历史 → 返回待审核，不覆盖旧证据 |
| `review(actor, ReviewVolunteerCommand cmd)` | StatusResult | ADMIN且非申请人 → 校验版本 → APPROVE/REJECT/REQUEST_MORE_INFO → 审计/事件 |
| `updateCapabilities(actor, CapabilityCommand cmd)` | StatusResult | 管理员维护已审核能力；保存生效时间/原因；使权限缓存失效 |
| `disable(actor, UserStatusCommand cmd)` | StatusResult | 锁用户 → 禁用并提高会话撤销版本/撤销会话 → 同事务审计；不能只阻止下一次登录 |
| `restore(actor, UserStatusCommand cmd)` | StatusResult | 恢复ACTIVE；旧会话仍保持撤销，必须重新登录 |
| `getAccess(userId)` / `hasCapability(userId, code)` | UserAccess / boolean | 仅内部公开端口；按用户状态、资格状态与能力记录计算，不读取浏览器角色数组 |
| `listApplications(actor, query)` / `getMine(actor)` | 分页/详情DTO | 管理员队列或本人视角；WHERE条件限制归属；不返回私密材料的公开URL |

**已有契约：** 注册、登录、刷新、退出、当前身份、资格申请、本人最近一次申请、待审核队列和审核。资料、补充及能力维护须继续补契约。内部资格查询使用 `auth.api.UserAccessPort`。

### 3.3 事务和持久化

注册保存用户与角色使用同事务。资格批准将申请结论、角色/能力、审计、Outbox 一起提交；不能先返回审核通过再异步授予权限。

现有 `volunteer_applications` 没有“同一用户仅一个处理中申请”的唯一约束。建议以申请人行锁串行化提交，并在同事务检查处理中记录；需要数据库额外兜底时新增生成列/活动申请守卫表。重复申请的唯一性不能靠无锁的“先查再插”。

新增迁移须覆盖：会话及刷新凭据摘要、持久化撤销版本、能力关系/有效状态、申请材料与审核历史、头像引用。字段结构尚未实现，不能直接依赖当前 users.version 作为唯一会话版本——修改昵称也可能增加该版本。

UC-10 已按 [#34 账号管理说明](../development/account-workflow.md) 实现，列表使用 V1502 索引，操作历史复用审计表。禁用即时生效的建议方案：核心库持久化会话撤销信息，权限缓存有明确失效规则；登录身份适配在敏感操作中校验当前状态。Redis失效时回源核心库，不能把禁用检查直接跳过。对已进入事务的敏感写操作在事务内再次检查状态并定义与禁用操作的加锁顺序。

### 3.4 页面与验收

页面包括注册登录、本人资料、资格申请/补充/进度、管理员资格与账号管理。登录凭据的存储、刷新和跨站请求防护需要成套设计；若采用 HttpOnly Cookie，必须同时评审 CORS/CSRF，不能沿用“禁用CSRF”的骨架直接上线。

验收至少覆盖：重复用户名；密码错误/过长输入；失效与撤销凭据；刷新凭据轮换；自己审核自己；同时提交两份申请；只给审核员权限却调用禁用账号接口；资料修改夹带roles/status字段。账号敏感失败响应以 OpenAPI 的401等现有约定为准；不得把兄弟文档中“禁用登录403”未经评审直接加入当前只定义401的登录契约。

## 4. 动物线索、档案与治理模块 `animal`

**范围：** UC-03、UC-11、UC-18、UC-19；FR-ANIMAL-01～10。

**任务：** MVP #21/#22/#23；后续 #32/#33/#35/#36；图片 #28，前端 #25/#26。负责人 B。

### 4.1 对象与关键数据

| 对象 | 关键字段（现有设计名） | 补充实现要点 |
|---|---|---|
| AnimalClue | id、reporterId、areaId、animalId、appearance、foundAt、status、version | 新增核实人、核实建议/目标、补充期限及独立历史；待批准时animalId仍未建立正式关系 |
| Animal | id、areaId、displayName、species、appearance、status、version | 不把精确位置直接序列化到公开响应；跨模块改状态必须走公开命令 |
| AnimalObservation | animalId、observerId、observedAt、healthSummary | 增加绝育/观察说明与私密媒体引用；历史追加，不覆盖 |
| AnimalMergeRecord | source/targetAnimalId、fieldDecisions、reason、operatorId | 增加合并前快照、关联迁移映射、恢复状态和版本 |
| ActivityArea | id、publicName、受保护地理信息 | 对外只能查询模糊区域选项；精确区域另行授权 |

### 4.2 应实现的方法

| 类/方法 | 返回 | 实现步骤 |
|---|---|---|
| `AnimalClueApplicationService.create(actor, cmd)` | ResourceRef | 幂等键 → 区域有效 → 媒体安全/归属 → 保存待核实线索、审计和事件 |
| `claim(actor, ClaimClueCommand cmd)` | StatusResult | 志愿者/管理员 → 以状态+版本原子领取 → 记录核实人；重新分派仅管理员且留原因 |
| `supplement(actor, SupplementClueCommand cmd)` | StatusResult | 仅本人待补充 → 保存字段差异和新附件 → 回核实；旧审核材料保留 |
| `review(actor, ReviewClueCommand cmd)` | StatusResult | 合法核实人 → 校验状态/版本 → 补充/拒绝/失效/建议新建或关联，不创建Animal |
| `approve(actor, ApproveClueCommand cmd)` | StatusResult | ADMIN → 读取待批准建议 → 新建/关联/退回 → 保存关联、历史、审计和事件 |
| `expireSupplements(Instant now, int batchSize)` | 批处理结果 | 到期索引分页 → 每条条件更新 → 正常处理中跳过；任务重跑不重复发事件 |
| `AnimalClueQueryService.listVisible(actor, query)` | CluePage | 本人、核实队列、管理员待批准三种授权视角；详情同样校验，不能仅列表过滤 |
| `DuplicateCandidateService.findCandidates(clue)` | List<AnimalCandidate> | 区域/时间缩小候选 → 外观及照片可用特征排序 → 返回分项依据，不自动合并 |
| `AnimalPublicQuery.list(query)` / `get(id)` | AnimalPage / AnimalResponse | SQL过滤归档/死亡及不可公开数据 → 公开投影 → 模糊区域；未知/不可见返回404 |
| `AnimalObservationService.add(actor, cmd)` | ResourceRef | 志愿者/管理员 → 活动动物存在 → 媒体归属 → 追加观察并审计 |
| `AnimalObservationQuery.listVisible(actor, query)` | ObservationPage | 公开摘要与内部医疗/位置字段分离，历史按观察时间排序 |
| `AnimalProfileService.changeStatus(actor, cmd)` | StatusResult | 检查来源业务/操作者 → 合法迁移 → 版本更新；不允许页面任意赋值 |
| `AnimalMergeApplicationService.preview(actor, cmd)` | MergePreview | 比对字段与业务引用；列出活动救助/喂养/试养冲突，不改数据 |
| `merge(actor, MergeAnimalCommand cmd)` | ResourceRef | ADMIN → 按ID顺序锁两档案 → 保存快照 → 明确字段取舍及引用归并 → 来源转归并状态 |
| `restore(actor, RestoreMergeCommand cmd)` | StatusResult | ADMIN → 读取可恢复快照/映射 → 检查合并后新增/再合并冲突 → 条件恢复，不覆盖新事实 |

保留现有类图的领域方法：`requestMoreInfo`、`reject`、`recommendCreate`、`recommendLink`、`approveCreate`、`approveLink`、`returnForReview`。新增领取/补充/失效等领域方法必须同样封装状态前置条件。

### 4.3 线索状态与具体流程

| 当前状态 | 动作 | 新状态 | 限制 |
|---|---|---|---|
| PENDING_VERIFICATION | claim | VERIFYING | 有资格；并发只一人成功 |
| VERIFYING | REQUEST_MORE_INFO | PENDING_SUPPLEMENT | 保存原因/期限 |
| PENDING_SUPPLEMENT | supplement | VERIFYING | 本人且未超期 |
| PENDING_SUPPLEMENT | 到期任务 | EXPIRED | 条件更新，不能覆盖已重提 |
| VERIFYING | RECOMMEND_CREATE/RECOMMEND_LINK | PENDING_APPROVAL | 保存建议；LINK检查目标 |
| VERIFYING | REJECT / MARK_EXPIRED | REJECTED / EXPIRED | 原因与历史 |
| PENDING_APPROVAL | APPROVE_CREATE | CREATED_ANIMAL | 只管理员；同事务建档 |
| PENDING_APPROVAL | APPROVE_LINK | LINKED | 目标仍有效；不重复建档 |
| PENDING_APPROVAL | RETURN_FOR_REVIEW | VERIFYING | 保留原建议及退回原因 |

MVP尚未实现独立claim接口时，review可在同事务以CAS完成“领取并核实”，逻辑上仍经过VERIFYING并记录核实人；不能让任何志愿者覆盖他人已领取任务。完整独立领取/重分派按#32补契约，状态枚举与行为在两阶段保持兼容。

**批准新建的执行顺序：**

1. 读取真实管理员与请求版本，开启事务，锁定或条件占用线索；要求PENDING_APPROVAL。
2. 核对已保存建议；批准类型与建议不一致时先退回核实，不能静默更换目标。
3. 检查正式档案必需字段、区域和安全媒体。当前 `AnimalClueCreate` 没有species，而Animal响应要求species：编码前补充并评审“核实/批准时确认species等档案字段”的契约，不能从appearance随意猜测或一律写CAT。
4. 建立Animal并保存，调用线索的批准领域方法，将animalId指向新档案。
5. 用旧version条件保存线索，0行更新则抛冲突并回滚已经插入的Animal。
6. 同事务追加审核历史、审计、通知Outbox；提交后失效公开列表缓存。
7. 返回StatusResult中的线索ID、终态和新版本；需要直接返回animalId时先扩展响应契约，不擅自改变当前格式。

### 4.4 合并与恢复的实施边界

合并不能只把sourceAnimalId改成targetAnimalId。必须检查活动试养是否冲突、救助/喂养是否会重复，并建立“哪一条引用从来源移动到目标”的映射。各模块通过公开的归并参与接口在核心库同事务处理自己数据，Animal模块不能直接调用其他模块Mapper。

恢复先预览。对合并后新增且归属不明确的数据，返回冲突清单并要求管理员决策；不能把目标档案全部数据复制回来源。若新的业务模块尚不支持安全归并，相关活动数据存在时明确拒绝该合并，待端口补齐再开放。

### 4.5 数据、查询和验收

新增animal_clues、animals、activity_areas、animal_observations、animal_merge_records及核实历史/引用迁移表；不是在当前仓库已有这些完整业务表。重复候选可先使用SQL筛选和规则匹配，不要求图像模型；照片特征的选择与阈值单独评审。

页面：线索提交/本人历史、核实工作台、管理员批准、公开档案/观察时间线、合并比较/恢复预览。首版页面由C交付；后续B负责本模块端到端补全。

测试：双人抢领；补充与超期竞争；普通用户核实/志愿者批准；关联目标已归档；并发批准只有一份档案；更新失败回滚Animal；公开字段无位置泄露；合并形成环或自身合并被拒；恢复不丢新增数据。

## 5. 喂养协作模块 `feeding`

**范围：** UC-04、UC-05、UC-21、UC-22；FR-FEED-01～08。负责人A；任务#37/#38/#44/#45，迭代3。

### 5.1 数据模型与功能拆分

`FeedingPlan`表示单次计划或周期规则；`FeedingOccurrence`（新增建议）表示某一次具体执行；`FeedingRecord`表示实际结果；`FeedingAssignment`记录负责人及代班关系。周期计划不能完成第一次就把整个系列标为COMPLETED。

计划保存animalId、areaId、ownerId、recurrenceRule、timeZone、食物与预计数量。实例保存planId、occurrenceKey、plannedStartAt/plannedEndAt、status、version；执行记录指向实例并保存实际时间、食物、数量、动物情况、照片和说明。当前表设计尚无完整实例和时间区间，必须新增迁移并扩充契约。

### 5.2 应实现的方法

| 类/方法 | 返回 | 实现步骤 |
|---|---|---|
| `FeedingPlanApplicationService.create(actor, cmd)` | ResourceRef | 校验喂养能力、动物及负责人 → 解析单次/周期 → 生成首批实例 → 锁守卫并检查冲突 → 保存计划/实例/分派 |
| `update(actor, UpdatePlanCommand cmd)` | StatusResult | 负责人/管理员 → 版本校验 → 只改变未执行未来实例；重算冲突并保留变更历史 |
| `cancel(actor, CancelPlanCommand cmd)` | StatusResult | 保存原因，停止未来实例生成，取消未执行实例；不删除已完成记录 |
| `FeedingScheduleService.expand(plan, from, to)` | List<OccurrenceDraft> | 白名单周期规则、业务时区、有限窗口；生成稳定occurrenceKey，禁止无限展开 |
| `FeedingOccurrenceJob.generate(now, batchSize)` | BatchResult | 分页读取有效周期计划 → 按唯一键插入未来实例；调度重跑不重复 |
| `FeedingConflictService.check(draft)` | ConflictResult | 检查同动物重叠、负责人重叠、食物禁忌；返回冲突类型与可见说明 |
| `FeedingRecordService.complete(actor, cmd)` | ResourceRef/契约结果 | 定位具体实例 → 当前执行者授权 → 校验记录/媒体 → 保存唯一成功记录及实例终态 |
| `FeedingLeaveService.requestLeave(actor, cmd)` | StatusResult | 本人负责且未结束 → 记录请假范围、原因及待代班状态 |
| `SubstituteService.apply(actor, cmd)` | ResourceRef | 喂养能力有效、未冲突 → 保存待确认申请，不立即授执行权限 |
| `SubstituteService.confirm(actor, cmd)` | StatusResult | 原负责人/管理员 → 锁实例 → 只确认一名有效代班人并保存授权历史 |
| `MissedFeedingJob.markMissed(now, batchSize)` | BatchResult | 只更新到期且未成功完成的实例；按容差/版本迁移，追加通知事件 |
| `FeedingAlertService.handle(actor, cmd)` | ResourceRef | 连续未发现/健康异常 → 人工确认 → 调animal/rescue公开端口建关联观察/线索 |
| `FeedingQuery.listPlans/listOccurrences/listRecords(actor, query)` | 分页DTO | 按本人负责/可代班/管理员视角筛选，按动物/区域/状态/时间查询 |

**已有契约：** 创建计划和 `complete`。其余动作、查询、实例标识及冲突字段须补契约。`expectedAmount/actualAmount`目前是字符串；若要按数量计算需补数值和单位，不在实现里随意解析自由文本。冲突所需开始/结束区间及禁忌规则当前也未完整定义，需确认后补充。

### 5.3 冲突、完成与代班怎么实现

1. 将候选实例换算为UTC区间；使用半开区间，重叠条件为 `old.start < new.end AND old.end > new.start`，首尾相接不算重叠。
2. 查询有效实例而非只查计划表；取消记录不参与冲突，历史执行仍保留。
3. 只“先查询没有冲突再插入”不能防并发。建议固定顺序锁动物与相关负责人守卫行，再查重叠并写入；空结果也有可锁守卫，不能依赖“查到空所以安全”。
4. 食物禁忌使用受控食物分类和animal禁忌关系表。规则缺失/不认识的食物按明确人工确认策略处理，不让系统猜测医疗禁忌。
5. 完成时必须明确实例。当前路径只有planId、请求只有计划version；扩充occurrenceId/实例版本后再支持多实例操作，不能默认“最近的一次”。
6. 当前执行者取有效Assignment；已确认代班后执行权限及通知责任明确切换，未确认代班无执行权。
7. 单个实例成功记录加唯一键；周期系列允许多条不同实例记录。完成与错过任务都使用状态条件和版本，竞争只允许一个合法结果。
8. 健康异常先提交喂养事实，再保存异常待办。转救助使用来源实例唯一业务键；后续接口暂不可用时保留待办并重试，不丢喂养记录。

### 5.4 数据、页面与验收

表：feeding_plans、feeding_assignments、feeding_records；新增feeding_occurrences、代班申请/状态历史和必要禁忌关系。唯一键至少包括(plan_id, occurrence_key)、成功记录的occurrence_id、有效代班约束。

页面：计划日历/列表、单次周期表单、冲突提示、执行登记、请假代班、错过异常工作台及历史。提醒触发阈值配置化，临期提醒与错过处理不同，分别有幂等事件键。

测试：周期跨日/夏令时边界（若支持该时区）、相邻区间不误报、两个并发创建被串行检查、食品冲突、未确认代班不能完成、周期多次成功、完成与到期竞争、异常转救助重跑只生成一条来源关联。

## 6. 救助事件与任务模块 `rescue`

**范围：** UC-06、UC-07、UC-12、UC-20；FR-RESCUE-01～11。负责人B；#39～#43，迭代2。

### 6.1 组件和数据职责

`RescueClue`是待核实线索；`RescueAssessment`保存现场事实与紧急程度；`RescueCase`是一件救助工作的总体目标；`RescueTask`是可认领子任务。`TaskParticipant`保留加入退出，`RescueProgress`保留进度，医疗/安置/资源各自独立记录，不能混在单个备注字段。

新增或完善rescue_clues、rescue_assessments、rescue_cases、rescue_tasks、task_participants、rescue_progress、resource_requests、medical_records、foster_placements及状态历史。公开摘要与参与者私密视图分开查询。

### 6.2 应实现的方法

| 类/方法 | 返回 | 实现步骤 |
|---|---|---|
| `RescueClueService.submit(actor, cmd)` | ResourceRef | 注册用户提交 → 媒体/区域校验 → 待核实；按来源唯一键防重复 |
| `RescueAssessmentService.verify(actor, cmd)` | StatusResult | 志愿者核实现场，记录有效/失效/重复及依据，不擅自生成诊断 |
| `assess(actor, AssessCommand cmd)` | ResourceRef | 紧急度LOW/MEDIUM/HIGH/CRITICAL、建议措施 → 形成或关联事件 |
| `RescueCaseApplicationService.create(actor, cmd)` | ResourceRef | 复用已有事件创建契约，合法animalId/urgency/summary → 待分派，关联来源评估 |
| `createTask(actor, CreateTaskCommand cmd)` | ResourceRef | 事件负责人/管理员 → 未结束事件 → 类型、能力、期限、可选负责人校验 |
| `RescueTaskApplicationService.join(actor, taskId)` | StatusResult | 能力及可加入状态 → 锁任务 → 新建有效参与记录，必要时安排负责人 |
| `start(actor, TaskActionCommand cmd)` | StatusResult | 必须负责人、CLAIMED且版本有效 → IN_PROGRESS |
| `addProgress(actor, ProgressCommand cmd)` | ResourceRef | 有效参与者、IN_PROGRESS → 追加事实、措施和安全媒体，触碰任务版本保护与结束竞争 |
| `leave(actor, taskId)` | StatusResult | 锁任务与有效关系 → 写退出时间 → 处理负责人转移/最后一人退出 |
| `pause(actor, TaskActionCommand cmd)` | StatusResult | 当前负责人 → 原因必填 → PAUSED |
| `assign(actor, AssignmentCommand cmd)` | StatusResult | ADMIN → 暂停任务 → 校验接手人能力并建立参与/负责人关系 |
| `resume(actor, TaskActionCommand cmd)` | StatusResult | ADMIN → 阻塞解除、有合法负责人和有效参与者 → IN_PROGRESS |
| `submitResult(actor, TaskActionCommand cmd)` | StatusResult | 有效参与者 → 已有结果/进度 → PENDING_REVIEW，记录提交者 |
| `reviewResult(actor, ReviewTaskCommand cmd)` | StatusResult | ADMIN验收 → APPROVE完成/RETURN_FOR_WORK继续；保存独立结论历史 |
| `cancel(actor, TaskActionCommand cmd)` | StatusResult | ADMIN且未结束 → 原因、CANCELLED及历史；不删除贡献 |
| `ResourceRequestService.apply/review/recordUsage(actor, cmd)` | 资源/状态DTO | 事件内合格申请 → 管理员批准拒绝（禁止自审） → 数量/使用/归还或耗用记录 |
| `MedicalRecordService.add(actor, cmd)` | ResourceRef | 授权人员 → 医疗机构、检查事实、专业建议、康复状态与私密附件 |
| `FosterPlacementService.start/handover/end(actor, cmd)` | 状态DTO | 照料人/时间范围/交接核验 → 结束原因；禁止重叠且未说明的有效安置 |
| `RescueCaseApplicationService.resolve/reopen(actor, cmd)` | StatusResult | 核查必要任务及安置结果 → 结案；复发记录原因后回评估，保留原历史 |
| `RescueQuery.listCases/getCase/listTasks/getTimeline(actor, query)` | 分页/详情DTO | 公开进展脱敏；任务参与者/管理员才获取必要位置和联系方式 |

已有契约覆盖create case、create task及任务动作。现场核实评估、医疗安置、资源、事件结案重开和多数查询均须补契约。不要将“注册用户提交救助线索”直接接到仅允许志愿者/管理员的create case入口。

**#39落地补充（2027-01-01）：** 当前实现由`RescueService`编排提交、核实、评估和事件转换，`RescueRepository`负责本模块数据库读取与行锁。`/rescue-clues/{id}/verify`记录核实决定，`/assess`保存现场评估并进入ASSESSED，`/convert-to-case`才创建待分派事件；三步均检查version。首次核实原子记录核实人，后续评估/转换限该核实人或管理员。独立领取与任务协作不在本轮提供。

动物关联或新建经`animal.api.RescueAnimalPort`完成；事件、动物、线索状态、审计及Outbox同事务。详细位置和联系方式通过`RESCUE_PRIVATE_KEY`加密，公开事件只提供脱敏进展；救助附件通过业务授权端口读取，不随事件公开。当前查询先开放事件负责人/管理员的必要私密视图，后续#40扩展任务参与者授权。数据库迁移为V1507，实现/测试说明见[验收记录](../development/animalquery-ready-issues.md)。

### 6.3 状态机与多人并发

| 状态 | 动作 | 目标/行为 |
|---|---|---|
| WAITING | 第一名join | CLAIMED，确认负责人规则 |
| CLAIMED | start | IN_PROGRESS；必须负责人 |
| CLAIMED | 最后一人leave | WAITING，清空当前负责人，保留历史 |
| IN_PROGRESS | 普通参与者leave | 保持进行中；负责人退出则必须按规则移交，否则暂停 |
| IN_PROGRESS | 最后一人leave / pause | PAUSED；保存退出/阻塞原因 |
| PAUSED | assign | 管理员指定合格负责人并建立参与关系，保持PAUSED |
| PAUSED | resume | 管理员确认阻塞解除且负责人合格在岗，转IN_PROGRESS |
| IN_PROGRESS | submitResult | PENDING_REVIEW |
| PENDING_REVIEW | APPROVE | COMPLETED |
| PENDING_REVIEW | RETURN_FOR_WORK | IN_PROGRESS，有有效执行人；无人时进入待协调处理 |
| 任一未结束状态 | cancel | CANCELLED |
| COMPLETED/CANCELLED | join/leave/progress等写入 | 拒绝409，不修改历史 |

实现中由 assign 建立接手关系并记录安排原因，由 resume 验证当前负责人仍具备能力且在岗后恢复执行。两次写入各自校验版本、保留历史并生成最小通知事件。任务详情按任务配置授权合格在岗参与者查看来源线索的位置和联系方式，退出后仍可访问本人参与历史。

**join/leave实现：** 先锁task，再查询有效参与关系；写关系及task变更在同事务。数据库不能简单对(task_id, volunteer_id)设全局唯一，因为同一人退出后可再次加入。建议增加可空active标记的生成列唯一约束或独立有效参与表，历史另存。join/leave现有契约未必带客户端version，服务器行锁和唯一约束仍必须生效，不要求前端凭空提交未定义字段。

**进度与结束竞争：** 单插rescue_progress不足以防止终态追加；提交进度同样锁task或执行条件版本更新，再插进度。验收通过才标记完成；不能以“上传了结果照片”直接结案。

### 6.4 事件、医疗和资源的落地

事件状态覆盖待评估、待分派、执行、外援、医疗、康复、解决和取消。任务完成不一定自动使事件解决：`CaseCompletionPolicy`检查必要任务、动物现状及后续安置，由有权限人员确认。重开保留原事件ID和新一轮评估，不删除旧结论。

资源和医疗只记录事实及审批，不实现支付，不生成医学诊断。安置结束与退养交还通过公开端口协作；接口失效要保留明确待处理状态，不能假装动物已交给下一人。

页面：救助线索/评估、事件详情、任务看板和参与历史、进度/结果、暂停接手/验收、资源审批、医疗安置和结案重开。测试包含能力不足、双人加入、负责人退出、末人退出、非法恢复、自审资源、终态写进度、验收回滚、医疗附件越权及事件重开不丢历史。

## 7. 领养、试养与回访模块 `adoption`

**范围：** UC-08、UC-09、UC-13、UC-23；FR-ADOPT-01～11。负责人D；#46～#50，迭代3。

### 7.1 数据对象和角色边界

`AdoptionListing`管理发布；`AdoptionApplication`管理申请与审核；`AdoptionInterview/HomeAssessment`分别记录沟通和环境核验；`AdoptionHandover`保存实际交接证据；`TrialAdoption`记录试养；`AdoptionRelationship`（新增建议）表示当前有效领养关系；回访、协助、退养独立记录。

“申请通过”“完成交接”“正式领养”是三个事实，不能使用同一个APPROVED代替。trial记录保留历史；关系状态用于社区核验，但试养者是否可发日记按经确认的规则单独判断。

### 7.2 应实现的方法

| 类/方法 | 返回 | 实现步骤 |
|---|---|---|
| `AdoptionListingService.publish(actor, cmd)` | ResourceRef | 有资格志愿者 → 动物符合发布条件 → 有效发布唯一 → 保存发布及事件 |
| `pause/end(actor, ListingActionCommand cmd)` | StatusResult | 管理员 → 保存原因/版本；阻止新申请，不删除历史申请 |
| `AdoptionApplicationService.saveDraft/submit(actor, cmd)` | 申请DTO | 本人资料 → 发布仍有效 → 无重复有效申请 → 提交/草稿按阶段保存 |
| `supplement/withdraw(actor, cmd)` | StatusResult | 本人且允许状态 → 追加材料或撤回；不得在交接后当普通撤回处理 |
| `review(actor, ReviewAdoptionCommand cmd)` | StatusResult | 管理员且非申请人 → REQUEST_MORE_INFO/REJECT/APPROVE → 核验前置和历史 |
| `recordInterview/recordAssessment(actor, cmd)` | ResourceRef | 授权审核人记录事实/结果/材料 → 合法进入沟通、核验或通过状态 |
| `expireApplications(now, batchSize)` | BatchResult | 到期待补充等明确条件 → EXPIRED及通知，不能覆盖已交接申请 |
| `AdoptionHandoverService.confirm(actor, cmd)` | StatusResult | 管理员实际交付确认 → 唯一试养/关系 → 关闭竞争申请并更新动物 |
| `TrialAdoptionService.recordProblem(actor, cmd)` | ResourceRef | 有效试养者/授权志愿者 → 追加问题记录及媒体；不直接改审核结论 |
| `decide(actor, TrialDecisionCommand cmd)` | StatusResult | 正式/延长/RETURN分支；依据、日期和版本校验，保留决定历史 |
| `AdoptionFollowUpService.generateDue/claim/submit/confirm(...)` | 批处理/状态DTO | 固定周期生成 → 回访能力校验 → 领养者近况/志愿者核实 → 结论留痕 |
| `AdoptionAssistanceService.request/assign/resolve(actor, cmd)` | 状态DTO | 领养者健康/适应/照料困难 → 管理员或合格志愿者跟进处理 |
| `ReturnService.request/approve/confirmHandover/close(actor, cmd)` | 状态DTO | 退养原因 → 协商安置 → 真实交还 → 关系/动物/发布及回访一致更新 |
| `AdoptionRelationshipQuery.isEligibleForDiary(userId, animalId)` | EligibilityResult | 读取真实有效关系及允许阶段；返回最小资格，不暴露申请材料 |
| `AdoptionQuery.listListings/getMine/listPending/getHistory(actor, query)` | 分页/详情DTO | 公开发布；本人申请；管理员队列；隐私资料按授权分开响应 |

已有契约仅覆盖提交申请、管理员审核、交接、试养决定。草稿、发布查询管理、沟通核验、补充、回访/协助/退养和日记资格内部接口需要补充。现有提交请求不代表已拥有完整申请状态机。

### 7.3 审核与交接怎么实现

申请状态采用数据库设计的DRAFT、SUBMITTED、PENDING_SUPPLEMENT、INTERVIEWING、ASSESSING、APPROVED、PENDING_HANDOVER、TRIAL、ADOPTED及拒绝/撤回/过期/关闭。现有ReviewDecision只规定动作枚举，完整审核要把“通过”的阶段前置和沟通核验记录写进契约；不能仅收到APPROVE就跳过应有核验。

**交接事务：**

1. 入口确认真实管理员和版本；读取申请关联关系用于确定锁目标。
2. 所有同类竞争交接统一按“animal → listing → application按ID升序”加锁，再在锁内重读状态；不能分别先锁各自申请再互锁对方。
3. 要求申请已通过/待交接、发布允许交接、动物没有活动试养/关系冲突；校验开始和预计结束时间。
4. 保存实际交接记录、唯一试养及当前关系；更新申请为TRIAL、动物为试养中。
5. 关闭同动物/发布下其他未结束且未实际交接的竞争申请，保存关闭原因，并为各申请人写事件。
6. 保存审计/Outbox后提交；任一步异常回滚全部，不能只回滚申请。
7. 同动物活动试养还需数据库守卫：例如独立active placement表以animal_id为唯一键。trial.application_id唯一只能防同申请重复，不能防同动物不同申请同时进入试养。

### 7.4 试养、回访与退养怎么实现

- `FORMAL_ADOPTION`：管理员确认依据，更新试养/申请/关系，动物转已领养；生成后续回访计划。
- `EXTEND`：新结束时间必须晚于当前截止时间，并满足配置的次数/时长上限；追加历史而不是覆盖唯一原日期。
- `RETURN`：先进入退养处理中，安排交还与安置；在动物未实际交还前，不能立即恢复可领养。
- 回访任务按(relationship_id, period_key)唯一生成；领养者提交近况，具有FOLLOW_UP能力的人核实，双方写入权限不同。
- 协助申请独立于回访，记录来源关系、问题、处理人和结果；不自动作出医疗诊断。
- 交还确认后，结束有效关系，停止未来不适用回访，保留完成历史，依据实际健康/安置转入康复/救助/待领养等合法状态。
- 不能跨通知库同步写入；只写核心事务Outbox。社区通过关系查询实时校验新日记权限。

### 7.5 数据、页面与验收

在既有规划表之外补充沟通核验、实际交接、关系守卫、试养问题/决定历史、回访计划任务、协助与退养处理阶段。敏感材料以密文或私密媒体保存，公开发布DTO不带申请人联系方式。

页面：领养信息、草稿/申请进度/补充材料、审核工作台、交接确认、试养问题/决定、回访任务、协助和退养交还。测试：暂停发布后提交、自己审核、重复有效申请、两个申请同时交接、交接中途回滚、延长非法日期、退养未交还不提前开放、关系结束后停止定时任务和禁止伪造领养者日记。

## 8. 社区内容与治理模块 `community`

**范围：** UC-14～17、UC-24、UC-25；FR-COMM-01～11、FR-AUTH-06。负责人C；#51～#56，迭代3。

### 8.1 对象与功能分组

`CommunityPost`保存普通动态/领养日记，`Comment`保存回复，`PostReaction`和`AnimalFollow`保存互动。`ContentReport`是举报，`ModerationRecord`是审核事实，`UserRestriction`是有类型与有效期的限制。不要把“隐藏帖子”和“禁言用户”合成一个不可独立撤销的状态。

### 8.2 应实现的方法

| 类/方法 | 返回 | 实现步骤 |
|---|---|---|
| `CommunityPostApplicationService.create(actor, cmd)` | ResourceRef | 限流、发帖限制、关联对象/媒体 → 日记资格 → 可见策略 → 发布后治理状态及事件 |
| `update/delete(actor, cmd)` | StatusResult | 本人或治理授权 → 版本/状态检查 → 白名单修改/逻辑删除，保留审计 |
| `ContentVisibilityPolicy.canRead(actorOrGuest, post)` | boolean | 内容状态 → 公开/相关志愿者/管理员 → 真实业务关系判定 |
| `changeVisibility(actor, cmd)` | StatusResult | 作者允许范围 → 版本 → 更新并失效查询/附件授权；不能授权本就无权访问的人 |
| `CommunityQuery.listVisible/getVisible/listMine(actor, query)` | 分页/详情DTO | 可见WHERE条件、时间/话题/关注动物筛选；公开查询不加载私密字段 |
| `AdoptionDiaryService.create(actor, cmd)` | ResourceRef | 调adoption公开资格端口，验证作者与动物的有效领养关系，再复用发布逻辑 |
| `CommentService.create/update/delete(actor, cmd)` | 评论DTO | 帖子可读可评论 → 评论限制 → 父评论属于同帖 → 本人编辑删除规则 |
| `ReactionService.like/unlike/favorite/unfavorite(actor, postId)` | ReactionResult | 可见性 → 联合唯一插入/条件删除；重复操作不增加计数 |
| `AnimalFollowService.follow/unfollow/listMine(actor, ...)` | 关注DTO | 动物可感知 → 唯一关系/幂等取消 → 关注列表和信息流筛选 |
| `ContentReportService.submit(actor, cmd)` | ResourceRef | 有权感知目标 → 原因 → 同用户同目标有效举报去重 → 风险队列 |
| `ContentRiskPolicy.evaluate(target)` | RiskDecision | 可配置规则及有效举报事实 → 建议暂时隐藏；不是最终人工裁决 |
| `ModerationApplicationService.decide(actor, cmd)` | StatusResult | MODERATOR/ADMIN且非自审 → 锁举报/目标 → 处置、历史、审计和事件 |
| `UserRestrictionService.warn/restrict/lift(actor, cmd)` | 状态DTO | 审核员/管理员 → 类型POST/COMMENT、原因/期限 → 保存独立限制 |
| `RestrictionQuery.isRestricted(userId, capability, now)` | boolean | 读取未解除且未到期限制，缓存失效；作用于所有相关写入口 |
| `RestrictionExpiryJob.expire(now, batchSize)` | BatchResult | 到期条件更新及审计；不能依赖任务恰好按时运行才解除 |
| `ModerationQuery.listPending/getHistory(actor, query)` | 分页DTO | 审核员授权视图；公开列表不暴露举报者/私密证据 |

已有契约覆盖发帖、评论、举报和部分处置。修改删除、查询、话题、互动、范围修改、警告/限制管理/解除均须补契约。当前CommunityPostCreate必填animalId，救助或领养关联尚无字段；先评审扩充关联对象字段，不能把目标ID塞进正文。

### 8.3 发布、可见范围和领养身份

发布请求使用UPDATE或ADOPTION_DIARY。普通动态默认PUBLIC等缺省行为要写入契约；指定范围必须属于允许枚举且有相应关联依据。领养日记新发资格在后端调用真实关系端口检查，不能看前端是否显示“领养者”按钮。

PUBLIC也必须满足内容可公开状态；RELATED_VOLUNTEERS需要明确“相关”的业务定义，不能放行所有志愿者。建议由动物/救助/领养端口按对象关系计算；在定义确认前默认不扩大可见人群。ADMINS_ONLY仅作者管理视图及管理员按授权访问，细节在隐私策略中固定。

列表、详情、搜索、评论/收藏列表、媒体访问都复用相同策略。SQL先限制可见结果再分页；隐藏内容不能通过点赞数/私密附件/猜测ID侧路暴露。动态范围收紧后，已有长期签名URL无法立即撤销：强一致私密图片走每次鉴权代理或可撤销授权，短期签名仅在明确可接受的泄露窗口内使用。

位置隐私包括结构化字段不返回、图片EXIF清理和内容治理；不能宣称自动识别所有正文/图片中的精确位置信息。输入提示、明确字段规则、举报隐藏和人工复核共同处理。

### 8.4 互动与审核怎么实现

1. 点赞/收藏按(post_id, user_id, reaction_type)唯一；取消删除关系行，重复删除成功返回相同业务语义。
2. 计数先以关系表为准，必要时事务内增减缓存计数；缓存失效不能让计数为负或多赞。
3. 修改评论必须属于当前作者且目标帖子可访问；父评论必须属于同一帖子，限制回复深度须先确认。
4. 举报去重针对“活动举报”，不是全历史唯一。建议锁用户/目标守卫或建立活动举报键；允许处置后新的有效事实再举报。
5. 风险暂时隐藏与人工HIDDEN分开；规则保存版本/触发依据。自动任务不能把人工删除内容重新恢复。
6. decide锁定举报和目标，校验版本及操作者不是举报者/内容作者；DISMISS、HIDE、RESTORE、WARN、RESTRICT_POST/COMMENT分别保存对应事实。
7. 审核员仅有社区权限；调用animal/adoption管理接口仍被拒。
8. 恢复内容不自动解除用户其他限制；解除一条限制也不能解除同类型其他仍有效限制。isRestricted按所有有效限制计算。

### 8.5 数据、页面与验收

表：community_posts、comments、post_reactions、animal_follows、content_reports、moderation_records、user_restrictions；补话题/关联媒体、范围授权和操作历史。申诉路径仅为图中待确认扩展，本版本方法不假定它已成为正式需求。

页面：信息流/筛选、动态详情、发布编辑、领养日记、评论互动、收藏关注、举报表单、审核队列、限制管理及本人限制说明。测试：假冒领养者、非相关志愿者读取、猜ID/附件访问、删除后收藏泄露、重复点赞与并发取消、自审举报、自动隐藏与人工处置竞争、禁言到期、审核员越权。

## 9. 公共支撑模块 `support`

**范围：** FR-SYS-03～05、SEC-01～07以及各领域公共能力。MVP #20/#27/#28，负责人A负责事务端口、D负责媒体和环境；不得互相覆盖同一实现文件。

### 9.1 复用现有端口

| 现有代码 | 方法 | 如何接入 |
|---|---|---|
| `CurrentUser` | `hasRole(String role)` | 安全上下文适配生成；record只有userId/roles，能力和业务关系通过其他公开端口查询 |
| `AuditPort` | `record(AuditRecord record)` | record包含operatorId/action/targetType/targetId/result/reason/requestId；在调用方事务写audit_logs |
| `IdempotencyPort` | `<T> execute(IdempotencyContext context, Supplier<T> action)` | context包含userId/endpoint/key/requestDigest/retention；真实实现必须绑定业务事务和结果编解码 |
| `OutboxPort` | `append(DomainEvent event)` | event含eventId/eventType/eventVersion/occurredAt/traceId/recipientId/payload，调用方事务写notification_outbox |
| `ErrorResponse` | `ErrorResponse(code, message, requestId, details)` | 与OpenAPI.Error映射；嵌套ErrorDetail使用field/reason |

旧类图的 `AnimalClueSupportPort`是汇总视图，仓库实际已有三个独立端口；业务实现优先注入这三个端口，不再平行开发一套同名支撑体系。同步类图时改为真实接口名。

### 9.2 公共方法与组件

| 方法/组件 | 实现方式 |
|---|---|
| `RequestIdFilter.doFilterInternal(...)` | 对传入请求ID限制长度/字符集，不合格重新生成；响应头、错误、日志、审计共享；finally清理线程上下文 |
| `CurrentUserProvider.requireCurrent()` | 从经过校验的安全上下文读取主体，无登录401；不能从任意Header或Body读取userId |
| `PermissionPolicy.requireRole/requireOwner(...)` | 统一403/不可感知404，角色与归属分别检查；业务模块另查参与关系 |
| `DatabaseAuditAdapter.record(record)` | INSERT审计，与业务同事务；复杂前后差异需要新增详情字段或历史表，不能假定当前reason能保存任意快照 |
| `DatabaseOutboxAdapter.append(event)` | 校验信封/事件版本/最小payload，INSERT持久化，eventId唯一；不调用RabbitMQ |
| `DatabaseIdempotencyAdapter.execute(context, action)` | 由事务执行器原子保留键、运行回调、存结果；重复请求不再次执行 |
| `MediaApplicationService.upload(actor, stream, metadata)` | 限制长度/格式/文件头，解码重编码或可靠EXIF清理，私有对象上传，再保存READY元数据 |
| `MediaAccessService.resolve(actorOrGuest, mediaId)` | 校验媒体状态、拥有者及被引用对象当前可见性，再返回代理访问或短期授权 |
| `MediaBindingPort.validateAndBind(actor, ids, target)` | 安全状态/归属/授权校验后在核心事务建立引用；不能只检查对象键存在 |
| `MediaCleanupJob.reconcile(now)` | 清理超过保留期未绑定的对象；先锁/标记候删，重查引用，避免和业务绑定竞争 |
| `AreaQuery.listPublic/getPublic(areaId)` | 返回id/publicName等模糊字段；授权内部地理信息走单独端口 |
| `RateLimitService.check(scope, principal)` | 登录/发帖/评论/点赞/举报分别限额；Redis原子计数或脚本，失败采用配置的保守策略 |
| `CacheInvalidator.afterCommit(keys)` | 事务提交后删除公开投影缓存；失败记录并短TTL纠偏，不将缓存当事实 |
| `IdGenerator.nextId()` / `Clock.instant()` | 注入而非散落静态调用，确保唯一约束与时间边界测试可控 |

### 9.3 幂等的可实现算法

幂等范围为真实userId、HTTP方法和**含目标ID的规范化路径**、Idempotency-Key。同一路径模板下不同目标不能误共用结果。摘要使用成熟库计算，对规范化业务JSON和影响业务的语义字段生成；不包含Token、请求ID等每次变化的数据。

1. 非事务入口构造context和响应类型信息，调用数据库幂等执行器。
2. 在受控事务中通过唯一键占用(user_id, endpoint, idempotency_key)，并读取该键的行锁。
3. 记录已成功且摘要相同：返回存储结果；摘要不同：409 DUPLICATE_REQUEST；占用中的竞争请求等待短超时，不能无期限挂起。
4. 本次成功占用时执行action，业务写入、审计、Outbox和幂等响应在同一事务提交。
5. action抛异常就全部回滚，占用也不留下“成功”结果，允许同一语义请求安全重试。
6. 唯一键竞争必须在数据库当前读/新事务中读取已提交结果，不能在已被标记回滚的事务中继续查并返回成功。
7. 只有过期且不在执行中的记录可以清理；保留期覆盖客户端重试窗口，业务唯一约束仍长期保护事实。

**现有接口的缺口：** 泛型T无法只凭一个JSON结果可靠反序列化。实现前为端口增加 `ResponseCodec<T>`/结果类型参数，或评审后限制为明确结果封装；不能将Map强制转换为T。错误是否缓存、同键处理中返回何种409细码、保留时间均在契约中明确。

### 9.4 文件与数据库无法同事务时的处理

上传二进制与数据库不是原子事务。采用“临时私有对象 → 安全检查 → READY媒体记录 → 业务引用”的流程。上传成功但元数据保存失败时尝试补偿删除；补偿也失败则由对账清理。尚未READY的媒体不能用于线索/领养/社区提交。

对象名由服务端生成，保留原文件名只作脱敏显示，不能拼接客户端路径。图片安全检查设置像素、解码资源和大小上限，不能只看扩展名。清理EXIF后保存处理后的文件，不让原图通过另一路公开URL访问。

支持同一媒体多处引用时用media_bindings登记目标类型/ID，不简单给media_files设一个bound=true。私密资料引用不因被公开帖子夹带mediaId而变公开。媒体与业务对象必须在同一个核心数据库事务中绑定。

### 9.5 审计、异常和部署要求

成功业务审计与业务同事务；拒绝/失败写脱敏安全日志或独立安全审计通道。严禁用 `REQUIRES_NEW`将“业务成功审计”提前提交后让外层业务回滚。reason不记录密码、Token、原始联系方式和私密附件正文。

核心MySQL故障时停止写入；Redis仅缓存/限流，故障回源并告警；媒体服务故障时必须附件的业务明确失败，无附件业务按需求继续。minio/redis默认仅内部或开发机回环访问。测试涵盖媒体伪装/超大图/EXIF、本人归属与跨对象越权、清理绑定竞争、同键并发及失败回滚。

## 10. 独立通知服务 `notification-service`

**范围：** UC-26、FR-SYS-01/02、NFR-08。负责人D，#57/#58，迭代4。MVP只保证核心Outbox写入，不宣称通知已送达。

### 10.1 服务边界与方法

通知服务只能访问通知库。它不依赖核心服务数据库补材料，事件必须携带生成消息所需的最小事实。现有 `EventEnvelope`与 `OutboxPort.DomainEvent`共有eventId、eventType、eventVersion、occurredAt、traceId、recipientId、payload；用契约测试保证字段兼容，而不是跨两个应用直接引用内部实体。

| 类/方法 | 返回 | 如何实现 |
|---|---|---|
| `OutboxPublisher.publishBatch(now, batchSize)`（核心support） | BatchResult | 领取到期事件并设置有期限的租约 → 事务提交 → 事务外发布 → Broker确认后标记成功 |
| `claimBatch/markPublished/scheduleRetry(...)` | 更新数 | 短事务及租约/状态条件更新；进程崩溃租约过期可重领；不要拿数据库锁等待网络 |
| `NotificationConsumer.onMessage(envelope)` | ACK/重试 | 验证信封/事件版本 → 通知库本地事务插入消费记录和通知 → 提交后ACK |
| `NotificationTemplate.render(event)` | NotificationDraft | 按事件版本选择模板，仅允许约定payload；未知事件不能直接拼出敏感正文 |
| `NotificationQueryService.listMine(actor, query)` | NotificationPage | 接收人由真实认证主体决定，SQL固定recipient_id；不是取客户端userId |
| `NotificationReadService.markRead/markAllRead(actor, cmd)` | 状态DTO | WHERE recipient_id=actor.userId；重复已读幂等，未授权对象不可感知 |
| `DeadLetterService.record/list/replay(actor, cmd)` | 状态DTO | 管理权限 → 原事件ID/版本/原因 → 人工重放保留审计；不生成新ID绕过幂等 |
| `NotificationPreferenceService.subscribe/unsubscribe(actor, cmd)` | PreferenceResponse | 明确同意、渠道归属验证、事件类型；撤订对后续发送重新检查 |
| `ExternalDeliveryService.prepare/send/retry(now, ...)` | DeliveryResult | 每通知/渠道稳定唯一发送任务 → 事务外调用提供方 → 成功/失败/下次重试 |
| `NotificationGateway.send(delivery)` | ProviderResult | 成熟供应商适配、超时、退避和提供方幂等键；开发用沙箱，生产凭据外部注入 |
| `NotificationTriggerJob.generateDueEvents(...)`（源业务） | BatchResult | 临期/回访/错过按业务实例与提醒类型唯一，不能只订阅却没有生产者 |

已有HTTP契约仅 `GET /notifications`。已读、订阅渠道、死信管理和投递历史需要补契约。Nginx只是路由，不提供可信身份；通知服务必须校验成熟库生成的受信令牌，或验证经过明确服务认证的身份转发，不能信任浏览器可伪造的X-User-Id。

### 10.2 发布与消费的故障顺序

**发布：** 核心事务提交Outbox → 发布器领取 → 持久化消息及持久化队列 → Broker publisher confirm/路由返回检查 → 标记PUBLISHED。若消息已到Broker、标记前进程崩溃，会重复发布；消费者必须幂等。不把发布确认当成用户已收到通知。

**消费：** 先查询是否消费只可优化，不能保证并发幂等。以consumed_events.event_id唯一插入作为最终判定，在同一事务创建notification。重复键异常在事务外区分已完成消费与其他故障；确认已有提交结果才ACK。事务失败必须回滚消费标记，不然通知会永久丢失。

当前信封每个事件有一个recipientId，Outbox.eventId唯一。多接收人通知为各接收人创建独立稳定事件ID，或先评审支持多接收人信封及消费键；不能同一eventId换recipientId重复投递后被consumed_events吞掉。

### 10.3 重试、死信与外部发送

- 临时错误（数据库暂不可用、外部超时等）有限指数退避；不允许立即无限requeue。
- 不支持的版本/非法payload属于不可重试错误，记录脱敏原因并进入受控死信/隔离，不无限消耗队列。
- 重试次数、退避上限、TTL、死信阈值配置化；Broker重试队列与dead_letter_events记录需要一致的事件关联和可恢复更新。
- 外部发送任务不得和“站内通知生成事务”绑成一次外部HTTP调用。站内成功、邮件失败时保留站内通知并重试邮件。
- SMTP/第三方可能出现“发送成功但回执丢失”，没有提供方幂等支持就不能承诺外部邮件绝对只送一次；保留稳定业务键、发送证据和人工核对，文档明确至少一次边界。
- 外部订阅每次实际发送前重新检查；撤订后不再发送排队中的可取消任务。
- 新增偏好/渠道验证/外部发送任务表，以及Outbox租约、处理中状态、来源聚合等字段；当前初始迁移不能直接支持这些全部流程。

### 10.4 源事件、页面与验收

| 来源 | 触发时机 | 主要接收人 |
|---|---|---|
| auth | 资格补充/审核、账号状态变化 | 申请人/被管理用户 |
| animal | 要求补充、最终批准、拒绝/失效 | 提交者及需要协调的核实人 |
| feeding | 临期、代班确认、错过、异常待办 | 当前负责人/代班人、管理员 |
| rescue | 分派接手、暂停、结果验收、资源决定 | 有关参与者/申请人 |
| adoption | 审核、交接、竞争申请关闭、回访、退养 | 申请人、领养者、相关回访者 |
| community | 举报处理、内容要求修改、限制/解除 | 有权获知结论的举报者/作者 |

全部源业务由#57逐一联调；本地写入Outbox的测试不代替真实送达。页面包括本人收件箱/已读、订阅设置和管理员死信/重放。测试覆盖重复消费、提交前后崩溃、Broker离线、未知版本、死信重放、不同用户隔离、未订阅/撤订、提供方超时与日志脱敏。

## 11. 前端页面与后端方法的衔接

前端按 `features/<业务>` 管理页面/组件/API类型。复用现有axios客户端与Pinia会话；后端契约中的字段名、枚举、版本、分页不可由Mock自行发明。

| 页面区域 | 主要操作 | 调用的后端能力 |
|---|---|---|
| 登录/资料/资格 | 注册登录、刷新退出、编辑、申请补充、资格审核 | auth第3节 |
| 动物与线索 | 公开查询、提交、领取核实、管理员批准、观察与合并恢复 | animal第4节 |
| 喂养 | 计划实例、冲突、完成、代班、错过异常 | feeding第5节 |
| 救助 | 线索评估、任务协作、进度验收、医疗资源安置 | rescue第6节 |
| 领养 | 发布申请、核验、交接、试养、回访协助、退养 | adoption第7节 |
| 社区 | 发帖日记、互动筛选、范围、举报与限制 | community第8节 |
| 文件/区域 | 上传状态、可选区域、受控图片展示 | support第9节 |
| 通知 | 收件箱、已读、订阅及死信管理 | notification第10节 |

实施规则：

1. 请求/响应类型从OpenAPI生成或逐字段维护，新增接口先补契约；Mock与真实客户端使用同一类型定义。
2. 创建动作第一次生成幂等键，完全相同请求重试复用；表单内容改变后新建键，不能同一键偷偷改内容。
3. 修改/审核使用页面加载时的version；409提示冲突并刷新，由用户重新确认，不自动重放审批。
4. 401清理失效会话或按评审方案只尝试一次受控刷新；403提示权限；422按details字段提示；错误显示requestId供排查。
5. 页面隐藏只改善交互，后端仍鉴权；不要把“管理员路由”当作权限边界。
6. 加载、空数据、失败、过期版本均有视图；提交时防重复点击，失败后保留可安全恢复的表单内容。
7. 图片先上传并确认READY再提交业务；失败不创建虚假mediaId。私密文件不长期缓存到公开静态资源。
8. 后续各业务负责人实现自己模块的页面与测试；C维护前端规范，D维护测试设施，不形成所有页面/测试串行等待。

## 12. 数据库、事务与并发实现清单

### 12.1 更新与查询的基础写法

```sql
UPDATE animal_clues
SET status = ?, animal_id = ?, version = version + 1, updated_at = ?
WHERE id = ? AND version = ? AND status = ?;
```

Repository必须返回更新行数。0行先按权限决定资源是否可感知，再归为不存在或状态/版本冲突；不能直接忽略后仍返回200。ORM批量更新不会自动带版本条件，逐条审查生成SQL。

查询只拼接白名单排序；区间/用户/状态用绑定参数；分页count与列表使用相同可见条件。避免先读全部再过滤、在Java中无限展开周期、对每条结果单独查询区域/作者的N+1问题。

### 12.2 关键事务边界

| 动作 | 必须同事务的数据 | 并发兜底/锁序 |
|---|---|---|
| 资格批准 | 申请、角色/能力、历史、审计、Outbox | 申请人守卫/申请版本；禁止自审 |
| 线索建档/关联 | 线索、Animal或关联、核实历史、审计、Outbox | 线索CAS/行锁，重复结果约束 |
| 动物合并/恢复 | 两档案、快照/引用映射、各参与领域核心数据、审计 | 动物ID升序锁定，冲突预检，统一合并协议 |
| 喂养计划 | 计划、实例、分派、审计、Outbox | 动物→负责人守卫有序锁→实例；检查重叠 |
| 喂养完成 | 实例、成功记录、状态历史、审计、Outbox | 实例版本，成功记录唯一 |
| 救助动作 | task、参与/进度/结果、历史、审计、Outbox | task→参与关系，终态检查同一锁域 |
| 领养交接 | animal、listing、竞争申请、handover、trial、关系守卫、审计、Outbox | animal→listing→application ID升序 |
| 退养交还 | 关系、退养记录、动物/发布、回访/安置、审计、Outbox | 与交接/安置共同评审锁序，不允许两模块反向持锁 |
| 社区处置 | 举报、内容、独立限制/处置、审计、Outbox | 确认统一目标/举报锁序，禁止自审 |
| 消息消费 | consumed_events、notifications、待发送任务 | event_id与(event_id, recipient_id)唯一 |

若更新同时涉及多个同类资源，所有代码路径固定同一ID升序加锁；死锁/超时仅有限重试，重试入口仍受幂等保护。跨核心模块使用同一数据源的公开服务，事务传播保持同一事务；独立通知库不参与核心事务。

### 12.3 迁移与缺失字段

每个功能PR先列DDL差异，再写新Flyway脚本、Mapper、约束测试。新增表/字段在本文件各模块已标出，必须同时更新[数据库详细设计](database-detailed-design.md)；当前旧表清单不是“所有功能字段已具备”的证明。

新增索引按查询条件设置：状态+到期时间用于调度；动物/用户+时间用于列表；活动关系/实例/事件业务键用于防重。MySQL可空唯一键、生成列、索引和行锁行为通过真实MySQL验证，不能只在内存Repository中测过就认定并发安全。

MVP不需要一次建完所有后续表，但加入NOT NULL、状态值或约束前必须考虑已有数据迁移；部署时只运行已评审脚本，不启用ORM自动改表。

## 13. HTTP、异常、缓存与部署连接

### 13.1 HTTP响应与契约

| HTTP | 触发示例 | 处理方式 |
|---|---|---|
| 400 INVALID_REQUEST | 无效JSON/枚举/日期、必填格式错误 | 字段details；不执行领域写入 |
| 401 UNAUTHENTICATED | 无登录、Token无效/已撤销 | Security入口与Controller异常统一ErrorResponse |
| 403 FORBIDDEN | 角色/能力/归属不允许 | 不泄露私密数据；必要时用不可感知404 |
| 404 RESOURCE_NOT_FOUND | 无资源或无权获知其存在 | 列表/详情/附件使用一致策略 |
| 409 STATE_CONFLICT / DUPLICATE_REQUEST | 旧版本、状态竞争、同键异内容 | 不自动覆盖，返回可定位的requestId |
| 422 BUSINESS_RULE_VIOLATION | 区间冲突、关联对象不能使用、日期规则错误 | 用户可理解的字段/规则原因 |
| 429 RATE_LIMITED | 登录/互动限额 | 明确重试策略，限制敏感入口 |
| 5xx受控错误 | 数据库/必要存储故障 | 脱敏日志及追踪，不返回SQL/堆栈/凭据 |

错误枚举必须在对应端点契约中列明。骨架 `GlobalExceptionHandler`不能捕获所有Security过滤链异常，需配置AuthenticationEntryPoint/AccessDeniedHandler。列表沿用page=0起、size默认20最大100、createdAt白名单排序；新增查询筛选先补OpenAPI参数。

### 13.2 缓存与身份一致性

公开动物/区域投影可缓存，私密资料默认不缓存。事务提交后失效缓存；删除失败记录并靠短TTL/补偿纠偏。身份状态是权限事实，敏感写不允许仅凭长期过期角色缓存；禁用/资格撤销必须有持久化撤销依据。

缓存故障的默认行为是回源；不能返回本来无权看的数据作为“降级”。地图不可用回退文字区域。SQL查询仍是业务状态唯一事实来源。

### 13.3 对应部署节点

- 浏览器访问Nginx，核心REST路由到core-api；账号/动物/喂养/救助/领养/社区/支撑处于同一核心应用和核心库。
- 通知查询及消费由notification-service处理，访问独立通知库和RabbitMQ；不直接连核心库。
- 对象存储默认私有；签名地址若直接给浏览器，域名/端口必须从浏览器可达，不能返回仅容器网络可用的minio地址。
- 本地Compose与目标部署图要区分：骨架core默认只启动依赖，应用容器由apps/full等实际配置启用；不得把“容器声明存在”当成已启动应用。
- Readiness检查必要数据库等依赖；地图、邮件、RabbitMQ故障不应让仅需落Outbox的核心写服务整体失效。
- 所有秘密由环境/受控密钥配置注入；健康端点只返回必要状态。具体端口、网络和卷以[部署文档](deployment-design.md)与实际[Compose](../../deploy/compose.yaml)共同核对。
- 回滚应用版本必须核对数据库兼容性；不能删除已共享迁移、自动清库或以旧镜像覆盖不兼容结构。

## 14. 测试与完成标准

### 14.1 分层测试怎么写

| 层级 | 测试对象 | 测试工具/数据 | 必须证明 |
|---|---|---|---|
| 领域 | 聚合、策略、时间边界 | JUnit、Fake端口、固定Clock | 正常/异常状态和规则，不依赖Spring启动 |
| 应用服务 | 用例步骤、权限、事务协作 | 模块测试、Fake实现 | 角色与归属、下游失败的行为 |
| 数据集成 | Mapper、索引、唯一约束、锁、迁移 | Testcontainers真实MySQL | 并发争抢与数据库回滚实际有效 |
| API契约 | 每个Controller及安全过滤器 | HTTP测试、OpenAPI校验 | 路径/字段/枚举/分页/错误与契约一致 |
| 媒体 | 图片处理与私密访问 | 生成测试图片/伪装文件 | 格式/大小/EXIF及引用归属 |
| 消息 | 发布租约、消费、失败重试 | RabbitMQ/MySQL容器 | 至少一次传递、幂等、死信恢复 |
| 前端 | 页面表单、权限导航、冲突反馈 | Vitest/组件测试及适量E2E | 同类型Mock可用、真实联调可替换 |
| 系统 | 完整用户故事、部署故障 | Compose与脱敏演示数据 | 从浏览器到数据库完整闭环，不以Mock验收 |
| 非功能 | 普通列表、兼容与隐私 | 明确数据规模、并发、Chrome/Edge/手机 | 列表目标≤2秒有测量环境，不泛称“性能很好” |

### 14.2 每模块至少一套可重复场景

| 模块 | 正常场景 | 关键异常/竞争场景 |
|---|---|---|
| auth | 注册登录→资格通过→权限生效 | 双重申请、自审、禁用后旧Token、刷新重放 |
| animal | 线索→核实建议→批准→公开档案 | 双批准一份结果、失效目标、补充超期、合并恢复冲突 |
| feeding | 周期实例→确认代班→登记完成 | 重叠并发、无资格执行、完成/错过竞争、重复生成 |
| rescue | 建事件→认领→暂停接手→结果验收 | 负责人退出、末人退出、终态进度、自审资源 |
| adoption | 申请→核验→交接→试养→正式回访 | 同动物竞争交接、未交还提前开放、无关系回访 |
| community | 发布→互动→举报→处置 | 假日记、直接媒体越权、自审、限制到期及其他限制仍生效 |
| support | 上传READY→业务绑定→访问 | 孤立对象补偿、清理/绑定竞争、同键异内容、事务失败 |
| notification | 核心事件→站内通知→已订阅外发 | 重复消费、发布确认丢失、未知版本、死信重放、撤订 |

并发测试使用同步屏障/受控时序创建真实竞争，不只串行调用两次。事务测试故意在中间步骤抛错并从另一个事务读库，确认业务、历史、审计和Outbox没有半完成。消息ACK前后故障也要有独立测试。

### 14.3 单个功能Issue关闭条件

契约及必要迁移已评审，领域方法和真实适配已实现，页面/查询/历史齐全，正常异常和并发证据通过，权限字段及媒体不泄露，CI通过，有可重复演示及AI辅助人工复核记录。Fake/Mock可支持并行开发，但不算真实集成完成。前置状态按blocked/ready自动化判断，不绕开验收关闭Issue。

## 15. 实现顺序、负责人及用例追溯

### 15.1 阶段和里程碑

| 阶段 | 主要任务 | 明确边界 |
|---|---|---|
| MVP / [里程碑1](https://github.com/ttbhh892/2026SoftwareEngineering/milestone/1) | #18～#29：身份/资格基础、线索建档公开、媒体环境、首版页面和测试 | 不包含救助闭环；文件上传是首版必要支撑，不能再列为全部后延 |
| [迭代1补全](https://github.com/ttbhh892/2026SoftwareEngineering/milestone/2) | #31～#36、#59 | 资格材料、线索全流程、观察、账号、合并恢复、个人资料 |
| [迭代2](https://github.com/ttbhh892/2026SoftwareEngineering/milestone/3) | #39～#43 | 救助事件、任务协作、医疗安置与资源 |
| [迭代3](https://github.com/ttbhh892/2026SoftwareEngineering/milestone/4) | #37/#38、#44～#56 | 喂养、领养与社区完整链；日记依赖真实领养资格 |
| [迭代4](https://github.com/ttbhh892/2026SoftwareEngineering/milestone/5) | #57/#58 | 通知真实送达、外部订阅和观测，Outbox存在不等于已送达 |

MVP A负责账号与公共事务、B动物、C页面、D媒体环境验收。后续A账号/喂养，B动物/救助，C社区，D领养/通知，各自端到端交付。执行Issue名称采用[UCxx-xx]编号，工程支撑UC00不新增业务用例。既有[迭代计划](../planning/iteration-plan.md)中的概要安排与本次已发布的细分里程碑须在下次计划评审同步；任务依赖以[配置](../../.github/issue-plan.json)与#30为准，不能因旧文档“首批救助”措辞扩大MVP。

### 15.2 全部26个UC与实现入口

| 用例 | 实现章节/方法组 | 执行Issue |
|---|---|---|
| UC-01 注册登录 | §3 AuthApplicationService、ProfileApplicationService；§11会话页面 | #18/#24，资料补全#59 |
| UC-02 志愿者资格 | §3 submit/supplement/review/updateCapabilities | #19/#26/#31 |
| UC-03 动物线索 | §4 create/claim/supplement/review/approve；§9媒体；§10结果通知 | #22/#23/#25/#26/#28/#32/#35/#57 |
| UC-04 喂养计划冲突 | §5 create/expand/check | #37 |
| UC-05 喂养登记 | §5 complete/listRecords | #38 |
| UC-06 救助核实建事件 | §6 submit/verify/assess/create | #39 |
| UC-07 多人救助任务 | §6 join/leave/start/pause/assign/resume/submitResult/reviewResult/cancel | #40/#41 |
| UC-08 领养申请审核 | §7 publish/submit/supplement/review/recordInterview/recordAssessment | #46 |
| UC-09 交接试养 | §7 confirm及竞争申请关闭 | #47 |
| UC-10 禁用恢复 | §3 disable/restore及会话撤销 | #34 |
| UC-11 重复合并 | §4 findCandidates/preview/merge | #35 |
| UC-12 医疗安置 | §6医疗/安置及resolve/reopen | #42 |
| UC-13 试养正式回访 | §7 decide及回访/协助方法组 | #48/#49 |
| UC-14 社区动态 | §8 create/update/delete/listVisible、范围策略 | #51/#52 |
| UC-15 领养日记 | §8日记资格与范围策略，§7资格查询 | #52/#53 |
| UC-16 社区互动 | §8评论/点赞收藏/动物关注 | #54 |
| UC-17 举报审核 | §8 submit/evaluate/decide | #55 |
| UC-18 档案观察 | §4公开查询/观察/状态维护 | #21/#25/#33 |
| UC-19 错误合并恢复 | §4 restore | #36 |
| UC-20 救助资源 | §6 apply/review/recordUsage | #43 |
| UC-21 请假代班 | §5 requestLeave/apply/confirm | #44 |
| UC-22 错过健康异常 | §5 markMissed/handle | #45 |
| UC-23 退养安置 | §7退养方法组，§6安置端口 | #50 |
| UC-24 内容可见范围 | §8 canRead/changeVisibility | #52 |
| UC-25 用户内容限制 | §8 restrict/lift/isRestricted/expire | #56 |
| UC-26 通知 | §10发布消费、收件箱、订阅外发与死信 | #57/#58 |

### 15.3 跨模块能力如何联调

| 调用方 → 提供方 | 公开能力 | Fake阶段 | 真正完成的前置 |
|---|---|---|---|
| 全业务 → auth | 当前用户状态/资格/能力 | 固定CurrentUser及Fake查询 | #18/#19及相应能力补全 |
| 全业务 → support | 幂等、审计、Outbox、媒体/区域 | 内存记录器、Fake存储 | #20/#28，事务和真实媒体测试 |
| feeding → rescue/animal | 异常转线索/观察 | 保存来源关联的Fake端口 | #39/#33，幂等来源键 |
| rescue/adoption → animal | 受控状态与公开投影 | Fake状态端口 | animal有效状态规则和同事务适配 |
| adoption → rescue | 退养安置 | 安置结果DTO | #42，实际交接与安置确认 |
| community → adoption | 日记资格 | 明确有效/失效的Fake关系 | #48，退养后的资格变化测试 |
| 全业务 → 通知管线 | 事务Outbox事件 | 核验已保存信封 | #57逐源真实送达，#58外发 |

Mock只替代外部实现，不删掉领域校验。接口签名先约定后可并行，不必等待另一个人所有Issue完成；真正关闭联调任务仍需全部相关能力实际可用。

## 16. 编码前必须收口的差异与参数

| 问题 | 处理位置/负责人 | 收口要求 |
|---|---|---|
| 线索新建Animal缺species等确认字段 | #23/#32，B | 补审核/批准或线索契约，更新DTO、图和测试，不能猜默认动物种类 |
| 周期实例、时间区间、数量单位缺失 | #37/#38，A | 补实例ID/版本及规则；明确计划与实例状态，不把系列一次完成 |
| TokenResponse有refreshToken但缺刷新/退出契约 | #18，A | 明确真实刷新、轮换、撤销与前端存储/CSRF方案 |
| 幂等泛型结果缺类型信息 | #20，A | 确认codec/结果封装及事务竞争行为，兼容所有调用方 |
| CurrentUser无能力、support.api非自动公开命名接口 | #18/#19/#20 | 增加查询端口、命名接口与边界测试，不让业务读auth内部表 |
| 模型与最终批准/任务验收不完全一致 | B及需求负责人 | 需求变更记录、状态图、详细设计类图和OpenAPI一起同步 |
| assign与resume职责、负责人退出/退回无人执行 | #40/#41，B | 列出确定状态表与操作者；不允许假恢复 |
| RETURN未交还前动物状态 | #48/#50，D | 明确处理中和确认交还两个阶段及关系有效性 |
| 日记资格和RELATED_VOLUNTEERS定义 | #48/#52/#53，D/C | 真实关系查询与历史策略，默认不扩大可见范围 |
| 标记已发布、已消费和外部已送达含义 | #57/#58，D | 独立状态、故障测试及供应商投递边界 |
| BIGINT的浏览器精度 | API负责人/全员 | 统一JSON/类型策略；变更int64响应需契约评审，不各模块自行改 |
| 新表和迁移版本与旧数据库文档不一致 | 各模块负责人 | 新增高版本脚本，更新数据文档；不得重写V1000/V1500 |
| 保护分支评审规则与旧“非作者必批”说明 | 团队维护者 | 以实际规则为准；设计稿不声称已完成人工批准 |

以下全部通过配置或明确策略给出，经团队确认后进入契约与测试，不在业务代码写临时魔数：线索/资格补充期限、周期窗口/时区、喂养区间与禁忌策略、限流窗口、试养与回访周期、媒体格式/大小/保留期、风险隐藏阈值、缓存TTL、Outbox租约/重试/死信阈值、渠道验证与外部投递超时。

## 17. 一份功能PR应交付什么

以“管理员批准线索”为例，交付物不是只有一个approve方法，而是：

1. 已评审的请求/响应与缺失字段处理，以及合法状态/权限表。
2. Controller与DTO转换、应用服务事务编排、领域approveCreate/approveLink/returnForReview。
3. AnimalClue/Animal仓储及实际SQL，新增迁移、索引和版本条件。
4. 审核历史、真实AuditPort/OutboxPort调用与媒体引用校验。
5. 管理员页面、冲突反馈、成功后查询公开档案，以及请求ID展示。
6. 正常新建/关联/退回，403/404/409/422，双批准、失败回滚和位置过滤测试。
7. 与接口/数据库/模型保持一致的文档和可重复演示证据。

其他模块按同一粒度推进。本文是编码依据与评审材料；待确认项未经确认、真实依赖未经接入时，仍须在对应Issue中保留未完成状态。
