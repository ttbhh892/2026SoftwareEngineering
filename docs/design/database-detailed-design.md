# 数据库详细设计

- **版本：** V1.0
- **日期：** 2026-12-23
- **对应模型：** [数据库ER图](../../models/database-er.mmd)
- **数据库：** MySQL 8
- **迁移工具：** Flyway

## 1. 设计约定

- 表名、字段名使用小写下划线；Java属性使用小驼峰。
- 主键统一使用 `BIGINT`，由应用生成不可顺序猜测的分布式ID。
- 业务时间使用 `DATETIME(3)`并按UTC保存，API层转换为ISO 8601。
- 可修改聚合包含 `version INT NOT NULL DEFAULT 0`，使用乐观锁。
- 业务表默认包含 `created_at`、`updated_at`；需要追责时还包含 `created_by`、`updated_by`。
- 删除、归档、撤回和隐藏优先使用业务状态，不直接物理删除审计相关数据。
- 联系方式、精确区域和领养隐私材料加密保存；密钥不进入数据库或仓库。
- JSON字段只保存结构变化频繁且不用于核心关联的数据，如字段取舍和事件载荷；主查询条件必须拆成普通字段。

核心系统使用 `campus_animal` Schema；通知服务使用独立 `campus_notification` Schema。两者只通过 `event_id`、`recipient_id` 和消息契约建立逻辑关系，不创建跨库外键。

## 2. 账号与权限表

| 表 | 作用 | 关键字段 | 约束和索引 |
|---|---|---|---|
| `users` | 用户账号与安全状态 | `username`、`password_hash`、`nickname`、`contact_ciphertext`、`status`、`version` | `uk_users_username(username)`；`idx_users_status(status)` |
| `roles` | 系统角色字典 | `code`、`name` | `uk_roles_code(code)` |
| `user_roles` | 用户与角色多对多关系 | `user_id`、`role_id` | 联合主键；两个外键；按`role_id`反向索引 |
| `volunteer_applications` | 志愿者资格申请 | `applicant_id`、`capabilities`、`status`、`reviewer_id`、`reason` | `idx_volunteer_app_status_created(status, created_at)`；同一用户仅一个处理中申请 |
| `user_restrictions` | 发帖、评论等限制 | `user_id`、`restriction_type`、`expires_at`、`reason` | `idx_restriction_user_type(user_id, restriction_type, expires_at)` |

`password_hash`仅保存哈希结果。`contact_ciphertext`不能参与模糊查询；需要查重时使用独立的规范化摘要字段，而不是保存明文。

## 3. 动物线索与档案表

| 表 | 作用 | 关键字段 | 约束和索引 |
|---|---|---|---|
| `activity_areas` | 内部精确区域与公开模糊名称映射 | `public_name`、`geofence_ciphertext`、`privacy_level` | `idx_area_privacy(privacy_level)` |
| `animal_clues` | 用户提交和核实的线索 | `reporter_id`、`area_id`、`animal_id`、`appearance`、`found_at`、`status`、`version`、`reviewer_id`、`recommendation`、`target_animal_id`、`media_ids` | `idx_clue_status_created(status, created_at, id)`；`idx_clue_area_found(area_id, found_at)`；`idx_clue_reporter_created(reporter_id, created_at, id)` |
| `animal_clue_decisions` | 追加式核实与批准证据（V1504） | `clue_id`、`operator_id`、`action`、`from_status`、`to_status`、`target_animal_id`、`reason`、`resulting_version`、`request_id`、`created_at` | 线索/操作人外键；同线索和结果版本唯一 |
| `animals` | 可信动物档案 | `area_id`、`display_name`、`species`、`appearance`、`status`、`version` | `idx_animal_status_created(status, created_at)`；`idx_animal_area_status(area_id, status)` |
| `animal_observations` | 动物观察和健康变化 | `animal_id`、`observer_id`、`health_summary`、`observed_at` | `idx_observation_animal_time(animal_id, observed_at)` |
| `animal_merge_records` | 档案合并及恢复依据 | `source_animal_id`、`target_animal_id`、`operator_id`、`field_decisions`、`reason` | `idx_merge_source(source_animal_id)`；`idx_merge_target(target_animal_id)` |

V1503已加入核实人、建议类型与建议目标；V1504按每次决定追加核实/批准时间、操作者、原因和请求ID。待批准线索的`animal_id`为空，最终批准后才建立正式关联，数据库CHECK与外键共同约束。观察和合并表仍为后续设计；来源档案和目标档案不能相同，已归档来源不能再次作为新合并目标。

## 4. 喂养表

| 表 | 作用 | 关键字段 | 约束和索引 |
|---|---|---|---|
| `feeding_plans` | 单次或周期喂养安排 | `animal_id`、`owner_id`、`planned_at`、`recurrence_rule`、`food`、`expected_amount`、`status`、`version` | `idx_feed_animal_time(animal_id, planned_at)`；`idx_feed_owner_time(owner_id, planned_at)` |
| `feeding_assignments` | 负责人、代班人与确认状态 | `plan_id`、`volunteer_id`、`assignment_type`、`status` | `uk_feed_assignment(plan_id, volunteer_id, assignment_type)` |
| `feeding_records` | 每次实际执行结果 | `plan_id`、`executor_id`、`executed_at`、`actual_food`、`actual_amount`、`animal_condition`、`result` | `idx_feed_record_plan_time(plan_id, executed_at)` |

周期计划与执行记录是一对多。单次计划可通过业务规则限制只能有一个成功执行记录；周期计划按实例日期生成执行唯一键，避免网络重试产生重复记录。

## 5. 救助协作表

| 表 | 作用 | 关键字段 | 约束和索引 |
|---|---|---|---|
| `rescue_cases` | 一次完整救助事件 | `animal_id`、`owner_id`、`urgency`、`status`、`version` | `idx_case_status_urgency(status, urgency, created_at)` |
| `rescue_tasks` | 事件下的可协作任务 | `case_id`、`leader_id`、`task_type`、`required_capability`、`status`、`version` | `idx_task_case_status(case_id, status)`；`idx_task_leader_status(leader_id, status)` |
| `task_participants` | 志愿者加入、退出和贡献关系 | `task_id`、`volunteer_id`、`joined_at`、`left_at` | `idx_participant_task_active(task_id, left_at)`；应用保证同一用户至多一个有效参与关系 |
| `rescue_progress` | 任务进度时间线 | `task_id`、`author_id`、`content`、`created_at` | `idx_progress_task_time(task_id, created_at)` |
| `resource_requests` | 车辆、笼具、药品等申请 | `case_id`、`resource_type`、`status`、`reviewer_id` | `idx_resource_case_status(case_id, status)` |
| `medical_records` | 医疗机构、检查和建议 | `case_id`、`institution`、`result_summary`、`advice` | `idx_medical_case_time(case_id, created_at)` |
| `foster_placements` | 临时安置与交接 | `case_id`、`caregiver_id`、`start_at`、`end_at`、`status` | `idx_foster_case_status(case_id, status)` |

救助任务状态只通过动作接口改变。`task_participants`不物理删除退出记录；重新加入可以新建记录，历史贡献仍可追溯。任务验收结论建议存入独立状态历史或审计详情，不能只覆盖一个备注字段。

## 6. 领养与试养表

| 表 | 作用 | 关键字段 | 约束和索引 |
|---|---|---|---|
| `adoption_listings` | 动物领养发布 | `animal_id`、`publisher_id`、`status`、`published_at` | `idx_listing_status_time(status, published_at)`；同一动物最多一个有效发布 |
| `adoption_applications` | 申请与审核主记录 | `listing_id`、`applicant_id`、`private_profile_ciphertext`、`status`、`version` | `idx_application_listing_status(listing_id, status)`；同一申请人对同一发布不能重复有效申请 |
| `trial_adoptions` | 交接后的试养 | `application_id`、`start_at`、`expected_end_at`、`status` | `uk_trial_application(application_id)`；同一动物只有一个有效试养由事务保证 |
| `adoption_follow_ups` | 回访任务和结果 | `trial_id`、`author_id`、`followed_at`、`summary` | `idx_followup_trial_time(trial_id, followed_at)` |
| `return_records` | 试养或正式领养后的退养记录 | `trial_id`、`reason`、`returned_at` | `idx_return_trial_time(trial_id, returned_at)` |

隐私材料采用密文或私有对象标识保存，公共查询绝不返回。交接事务需要锁定申请、动物和同一发布下其他活动申请，确保只有一个申请进入试养。

## 7. 社区与治理表

| 表 | 作用 | 关键字段 | 约束和索引 |
|---|---|---|---|
| `community_posts` | 动态和领养日记 | `author_id`、`animal_id`、`post_type`、`visibility`、`content`、`status`、`version` | `idx_post_status_time(status, created_at)`；`idx_post_animal_time(animal_id, created_at)` |
| `comments` | 评论与回复 | `post_id`、`author_id`、`parent_id`、`content`、`status` | `idx_comment_post_time(post_id, created_at)` |
| `post_reactions` | 点赞、收藏等反应 | `post_id`、`user_id`、`reaction_type` | 联合主键防止同类重复反应 |
| `animal_follows` | 用户关注动物 | `animal_id`、`user_id` | 联合主键 |
| `content_reports` | 内容举报 | `reporter_id`、`target_type`、`target_id`、`reason`、`status` | `idx_report_status_time(status, created_at)`；避免同一用户重复活动举报 |
| `moderation_records` | 审核结论与理由 | `report_id`、`moderator_id`、`decision`、`reason` | `idx_moderation_report_time(report_id, created_at)` |

`target_type + target_id`属于多态引用，数据库不能直接建立统一外键，因此应用服务必须校验目标存在。帖子和评论隐藏后仍保留必要审计数据，普通查询默认排除非公开状态。

## 8. 支撑与通知表

| 表 | 所属库 | 作用 | 关键约束和索引 |
|---|---|---|---|
| `audit_logs` | 核心库 | 关键管理操作审计 | `idx_audit_target(target_type, target_id, created_at)`；`idx_audit_operator(operator_id, created_at)` |
| `notification_outbox` | 核心库 | 待发布领域事件 | `uk_outbox_event_id(event_id)`；`idx_outbox_status_retry(status, next_retry_at)` |
| `idempotency_records` | 核心库 | 关键POST请求幂等结果 | `uk_idempotency(user_id, endpoint, idempotency_key)`；按过期时间清理 |
| `media_files` | 核心库 | 私有对象、所有者和安全检查结果 | `uk_media_object_key(object_key)`；`idx_media_owner(owner_id, created_at)` |
| `notifications` | 通知库 | 站内通知和已读状态 | `uk_notification_event_recipient(event_id, recipient_id)`；`idx_notification_recipient_status(recipient_id, status, created_at)` |
| `consumed_events` | 通知库 | 消息消费幂等 | `uk_consumed_event_id(event_id)` |

`notification_outbox.payload`只包含生成通知所需的最小数据。建议增加 `aggregate_type`、`aggregate_id`、`trace_id`、`available_at`、`next_retry_at`、`last_error`字段，便于排查和补发。

## 9. 状态字段

状态在Java中使用枚举，在数据库中使用受控字符串，不使用难以迁移的数据库ENUM。

| 聚合 | 主要状态 |
|---|---|
| 动物档案 | `NORMAL`、`RESCUING`、`RECOVERING`、`ADOPTABLE`、`TRIAL`、`ADOPTED`、`MISSING`、`DECEASED`、`ARCHIVED` |
| 动物线索 | `PENDING_VERIFICATION`、`VERIFYING`、`PENDING_SUPPLEMENT`、`PENDING_APPROVAL`、`LINKED`、`CREATED_ANIMAL`、`REJECTED`、`EXPIRED` |
| 喂养计划 | `DRAFT`、`CHECKING`、`CONFIRMING`、`SCHEDULED`、`WAITING_SUBSTITUTE`、`IN_PROGRESS`、`COMPLETED`、`MISSED`、`CANCELLED` |
| 救助任务 | `WAITING`、`CLAIMED`、`IN_PROGRESS`、`PAUSED`、`PENDING_REVIEW`、`COMPLETED`、`CANCELLED` |
| 领养申请 | `DRAFT`、`SUBMITTED`、`PENDING_SUPPLEMENT`、`INTERVIEWING`、`ASSESSING`、`APPROVED`、`PENDING_HANDOVER`、`TRIAL`、`ADOPTED`、`REJECTED`、`WITHDRAWN`、`EXPIRED`、`CLOSED` |
| 社区内容 | `VISIBLE`、`TEMPORARILY_HIDDEN`、`HIDDEN`、`DELETED`、`PENDING_MODIFICATION` |

应用启动时不自动修改表结构。任何状态新增、字段变更和索引调整都必须通过Flyway脚本和PR评审。

## 10. Flyway迁移计划

```text
backend/src/main/resources/db/migration/
├── V1000__create_auth_tables.sql
├── V1500__create_support_tables.sql
├── V1501__identity_sessions.sql
├── V1502__admin_user_lookup.sql
├── V1503__create_animal_core_tables.sql
├── V1504__create_animal_clue_decisions.sql
├── V1505__create_media_files.sql
├── V1506__create_media_bindings.sql
├── V1507__create_rescue_intake.sql
├── V1508__create_community_posts.sql
└── V1509__extend_community_posts_and_animal_follows.sql

notification-service/src/main/resources/db/migration/
└── V1000__create_notification_tables.sql
```

V1503交付#21的区域、动物与线索基础表；V1504保存#22/#23的追加式核实/批准证据；V1505创建#28的媒体元数据表，避免与动物模块复用V1503。`media_ids`仅保存媒体引用ID，不替代#28的安全元数据和授权绑定。后续观察、归并、喂养和救助等表按各任务新增迁移，不复用已执行版本。


V1509按main原规约补充`animal_id`、动物关注联合主键与图片/关联历史；新发动物必填，数据库仅为兼容社区初始记录保留可空列。

V1508新增社区自己的`community_posts`与`community_post_history`：动态保存作者、正文、话题、可见范围、状态和版本；历史按`post_id + resulting_version`唯一约束保留发布/编辑/删除快照。列表分别以公开可见条件、作者和关联对象建立索引。目前按main要求保留动物必选与PUBLIC范围；C侧图片/引用/关注已实现契约调用，但真实能力等#76～#79，不能把字段存在或替身测试当作真实接通。

迁移脚本提交后不得修改已经在共享环境执行过的版本，应新增后续迁移。CI使用空MySQL容器执行全部迁移，并运行约束和索引相关集成测试。

## 11. 数据保留与备份

- 审计日志、档案合并记录和领养交接记录不得由普通用户删除。
- Outbox成功事件保留一段可配置时间后归档；失败和死信事件保留到人工确认。
- 用户请求删除公开内容时隐藏正文，但按隐私政策保留最少审计证据。
- MySQL每日备份并定期验证恢复；MinIO对象和数据库引用使用同一备份清单核对。
- 测试环境只使用脱敏或生成数据，不复制真实联系方式和领养材料。

## #39 救助接入落地（V1507）

`rescue_clues`保存提交人、区域、摘要、加密private_data、媒体ID、核实人、核实依据与版本；`rescue_assessments`保存现场事实、紧急度和措施；`rescue_cases`保存来源线索、评估、动物、负责人和事件状态。来源线索及评估与事件分别有唯一约束，转事件使用线索行锁与版本检查，相关动物经animal.api受控端口维护。详细位置/联系方式不放入审计或Outbox。

V1507扩展media_bindings的目标类型约束为ANIMAL_CLUE/RESCUE_CLUE；上传安全、归属与绑定仍由公共媒体能力承担。子任务、资源和医疗表由#40～#43后续迁移建立。
