package com.heima.mcp;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * MCP 服务配置实体（表 mcp_server_config）。
 * <p>页面可增删改，工作流「MCP 调用」节点直接引用；对话侧按 intents 激活对应工具组。</p>
 */
@Data
@TableName("mcp_server_config")
public class McpServerConfigEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 展示名称
     */
    private String name;

    /**
     * 工具组 id（默认用名称，对话意图路由使用）
     */
    private String serverKey;

    /**
     * MCP 服务地址
     */
    private String url;

    /**
     * 传输方式：sse / streamable_http
     */
    private String transport;

    /**
     * 请求头 JSON，如 {"Authorization":"Bearer xxx"}
     */
    private String headersJson;

    /**
     * 逗号分隔意图，如 chat,weather
     */
    private String intents;

    private Boolean enabled;

    private Integer timeoutSeconds;

    private String remark;

    private Long createdAt;

    private Long updatedAt;
}
