package com.heima.config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 绑定 agentscope.ai.*：意图路由关键词。
 * 配置见 application-ai.yml。
 */
@Data
@Component
@ConfigurationProperties(prefix = "agentscope.ai")
public class MaterialAiProperties {

    private IntentConfig intent = new IntentConfig();

    @Data
    public static class IntentConfig {
        /**
         * 是否启用意图路由；关闭则始终走 fallbackIntent
         */
        private boolean enabled = true;
        /**
         * 规则未命中时是否调用模型做 JSON 分类
         */
        private boolean useLlm = false;
        /**
         * 分类失败时的默认意图
         */
        private String fallbackIntent = "chat";
        /**
         * intent -> 关键词列表（规则路由）
         */
        private Map<String, List<String>> keywords = new LinkedHashMap<>();
    }
}
