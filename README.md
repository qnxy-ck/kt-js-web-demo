# Kotlin Multiplatform 聊天 Demo

基于 Kotlin Multiplatform 的多端即时聊天演示项目，包含桌面端、Web 端和后端服务。

## 功能

- 用户注册、登录、退出登录
- 登录状态持久化，刷新页面/重启应用后保持登录
- 好友列表、联系人资料卡、群组资料卡
- 单聊、群聊、未读消息角标
- WebSocket 实时消息推送、在线状态同步
- 单设备登录，重复登录会踢下旧设备
- 昵称和 emoji 头像修改
- 创建群聊、按群组唯一 ID 搜索并加入群组
- 群主修改群名称/群头像、邀请成员、移除成员、解散群组
- 短 ID 生成与复制
- 登录/注册/进入聊天页的粒子过渡动画

## 技术栈

- **构建**：Kotlin Toolchain（`./kotlin`，`project.yaml` + `module.yaml`）
- **客户端**：Compose Multiplatform（Desktop JVM + Web WasmJS）
- **网络**：Ktor Client（JVM 使用 OkHttp，WasmJS 使用 JS 引擎）
- **服务端**：Ktor Server + Exposed R2DBC + MySQL 8
- **部署**：Docker Compose + Nginx（静态资源、`/api` 与 `/ws` 反向代理）

## 项目结构

| 目录 | 说明 |
|---|---|
| `api/` | 纯 DTO 模型（`@Serializable`），`shared` 和 `backend` 共同依赖 |
| `shared/` | Compose Multiplatform UI、状态管理与 Ktor Client |
| `desktopApp/` | JVM 桌面端，入口 `org.example.demo.MainKt` |
| `webApp/` | WasmJS 网页端 |
| `backend/` | Ktor 后端服务，入口 `org.example.demo.backend.ApplicationKt` |
| `deploy/` | `nginx.conf` 等部署配置；`deploy/mysql/` 为运行时数据库目录 |
| `build.sh` | 本地构建后端可执行 jar 与 Web Release 静态文件 |

> `backend` 不依赖 `shared`（`shared` 含 Compose UI），共享类型放在 `api/`。

## 环境要求

- JDK 25（Kotlin Toolchain 会自动下载所需 JDK/工具链）
- 本地运行后端需要 MySQL 8
- 使用 Docker 部署需要 Docker 与 Docker Compose

## 开发运行

> **运行桌面端或 Web 端之前，需要先启动后端服务器和 MySQL 数据库**，否则客户端无法登录或加载数据。

在项目根目录执行：

```bash
# 后端（默认监听 8081，需要可用的 MySQL）
./kotlin run -m backend

# 桌面端
./kotlin run -m desktopApp

# Web 端（开发服务器仅监听 127.0.0.1:8080）
./kotlin run -m webApp
```

启动后端前可通过环境变量配置数据库：

```bash
export MYSQL_HOST=localhost
export MYSQL_PORT=3306
export MYSQL_DATABASE=kt_js_web_demo
export MYSQL_USER=root
export MYSQL_PASSWORD=123456
export APP_SECRET=kt-js-web-demo-secret
./kotlin run -m backend
```

常用构建命令：

```bash
# 构建整个项目
./kotlin build

# 本地构建部署产物：后端可执行 jar + Web Release 静态文件
./build.sh

# 仅运行模块构建（-m 模块，-v 变体，-f 打包格式）
./kotlin build -m webApp -v release
./kotlin package -m backend -f executable-jar
```

构建产物位置：

- 后端可执行 jar：`build/tasks/_backend_executableJarJvm/backend-jvm-executable.jar`
- Web Release 目录：`build/tasks/_webApp_buildWasmJsAppWasmJsRelease/`

## Docker 部署

Docker 镜像只负责复制本地构建产物，不在容器内下载工具链或编译：

```bash
# 1. 本地构建 jar 和 Web 静态文件
./build.sh

# 2. 构建镜像并启动
docker compose up -d --build

# 指定本地 Docker Desktop context 时
docker --context desktop-linux compose up -d --build
```

启动后访问：

- Web：`http://localhost`（可通过 `WEB_PORT` 修改端口）
- 后端 API 与 WebSocket 通过 Nginx 的 `/api`、`/ws` 同源代理访问，后端 8081 端口不对外暴露
- 数据库数据持久化在 `deploy/mysql/`（首次运行自动创建）

Compose 支持的环境变量：

| 变量 | 默认值 | 说明 |
|---|---|---|
| `MYSQL_ROOT_PASSWORD` | `123456` | MySQL root 密码 |
| `MYSQL_DATABASE` | `kt_js_web_demo` | 数据库名 |
| `APP_SECRET` | `kt-js-web-demo-secret` | Token 签名密钥 |
| `WEB_PORT` | `80` | Web 对外端口 |
| `API_DELAY_MIN_MS` | `0` | 模拟 API 最小延迟 |
| `API_DELAY_MAX_MS` | `0` | 模拟 API 最大延迟 |

> 未通过 Compose 启动时，后端默认延迟区间为 `200`~`800` 毫秒，可通过 `API_DELAY_MIN_MS` / `API_DELAY_MAX_MS` 调整。
