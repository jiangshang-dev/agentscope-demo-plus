package com.heima.dto;

import java.util.List;
import lombok.Data;

/**
 * 工作流相关 DTO。
 */
public final class WorkflowDtos {

    private WorkflowDtos() {}

    /** 工作流列表项 */
    @Data
    public static class WorkflowVo {
        private Long id;
        private String name;
        private String description;
        private String graphJson;
        private Boolean enabled;
        private Integer nodeCount;
        private Long updatedAt;
    }

    /** 新建 / 编辑工作流请求 */
    @Data
    public static class WorkflowSaveRequest {
        private String name;
        private String description;
        private String graphJson;
        private Boolean enabled;
    }

    /** 历史对话消息 */
    @Data
    public static class ChatTurn {
        private String role;
        private String content;
    }

    /** 运行 / 测试对话请求 */
    @Data
    public static class RunRequest {
        private String input;
        private List<ChatTurn> history;
    }

    /** 单个节点的执行记录 */
    @Data
    public static class NodeStep {
        private String nodeId;
        private String nodeType;
        private String title;
        /** SUCCESS / FAILED / SKIPPED */
        private String status;
        private String input;
        private String output;
        private long elapsedMs;
        private String error;
    }

    /** 运行结果 */
    @Data
    public static class RunResult {
        private Long runId;
        private String answer;
        private String audioUrl;
        private String knowledge;
        private String status;
        private long elapsedMs;
        private List<NodeStep> steps;
    }
}
