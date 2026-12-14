package com.heima.config;

import com.heima.service.LlmModelConfigService;
import io.agentscope.core.model.Model;
import io.agentscope.core.model.OpenAIChatModel;
import io.agentscope.core.model.transport.HttpTransportConfig;
import io.agentscope.core.model.transport.HttpVersion;
import io.agentscope.core.model.transport.JdkHttpTransport;
import io.agentscope.core.permission.PermissionContextState;
import io.agentscope.core.permission.PermissionMode;
import io.agentscope.core.state.AgentStateStore;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.memory.MemoryConfig;
import io.agentscope.harness.agent.memory.compaction.CompactionConfig;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Agent 工厂：支持「模型配置」页面里的多模型切换。
 * <p>默认（未选择模型 / 选择的是已下线模型）沿用启动时创建的 HarnessAgent Bean；
 * 选择其它对话模型时，用相同的工作区、状态存储与工具集新建一个 Agent 并按模型 id 缓存，
 * 这样会话历史（Redis 中的 agent_state）不会因切换模型而丢失。</p>
 */
@Slf4j
@Component
public class AgentFactory {

    private final AgentScopeDemoProperties properties;
    private final AgentStateStore agentStateStore;
    private final Toolkit toolkit;
    private final HarnessAgent defaultAgent;
    private final LlmModelConfigService modelConfigService;

    /**
     * 模型配置 id -> Agent，避免每次请求重复构建
     */
    private final ConcurrentHashMap<String, HarnessAgent> cache = new ConcurrentHashMap<>();

    public AgentFactory(
            AgentScopeDemoProperties properties,
            AgentStateStore agentStateStore,
            Toolkit toolkit,
            HarnessAgent harnessAgent,
            LlmModelConfigService modelConfigService) {
        this.properties = properties;
        this.agentStateStore = agentStateStore;
        this.toolkit = toolkit;
        this.defaultAgent = harnessAgent;
        this.modelConfigService = modelConfigService;
    }

    /**
     * 默认 Agent（application.yml 中配置的模型）
     */
    public HarnessAgent defaultAgent() {
        return defaultAgent;
    }

    /**
     * 按模型配置 id 取 Agent。
     *
     * @param modelConfigId llm_model_config 主键，可为空
     * @return 可用的 HarnessAgent
     */
    public HarnessAgent agent(String modelConfigId) {
        Long id = parseId(modelConfigId);
        if (id == null) {
            return defaultAgent;
        }
        Optional<LlmModelConfig> config = modelConfigService.findEnabled(id)
                .filter(item -> "chat".equals(item.getType()));
        if (config.isEmpty()) {
            log.warn("模型配置 {} 不存在、已下线或不是对话模型，使用默认模型", id);
            return defaultAgent;
        }
        return cache.computeIfAbsent("model-" + id, key -> {
            log.info("按模型配置构建 Agent：{}（{}）", config.get().getName(), config.get().getModelName());
            return build(toModel(config.get()));
        });
    }

    /**
     * 把模型配置转成 AgentScope 的 Model
     */
    private Model toModel(LlmModelConfig config) {
        JdkHttpTransport httpTransport = JdkHttpTransport.builder()
                .config(HttpTransportConfig.builder()
                        .httpVersion(HttpVersion.HTTP_1_1)
                        .build())
                .build();
        return OpenAIChatModel.builder()
                .baseUrl(config.getBaseUrl())
                .apiKey(config.getApiKey())
                .modelName(config.getModelName())
                .stream(true)
                .httpTransport(httpTransport)
                .build();
    }

    /**
     * 与 AgentScopeConfig 中默认 Agent 保持同样的记忆 / 压缩 / 权限配置
     */
    private HarnessAgent build(Model model) {
        AgentScopeDemoProperties.MemoryProperties memory = properties.getMemory();
        HarnessAgent.Builder builder = HarnessAgent.builder()
                .name(properties.getAgentName())
                .sysPrompt(properties.getSysPrompt())
                .model(model)
                .toolkit(toolkit)
                .workspace(Path.of(properties.getWorkspace()))
                .stateStore(agentStateStore)
                .memory(MemoryConfig.builder()
                        .flushTrigger(MemoryConfig.FlushTrigger.throttled(Duration.ofMinutes(5)))
                        .build())
                .permissionContext(PermissionContextState.builder()
                        .mode(PermissionMode.BYPASS)
                        .build());
        if (memory.isCompactionEnabled()) {
            builder.compaction(CompactionConfig.builder()
                    .triggerMessages(memory.getCompactionTriggerMessages())
                    .keepMessages(memory.getCompactionKeepMessages())
                    .build());
        } else {
            builder.disableCompaction();
        }
        return builder.build();
    }

    private static Long parseId(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
