package com.heima.mcp;

import com.heima.dto.McpDtos;
import io.agentscope.core.tool.mcp.McpClientBuilder;
import io.agentscope.core.tool.mcp.McpClientWrapper;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.annotation.PreDestroy;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * MCP 连接管理：按配置构建并缓存客户端，提供工具列表查询与工具调用。
 * <p>工作流的「MCP 调用」节点直接走 {@link #callTool}；
 * 配置变更时由控制器调用 {@link #invalidate(Long)} 让连接下次重建。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class McpConnectionManager {

    private final McpServerService serverService;

    /**
     * 配置 id → 客户端
     */
    private final Map<Long, McpClientWrapper> clients = new ConcurrentHashMap<>();

    /**
     * 获取（或创建）客户端
     */
    public McpClientWrapper client(Long id) {
        McpServerConfigEntity entity = serverService.require(id);
        return clients.computeIfAbsent(id, key -> build(entity));
    }

    /**
     * 连通性测试：初始化 + 拉取工具列表
     */
    public McpDtos.TestResultVo test(Long id) {
        long start = System.currentTimeMillis();
        try {
            List<McpDtos.ToolVo> tools = listTools(id);
            McpDtos.TestResultVo result = new McpDtos.TestResultVo();
            result.setSuccess(true);
            result.setMessage("连接成功，共 " + tools.size() + " 个工具");
            result.setLatencyMs(System.currentTimeMillis() - start);
            result.setToolCount(tools.size());
            result.setTools(tools);
            return result;
        } catch (Exception e) {
            invalidate(id);
            McpDtos.TestResultVo result = new McpDtos.TestResultVo();
            result.setSuccess(false);
            result.setMessage(e.getMessage());
            result.setLatencyMs(System.currentTimeMillis() - start);
            result.setToolCount(0);
            result.setTools(List.of());
            return result;
        }
    }

    /**
     * 工具列表
     */
    public List<McpDtos.ToolVo> listTools(Long id) {
        McpServerConfigEntity entity = serverService.require(id);
        Duration timeout = timeout(entity);
        McpClientWrapper client = client(id);
        try {
            List<McpSchema.Tool> tools = client.listTools().block(timeout);
            List<McpDtos.ToolVo> result = new ArrayList<>();
            if (tools != null) {
                for (McpSchema.Tool tool : tools) {
                    result.add(new McpDtos.ToolVo(
                            tool.name(),
                            tool.description() == null ? "" : tool.description()));
                }
            }
            return result;
        } catch (Exception e) {
            invalidate(id);
            throw new IllegalStateException("获取工具列表失败：" + rootMessage(e), e);
        }
    }

    /**
     * 调用工具。
     *
     * @param id       配置 id
     * @param toolName 工具名
     * @param args     参数
     * @return 工具返回的文本
     */
    public String callTool(Long id, String toolName, Map<String, Object> args) {
        McpServerConfigEntity entity = serverService.require(id);
        if (toolName == null || toolName.isBlank()) {
            throw new IllegalArgumentException("请先在节点配置中选择 MCP 工具");
        }
        Duration timeout = timeout(entity);
        try {
            McpSchema.CallToolResult result = client(id)
                    .callTool(toolName, args == null ? Map.of() : args)
                    .block(timeout);
            if (result == null) {
                throw new IllegalStateException("MCP 工具没有返回结果");
            }
            String text = extractText(result);
            if (Boolean.TRUE.equals(result.isError())) {
                throw new IllegalStateException("MCP 工具返回错误：" + text);
            }
            return text;
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            invalidate(id);
            throw new IllegalStateException("MCP 工具调用失败：" + rootMessage(e), e);
        }
    }

    /**
     * 配置变化后关闭连接，下次自动重建
     */
    public void invalidate(Long id) {
        McpClientWrapper client = clients.remove(id);
        closeQuietly(client);
    }

    /**
     * 关闭全部连接
     */
    public void invalidateAll() {
        clients.forEach((id, client) -> closeQuietly(client));
        clients.clear();
    }

    @PreDestroy
    public void shutdown() {
        invalidateAll();
    }

    private McpClientWrapper build(McpServerConfigEntity entity) {
        McpServerSpec config = serverService.toAgentConfig(entity);
        Duration timeout = Duration.ofSeconds(config.getTimeoutSeconds() <= 0 ? 60 : config.getTimeoutSeconds());
        String name = config.getName() == null || config.getName().isBlank() ? "mcp-" + entity.getId() : config.getName();
        McpClientBuilder builder = McpClientBuilder.create(name)
                .timeout(timeout)
                .protocolVersions("2024-11-05", "2025-03-26");
        if ("streamable_http".equalsIgnoreCase(config.getTransport())) {
            builder.streamableHttpTransport(config.getUrl())
                    .customizeStreamableHttpClient(http -> http.version(HttpClient.Version.HTTP_1_1));
        } else {
            builder.sseTransport(config.getUrl())
                    .customizeSseClient(http -> http.version(HttpClient.Version.HTTP_1_1));
        }
        Map<String, String> headers = config.getHeaders() == null ? new LinkedHashMap<>() : config.getHeaders();
        headers.forEach((key, value) -> {
            if (key != null && !key.isBlank() && value != null && !value.isBlank()) {
                builder.header(key, value);
            }
        });
        log.info("创建 MCP 客户端 id={} name={} transport={} url={}",
                entity.getId(), name, config.getTransport(), config.getUrl());
        McpClientWrapper client = builder.buildAsync().block(timeout);
        if (client == null) {
            throw new IllegalStateException("MCP 客户端构建失败");
        }
        try {
            // buildAsync 只负责构建，必须显式 initialize 才能 listTools / callTool
            client.initialize().block(timeout);
        } catch (Exception e) {
            closeQuietly(client);
            throw new IllegalStateException("MCP 客户端初始化失败：" + rootMessage(e), e);
        }
        return client;
    }

    /**
     * 拼接工具返回的文本内容
     */
    private String extractText(McpSchema.CallToolResult result) {
        StringBuilder builder = new StringBuilder();
        if (result.content() != null) {
            for (McpSchema.Content content : result.content()) {
                if (content instanceof McpSchema.TextContent text) {
                    if (builder.length() > 0) {
                        builder.append('\n');
                    }
                    builder.append(text.text());
                } else {
                    if (builder.length() > 0) {
                        builder.append('\n');
                    }
                    builder.append("[非文本内容]");
                }
            }
        }
        if (builder.length() == 0 && result.structuredContent() != null) {
            builder.append(result.structuredContent());
        }
        return builder.toString().trim();
    }

    private Duration timeout(McpServerConfigEntity entity) {
        int seconds = entity.getTimeoutSeconds() == null || entity.getTimeoutSeconds() < 5
                ? 60
                : entity.getTimeoutSeconds();
        return Duration.ofSeconds(seconds);
    }

    private void closeQuietly(McpClientWrapper client) {
        if (client == null) {
            return;
        }
        try {
            client.close();
        } catch (Exception e) {
            log.debug("关闭 MCP 客户端失败：{}", e.getMessage());
        }
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        String message = current.getMessage();
        if (message == null || message.isBlank()) {
            message = current.getClass().getSimpleName();
        }
        return message.length() > 300 ? message.substring(0, 300) + "…" : message;
    }
}
