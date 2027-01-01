# API 契约说明 V1.0

本文件定义第14周可评审的接口规则；[OpenAPI 文件](../../api/openapi.yaml)是机器可读契约。实现代码必须与 OpenAPI 保持一致。

## 1. 通用约定

- 基础路径：`/api/v1`
- 数据格式：`application/json; charset=utf-8`
- 时间格式：UTC 的 ISO 8601，例如 `2026-12-17T08:30:00Z`
- 认证方式：`Authorization: Bearer <access-token>`
- 请求追踪：服务端生成或透传 `X-Request-Id`
- 关键创建接口要求 `Idempotency-Key`：同一用户对同一接口使用同一键且请求内容相同时，返回首次请求的结果，不生成第二条记录；同一键对应不同内容时返回 `409 DUPLICATE_REQUEST`
- 列表参数统一为 `page`（从 0 开始）、`size`（默认 20，最大 100）和 `sort`；当前只允许按 `createdAt,asc` 或 `createdAt,desc` 排序，默认按创建时间倒序

## 2. 返回格式

单个资源直接返回资源对象，创建成功使用 `201 Created`。分页结果统一为：

```json
{
  "items": [],
  "page": 0,
  "size": 20,
  "total": 0
}
```

错误统一返回：

```json
{
  "code": "STATE_CONFLICT",
  "message": "当前状态不允许执行该操作",
  "requestId": "01JFD...",
  "details": [{ "field": "status", "reason": "expected SUBMITTED" }]
}
```

| HTTP 状态 | 业务码示例 | 含义 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON 或参数格式错误 |
| 401 | `UNAUTHENTICATED` | 未登录或令牌失效 |
| 403 | `FORBIDDEN` | 角色或对象归属不满足 |
| 404 | `RESOURCE_NOT_FOUND` | 资源不存在或无权感知其存在 |
| 409 | `STATE_CONFLICT`、`DUPLICATE_REQUEST` | 状态冲突、版本冲突或同一幂等键对应不同请求内容 |
| 422 | `BUSINESS_RULE_VIOLATION` | 参数合法但违反领域规则 |
| 429 | `RATE_LIMITED` | 请求频率超限 |

## 3. 权限与字段过滤

| 身份 | 访问原则 |
|---|---|
| 游客 | 只读公开动物、救助进展、领养和社区内容 |
| 注册用户 | 提交线索/申请/社区内容，维护本人数据 |
| 志愿者 | 在能力与任务范围内处理动物、喂养和救助数据 |
| 审核员 | 处理举报和社区限制，不得修改领养结论 |
| 管理员 | 审核、合并、交接、权限和审计管理 |

公共响应只返回 `areaName` 等模糊位置；`exactLocation`、联系方式、领养材料和医疗附件仅在角色与对象归属同时满足时返回。后端必须执行字段过滤，不能依赖前端隐藏。

## 4. 核心接口清单

图片与区域的请求字段、权限及跨模块绑定规则见 [图片与公开区域接口约定](media-area-contract.md)。

| 方法与路径 | 作用 | 最低权限/约束 |
|---|---|---|
| `POST /media` | 上传图片并取得媒体编号 | 已登录用户；图片检查和私有存储成功后返回 `READY` |
| `GET /media/{id}` | 查看图片 | 上传者或按绑定对象可见性授权；无权感知返回 404 |
| `GET /activity-areas` | 查询模糊区域选项 | 公开；不返回精确位置 |
| `POST /auth/register`、`POST /auth/login` | 注册、登录 | 公开；登录限流 |
| `POST /volunteer-applications` | 申请志愿者 | 注册用户 |
| `POST /admin/volunteer-applications/{id}/review` | 审核志愿者 | 管理员；只能审核待处理申请 |
| `POST /animal-clues` | 提交动物线索 | 注册用户；幂等 |
| `POST /animal-clues/{id}/review` | 核实线索并提出建档或关联建议 | 志愿者/管理员；不会直接建立正式档案 |
| `POST /admin/animal-clues/{id}/approve` | 最终批准建档或关联已有档案 | 管理员；必须已有核实建议，记录决定和版本 |
| `GET /animals`、`GET /animals/{id}` | 查询动物公开档案 | 公开；敏感字段过滤 |
| `POST /animals/{id}/merge` | 合并重复档案 | 管理员；记录取舍与原因 |
| `POST /feeding-plans` | 创建喂养计划 | 具备喂养能力的志愿者 |
| `POST /feeding-plans/{id}/complete` | 登记执行结果 | 负责人/已确认代班人 |
| `POST /rescue-cases` | 建立救助事件 | 志愿者/管理员 |
| `POST /rescue-cases/{id}/tasks` | 拆分救助任务 | 事件负责人/管理员 |
| `POST /rescue-tasks/{id}/join` | 加入任务 | 满足能力要求的志愿者 |
| `POST /rescue-tasks/{id}/start` | 开始执行已认领任务 | 任务负责人 |
| `POST /rescue-tasks/{id}/progress` | 更新任务进度 | 任务参与者 |
| `POST /rescue-tasks/{id}/leave` | 退出任务并保留贡献记录 | 当前参与者；最后一人退出时按阶段重开认领或暂停 |
| `POST /rescue-tasks/{id}/assign` | 为暂停任务安排接手人 | 管理员；核实接手人能力后恢复任务 |
| `POST /rescue-tasks/{id}/pause` | 因资源等条件阻塞而暂停 | 任务负责人；须说明原因 |
| `POST /rescue-tasks/{id}/resume` | 确认阻塞解除并恢复 | 管理员；须有参与者接手 |
| `POST /rescue-tasks/{id}/submit-result` | 提交任务结果等待验收 | 任务参与者；须已有进度或结果记录 |
| `POST /admin/rescue-tasks/{id}/review-result` | 验收结果或退回继续处理 | 管理员；验收通过后才标记完成 |
| `POST /admin/rescue-tasks/{id}/cancel` | 取消任务 | 管理员；保存原因和历史 |
| `POST /adoption-applications` | 提交领养申请 | 注册用户；幂等 |
| `POST /admin/adoption-applications/{id}/review` | 审核领养申请 | 管理员 |
| `POST /adoption-applications/{id}/handover` | 确认交接并创建试养 | 管理员；申请须已通过 |
| `POST /trial-adoptions/{id}/complete` | 正式领养/延长/退回 | 管理员；记录决定依据 |
| `POST /community/posts` | 发布动态或领养日记 | 注册用户；日记校验领养关系 |
| `POST /community/posts/{id}/comments` | 评论 | 未被限制评论的注册用户 |
| `POST /community/reports` | 举报内容 | 注册用户；同一内容避免重复举报 |
| `POST /moderation/reports/{id}/decision` | 作出处置决定 | 审核员/管理员 |
| `GET /notifications` | 查询本人通知 | 当前登录用户；服务端以令牌中的用户 ID 限定接收人，不接受客户端指定他人 ID |

## 5. 状态与并发约定

- 请求不能直接写入任意 `status`，只调用明确的审核、交接、完成等动作接口。
- 服务端同时检查当前状态和操作者权限；不满足时返回 `409 STATE_CONFLICT` 或 `403 FORBIDDEN`。
- 可编辑聚合携带 `version`。提交旧版本返回 409，客户端刷新后重新确认。
- 核实人可以提出新建或关联档案建议；只有管理员批准后才建立或关联正式档案。退回核实时保留原建议和审核记录。
- 救助任务在已认领阶段最后一名参与者退出时回到待认领；进行中最后一名参与者退出时进入已暂停，由管理员协调接手。已完成或已取消任务不允许加入、退出或改写进度。参与者提交结果后进入待验收，管理员通过后才完成；退回则继续执行。管理员可以取消未结束任务。
- 喂养执行记录包含实际时间、食物、数量、动物状态和说明；周期性计划可以产生多条执行记录。
- 领养交接、档案合并和审核决定在单个本地事务中写业务记录与审计/Outbox 记录。
- 外部通知发送失败不改变已经成功的业务结论。核心系统通过 Outbox 向 RabbitMQ 至少投递一次，通知服务以 `eventId` 幂等消费；超过重试阈值的消息进入死信队列。

## 6. 内部事件契约

通知事件不属于公开 REST API，事件名带版本，例如 `rescue.task-assigned.v1`、`adoption.approved.v1`。通用信封如下：

```json
{
  "eventId": "01JFD...",
  "eventType": "adoption.approved.v1",
  "occurredAt": "2026-12-17T08:30:00Z",
  "traceId": "8f4c...",
  "recipientId": 10001,
  "payload": { "applicationId": 30001, "animalId": 20001 }
}
```

消息只携带生成通知所需的最小字段，不携带精确位置、完整联系方式和领养隐私材料。消费者必须容忍新增可选字段，破坏性变化发布新的事件版本。

## 7. 兼容性

兼容变更可以新增可选字段或新端点；删除/改名字段、改变枚举语义或收紧必填条件属于破坏性变更，必须新增 API 主版本并记录 ADR。OpenAPI 变更应与实现、测试和文档在同一 PR 中评审。
