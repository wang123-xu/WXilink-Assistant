# 功能与架构

WXilink-Assistant 将网页聊天、旅行规划、城市认知、提醒和微信接入放在同一套后台里。Spring Boot 负责会话、权限和业务逻辑，Vue 负责网页和本机管理台。

| 层 | 职责 |
| --- | --- |
| Vue 3、TypeScript、Vite | 首页、访客对话、行程卡片、城市目录、提醒和管理台 |
| Nginx | 托管前端构建产物，分流普通网页与本机管理端口，转发 SSE |
| Spring Boot、Spring Security | 鉴权、CSRF、按用户隔离会话和业务数据 |
| MySQL、Flyway | 会话消息、旅行草稿、提醒、文档、城市种子和向量持久化 |
| Redis 8 | 登录会话、短期上下文、限流以及可重建的向量索引 |
| 百炼、12306 MCP、iLink SDK | 模型对话和向量化、铁路查询、微信连接 |

## 请求如何处理

网页通过 `POST /api/conversations/{id}/turns` 发送消息，后端按会话模式处理并经 SSE 返回。普通模型聊天以增量方式返回。旅游规划、城市问答和知识库等模式会先完成相应的业务处理。微信通道以 iLink SDK 轮询消息，使用同一套对话服务处理普通聊天、旅行和共享知识库查询。

| 模块 | 入口与流程 |
| --- | --- |
| 会话 | `ConversationService` 按用户、渠道和模式加载会话。使用行锁和请求标识控制并发与重试，成功后写入消息和状态。 |
| 旅行规划 | `TravelSkill` 管理多轮草稿和选项。`RailPlanner` 通过 MCP 查询车次和票价，`TripBudget` 按人数和预算口径计算金额，`TripItineraries` 生成计划或只修改指定活动。 |
| 城市认知 | 内置七城由 `CityCatalog` 加载。`KnowledgeService` 在城市范围内召回文档，服务端校验引用。`CityGuideSkill` 为其他中国大陆城市解析地名并生成 AI 指南。 |
| 知识库 | 管理台上传资料后，后台任务提取正文并切块，用模型向量化。MySQL 存储可重建的数据，Redis 用于检索。 |
| 提醒 | `ReminderService` 保存一次性提醒，网页提醒页根据当前时间展示到期状态。 |
| 微信 | `WechatBindingService` 管理扫码绑定、收件去重、指令分发和回复。网页与微信各自保留对话。 |

## 验证

在项目的 `backend/` 目录运行 `mvn verify`，在 `frontend/` 目录运行 `npm ci` 和 `npm run build`。后端测试覆盖旅行状态、预算、知识库、城市指南和微信文本处理。运行配置见 [部署与配置](DEPLOYMENT.md)。
