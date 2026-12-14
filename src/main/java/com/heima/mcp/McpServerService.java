package com.heima.mcp;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.heima.dto.McpDtos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * MCP 服务配置业务：页面 CRUD、转换成 Agent 注册配置。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class McpServerService {

    /**
     * 脱敏后的固定值，编辑时原样回传表示不修改该请求头
     */
    public static final String MASK = "******";

    private final McpServerConfigMapper mapper;
    private final ObjectMapper objectMapper;

    /**
     * 全部服务（新→旧）
     */
    public List<McpServerConfigEntity> list() {
        return mapper.selectList(new LambdaQueryWrapper<McpServerConfigEntity>()
                .orderByDesc(McpServerConfigEntity::getId));
    }

    /**
     * 已启用服务，供对话 MCP 注册使用
     */
    public List<McpServerConfigEntity> listEnabled() {
        return mapper.selectList(new LambdaQueryWrapper<McpServerConfigEntity>()
                .eq(McpServerConfigEntity::getEnabled, true)
                .orderByAsc(McpServerConfigEntity::getId));
    }

    /**
     * 按主键获取，不存在抛异常
     */
    public McpServerConfigEntity require(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("MCP 配置 id 不能为空");
        }
        McpServerConfigEntity entity = mapper.selectById(id);
        if (entity == null) {
            throw new IllegalArgumentException("MCP 配置不存在：" + id);
        }
        return entity;
    }

    /**
     * 新增
     */
    public McpServerConfigEntity create(McpDtos.McpSaveRequest request) {
        validate(request);
        McpServerConfigEntity entity = new McpServerConfigEntity();
        entity.setHeadersJson("{}");
        apply(entity, request);
        long now = System.currentTimeMillis();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        mapper.insert(entity);
        return mapper.selectById(entity.getId());
    }

    /**
     * 编辑：请求头值为 MASK 时沿用原值
     */
    public McpServerConfigEntity update(Long id, McpDtos.McpSaveRequest request) {
        McpServerConfigEntity entity = require(id);
        validate(request);
        apply(entity, request);
        entity.setUpdatedAt(System.currentTimeMillis());
        mapper.updateById(entity);
        return mapper.selectById(id);
    }

    /**
     * 删除
     */
    public void delete(Long id) {
        require(id);
        mapper.deleteById(id);
    }

    /**
     * 启用 / 停用
     */
    public McpServerConfigEntity setEnabled(Long id, boolean enabled) {
        McpServerConfigEntity entity = require(id);
        entity.setEnabled(enabled);
        entity.setUpdatedAt(System.currentTimeMillis());
        mapper.updateById(entity);
        return mapper.selectById(id);
    }

    /**
     * 节点下拉：只返回启用中的服务
     */
    public List<McpDtos.OptionVo> options() {
        return listEnabled().stream()
                .map(entity -> new McpDtos.OptionVo(entity.getId(), entity.getName()))
                .toList();
    }

    /**
     * 实体 → 展示对象（请求头脱敏）
     */
    public McpDtos.McpVo toVo(McpServerConfigEntity entity) {
        McpDtos.McpVo vo = new McpDtos.McpVo();
        vo.setId(entity.getId());
        vo.setName(entity.getName());
        vo.setServerKey(entity.getServerKey());
        vo.setUrl(entity.getUrl());
        vo.setTransport(entity.getTransport());
        Map<String, String> masked = new LinkedHashMap<>();
        readHeaders(entity).forEach((key, value) -> masked.put(key, MASK));
        vo.setHeaders(masked);
        vo.setIntents(splitIntents(entity.getIntents()));
        vo.setEnabled(entity.getEnabled());
        vo.setTimeoutSeconds(entity.getTimeoutSeconds());
        vo.setRemark(entity.getRemark());
        vo.setUpdatedAt(entity.getUpdatedAt());
        return vo;
    }

    /**
     * 解析请求头 JSON
     */
    public Map<String, String> readHeaders(McpServerConfigEntity entity) {
        String json = entity == null ? null : entity.getHeadersJson();
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, String> headers = objectMapper.readValue(json, new TypeReference<>() {
            });
            return headers == null ? new LinkedHashMap<>() : new LinkedHashMap<>(headers);
        } catch (Exception e) {
            log.warn("解析 MCP 请求头失败：{}", e.getMessage());
            return new LinkedHashMap<>();
        }
    }

    /**
     * 实体 → 对话侧 Agent 注册配置
     */
    public McpServerSpec toAgentConfig(McpServerConfigEntity entity) {
        McpServerSpec config = new McpServerSpec();
        config.setId(entity.getServerKey() == null || entity.getServerKey().isBlank()
                ? "mcp-" + entity.getId()
                : entity.getServerKey());
        config.setName(entity.getName());
        config.setUrl(entity.getUrl());
        config.setTransport(entity.getTransport());
        config.setEnabled(Boolean.TRUE.equals(entity.getEnabled()));
        config.setHeaders(readHeaders(entity));
        config.setIntents(splitIntents(entity.getIntents()));
        config.setTimeoutSeconds(entity.getTimeoutSeconds() == null ? 60 : entity.getTimeoutSeconds());
        return config;
    }

    private void apply(McpServerConfigEntity entity, McpDtos.McpSaveRequest request) {
        entity.setName(request.getName().trim());
        entity.setServerKey(request.getServerKey() == null || request.getServerKey().isBlank()
                ? request.getName().trim()
                : request.getServerKey().trim());
        entity.setUrl(request.getUrl().trim());
        entity.setTransport(normalizeTransport(request.getTransport(), request.getUrl()));
        entity.setHeadersJson(writeHeaders(mergeHeaders(readHeaders(entity), request.getHeaders())));
        entity.setIntents(request.getIntents() == null ? "" : String.join(",", request.getIntents()));
        entity.setEnabled(request.getEnabled() == null || request.getEnabled());
        entity.setTimeoutSeconds(request.getTimeoutSeconds() == null || request.getTimeoutSeconds() < 5
                ? 60
                : request.getTimeoutSeconds());
        entity.setRemark(request.getRemark());
    }

    /**
     * 值为 MASK 的头保持原值，其它按新值覆盖
     */
    private Map<String, String> mergeHeaders(Map<String, String> old, Map<String, String> incoming) {
        Map<String, String> merged = new LinkedHashMap<>();
        if (incoming == null) {
            return merged;
        }
        incoming.forEach((key, value) -> {
            if (key == null || key.isBlank()) {
                return;
            }
            String name = key.trim();
            if (value != null && MASK.equals(value.trim())) {
                if (old.containsKey(name)) {
                    merged.put(name, old.get(name));
                }
                return;
            }
            if (value != null && !value.isBlank()) {
                merged.put(name, value.trim());
            }
        });
        return merged;
    }

    private void validate(McpDtos.McpSaveRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        if (request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("名称不能为空");
        }
        if (request.getUrl() == null || request.getUrl().isBlank()) {
            throw new IllegalArgumentException("MCP 地址不能为空");
        }
    }

    private String normalizeTransport(String transport, String url) {
        String value = transport == null ? "" : transport.trim().toLowerCase(Locale.ROOT);
        String link = url == null ? "" : url.toLowerCase(Locale.ROOT);
        if ("sse".equals(value) || "streamable_http".equals(value) || "streamable-http".equals(value)) {
            return "sse".equals(value) ? "sse" : "streamable_http";
        }
        if (link.contains("/sse")) {
            return "sse";
        }
        return link.contains("/mcp") ? "streamable_http" : "sse";
    }

    private String writeHeaders(Map<String, String> headers) {
        try {
            return objectMapper.writeValueAsString(headers == null ? Map.of() : headers);
        } catch (Exception e) {
            return "{}";
        }
    }

    private List<String> splitIntents(String intents) {
        List<String> result = new ArrayList<>();
        if (intents == null || intents.isBlank()) {
            return result;
        }
        for (String item : intents.split(",")) {
            String value = item.trim();
            if (!value.isEmpty()) {
                result.add(value);
            }
        }
        return result;
    }
}
