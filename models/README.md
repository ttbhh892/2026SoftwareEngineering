# 分析模型源文件

本目录保存校园流浪动物信息协作平台第 12 周分析模型。模型根据需求文档 V1.0 编写，覆盖类图、状态图和顺序图。源文件统一使用 Mermaid 文本格式，便于 Git 版本比较、PR 评审和重新生成图片。

## 模型清单

| 文件 | 类型 | 覆盖内容 |
|---|---|---|
| [class-model.mmd](class-model.mmd) | 类图 | 20 个分析类，覆盖账号、志愿者、动物、喂养、救助、领养、通知和审计 |
| [state-animal-profile.mmd](state-animal-profile.mmd) | 状态图 | 动物档案从正常关注到救助、领养、失联和归档 |
| [state-volunteer-application.mmd](state-volunteer-application.mmd) | 状态图 | 志愿者申请的提交、通过、拒绝和重新提交 |
| [state-feeding-plan.mmd](state-feeding-plan.mmd) | 状态图 | 喂养计划的冲突检查、执行、完成和取消 |
| [state-rescue-task.mmd](state-rescue-task.mmd) | 状态图 | 救助任务的认领、执行、完成和取消 |
| [state-adoption-application.mmd](state-adoption-application.mmd) | 状态图 | 领养申请的审核、撤回、完成和联动关闭 |
| [seq-uc01-register-login.mmd](seq-uc01-register-login.mmd) | 顺序图 | UC-01 用户注册与登录 |
| [seq-uc02-volunteer-application.mmd](seq-uc02-volunteer-application.mmd) | 顺序图 | UC-02 申请并审核志愿者身份 |
| [seq-uc03-animal-clue-review.mmd](seq-uc03-animal-clue-review.mmd) | 顺序图 | UC-03 提交并审核动物线索 |
| [seq-uc04-create-feeding-plan.mmd](seq-uc04-create-feeding-plan.mmd) | 顺序图 | UC-04 创建喂养计划并检查冲突 |
| [seq-uc05-complete-feeding.mmd](seq-uc05-complete-feeding.mmd) | 顺序图 | UC-05 完成喂养并登记记录 |
| [seq-uc06-rescue-clue-to-task.mmd](seq-uc06-rescue-clue-to-task.mmd) | 顺序图 | UC-06 救助线索核实并转为正式任务 |
| [seq-uc07-rescue-collaboration.mmd](seq-uc07-rescue-collaboration.mmd) | 顺序图 | UC-07 多名志愿者协同完成救助任务 |
| [seq-uc08-adoption-review.mmd](seq-uc08-adoption-review.mmd) | 顺序图 | UC-08 提交并审核领养申请 |
| [seq-uc09-adoption-completion.mmd](seq-uc09-adoption-completion.mmd) | 顺序图 | UC-09 确认领养交接并结束其他申请 |
| [seq-uc10-admin-user-management.mmd](seq-uc10-admin-user-management.mmd) | 顺序图 | UC-10 管理员禁用或恢复用户账号 |

## 建模约定

- 类的标识符和成员名称使用英文，类标题及每个字段后附对应中文，方便后续映射到程序代码。
- `1`、`0..1`、`0..*` 表示关联多重性，`*--` 表示组合关系，`-->` 表示可导航关联。
- 游客是未登录访问状态，不作为持久化分析类。
- 状态图必须描述正常路径和异常路径，终态不得存在无法解释的后续转换。
- 每张顺序图只描述一个用例，包含主要参与者、权限检查、数据保存、失败分支和关键返回结果。
- 模型停留在分析层，不展开数据库表、具体框架类或内部函数调用。

## 预览与重新生成

可以在支持 Mermaid 的编辑器中打开 `.mmd` 文件，也可以使用 Mermaid CLI 导出 SVG：

```sh
npx @mermaid-js/mermaid-cli -i models/class-model.mmd -o models/rendered/class-model.svg
npx @mermaid-js/mermaid-cli -i models/state-rescue-task.mmd -o models/rendered/state-rescue-task.svg
npx @mermaid-js/mermaid-cli -i models/seq-uc07-rescue-collaboration.mmd -o models/rendered/seq-uc07-rescue-collaboration.svg
```

## 评审重点

1. 类图中的每个类是否都能追溯到明确需求或业务规则。
2. 动物线索审核后创建新档案或关联已有档案的两种路径是否完整。
3. 救助任务与志愿者之间的多对多关系是否由 `TaskParticipant` 正确表达。
4. 状态图是否覆盖取消、拒绝、失联、冲突等异常路径。
5. 领养完成是否同步更新申请、动物档案、领养信息及其他未完成申请。
6. 顺序图是否体现后端权限校验、敏感数据保护和重要操作审计。
