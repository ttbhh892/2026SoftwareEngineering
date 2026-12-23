# 第15周详细设计模型

本目录保存从概要设计进一步细化到代码组件和部署节点的Mermaid源文件。类名、方法名和字段名采用准备进入代码的英文标识，同时通过中文注释说明职责。

| 文件 | 内容 |
|---|---|
| [deployment-overview.mmd](deployment-overview.mmd) | Nginx、核心系统、通知服务、数据与中间件、观测组件和外部服务部署关系 |
| [class-animal-clue-design.mmd](class-animal-clue-design.mmd) | 线索提交、核实建议、管理员批准和正式档案相关组件 |
| [class-rescue-task-design.mmd](class-rescue-task-design.mmd) | 救助事件、任务状态机、参与者、进度和管理动作组件 |
| [class-notification-design.mmd](class-notification-design.mmd) | Outbox发布、RabbitMQ消费、通知幂等、外部投递和死信处理组件 |

## 建模约定

- 部署图使用直角折线并标明协议和内部端口。
- 设计类图展示Controller、Application Service、聚合、Repository和支撑接口，不展开框架生成代码。
- HTTP字段和方法必须与[OpenAPI](../../api/openapi.yaml)以及[接口实现设计](../../docs/design/interface-implementation.md)一致。
- 类图中的Repository和Gateway是接口，基础设施实现类在编码阶段按模块补充。
- 分析模型继续保留在`models/`根目录，两类模型不能互相替代。

## 预览

```sh
npx @mermaid-js/mermaid-cli -i models/design/deployment-overview.mmd -o deployment-overview.svg
npx @mermaid-js/mermaid-cli -i models/design/class-animal-clue-design.mmd -o class-animal-clue-design.svg
npx @mermaid-js/mermaid-cli -i models/design/class-rescue-task-design.mmd -o class-rescue-task-design.svg
npx @mermaid-js/mermaid-cli -i models/design/class-notification-design.mmd -o class-notification-design.svg
```
