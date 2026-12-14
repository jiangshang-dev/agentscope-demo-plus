package com.heima.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 工作流相关配置：agentscope.workflow.*
 */
@Data
@Component
@ConfigurationProperties(prefix = "agentscope.workflow")
public class WorkflowProperties {

    /**
     * TTS 语音文件目录，对外通过 /api/tts/audio/** 访问
     */
    private String audioDir = "./data/tts";

    /**
     * 没有可用 TTS 模型时，是否用 macOS 自带 say 命令兜底生成 wav
     */
    private boolean macosSayFallback = true;
}
