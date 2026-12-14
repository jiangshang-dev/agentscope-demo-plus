package com.heima.mcp;

import com.heima.config.McpToolRegistrar;
import com.heima.dto.ChatDtos.ApiResponse;
import com.heima.dto.McpDtos;

import java.util.List;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * MCP 配置接口：CRUD、启停、测试、工具列表。配置变更后自动重新注册对话侧工具组。
 */
@Slf4j
@RestController
@RequestMapping("/api/mcp")
@RequiredArgsConstructor
public class McpServerController {

    private final McpServerService serverService;
    private final McpConnectionManager connectionManager;
    private final McpToolRegistrar mcpToolRegistrar;

    /**
     * 配置列表
     */
    @GetMapping
    public ApiResponse<List<McpDtos.McpVo>> list() {
        return ApiResponse.ok(serverService.list().stream().map(serverService::toVo).toList());
    }

    /**
     * 启用中的服务下拉项（工作流节点使用）
     */
    @GetMapping("/options")
    public ApiResponse<List<McpDtos.OptionVo>> options() {
        return ApiResponse.ok(serverService.options());
    }

    /**
     * 详情
     */
    @GetMapping("/{id}")
    public ApiResponse<McpDtos.McpVo> detail(@PathVariable Long id) {
        return ApiResponse.ok(serverService.toVo(serverService.require(id)));
    }

    /**
     * 新增
     */
    @PostMapping
    public ApiResponse<McpDtos.McpVo> create(@RequestBody McpDtos.McpSaveRequest request) {
        McpServerConfigEntity created = serverService.create(request);
        reloadQuietly();
        return ApiResponse.ok(serverService.toVo(created));
    }

    /**
     * 编辑
     */
    @PutMapping("/{id}")
    public ApiResponse<McpDtos.McpVo> update(
            @PathVariable Long id, @RequestBody McpDtos.McpSaveRequest request) {
        connectionManager.invalidate(id);
        McpServerConfigEntity updated = serverService.update(id, request);
        reloadQuietly();
        return ApiResponse.ok(serverService.toVo(updated));
    }

    /**
     * 删除
     */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        connectionManager.invalidate(id);
        serverService.delete(id);
        reloadQuietly();
        return ApiResponse.ok(null);
    }

    /**
     * 启用 / 停用
     */
    @PostMapping("/{id}/enabled")
    public ApiResponse<McpDtos.McpVo> setEnabled(
            @PathVariable Long id, @RequestParam("enabled") boolean enabled) {
        connectionManager.invalidate(id);
        McpServerConfigEntity updated = serverService.setEnabled(id, enabled);
        reloadQuietly();
        return ApiResponse.ok(serverService.toVo(updated));
    }

    /**
     * 连通性测试（返回工具列表）
     */
    @PostMapping("/{id}/test")
    public ApiResponse<McpDtos.TestResultVo> test(@PathVariable Long id) {
        return ApiResponse.ok(connectionManager.test(id));
    }

    /**
     * 工具列表（工作流节点选择工具使用）
     */
    @GetMapping("/{id}/tools")
    public ApiResponse<List<McpDtos.ToolVo>> tools(@PathVariable Long id) {
        return ApiResponse.ok(connectionManager.listTools(id));
    }

    /**
     * 配置变化后后台重新注册对话侧 MCP 工具组，避免阻塞页面保存
     */
    private void reloadQuietly() {
        try {
            mcpToolRegistrar.reloadAsync();
        } catch (Exception e) {
            log.warn("重新注册 MCP 工具组失败：{}", e.getMessage());
        }
    }
}
