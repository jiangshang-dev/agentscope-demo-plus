-- =====================================================================
-- agentscope-demo 知识库 / 工作流 / 模型配置 表结构（MySQL 8）
-- 启动时由 spring.sql.init 自动执行，全部 IF NOT EXISTS，可重复执行
-- =====================================================================

-- 模型配置：一条记录一个模型，type 区分 chat / embedding / tts / vl
CREATE TABLE IF NOT EXISTS llm_model_config (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
    name        VARCHAR(128) NOT NULL COMMENT '模型名称（展示用）',
    provider    VARCHAR(64)  DEFAULT NULL COMMENT '所属供应商',
    base_url    VARCHAR(512) DEFAULT NULL COMMENT 'OpenAI 兼容地址，如 https://xxx/v1',
    api_key     VARCHAR(512) DEFAULT NULL COMMENT '密钥，本地模型可填 EMPTY',
    model_name  VARCHAR(256) DEFAULT NULL COMMENT '请求体 model 字段',
    voices      TEXT DEFAULT NULL COMMENT 'TTS 音色配置 JSON 数组',
    type        VARCHAR(32) NOT NULL COMMENT 'chat / embedding / tts / vl',
    enabled     TINYINT(1) DEFAULT 1 COMMENT '1=上线 0=下线',
    is_default  TINYINT(1) DEFAULT 0 COMMENT '同类型默认模型',
    remark      VARCHAR(512) DEFAULT NULL,
    created_at  BIGINT DEFAULT NULL,
    updated_at  BIGINT DEFAULT NULL,
    KEY idx_model_type (type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='大模型配置';

-- 已有环境补充 TTS 音色列；使用 information_schema 保证脚本可重复执行
SET @voices_column_exists = (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'llm_model_config' AND COLUMN_NAME = 'voices'
);
SET @voices_ddl = IF(
    @voices_column_exists = 0,
    'ALTER TABLE llm_model_config ADD COLUMN voices TEXT DEFAULT NULL COMMENT ''TTS 音色配置 JSON 数组'' AFTER model_name',
    'SELECT 1'
);
PREPARE voices_stmt FROM @voices_ddl;
EXECUTE voices_stmt;
DEALLOCATE PREPARE voices_stmt;

-- 知识库
CREATE TABLE IF NOT EXISTS kb_knowledge_base (
    id                 BIGINT AUTO_INCREMENT PRIMARY KEY,
    name               VARCHAR(128) NOT NULL COMMENT '知识库名称',
    description        VARCHAR(1024) DEFAULT NULL,
    embedding_model_id BIGINT DEFAULT NULL COMMENT '指定向量模型；为空用全局默认 Embedding 模型',
    chunk_size         INT DEFAULT 600 COMMENT '分块长度（字符）',
    chunk_overlap      INT DEFAULT 100 COMMENT '分块重叠（字符）',
    created_at         BIGINT DEFAULT NULL,
    updated_at         BIGINT DEFAULT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知识库';

-- 知识库文档
CREATE TABLE IF NOT EXISTS kb_document (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    kb_id         BIGINT NOT NULL,
    name          VARCHAR(256) DEFAULT NULL COMMENT '原始文件名',
    file_path     VARCHAR(1024) DEFAULT NULL COMMENT '原件落盘路径',
    file_size     BIGINT DEFAULT 0,
    file_type     VARCHAR(64) DEFAULT NULL COMMENT '扩展名',
    parse_mode    VARCHAR(32) DEFAULT NULL COMMENT 'auto / tika / mineru',
    parser_used   VARCHAR(32) DEFAULT NULL COMMENT '实际使用的解析器',
    status        VARCHAR(32) DEFAULT 'PENDING' COMMENT 'PENDING/PARSING/SUCCESS/FAILED',
    error_message VARCHAR(2048) DEFAULT NULL,
    content_md    LONGTEXT COMMENT '解析后的 Markdown 正文',
    char_count    INT DEFAULT 0,
    chunk_count   INT DEFAULT 0,
    elapsed_ms    BIGINT DEFAULT 0,
    created_at    BIGINT DEFAULT NULL,
    updated_at    BIGINT DEFAULT NULL,
    KEY idx_doc_kb (kb_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知识库文档';

-- 知识库分块（正文和索引状态存 MySQL；向量存 Milvus，通过分块 ID 关联）
CREATE TABLE IF NOT EXISTS kb_chunk (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    kb_id          BIGINT NOT NULL,
    doc_id         BIGINT NOT NULL,
    seq            INT DEFAULT 0,
    content        LONGTEXT,
    vector_indexed TINYINT DEFAULT 0 COMMENT '1=已写入 Milvus 0=仅关键词检索',
    created_at     BIGINT DEFAULT NULL,
    KEY idx_chunk_kb (kb_id),
    KEY idx_chunk_doc (doc_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知识库分块';

-- 已有环境迁移到 Milvus：补充索引状态，并移除不再使用的 MySQL JSON 向量列
SET @vector_indexed_column_exists = (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'kb_chunk' AND COLUMN_NAME = 'vector_indexed'
);
SET @vector_indexed_ddl = IF(
    @vector_indexed_column_exists = 0,
    'ALTER TABLE kb_chunk ADD COLUMN vector_indexed TINYINT DEFAULT 0 COMMENT ''1=已写入 Milvus 0=仅关键词检索'' AFTER content',
    'SELECT 1'
);
PREPARE vector_indexed_stmt FROM @vector_indexed_ddl;
EXECUTE vector_indexed_stmt;
DEALLOCATE PREPARE vector_indexed_stmt;

SET @embedding_column_exists = (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'kb_chunk' AND COLUMN_NAME = 'embedding'
);
SET @embedding_ddl = IF(
    @embedding_column_exists > 0,
    'ALTER TABLE kb_chunk DROP COLUMN embedding',
    'SELECT 1'
);
PREPARE embedding_stmt FROM @embedding_ddl;
EXECUTE embedding_stmt;
DEALLOCATE PREPARE embedding_stmt;

-- 工作流定义
CREATE TABLE IF NOT EXISTS wf_workflow (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(128) NOT NULL,
    description VARCHAR(1024) DEFAULT NULL,
    graph_json  LONGTEXT COMMENT '节点 + 连线',
    enabled     TINYINT(1) DEFAULT 1 COMMENT '1=启用 0=停用',
    created_at  BIGINT DEFAULT NULL,
    updated_at  BIGINT DEFAULT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作流';

-- 工作流运行记录
CREATE TABLE IF NOT EXISTS wf_run (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    workflow_id BIGINT DEFAULT NULL,
    input       LONGTEXT,
    output      LONGTEXT,
    audio_url   VARCHAR(1024) DEFAULT NULL,
    steps_json  LONGTEXT,
    status      VARCHAR(32) DEFAULT NULL,
    elapsed_ms  BIGINT DEFAULT NULL,
    created_at  BIGINT DEFAULT NULL,
    KEY idx_run_wf (workflow_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作流运行记录';

-- MCP 服务配置（页面可增删改，工作流节点与对话可引用）
CREATE TABLE IF NOT EXISTS mcp_server_config (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    name            VARCHAR(128) NOT NULL COMMENT '展示名称',
    server_key      VARCHAR(128) DEFAULT NULL COMMENT '工具组 id（对话意图路由使用）',
    url             VARCHAR(1024) NOT NULL COMMENT 'MCP 服务地址',
    transport       VARCHAR(32) DEFAULT 'streamable_http' COMMENT 'sse / streamable_http',
    headers_json    TEXT COMMENT '请求头 JSON',
    intents         VARCHAR(512) DEFAULT NULL COMMENT '逗号分隔意图，如 chat,weather',
    enabled         TINYINT(1) DEFAULT 1 COMMENT '1=启用 0=停用',
    timeout_seconds INT DEFAULT 60,
    remark          VARCHAR(512) DEFAULT NULL,
    created_at      BIGINT DEFAULT NULL,
    updated_at      BIGINT DEFAULT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MCP 服务配置';

-- 数字人 PAG 资源：二进制文件存 RustFS/S3，本表只保存元数据和对象键
CREATE TABLE IF NOT EXISTS avatar_resource (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    name         VARCHAR(128) NOT NULL COMMENT '数字人/动作名称',
    file_name    VARCHAR(256) DEFAULT NULL COMMENT '原始 PAG 文件名',
    action_name  VARCHAR(128) DEFAULT NULL COMMENT '动作名称',
    exhibit_id   BIGINT DEFAULT NULL COMMENT '展览号（可选）',
    source_type  VARCHAR(32) NOT NULL DEFAULT 'UPLOAD' COMMENT 'UPLOAD / SEQUENCE',
    object_key   VARCHAR(1024) NOT NULL COMMENT 'PAG 对象键',
    zip_key      VARCHAR(1024) DEFAULT NULL COMMENT '序列帧打包 ZIP 对象键',
    cover_key    VARCHAR(1024) DEFAULT NULL COMMENT '封面图片对象键',
    file_size    BIGINT DEFAULT 0,
    width        INT DEFAULT NULL,
    height       INT DEFAULT NULL,
    fps          INT DEFAULT NULL,
    frame_count  INT DEFAULT NULL,
    duration     DOUBLE DEFAULT NULL,
    loop_play    TINYINT(1) DEFAULT 1,
    enabled      TINYINT(1) DEFAULT 1,
    remark       VARCHAR(512) DEFAULT NULL,
    created_at   BIGINT DEFAULT NULL,
    updated_at   BIGINT DEFAULT NULL,
    UNIQUE KEY uk_avatar_object_key (object_key(191)),
    KEY idx_avatar_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数字人 PAG 资源';

-- AI 应用：把提示词、模型、知识库和工作流编排为可发布的独立对话应用
CREATE TABLE IF NOT EXISTS ai_application (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    name             VARCHAR(128) NOT NULL COMMENT '应用名称',
    description      VARCHAR(1024) DEFAULT NULL COMMENT '应用描述',
    model_id         BIGINT DEFAULT NULL COMMENT '对话模型；为空使用默认模型',
    sys_prompt       TEXT COMMENT '应用角色与系统提示词',
    opening          TEXT COMMENT '开场白',
    preset_questions TEXT COMMENT '预设问题 JSON 数组',
    kb_ids           VARCHAR(1024) DEFAULT NULL COMMENT '关联知识库 ID JSON 数组',
    workflow_id      BIGINT DEFAULT NULL COMMENT '关联工作流 ID',
    published        TINYINT(1) DEFAULT 0 COMMENT '1=已发布 0=草稿',
    published_at     BIGINT DEFAULT NULL,
    created_at       BIGINT DEFAULT NULL,
    updated_at       BIGINT DEFAULT NULL,
    KEY idx_app_published (published),
    KEY idx_app_updated (updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 应用编排与发布';
