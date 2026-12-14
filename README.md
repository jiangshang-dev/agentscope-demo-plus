# AgentScope Demo

**一个可以直接跑起来的智能体（Agent）全栈实践项目：对话、RAG 知识库、可视化工作流、MCP 工具、PAG 数字人。**

[![Java](https://img.shields.io/badge/Java-21-orange.svg)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.0.2-6DB33F.svg)](https://spring.io/projects/spring-boot)
[![AgentScope](https://img.shields.io/badge/AgentScope-2.0.0--RC4-6C5CE7.svg)](https://github.com/agentscope-ai/agentscope)
[![Vue](https://img.shields.io/badge/Vue-3.5-42B883.svg)](https://vuejs.org/)
[![Milvus](https://img.shields.io/badge/Milvus-2.3-00A1EA.svg)](https://milvus.io/)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Stars](https://img.shields.io/github/stars/jiangshang-dev/agentscope-demo?style=social)](https://github.com/jiangshang-dev/agentscope-demo/stargazers)

> 如果这个项目对你有帮助，请点右上角的 **Star**，这是对作者最直接的鼓励，也能让更多人看到它。

---

## 目录

- [为什么做这个项目](#为什么做这个项目)
- [功能一览](#功能一览)
- [技术架构](#技术架构)
- [技术栈](#技术栈)
- [快速开始](#快速开始)
- [配置说明](#配置说明)
- [核心实现要点](#核心实现要点)
- [API 一览](#api-一览)
- [项目结构](#项目结构)
- [常见问题](#常见问题)
- [路线图](#路线图)
- [参与贡献](#参与贡献)
- [许可证](#许可证)

---

## 为什么做这个项目

市面上的 Agent 示例大多停留在「调一次模型接口」，真正落地时会立刻遇到这些工程问题：

- 会话历史越来越长，怎么压缩又保证页面回显完整？
- 知识库到底把向量存哪、正文存哪，检索失败怎么兜底？
- 工具越来越多，怎么按意图按需激活而不是一股脑塞进上下文？
- 多步流程如何可视化编排、执行进度怎么实时回传前端？
- 数字人动画在浏览器里怎么播放、资源包怎么存？

本项目把这些问题在一套可运行的代码里给出完整答案：**Java 21 + Spring Boot 4 + AgentScope 2.0 后端，Vue 3 前端，MySQL + Redis + Milvus + 对象存储**，全部开源，改配置即可跑通。

## 功能一览

| 模块 | 能力 | 关键实现 |
| --- | --- | --- |
| 智能对话 | 多轮对话、流式输出、工具调用、子 Agent | AgentScope `HarnessAgent` + SSE（`Flux<ServerSentEvent>`） |
| 会话记忆 | 双轨存储：可压缩的 `agent_state` + 只追加的 `display_history` | Redis + Compaction |
| 知识库 RAG | 文档上传、异步解析、分块、向量化、检索测试 | Tika / MinerU + Milvus（HNSW + COSINE） |
| 工作流 | 节点画布编排、顺序执行、SSE 进度、语音播报 | 自研 `WorkflowEngine` + `wf_workflow` / `wf_run` |
| MCP | 外部工具服务接入、工具清单拉取、按意图激活 | `McpConnectionManager` + `IntentRouter` |
| 模型管理 | Chat / Embedding / TTS 多模型配置与默认模型 | MySQL `llm_model_config` |
| 数字人 | 序列帧打包成 PAG、对象存储托管、浏览器预览 | PAGConvertor + RustFS（S3 协议）+ libpag |
| 语音 | 文本转语音、音频文件服务、macOS `say` 兜底 | `TtsService` |

## 技术架构

![AgentScope 智能体平台技术架构图](doc/技术架构图.svg)

自上而下六层职责清晰：

| 分层 | 职责 | 主要组件 |
| --- | --- | --- |
| 表现层 | 页面交互、流式渲染、PAG 播放 | Vue 3、Vue Router、Element Plus、marked、libpag |
| 接入层 | 统一 REST 接口、SSE 推送、异常与跨域 | Spring Boot 4、Spring WebFlux、`GlobalExceptionHandler`、`WebConfig` |
| 智能体编排 | 系统提示词、工具注册、意图路由、记忆与压缩 | AgentScope 2.0 `HarnessAgent`、`IntentRouter` |
| 能力层 | RAG、工作流、MCP、内置工具、数字人打包 | `RetrievalService`、`WorkflowEngine`、`McpConnectionManager`、`AvatarPackService` |
| 模型服务 | 对话、向量化、语音、版面解析 | OpenAI 兼容客户端、Embedding、TTS、MinerU VLM |
| 数据层 | 业务数据、会话状态、向量、对象文件 | MySQL 8、Redis、Milvus 2.3、RustFS / S3 |

## 技术栈

| 分类 | 技术 | 版本 |
| --- | --- | --- |
| 语言 / 运行时 | Java | 21 |
| 后端框架 | Spring Boot | 4.0.2 |
| 智能体框架 | AgentScope（harness + redis 扩展） | 2.0.0-RC4 |
| ORM | MyBatis-Plus | 3.5+ |
| 关系库 | MySQL | 8.0 |
| 缓存 / 会话 | Redis | 7.x |
| 向量库 | Milvus（Java SDK 2.3.1） | 2.3.x |
| 文档解析 | Apache Tika / MinerU | 2.x / 2.5 |
| 对象存储 | RustFS（S3 兼容） | latest |
| 前端 | Vue 3 / Vue Router / Vite / Element Plus | 3.5 / 4 / 6 / 2.9 |
| 动画 | libpag | 4.5 |
| 构建 | Maven / npm | 3.9+ / Node 18+ |

## 快速开始

### 1. Star 一下（强烈建议）

在开始之前，先点个 [Star](https://github.com/jiangshang-dev/agentscope-demo)，这样你之后能在自己的 Star 列表里快速找回这个项目。

### 2. 环境要求

- JDK 21+
- Maven 3.9+
- Node.js 18+
- Docker（用于启动 MySQL / Redis / Milvus / RustFS）

### 3. 启动依赖服务

```yaml
# docker-compose-infra.yml（按需精简，端口与默认配置一致）
services:
  mysql:
    image: mysql:8.0
    ports: ["3306:3306"]
    environment:
      MYSQL_ROOT_PASSWORD: "123456"
    volumes: ["mysql-data:/var/lib/mysql"]

  redis:
    image: redis/redis-stack:latest
    ports: ["6379:6379"]

  etcd:
    image: quay.io/coreos/etcd:v3.5.5
    environment:
      ETCD_AUTO_COMPACTION_MODE: revision
      ETCD_AUTO_COMPACTION_RETENTION: "1000"
      ETCD_QUOTA_BACKEND_BYTES: "4294967296"
    command: etcd -advertise-client-urls=http://127.0.0.1:2379 -listen-client-urls http://0.0.0.0:2379 --data-dir /etcd

  minio:
    image: minio/minio:RELEASE.2023-03-20T20-16-18Z
    environment:
      MINIO_ACCESS_KEY: minioadmin
      MINIO_SECRET_KEY: minioadmin
    command: minio server /minio_data --console-address ":9001"
    ports: ["9001:9001"]

  milvus:
    image: milvusdb/milvus:v2.3.3
    command: ["milvus", "run", "standalone"]
    ports: ["19530:19530", "9091:9091"]
    environment:
      ETCD_ENDPOINTS: etcd:2379
      MINIO_ADDRESS: minio:9000
      MINIO_ACCESS_KEY_ID: minioadmin
      MINIO_SECRET_ACCESS_KEY: minioadmin
      COMMON_STORAGETYPE: local
    depends_on: [etcd, minio]

  attu:
    image: zilliz/attu:v2.3
    ports: ["8000:3000"]
    environment:
      MILVUS_URL: milvus:19530

  rustfs:
    image: rustfs/rustfs:latest
    ports: ["9006:9000", "9005:9001"]

volumes:
  mysql-data:
```

```bash
docker compose -f docker-compose-infra.yml up -d
```

> Milvus 首次启动需要 1～2 分钟；用 `http://localhost:8000`（Attu）确认服务就绪。

### 4. 启动后端

```bash
git clone https://github.com/jiangshang-dev/agentscope-demo.git
cd agentscope-demo

# 配置模型地址与密钥（也可写入环境变量，见「配置说明」）
export LLM_BASE_URL="https://your-openai-compatible-endpoint/v1"
export LLM_MODEL_NAME="your-chat-model"
export LLM_API_KEY="sk-xxx"

mvn spring-boot:run
```

启动成功后可访问 `http://127.0.0.1:9090`，首次启动会自动建表、建库。

### 5. 启动前端

```bash
cd agent-views
npm install
npm run dev        # http://127.0.0.1:5173，/api 已代理到 9090
```

需要单端口部署时执行 `npm run build`，产物会输出到 `src/main/resources/static`，随后直接访问 `http://127.0.0.1:9090`。

### 6. 跑通第一条链路

1. 「模型配置」页新增并激活一个 Chat 模型与一个 Embedding 模型；
2. 「知识库」页新建知识库、上传文档，等待解析完成（扫描件建议选 MinerU）；
3. 在知识库页做一次检索测试，确认模式为 `vector`；
4. 回到「对话」页提问，观察流式回答与引用片段。

## 配置说明

核心配置位于 `src/main/resources/application.yml`，全部支持环境变量覆盖。

| 配置项 | 默认值 | 说明 |
| --- | --- | --- |
| `server.port` | `9090` | 后端端口 |
| `MYSQL_HOST` / `MYSQL_PORT` / `MYSQL_DB` | `127.0.0.1` / `3306` / `agentscope_demo` | MySQL 连接，库不存在自动创建 |
| `MYSQL_USERNAME` / `MYSQL_PASSWORD` | `root` / `123456` | 数据库账号 |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_DATABASE` | `localhost` / `6379` / `0` | Agent 会话与记忆存储 |
| `MILVUS_HOST` / `MILVUS_PORT` | `127.0.0.1` / `19530` | Milvus 地址 |
| `MILVUS_DATABASE` | `agentscope_knowledge` | Milvus 数据库，不存在自动创建 |
| `MILVUS_COLLECTION` | `agentscope_knowledge` | 向量集合名 |
| `MILVUS_DIMENSION` | `0` | `0` 表示按首次写入的真实维度自动建集合 |
| `LLM_BASE_URL` / `LLM_MODEL_NAME` / `LLM_API_KEY` | 示例值 | OpenAI 兼容模型服务 |
| `KB_CHUNK_SIZE` / `KB_CHUNK_OVERLAP` | `600` / `100` | 默认分块长度与重叠 |
| `MINERU_ENABLED` / `MINERU_COMMAND` | `true` / `mineru` | MinerU 解析开关与可执行路径 |
| `RUSTFS_ENDPOINT` / `RUSTFS_BUCKET` | `http://localhost:9006` / `agentscope-avatar` | 数字人资源对象存储 |
| `RUSTFS_ACCESS_KEY` / `RUSTFS_SECRET_KEY` | 示例值 | 生产环境务必通过环境变量覆盖 |
| `PAG_CONVERTOR` | 视本机路径而定 | PAGConvertor 可执行文件，为空时只输出序列帧与 `action.json` |
| `TTS_AUDIO_DIR` | `./data/tts` | TTS 音频目录 |

## 核心实现要点

### 1. 双轨会话记忆

- `agent_state`：参与上下文，超过阈值由 Compaction 压缩，控制 token 成本；
- `display_history`：只追加、不压缩，页面回显永远读这份，避免「历史被裁掉」；
- 两者都落在 Redis，key 前缀可配置，多实例共享。

### 2. 知识库向量链路

- 解析：文本型文档走 Tika，扫描件与复杂表格走 MinerU，`auto` 模式失败自动回落；
- 存储：MySQL 保存分块正文与 `vector_indexed` 状态，Milvus 保存 `id`、`kb_id`、`doc_id`、`content` 与 `embedding`，可在 Attu 直接查看分块内容；
- 检索：先向量召回（`kb_id` 过滤 + COSINE），命中为空或 Milvus 不可用时**自动降级关键词检索**，接口返回结构不变；
- 维护：`POST /api/kb/{id}/reindex` 用 MySQL 已有正文重建向量，换 Embedding 模型或换库无需重新解析原件；
- 一致性：写入、删除后使用强一致读，避免「删除后仍搜到旧向量」。

### 3. 工具按需激活

`IntentRouter` 识别用户意图，`IntentMcpActivator` 只激活相关的 MCP 工具，工具清单不会一次性塞满上下文；内置天气、本地文件工具同样受启用策略约束。

### 4. 工作流执行

`WorkflowEngine` 顺序执行节点（知识检索 / 模型调用 / TTS / 输出），通过 SSE 下发节点开始、增量、结束事件，前端画布实时高亮，执行记录落 `wf_run` 可回放。

### 5. 数字人打包

序列帧 ZIP → 解压校验 → 命名规整并生成 `action.json` → PAGConvertor 生成 `.pag` → 上传 RustFS → 前端 libpag 拉取并播放，资源元数据存 MySQL。

## API 一览

统一返回体：

```json
{ "code": 0, "message": "success", "data": {} }
```

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/chat/stream` | SSE 流式对话（`text/event-stream`） |
| GET | `/api/chat/confirm` | 工具调用确认后继续 |
| POST | `/api/chat/tts` | 对话内容转语音 |
| POST | `/api/chat/stop` | 停止当前生成 |
| GET / POST / DELETE | `/api/sessions` | 会话列表、新建、删除 |
| GET | `/api/sessions/history` | 会话历史（读 `display_history`） |
| GET / POST / PUT / DELETE | `/api/kb`、`/api/kb/{id}` | 知识库增删改查 |
| POST | `/api/kb/{id}/documents` | 上传文档并异步解析 |
| POST | `/api/kb/documents/{docId}/reparse` | 重新解析 |
| GET | `/api/kb/documents/{docId}` | 文档正文与分块详情 |
| POST | `/api/kb/{id}/search` | 检索测试（返回 `mode`：`vector` / `keyword`） |
| POST | `/api/kb/{id}/reindex` | 重建向量索引 |
| GET / POST / PUT / DELETE | `/api/workflows`、`/api/workflows/{id}` | 工作流定义管理 |
| POST | `/api/workflows/{id}/run` | 执行工作流（SSE 推送节点事件） |
| POST | `/api/workflows/{id}/chat` | 进入工作流对话 |
| POST | `/api/workflows/{id}/enabled` | 启用 / 停用工作流 |
| GET / POST / PUT / DELETE | `/api/models`、`/api/models/{id}` | 模型配置管理 |
| POST | `/api/models/{id}/test` | 测试模型连通性 |
| GET / POST / PUT / DELETE | `/api/mcp`、`/api/mcp/{id}` | MCP 服务管理 |
| POST | `/api/mcp/{id}/test` | 测试 MCP 连接并拉取工具清单 |
| GET / POST / PUT / DELETE | `/api/avatars`、`/api/avatars/{id}` | 数字人资源管理与序列帧打包 |
| POST | `/api/avatars/sequence/pack` | 上传序列帧 ZIP 打包成 PAG |
| GET | `/api/avatars/{id}/content` | 获取数字人资源预览地址 |

## 项目结构

```text
agentscope-demo
├── src/main/java/com/heima
│   ├── controller        # 对话、知识库、工作流、模型、MCP、数字人接口
│   ├── service           # 业务编排：Chat / Knowledge / Retrieval / Embedding / Avatar
│   ├── document          # Tika、MinerU 解析器与分块器
│   ├── mapper            # MyBatis-Plus 数据访问
│   ├── workflow          # 工作流定义、引擎与运行记录
│   ├── mcp               # MCP 连接管理与工具注册
│   ├── llm               # OpenAI 兼容客户端、TTS
│   ├── avatar            # PAG 打包与资源管理
│   ├── splitter          # Markdown / 语义分块策略
│   └── config            # Agent、知识库、工作流、跨域等配置
├── src/main/resources
│   ├── application.yml   # 全部可配置项
│   └── db/schema-mysql.sql
├── agent-views           # Vue 3 前端（对话 / 知识库 / 工作流 / 模型 / MCP / 数字人）
├── doc                   # 架构图、使用说明、教学大纲
└── pom.xml
```

## 常见问题

**Q：知识库检索一直返回 `keyword`？**
依次检查：Embedding 模型是否激活、文档解析是否成功、`kb_chunk.vector_indexed` 是否为 1、Milvus 19530 是否可连、集合维度是否与模型一致。切换模型或换库后调用 `POST /api/kb/{id}/reindex` 即可重建。

**Q：Milvus 报向量维度不一致？**
集合维度在首次写入时按真实向量固定。换 Embedding 模型后需要删除旧集合（或改 `MILVUS_COLLECTION`）再重建索引。

**Q：MinerU 解析失败？**
确认 `MINERU_COMMAND` 可执行；`auto` 模式会自动回落到 Tika，纯扫描件建议显式选择 `mineru` 并配置可用的 VLM 服务。

**Q：数字人预览 404？**
检查 RustFS 是否启动、Bucket 是否自动创建、`RUSTFS_ENDPOINT` 是否可被前端访问（预签名地址走该域名）。

**Q：端口冲突？**
后端 `SERVER_PORT`、前端 `vite.config.js` 的 `server.port` 与 `proxy.target` 一起调整。

## 路线图

- [x] AgentScope 2.0 智能体对话与 SSE 流式输出
- [x] 双轨记忆与对话压缩
- [x] 知识库 RAG（Tika / MinerU + Milvus）
- [x] 可视化工作流与运行记录
- [x] MCP 工具接入与意图路由
- [x] PAG 数字人打包与预览
- [ ] 检索效果评测（Recall / MRR）与可视化面板
- [ ] 多租户与鉴权（JWT + 权限模型）
- [ ] Milvus 分区与混合检索（稀疏 + 稠密）
- [ ] 工作流并行节点与人工审批（HITL）
- [ ] 一键 Docker Compose 全量部署

## 参与贡献

1. Fork 本仓库并 Star；
2. 新建分支：`git checkout -b feature/your-feature`；
3. 提交改动：`git commit -m "feat: 你的功能点"`；
4. 推送并发起 Pull Request，请说明背景、实现与验证方式。

Issue 与 PR 都欢迎，功能建议、Bug 复现、文档修正同样有价值。如果这个项目帮你省下了搭环境的时间，请把它 [Star](https://github.com/jiangshang-dev/agentscope-demo) 一下，让更多需要的人看到。

## 许可证

本项目基于 [MIT License](LICENSE) 开源，可自由用于商业与非商业项目，请保留版权声明。

---

<div align="center">

**如果这个项目对你有帮助，请点一个 Star，这是持续更新的最大动力。**

[![Star this repo](https://img.shields.io/badge/Star-%E7%82%B9%E4%B8%AA%20Star-%23ff9f1c?style=for-the-badge&logo=github)](https://github.com/jiangshang-dev/agentscope-demo/stargazers)

</div>
