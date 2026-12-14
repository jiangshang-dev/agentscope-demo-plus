package com.heima.dto;

import java.util.List;
import java.util.Map;
import lombok.Data;

/**
 * MCP 服务配置相关 DTO。
 */
public final class McpDtos {

    private McpDtos() {}

    /** 列表项 */
    @Data
    public static class McpVo {
        private Long id;
        private String name;
        private String serverKey;
        private String url;
        private String transport;
        /** 请求头（值已脱敏，保存时原样传回表示不修改） */
        private Map<String, String> headers;
        private List<String> intents;
        private Boolean enabled;
        private Integer timeoutSeconds;
        private String remark;
        private Long updatedAt;
    }

    /** 新增 / 编辑请求 */
    @Data
    public static class McpSaveRequest {
        private String name;
        private String serverKey;
        private String url;
        private String transport;
        private Map<String, String> headers;
        private List<String> intents;
        private Boolean enabled;
        private Integer timeoutSeconds;
        private String remark;
    }

    /** 工具信息 */
    @Data
    public static class ToolVo {
        private String name;
        private String description;

        public ToolVo(String name, String description) {
            this.name = name;
            this.description = description;
        }
    }

    /** 连通性测试结果 */
    @Data
    public static class TestResultVo {
        private boolean success;
        private String message;
        private long latencyMs;
        private int toolCount;
        private List<ToolVo> tools;
    }

    /** 节点配置下拉项 */
    @Data
    public static class OptionVo {
        private Long id;
        private String label;

        public OptionVo(Long id, String label) {
            this.id = id;
            this.label = label;
        }
    }
}
