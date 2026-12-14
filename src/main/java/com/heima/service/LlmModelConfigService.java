package com.heima.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.heima.config.AgentScopeDemoProperties;
import com.heima.dto.ModelDtos;
import com.heima.config.LlmModelConfig;
import com.heima.mapper.LlmModelConfigMapper;
import jakarta.annotation.PostConstruct;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 大模型配置业务：列表、新增、编辑、删除、上线/下线、设默认、按类型取默认模型。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LlmModelConfigService {

    private final LlmModelConfigMapper mapper;
    private final AgentScopeDemoProperties properties;
    private final ObjectMapper objectMapper;

    /**
     * 首次启动且表为空时，把 application.yml 里的默认对话模型写入数据库，
     * 保证「模型配置」页面开箱就有数据可用。
     */
    @PostConstruct
    public void seedFromYaml() {
        Long count = mapper.selectCount(new LambdaQueryWrapper<>());
        if (count != null && count > 0) {
            return;
        }
        AgentScopeDemoProperties.ModelProperties llm = properties.getLlm();
        LlmModelConfig seed = new LlmModelConfig();
        seed.setName(llm.getModelName());
        seed.setProvider("默认（application.yml）");
        seed.setBaseUrl(llm.getBaseUrl());
        seed.setApiKey(llm.getApiKey());
        seed.setModelName(llm.getModelName());
        seed.setType("chat");
        seed.setEnabled(true);
        seed.setIsDefault(true);
        seed.setRemark("由 application.yml 的 agentscope.demo.llm 初始化");
        long now = System.currentTimeMillis();
        seed.setCreatedAt(now);
        seed.setUpdatedAt(now);
        mapper.insert(seed);
        log.info("已初始化默认对话模型配置：{}", seed.getName());
    }

    /**
     * 列表，可按类型与上下线状态过滤
     */
    public List<LlmModelConfig> list(String type, Boolean enabled) {
        LambdaQueryWrapper<LlmModelConfig> query = new LambdaQueryWrapper<>();
        if (type != null && !type.isBlank()) {
            query.eq(LlmModelConfig::getType, type.trim());
        }
        if (enabled != null) {
            query.eq(LlmModelConfig::getEnabled, enabled);
        }
        query.orderByDesc(LlmModelConfig::getIsDefault).orderByDesc(LlmModelConfig::getId);
        return mapper.selectList(query);
    }

    /**
     * 按主键获取，不存在抛异常
     */
    public LlmModelConfig require(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("模型 id 不能为空");
        }
        LlmModelConfig config = mapper.selectById(id);
        if (config == null) {
            throw new IllegalArgumentException("模型配置不存在：" + id);
        }
        return config;
    }

    /**
     * 新增
     */
    public LlmModelConfig create(ModelDtos.ModelSaveRequest request) {
        validate(request);
        LlmModelConfig config = new LlmModelConfig();
        apply(config, request, true);
        long now = System.currentTimeMillis();
        config.setCreatedAt(now);
        config.setUpdatedAt(now);
        if (Boolean.TRUE.equals(config.getIsDefault())) {
            clearDefault(config.getType());
        }
        mapper.insert(config);
        ensureDefaultExists(config.getType());
        return mapper.selectById(config.getId());
    }

    /**
     * 编辑：apiKey 留空表示保持原密钥不变
     */
    public LlmModelConfig update(Long id, ModelDtos.ModelSaveRequest request) {
        LlmModelConfig exists = require(id);
        validate(request);
        apply(exists, request, false);
        exists.setUpdatedAt(System.currentTimeMillis());
        if (Boolean.TRUE.equals(exists.getIsDefault())) {
            clearDefault(exists.getType());
        }
        mapper.updateById(exists);
        ensureDefaultExists(exists.getType());
        return mapper.selectById(id);
    }

    /**
     * 删除
     */
    public void delete(Long id) {
        LlmModelConfig config = require(id);
        mapper.deleteById(id);
        ensureDefaultExists(config.getType());
    }

    /**
     * 上线 / 下线
     */
    public LlmModelConfig setEnabled(Long id, boolean enabled) {
        LlmModelConfig config = require(id);
        config.setEnabled(enabled);
        config.setUpdatedAt(System.currentTimeMillis());
        mapper.updateById(config);
        if (!enabled) {
            ensureDefaultExists(config.getType());
        }
        return mapper.selectById(id);
    }

    /**
     * 设为同类型默认模型（自动上线）
     */
    public LlmModelConfig setDefault(Long id) {
        LlmModelConfig config = require(id);
        clearDefault(config.getType());
        config.setIsDefault(true);
        config.setEnabled(true);
        config.setUpdatedAt(System.currentTimeMillis());
        mapper.updateById(config);
        return mapper.selectById(id);
    }

    /**
     * 取某类型默认模型：默认且上线 > 第一个上线 > 空
     */
    public Optional<LlmModelConfig> findDefault(String type) {
        List<LlmModelConfig> enabled = list(type, true);
        return enabled.stream()
                .filter(c -> Boolean.TRUE.equals(c.getIsDefault()))
                .findFirst()
                .or(() -> enabled.stream().findFirst());
    }

    /**
     * 按 id 取「已上线」的模型，不存在或已下线返回空
     */
    public Optional<LlmModelConfig> findEnabled(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        LlmModelConfig config = mapper.selectById(id);
        if (config == null || !Boolean.TRUE.equals(config.getEnabled())) {
            return Optional.empty();
        }
        return Optional.of(config);
    }

    /**
     * 实体转展示对象（apiKey 脱敏）
     */
    public ModelDtos.ModelVo toVo(LlmModelConfig config) {
        ModelDtos.ModelVo vo = new ModelDtos.ModelVo();
        vo.setId(config.getId());
        vo.setName(config.getName());
        vo.setProvider(config.getProvider());
        vo.setBaseUrl(config.getBaseUrl());
        vo.setApiKeyMasked(mask(config.getApiKey()));
        vo.setModelName(config.getModelName());
        vo.setVoices(readVoices(config.getVoices()));
        vo.setType(config.getType());
        vo.setTypeLabel(ModelDtos.labelOf(config.getType()));
        vo.setEnabled(config.getEnabled());
        vo.setIsDefault(config.getIsDefault());
        vo.setRemark(config.getRemark());
        vo.setUpdatedAt(config.getUpdatedAt());
        return vo;
    }

    private void apply(LlmModelConfig config, ModelDtos.ModelSaveRequest request, boolean isCreate) {
        config.setName(request.getName().trim());
        config.setProvider(trim(request.getProvider()));
        config.setBaseUrl(trimTrailingSlash(request.getBaseUrl()));
        if (request.getApiKey() != null && !request.getApiKey().isBlank()) {
            config.setApiKey(request.getApiKey().trim());
        } else if (isCreate) {
            config.setApiKey("");
        }
        config.setModelName(trim(request.getModelName()));
        config.setType(request.getType().trim());
        if ("tts".equals(config.getType())) {
            if (isCreate || request.getVoices() != null) {
                config.setVoices(writeVoices(request.getVoices()));
            }
        } else {
            config.setVoices("[]");
        }
        config.setEnabled(request.getEnabled() == null || request.getEnabled());
        config.setIsDefault(Boolean.TRUE.equals(request.getIsDefault()));
        config.setRemark(trim(request.getRemark()));
    }

    private void validate(ModelDtos.ModelSaveRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        if (request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("模型名称不能为空");
        }
        if (request.getType() == null || request.getType().isBlank()) {
            throw new IllegalArgumentException("模型类型不能为空");
        }
        boolean known = ModelDtos.TYPES.stream().anyMatch(o -> o.getValue().equals(request.getType().trim()));
        if (!known) {
            throw new IllegalArgumentException("模型类型仅支持 chat / embedding / tts / vl");
        }
        if (request.getBaseUrl() == null || request.getBaseUrl().isBlank()) {
            throw new IllegalArgumentException("模型地址不能为空");
        }
    }

    /**
     * 同类型默认模型唯一
     */
    private void clearDefault(String type) {
        LambdaUpdateWrapper<LlmModelConfig> update = new LambdaUpdateWrapper<>();
        update.eq(LlmModelConfig::getType, type).set(LlmModelConfig::getIsDefault, false);
        mapper.update(null, update);
    }

    /**
     * 删除/下线默认模型后，自动把同类型第一个上线模型设为默认
     */
    private void ensureDefaultExists(String type) {
        List<LlmModelConfig> list = list(type, null);
        if (list.stream().anyMatch(c -> Boolean.TRUE.equals(c.getIsDefault()) && Boolean.TRUE.equals(c.getEnabled()))) {
            return;
        }
        list.stream()
                .filter(c -> Boolean.TRUE.equals(c.getEnabled()))
                .findFirst()
                .ifPresent(c -> {
                    c.setIsDefault(true);
                    c.setUpdatedAt(System.currentTimeMillis());
                    mapper.updateById(c);
                });
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static String trimTrailingSlash(String url) {
        if (url == null) {
            return null;
        }
        String value = url.trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    /**
     * 音色 JSON 异常时按空列表处理，不影响模型其它配置
     */
    private List<ModelDtos.VoiceVo> readVoices(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<ModelDtos.VoiceVo> voices = objectMapper.readValue(
                    json, new TypeReference<List<ModelDtos.VoiceVo>>() {
                    });
            return voices == null ? List.of() : voices;
        } catch (Exception e) {
            log.warn("模型音色配置解析失败：{}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 校验并保存音色：取值必填、去重，默认音色最多一个
     */
    private String writeVoices(List<ModelDtos.VoiceVo> voices) {
        if (voices == null || voices.isEmpty()) {
            return "[]";
        }
        List<ModelDtos.VoiceVo> cleaned = new ArrayList<>();
        Set<String> codes = new HashSet<>();
        boolean hasDefault = false;
        for (ModelDtos.VoiceVo source : voices) {
            if (source == null) {
                continue;
            }
            String code = trim(source.getVoiceCode());
            String name = trim(source.getVoiceName());
            if (code == null || code.isBlank() || name == null || name.isBlank()) {
                throw new IllegalArgumentException("音色取值和音色说明都要填写");
            }
            if (!codes.add(code.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("音色取值重复：" + code);
            }
            boolean isDefault = Boolean.TRUE.equals(source.getIsDefault());
            if (isDefault && hasDefault) {
                throw new IllegalArgumentException("只能设置一个默认音色");
            }
            hasDefault = hasDefault || isDefault;
            ModelDtos.VoiceVo voice = new ModelDtos.VoiceVo();
            voice.setVoiceCode(code);
            voice.setVoiceName(name);
            voice.setLanguage(trim(source.getLanguage()));
            voice.setGender(trim(source.getGender()));
            voice.setIsDefault(isDefault);
            cleaned.add(voice);
        }
        try {
            return objectMapper.writeValueAsString(cleaned);
        } catch (Exception e) {
            throw new IllegalArgumentException("音色配置保存失败：" + e.getMessage());
        }
    }

    private static String mask(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            return "";
        }
        if (apiKey.length() <= 6) {
            return "******";
        }
        return "******" + apiKey.substring(apiKey.length() - 4);
    }
}
