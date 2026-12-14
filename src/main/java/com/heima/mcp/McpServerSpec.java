package com.heima.mcp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import lombok.Data;

/**
 * MCP 服务运行时配置：由数据库实体转换而来，供工具组注册与工具调用使用。
 */
@Data
public class McpServerSpec {

    private String id;
    private String name;
    /**
     * 命中任一意图时激活该 MCP 工具组
     */
    private List<String> intents = new ArrayList<>();
    private String url;
    /**
     * sse | streamable_http
     */
    private String transport = "sse";
    private boolean enabled = true;
    private Map<String, String> headers = new LinkedHashMap<>();
    private long timeoutSeconds = 60;
}
