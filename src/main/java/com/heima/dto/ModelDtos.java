package com.heima.dto;

import java.util.List;
import lombok.Data;

/**
 * 大模型配置相关 DTO。
 */
public final class ModelDtos {

    private ModelDtos() {}

    /** 模型配置展示对象（密钥脱敏） */
    @Data
    public static class ModelVo {
        private Long id;
        private String name;
        private String provider;
        private String baseUrl;
        private String apiKeyMasked;
        private String modelName;
        private List<VoiceVo> voices;
        private String type;
        private String typeLabel;
        private Boolean enabled;
        private Boolean isDefault;
        private String remark;
        private Long updatedAt;
    }

    /** 新增 / 编辑模型请求体 */
    @Data
    public static class ModelSaveRequest {
        private String name;
        private String provider;
        private String baseUrl;
        private String apiKey;
        private String modelName;
        private List<VoiceVo> voices;
        private String type;
        private Boolean enabled;
        private Boolean isDefault;
        private String remark;
    }

    /** TTS 音色配置 */
    @Data
    public static class VoiceVo {
        private String voiceCode;
        private String voiceName;
        private String language;
        /** female / male / unknown */
        private String gender;
        private Boolean isDefault;
    }

    /** 连通性测试结果 */
    @Data
    public static class TestResultVo {
        private boolean success;
        private String message;
        private long latencyMs;

        public static TestResultVo ok(String message, long latencyMs) {
            TestResultVo vo = new TestResultVo();
            vo.success = true;
            vo.message = message;
            vo.latencyMs = latencyMs;
            return vo;
        }

        public static TestResultVo fail(String message, long latencyMs) {
            TestResultVo vo = new TestResultVo();
            vo.success = false;
            vo.message = message;
            vo.latencyMs = latencyMs;
            return vo;
        }
    }

    /** 页面下拉选项 */
    @Data
    public static class OptionVo {
        private String label;
        private String value;

        public OptionVo(String label, String value) {
            this.label = label;
            this.value = value;
        }
    }

    /** 模型类型常量与中文名 */
    public static final List<OptionVo> TYPES = List.of(
            new OptionVo("Chat 模型", "chat"),
            new OptionVo("Embedding 向量模型", "embedding"),
            new OptionVo("语音合成 TTS", "tts"),
            new OptionVo("VL 视觉模型", "vl"));

    /** 类型转中文 */
    public static String labelOf(String type) {
        if (type == null) {
            return "未知";
        }
        return TYPES.stream()
                .filter(o -> o.getValue().equals(type))
                .map(OptionVo::getLabel)
                .findFirst()
                .orElse(type);
    }
}
