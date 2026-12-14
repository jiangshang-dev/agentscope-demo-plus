package com.heima.dto;

import java.util.List;
import lombok.Data;

/** AI 应用管理相关 DTO。 */
public final class ApplicationDtos {

    private ApplicationDtos() {}

    @Data
    public static class SaveRequest {
        private String name;
        private String description;
        private Long modelId;
        private String sysPrompt;
        private String opening;
        private List<String> presetQuestions;
        private List<Long> kbIds;
        private Long workflowId;
    }

    @Data
    public static class ApplicationVo {
        private Long id;
        private String name;
        private String description;
        private Long modelId;
        private String modelName;
        private String sysPrompt;
        private String opening;
        private List<String> presetQuestions;
        private List<Long> kbIds;
        private List<String> kbNames;
        private Long workflowId;
        private String workflowName;
        private Boolean published;
        private Long publishedAt;
        private Long createdAt;
        private Long updatedAt;
    }
}
