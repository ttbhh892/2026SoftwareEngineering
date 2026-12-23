# 接口实现设计

- **版本：** V1.0
- **日期：** 2026-12-23
- **机器可读契约：** [OpenAPI 3.0](../../api/openapi.yaml)
- **通用规则：** [API契约说明](api-contract.md)

本文不重新定义HTTP契约，而是说明当前33条核心路径应由哪些组件实现、需要什么权限、在哪个位置开启事务，以及失败时返回什么类型的错误。请求字段和响应结构以OpenAPI为准。

## 1. Web层实现约定

- Controller路径统一位于 `/api/v1`。
- 请求DTO使用Bean Validation；业务枚举转换失败返回400。
- 当前用户只从JWT安全上下文获得，不能接受客户端传入操作者ID。
- `X-Request-Id`不存在时由过滤器生成，并写入响应头、日志和审计记录。
- `Idempotency-Key`由拦截器读取，但幂等判断在Application Service事务内完成。
- Controller只调用一个用例入口，不直接组合多个Repository。
- 返回实体使用专门Response DTO，禁止直接序列化数据库实体。

## 2. 认证与志愿者接口

| 方法与路径 | Controller方法 | 应用服务 | 权限 | 事务与错误 |
|---|---|---|---|---|
| `POST /auth/register` | `AuthController.register` | `AuthApplicationService.register` | 公开，IP限流 | 写用户；用户名重复409，格式错误400 |
| `POST /auth/login` | `AuthController.login` | `AuthApplicationService.login` | 公开，账号/IP限流 | 只读用户并签发令牌；凭据错误401，禁用账号403 |
| `POST /volunteer-applications` | `VolunteerApplicationController.submit` | `VolunteerApplicationService.submit` | 注册用户 | 写申请；重复处理中申请409，不满足规则422 |
| `POST /admin/volunteer-applications/{id}/review` | `AdminVolunteerController.review` | `VolunteerApplicationService.review` | 管理员 | 更新申请、角色、审计和Outbox；版本/状态冲突409 |

注册响应只返回公开用户字段。志愿者审核通过时增加角色与审核记录必须在同一本地事务完成。

## 3. 动物线索与档案接口

| 方法与路径 | Controller方法 | 应用服务 | 权限 | 事务与错误 |
|---|---|---|---|---|
| `POST /animal-clues` | `AnimalClueController.create` | `AnimalClueApplicationService.create` | 注册用户；要求幂等键 | 写线索、附件关联、审计、Outbox；重复键按幂等规则处理 |
| `GET /animal-clues` | `AnimalClueController.list` | `AnimalClueQueryService.listVisible` | 登录用户 | 只返回本人线索，志愿者/管理员可按权限看待核实队列 |
| `POST /animal-clues/{id}/review` | `AnimalClueController.review` | `AnimalClueApplicationService.review` | 志愿者或管理员 | 保存核实建议；状态或版本错误409，目标档案非法422 |
| `POST /admin/animal-clues/{id}/approve` | `AdminAnimalClueController.approve` | `AnimalClueApplicationService.approve` | 管理员 | 线索、动物、审计、Outbox同事务；无待批准建议409 |
| `GET /animals` | `AnimalController.listPublic` | `AnimalPublicQuery.list` | 公开 | 只返回公开投影；分页最大100 |
| `GET /animals/{id}` | `AnimalController.getPublic` | `AnimalPublicQuery.get` | 公开 | 已归档/死亡按公开规则返回404，不返回精确位置 |
| `POST /animals/{id}/merge` | `AdminAnimalController.merge` | `AnimalMergeApplicationService.merge` | 管理员 | 固定顺序锁定档案并保存合并记录；自身合并422，并发冲突409 |

`review`中的创建或关联仅是建议；只有`approve`能够生成正式档案关系。该区别必须由应用服务和数据库状态共同保证，不能只依靠界面按钮。

## 4. 喂养接口

| 方法与路径 | Controller方法 | 应用服务 | 权限 | 事务与错误 |
|---|---|---|---|---|
| `POST /feeding-plans` | `FeedingPlanController.create` | `FeedingPlanApplicationService.create` | 具备喂养能力的志愿者；要求幂等键 | 冲突检查后写计划；能力不足403，时间/食物冲突422 |
| `POST /feeding-plans/{id}/complete` | `FeedingPlanController.complete` | `FeedingPlanApplicationService.complete` | 负责人或已确认代班人 | 写执行记录并更新计划；版本/状态冲突409，执行人不符403 |

周期计划允许多次执行；实现时应以计划实例或执行日期建立去重依据，不能给`plan_id`设置全局唯一约束。

## 5. 救助事件与任务接口

| 方法与路径 | Controller方法 | 应用服务方法 | 权限与状态 |
|---|---|---|---|
| `POST /rescue-cases` | `RescueCaseController.create` | `RescueCaseApplicationService.create` | 志愿者/管理员；要求幂等键 |
| `POST /rescue-cases/{id}/tasks` | `RescueCaseController.createTask` | `RescueCaseApplicationService.createTask` | 事件负责人/管理员；事件未结束 |
| `POST /rescue-tasks/{id}/join` | `RescueTaskController.join` | `RescueTaskApplicationService.join` | 满足能力要求的志愿者；任务未结束 |
| `POST /rescue-tasks/{id}/start` | `RescueTaskController.start` | `RescueTaskApplicationService.start` | 任务负责人；`CLAIMED` |
| `POST /rescue-tasks/{id}/progress` | `RescueTaskController.addProgress` | `RescueTaskApplicationService.addProgress` | 有效参与者；`IN_PROGRESS` |
| `POST /rescue-tasks/{id}/leave` | `RescueTaskController.leave` | `RescueTaskApplicationService.leave` | 当前参与者；未结束任务 |
| `POST /rescue-tasks/{id}/assign` | `AdminRescueTaskController.assign` | `RescueTaskApplicationService.assign` | 管理员；`PAUSED`，接手人能力合格 |
| `POST /rescue-tasks/{id}/pause` | `RescueTaskController.pause` | `RescueTaskApplicationService.pause` | 负责人；`IN_PROGRESS` |
| `POST /rescue-tasks/{id}/resume` | `AdminRescueTaskController.resume` | `RescueTaskApplicationService.resume` | 管理员；`PAUSED`且已有参与者 |
| `POST /rescue-tasks/{id}/submit-result` | `RescueTaskController.submitResult` | `RescueTaskApplicationService.submitResult` | 参与者；`IN_PROGRESS`且已有结果记录 |
| `POST /admin/rescue-tasks/{id}/review-result` | `AdminRescueTaskController.reviewResult` | `RescueTaskApplicationService.reviewResult` | 管理员；`PENDING_REVIEW` |
| `POST /admin/rescue-tasks/{id}/cancel` | `AdminRescueTaskController.cancel` | `RescueTaskApplicationService.cancel` | 管理员；任一未结束状态 |

上述写接口都以`RescueTask`为事务聚合根，并执行版本检查。`join`能力不足返回422，非参与者更新进度返回403，状态或版本不匹配返回409。最后一名参与者退出时，`CLAIMED`任务回到`WAITING`，`IN_PROGRESS`任务进入`PAUSED`。

## 6. 领养与试养接口

| 方法与路径 | Controller方法 | 应用服务 | 权限 | 事务与错误 |
|---|---|---|---|---|
| `POST /adoption-applications` | `AdoptionApplicationController.submit` | `AdoptionApplicationService.submit` | 注册用户；要求幂等键 | 写申请和隐私材料引用；重复有效申请409 |
| `POST /admin/adoption-applications/{id}/review` | `AdminAdoptionController.review` | `AdoptionApplicationService.review` | 管理员 | 写审核和Outbox；状态/版本冲突409 |
| `POST /adoption-applications/{id}/handover` | `AdminAdoptionController.handover` | `AdoptionApplicationService.handover` | 管理员；要求幂等键 | 创建试养、更新动物、关闭竞争申请；全部同事务 |
| `POST /trial-adoptions/{id}/complete` | `AdminTrialController.complete` | `TrialAdoptionService.complete` | 管理员 | 正式领养/延长/退回；缺少对应决定字段422 |

隐私材料在Response DTO中默认缺失。只有管理员和与当前申请相关且确有业务需要的人员能通过专门查询获得最少字段。

## 7. 社区与审核接口

| 方法与路径 | Controller方法 | 应用服务 | 权限 | 事务与错误 |
|---|---|---|---|---|
| `POST /community/posts` | `CommunityPostController.create` | `CommunityPostApplicationService.create` | 未受发帖限制的注册用户；要求幂等键 | 领养日记需有效领养关系；可见范围非法422 |
| `POST /community/posts/{id}/comments` | `CommunityCommentController.create` | `CommentApplicationService.create` | 未受评论限制的注册用户 | 帖子不可见/已关闭时404或409 |
| `POST /community/reports` | `ContentReportController.create` | `ModerationApplicationService.report` | 注册用户 | 同一用户重复活动举报409 |
| `POST /moderation/reports/{id}/decision` | `ModerationController.decide` | `ModerationApplicationService.decide` | 审核员或管理员 | 举报、处置、内容/限制、审计和Outbox同事务 |

普通动态与领养日记共用接口，通过`postType`进入不同资格校验。可见范围在查询层再次执行，不能把前端不显示当作访问控制。

## 8. 通知接口

| 方法与路径 | Controller方法 | 应用服务 | 权限和过滤 |
|---|---|---|---|
| `GET /notifications` | `NotificationController.listMine` | `NotificationQueryService.listByRecipient` | 当前登录用户；接收人ID强制取JWT，不接受查询他人 |

通知查询由Nginx路由到通知服务。列表支持`page`、`size`、`createdAt`排序和状态过滤。通知服务不能查询核心库补齐隐私数据，消息内容必须在消费时由最小事件载荷生成。

## 9. 内部事件接口

事件信封固定包含：

| 字段 | 类型 | 说明 |
|---|---|---|
| `eventId` | string | 全局唯一，消费幂等键 |
| `eventType` | string | 带版本的事件名，如`rescue.task-assigned.v1` |
| `occurredAt` | datetime | UTC发生时间 |
| `traceId` | string | 跨HTTP和消息链路追踪 |
| `recipientId` | int64 | 通知接收人逻辑标识 |
| `payload` | object | 生成通知所需的最小字段 |

建议的首批事件：

- `animal.clue-more-info-requested.v1`
- `animal.clue-approved.v1`
- `rescue.task-assigned.v1`
- `rescue.task-paused.v1`
- `rescue.task-reviewed.v1`
- `adoption.application-reviewed.v1`
- `adoption.trial-started.v1`
- `community.report-decided.v1`

事件只能增加兼容的可选字段；删除字段、改变含义或改变类型必须发布新版本。消费者记录未知事件并进入受控告警，不能无限重试无法识别的版本。

## 10. 鉴权矩阵

| 操作 | 游客 | 注册用户 | 志愿者 | 审核员 | 管理员 |
|---|---:|---:|---:|---:|---:|
| 浏览公开动物档案 | ✓ | ✓ | ✓ | ✓ | ✓ |
| 提交动物/领养/社区数据 | - | ✓ | ✓ | ✓ | ✓ |
| 核实线索、喂养和救助执行 | - | - | ✓ | - | ✓ |
| 管理员最终批准线索 | - | - | - | - | ✓ |
| 内容举报处置 | - | - | - | ✓ | ✓ |
| 领养审核和交接 | - | - | - | - | ✓ |
| 档案合并、任务验收和取消 | - | - | - | - | ✓ |
| 查询本人通知 | - | ✓ | ✓ | ✓ | ✓ |

志愿者仍需能力标签和对象关系校验；表格中的角色只是最低入口条件。

## 11. 接口覆盖边界

当前OpenAPI没有定义以下接口，因此第15周只做内部类与未来端点规划，不把它们写成已经承诺的HTTP路径：

- 救助线索提交、现场评估、资源申请、医疗和安置；
- 喂养请假、代班、错过处理和重新排期；
- 领养发布、补充材料、回访、协助和退养；
- 点赞、收藏、关注、帖子查询和内容修改；
- 文件上传、账号禁用、通知已读和管理员死信补发。

这些能力仍属于需求范围，应在对应迭代开始前先扩充OpenAPI，再实现Controller和契约测试。
