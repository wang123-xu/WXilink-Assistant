# 部署与配置

## 从源码启动

准备 Docker Engine 和 Docker Compose。将项目克隆到本地，或解压发布页中的源码包。进入含有 `compose.yaml` 的目录。

Windows PowerShell

```powershell
Copy-Item .env.example .env
```

macOS 或 Linux

```bash
cp .env.example .env
```

在 `.env` 设置不同的 `MYSQL_ROOT_PASSWORD` 与 `DB_PASSWORD`，以及至少 10 字符且 UTF-8 编码不超过 72 字节的 `ADMIN_PASSWORD`。初次启动时创建管理员，之后登录使用数据库中的账号密码。

```sh
docker compose up -d --build
docker compose ps
docker compose logs --tail 80 backend
```

默认网页地址是 [http://localhost:8090](http://localhost:8090/)，本机管理台地址是 [http://127.0.0.1:8091/admin](http://127.0.0.1:8091/admin)。MySQL、Redis 和后端运行在 Compose 网络里。公开发布的是项目源码，运行应用需要自行部署。

## 启用可选功能

| 功能 | 配置与检查 |
| --- | --- |
| 模型聊天和旅行行程 | 在 `.env` 设置 `DASHSCOPE_API_KEY`，或通过本机管理台保存并测试。`DASH_SCOPE_MODEL` 默认是 `qwen-plus`。地域或工作空间需要时设置 `DASHSCOPE_BASE_URL`，保留 `/compatible-mode/v1` 结尾。 |
| 管理台保存模型密钥 | 用持久的 32 字节随机数据生成 Base64 形式的 `LLM_CONFIG_KEY`，再启动应用。迁移已有加密配置时保留原值。 |
| 城市问答与共享知识库 | 配好百炼后等待索引。管理台显示七城索引和文档状态。可浏览的城市名片随源码提供。更多城市指南依赖模型配置，无需等待向量索引。 |
| 铁路查询 | 准备已有的 12306 MCP 服务，将 `TRAIN_MCP_URL` 指向从后端容器可访问的 Streamable HTTP MCP 地址。Docker Desktop 默认使用宿主机的 `http://host.docker.internal:8000/mcp`。Linux 可填入从容器可达的服务地址。查询不可用时，可在旅行会话中手填票价或跳过铁路。 |
| 微信通道 | 在网页的「微信连接」打开二维码，用微信确认登录，再从微信发送消息。后端进程重启或会话失效后，重新扫码连接。 |

若应用仍显示模型未配置，请确认后端已加载新环境变量，或者管理台中的模型测试已通过。`.env` 修改后可执行 `docker compose up -d backend`。浏览城市或旧消息时仍可使用网页。

## 更新与备份

更新源码后运行 `docker compose up -d --build`。Flyway 会在后端启动时自动应用数据库迁移。升级前备份 MySQL，并私下保留部署配置和加密密钥。Redis 向量索引可根据 MySQL 中的切片与向量重建。

`docker compose down` 停止并移除容器，保留命名卷。若希望局域网访问，只调整普通网页的 `WEB_HOST`，管理台仍由本机回环端口提供。
