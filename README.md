# WXilink Assistant · LLM Chat

从 WXilink 衍生的独立 AI 助手。网页以免密码访客身份打开像素都市首页。模型聊天位于中心，外围提供旅行规划、城市认知、定时提醒和微信连接。网页与微信各自维护会话，绑定后共享账户和资料。

## 快速启动

需要 Docker Desktop 或带 Compose 插件的 Docker Engine。克隆本仓库或下载 GitHub 发布页中的源码包，进入项目目录后按以下顺序操作。

1. 复制 `.env.example` 为 `.env`。为 `MYSQL_ROOT_PASSWORD` 和 `DB_PASSWORD` 设置不同的数据库密码，再设置管理员账号的 `ADMIN_PASSWORD`（至少 10 字符，UTF-8 最多 72 字节）。管理员账号首次运行时创建。已有账号的密码取自 MySQL，初始化配置用于新的数据库。普通网页访客不需要账号或密码。
2. 配置阿里云百炼的 `DASHSCOPE_API_KEY`。对于其他地域或专属工作空间，可调整 `DASHSCOPE_BASE_URL`，保留末尾 `/compatible-mode/v1`。缺少密钥时仍可使用账户和界面，模型请求会返回配置提示。
3. 运行 `docker compose up -d --build`，打开 [本机应用](http://localhost:8090)。用 `docker compose logs -f backend` 查看启动进度。局域网访问可用 Compose 本机覆盖文件，仅将普通网页映射到 WLAN 的地址。管理端口只监听 127.0.0.1。
4. 在运行项目的电脑打开 [本机管理台](http://127.0.0.1:8091/admin)，用管理员账号登录。首页左上角的「管理」从宿主机浏览器打开同一入口。管理台展示 MySQL、Redis 和知识库状态，可查看用户最近访问及会话统计、维护知识库、配置百炼模型与 API 密钥。通过浏览器保存 API 密钥时，使用持久保存在本机环境变量中的 32 字节 Base64 `LLM_CONFIG_KEY` 来加密存储。

更新时在项目目录重新执行 `docker compose up -d --build`。常规停止使用 `docker compose down`，数据保存在 Compose 卷中。备份时保留 MySQL 数据和配置。Redis 向量索引可从 MySQL 重新生成。

## 使用

- 首页右上角可以切换黑夜与白天，浏览器会记住选择。
- 在「模型聊天」中提问、写作或分析代码。点击首页中心球进入。
- 在「旅行规划」中填写目的地、天数和偏好，可选查单程或往返火车票。确认车站、车次、席别后按人数计算已选铁路费用。有预算时可比较两种当地开销方案，已生成的行程可指定某天或某项活动修改。票价显示查询来源，餐饮、住宿和活动费用为估算。
- 铁路查询使用现有的 12306 MCP（Streamable HTTP）。Docker Desktop 默认连接 `http://host.docker.internal:8000/mcp`，可通过 `TRAIN_MCP_URL` 指定其他可达服务。查询不可用时可按提示填写票价或跳过铁路。
- 在「城市认知」中浏览北京、上海、南京、成都、武汉、天津和深圳资料。进入城市名片后可打开问答框。百炼及城市索引就绪后，可发送问题并查看引用。后台仍可维护共享资料。
- 「更多城市查询」支持输入其他中国大陆城市，复用原版的地名转坐标和城市指南流程。指南使用管理台配置的模型，开放时间、票价和实时交通请另行核实。
- 在「定时提醒」中新建一次性提醒。桌面左栏和手机抽屉均能按状态筛选。提醒随同一浏览器访客会话保存，到期提示在提醒页显示。
- 在微信中直接提问，或使用 `/旅行`、`/知识库`、`/聊天` 切换模式，`/取消` 结束旅行草稿。服务重启或绑定失效后重新扫码。

## 开发与架构

- `backend/` 采用 Java 21、Spring Boot 3.5、Spring Security、JdbcClient 与 Flyway。MySQL 8.4 持久化业务数据。Redis 8 负责登录会话、上下文和向量检索。网页和微信共享模型与旅行服务。
- `frontend/` 采用 Vue 3、TypeScript 和 Vite。运行 `npm ci`、`npm run build` 检查构建。使用 `npm run dev` 时开发代理将 `/api` 发往本机 8080。
- 后端可在 `backend/` 运行 `mvn verify`。独立启动可用 `mvn spring-boot:run`，通过 `DB_URL`、`DB_USER`、`DB_PASSWORD`、`REDIS_URL` 指向开发实例。
- HTTP 入口按账户授权，文档管理和邀请码仅限管理员。网页聊天通过服务端事件流返回；微信通过既有 iLink SDK 主动轮询。原项目的 SQLite 数据与运行凭据保留在原项目内。

## 维护与接续

| 入口 | 内容 |
| --- | --- |
| [部署与配置](docs/DEPLOYMENT.md) | 从源码启动、模型与铁路配置、备份更新 |
| [功能与架构](docs/ARCHITECTURE.md) | 技术栈、会话链路及各功能入口 |
| [DESIGN.md](DESIGN.md) | 首页动效、昼夜风格及各页面设计 |
| [UX-CONTRACT.md](UX-CONTRACT.md) | 访客、会话、提醒、绑定及管理操作的行为约定 |
| [城市资料](backend/src/main/resources/cities/catalog.json) | 七座城市的主题条目、来源链接和核验日期 |
| [Flyway 迁移](backend/src/main/resources/db/migration/) | 按版本创建与升级数据库，当前版本为 V9 |

常用检查在项目根目录执行。

```powershell
docker compose ps
docker compose logs --tail 80 backend
```

源码归档可用于重新部署。迁移现有实例时，应另行备份 MySQL 卷和受保护的本机配置。通过管理台保存过模型密钥的实例需保留对应的 `LLM_CONFIG_KEY`。在新电脑上使用 `.env.example` 配置自己的运行参数，并通过管理台检查 MySQL、Redis 和城市索引状态。
