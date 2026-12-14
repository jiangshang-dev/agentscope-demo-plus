package com.heima.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 知识库相关配置：agentscope.knowledge.*
 */
@Data
@Component
@ConfigurationProperties(prefix = "agentscope.knowledge")
public class KnowledgeProperties {

    /**
     * 上传原件存放目录
     */
    private String storageDir = "./data/kb-files";

    /**
     * 默认分块长度（字符数）
     */
    private int chunkSize = 600;

    /**
     * 默认分块重叠（字符数）
     */
    private int chunkOverlap = 100;

    /**
     * Milvus 向量库配置
     */
    private Milvus milvus = new Milvus();

    /**
     * MinerU 解析配置
     */
    private Mineru mineru = new Mineru();

    /**
     * Milvus 连接与集合配置
     */
    @Data
    public static class Milvus {
        private String host = "127.0.0.1";
        private int port = 19530;
        /**
         * Milvus 数据库名，不存在时自动创建
         */
        private String database = "agentscope_knowledge";
        private String collection = "agentscope_knowledge";
        /**
         * 0 表示按首次写入的向量维度自动创建集合
         */
        private int dimension = 0;
    }

    /**
     * MinerU 命令行解析器配置
     */
    @Data
    public static class Mineru {
        /**
         * 是否启用 MinerU 解析
         */
        private boolean enabled = true;

        /**
         * mineru 可执行文件路径（等价环境变量 MINERU_COMMAND）
         */
        private String command = "mineru";

        /**
         * 解析档位：basic 输出表格为 Markdown，standard/advanced 依赖视觉模型
         */
        private String tier = "basic";

        /**
         * VLM 服务地址，如 http://localhost:1234/v1
         */
        private String serverUrl = "http://localhost:1234/v1";

        /**
         * VLM 模型名
         */
        private String model = "mineru2.5-pro-2605-1.2b";

        /**
         * 单文档解析超时（秒）
         */
        private int timeoutSeconds = 600;
    }
}
