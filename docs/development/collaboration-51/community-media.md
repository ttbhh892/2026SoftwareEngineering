# [UC14-05] 社区图片上传用途、精确绑定替换与实时读取授权（D协作）

负责人：D / Elysiumgo。

规约基线：远程main `28b57c470fbe7a2507b6edac3d3936c366127ac3`。依据SRS FR-COMM-01/02/06/11、详细设计§8/§9及原OpenAPI的`animalId`必填规则。关联 #51；仅补所负责领域的公开能力，不转移业务所有权，不表示原MVP Issue未完成。C当前实现位于PR #74，端口源文件位于`community/api`。

## 范围

#28原MVP仅支持ANIMAL_CLUE。本项新增COMMUNITY_POST用途和业务引用能力，不重开#28，不修改动物线索原有规则。

## HTTP与公开端口要求

1. 复用POST `/api/v1/media` multipart的file/purpose，新增purpose=COMMUNITY_POST；沿用当前JPEG/PNG、10MiB、像素/解码资源上限、服务端重编码/EXIF清理与私有MinIO存储。成功201 `{id,status:"READY"}`；格式/大小/安全失败沿用现有400/413/422及Error(code,message,requestId,details)。不得只校验扩展名。
2. 在support公开API提供通用“精确替换业务引用”能力：输入CurrentUser、targetType、targetId、完整mediaIds（空数组解绑全部）。校验READY、安全、用途、归属/既有授权、≤9、无重复；只替换该目标的绑定，不能删除他人目标引用。幂等重复不重复绑定，与C帖子/历史/审计/Outbox加入同一核心事务，禁止REQUIRES_NEW独立提交。
3. GET `/api/v1/media/{id}`继续按请求时的业务对象可读性授权；公开可见帖子可匿名读其当前图片，删除/隐藏/收紧范围/编辑移除后旧链接不得继续公开读取；无权/不存在404。不能仅凭“曾被绑定”或用户是管理员就永久公开。
4. main已有support.api.MediaVisibilityPort，C已实现COMMUNITY_POST的canReadPublic回调；复用现有SPI，不另造重复接口。**support不得反向依赖community包，避免community→support→community模块循环。** C同时保留逐媒体检查CommunityMediaAccessPort；本轮已接入main现有公共SPI，D主要补COMMUNITY_POST用途及精确替换绑定写接口，完成后C补写适配。
5. C侧写适配契约为`CommunityMediaPort.available()`和`replaceBindings(actor,postId,mediaIds)`。D提供support通用接口后C接桥接；D无需修改community实现。available仅在上传、替换、实时读取授权全接通时true。当前没有生产Fake，也不使用反射绕过未交付接口。

## 验收标准

- [ ] 真实MinIO上传社区图片，验证文件头/尺寸/EXIF清理；他人上传文件、私密非社区用途与未READY文件不能夹带公开。
- [ ] 同一事务完成新帖绑定；编辑添加/移除准确；删除解绑；绑定失败整个帖子、历史、审计、Outbox、幂等结果回滚。
- [ ] 匿名可读当前公开图片；编辑移除/删除后，复制的旧媒体链接返回404。作者是否仍可按上传所有者读取需沿用私有管理权限，不能据此向匿名放行。
- [ ] 多目标引用不会误删；并发编辑/绑定/清理不会误删在用对象，重复操作不重复绑定。
- [ ] 模块边界检查通过，无support反向依赖community；保留线索MVP现有测试。
- [ ] C接入后补真实“上传→带图发布→匿名浏览→编辑换图→删除→旧链接拒绝”证据。

## 依赖

复用已关闭#18/#20/#28。可先冻结完整替换绑定写端口契约，C并行补适配；不要依赖#51关闭。媒体表约束扩展必须使用新的未占用Flyway版本，禁止修改已应用V1506。

## 交付与验收记录

- [ ] PR说明实际接口、错误语义、正常/越权/缺失对象/并发或回滚测试及证据；模块边界检查与CI通过。
- [ ] 只改本人负责领域，新增必要迁移；不修改main已应用迁移；PR #74社区迁移已顺延V1508/V1509。新增迁移编号提交前重新核对主分支与在途PR，避免撞号。
- [ ] C接入真实实现并复跑社区端到端；替身测试不能作为本Issue真实完成证据。
- [ ] 不读取或输出精确位置、联系方式、私密领养材料、对象存储地址。

当前阻塞的是#51相应真实能力，C可并行开发契约、页面和测试。不要把此Issue设置为依赖#51关闭，否则形成循环。
