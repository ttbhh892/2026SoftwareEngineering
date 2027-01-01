# #51 社区模块：公开文字阶段

负责人：成员C / ttbhh892。本次按用户确认推进社区后端与页面，不接管其他成员的媒体、动物、救助或领养实现。

## 已完成且可独立运行

- 社区信息流、话题筛选、时间排序、分页、详情、发布、本人管理、编辑、软删除与本人历史。
- 匿名仅可读公开可见动态；发布须真实登录；修改/删除仅本人；他人历史返回404；被删除动态不再公开读取。
- 发布使用幂等键：相同键/内容重放得到同一记录，不再次消耗发布配额；不同内容复用键返回409。
- 修改与删除携带版本号并行锁定记录；旧版本409，页面要求重新加载，不自动重放。
- 发布配额默认每用户每自然分钟5次，当前为单实例内存实现，不宣称多实例全局限流。
- 发布/修改/删除与本人历史、审计、Outbox在同一真实MySQL事务中执行；外层回滚测试验证全部回滚。
- 新增V1507，仅创建社区自己的`community_posts`和`community_post_history`，不读取其他模块的内部表。
- 正文按文本显示，不能执行用户输入的HTML/脚本；公共响应不包含联系方式、精确地理字段或对象存储地址。
- 页面沿用暖色主题和手机布局，没有伪造图片、日记、评论或审核成功按钮。

主入口`/community`；`/community/new`发布；`/community/mine`本人列表；`/community/:id`详情；`/community/:id/edit`编辑；`/community/:id/history`本人历史。

## 接口

所有路径以`/api/v1`开头：

| 方法 | 路径 | 当前行为 |
| --- | --- | --- |
| GET | `/community/posts/capabilities` | 声明当前真实开放能力：PUBLIC文字，不含社区图片/关联/领养日记 |
| GET | `/community/posts` | PUBLIC或需登录的MINE；topic/page/size/sort可用 |
| GET | `/community/posts/{id}` | 仅公开且VISIBLE记录，否则404 |
| POST | `/community/posts` | 普通UPDATE，正文1～5000字，最多5个1～24字话题，须幂等键 |
| PUT | `/community/posts/{id}` | 本人修改正文/话题，须原version |
| DELETE | `/community/posts/{id}?version=...` | 本人软删除，保留历史与审计 |
| GET | `/community/posts/{id}/history` | 仅本人分页查看，匿名401、非本人404 |

OpenAPI同步补齐上述接口。普通日常不必强制关联动物，故`animalId`改为可选；新增可选救助/领养关联字段，但在真实校验端口接通前一律503拒绝，不允许以裸ID绕过校验。

## 为什么#51仍不能Close

#51的正式清单还包含图片、动物/救助/领养关联以及后续关注筛选；公开文字阶段通过不等于整张Issue完成。

1. **社区媒体扩展（需D协作）**：已关闭的#28完成了线索MVP；当前`DatabaseMediaBinding`和V1506约束只支持`ANIMAL_CLUE`，并没有`COMMUNITY_POST`业务绑定与读取策略。社区图片默认关闭；服务端收到图片引用返回`COMMUNITY_MEDIA_UNAVAILABLE`、503。D真正扩展绑定、解绑/编辑、业务授权与新迁移后，再确认开启`community.media-binding-enabled`并补真实带图回归。不能直接改已应用V1506，也不能只打开开关便称接通。
2. **关联对象公开校验（需B/D协作）**：当前动物仅导出`AreaQuery`，救助/领养尚无对应公开校验能力。C在`community.api.CommunityReferencePort`定义了协作契约：领域只声明自己支持的类型并验证对象是否允许关联和公开披露。没有适配器时503、`REFERENCE_SERVICE_UNAVAILABLE`，不跨模块直读动物、救助或领养表。
3. **C仍需完成的工作**：依赖接通后接上真实图片/关联选择与显示；完成关注动物筛选（与#54协同）、发布后治理与可见策略的完整联调；不能将这些剩余工作全部归为“等别人”。
4. **正式交付**：本次代码还需PR评审与远端CI/合入；依赖已关闭仅表示可以开工，不表示#51自动完成。

## 与后续任务的边界

- #52：当前仅PUBLIC，RELATED_VOLUNTEERS/ADMINS_ONLY返回503。需C统一所有读取入口与范围变更策略，且“相关志愿者”的对象关系须通过真实领域端口推导。
- #53：ADOPTION_DIARY返回503，需D的#48有效领养关系能力及#51/#52。
- #54：未增加评论、点赞、收藏、关注假按钮；需C后续实现持久化、计数/唯一约束和可见性检查。
- #55/#56：未实现举报或禁言；C预留`CommunityWritePolicy`扩展点供#56接入，不能把默认账号有效性检查当作禁言已完成。

## 验证与重跑

```powershell
# 仓库根目录：隔离Testcontainers MySQL
.\mvnw.cmd -pl backend "-Dtest=CommunityIntegrationTests,ModularityTests" test

# frontend：真实本机后端/数据库
npm run test
npm run build
npm run test:community
```

完整 Maven verify 构建成功，后端与通知服务合计49项测试通过（0失败、0错误、0跳过）。其中6项社区真实MySQL集成测试与模块边界检查通过；包含持久化、幂等、越权、并发版本、限流及事务回滚。10组社区浏览器检查通过，涵盖响应丢失重试、公开读取、筛选、编辑冲突、删除历史、权限、429和375px布局。未接通能力的拒绝检查不能算完整功能通过。

证据见`docs/development/evidence/member-c-20270101/community/`。测试只创建并清理专属账号、帖子、历史、审计/事件与幂等记录，不保留演示用户或默认密码。

共享文件只做本模块必要配套：安全配置仅新增社区公开GET路径；全库迁移测试仅同步V1507后的版本数量。没有修改A的认证业务、B的动物业务或D的媒体实现。
