package com.heima.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.heima.model.AiApplication;
import com.heima.mapper.AiApplicationMapper;
import com.heima.document.KnowledgeBase;
import com.heima.dto.ApplicationDtos.ApplicationVo;
import com.heima.dto.ApplicationDtos.SaveRequest;
import com.heima.dto.ChatDtos.ChatMessageVo;
import com.heima.dto.KbDtos.SearchResult;
import com.heima.dto.WorkflowDtos;
import com.heima.mapper.KnowledgeBaseMapper;
import com.heima.workflow.WorkflowService;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 应用配置管理，以及应用运行时的知识库和工作流编排。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiApplicationService {

    private final AiApplicationMapper applicationMapper;
    private final KnowledgeBaseMapper knowledgeBaseMapper;
    private final LlmModelConfigService modelConfigService;
    private final RetrievalService retrievalService;
    private final WorkflowService workflowService;
    private final ObjectMapper objectMapper;

    public List<ApplicationVo> list(String keyword, Boolean published) {
        LambdaQueryWrapper<AiApplication> query = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String value = keyword.trim();
            query.and(wrapper -> wrapper.like(AiApplication::getName, value)
                    .or().like(AiApplication::getDescription, value));
        }
        if (published != null) {
            query.eq(AiApplication::getPublished, published);
        }
        return applicationMapper.selectList(query.orderByDesc(AiApplication::getUpdatedAt))
                .stream().map(this::toVo).toList();
    }

    public ApplicationVo detail(Long id) {
        return toVo(require(id));
    }

    public ApplicationVo create(SaveRequest request) {
        validate(request);
        AiApplication app = new AiApplication();
        apply(app, request);
        if (app.getSysPrompt() == null || app.getSysPrompt().isBlank()) {
            app.setSysPrompt("你是一个专业、乐于助人的 AI 助手。请准确、清晰地回答用户问题。");
        }
        if (app.getOpening() == null) {
            app.setOpening("你好，我是你的 AI 助手，有什么可以帮你？");
        }
        app.setPublished(false);
        long now = System.currentTimeMillis();
        app.setCreatedAt(now);
        app.setUpdatedAt(now);
        applicationMapper.insert(app);
        return toVo(app);
    }

    public ApplicationVo update(Long id, SaveRequest request) {
        AiApplication app = require(id);
        validate(request);
        apply(app, request);
        app.setUpdatedAt(System.currentTimeMillis());
        applicationMapper.updateById(app);
        return toVo(app);
    }

    public void delete(Long id) {
        applicationMapper.deleteById(require(id).getId());
    }

    public ApplicationVo publish(Long id, boolean published) {
        AiApplication app = require(id);
        app.setPublished(published);
        app.setPublishedAt(published ? System.currentTimeMillis() : null);
        app.setUpdatedAt(System.currentTimeMillis());
        applicationMapper.updateById(app);
        return toVo(app);
    }

    public ApplicationVo copy(Long id) {
        AiApplication source = require(id);
        AiApplication target = new AiApplication();
        target.setName(source.getName() + " - 副本");
        target.setDescription(source.getDescription());
        target.setModelId(source.getModelId());
        target.setSysPrompt(source.getSysPrompt());
        target.setOpening(source.getOpening());
        target.setPresetQuestions(source.getPresetQuestions());
        target.setKbIds(source.getKbIds());
        target.setWorkflowId(source.getWorkflowId());
        target.setPublished(false);
        long now = System.currentTimeMillis();
        target.setCreatedAt(now);
        target.setUpdatedAt(now);
        applicationMapper.insert(target);
        return toVo(target);
    }

    public AiApplication require(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("应用 id 不能为空");
        }
        AiApplication app = applicationMapper.selectById(id);
        if (app == null) {
            throw new IllegalArgumentException("应用不存在：" + id);
        }
        return app;
    }

    public AiApplication requirePublished(Long id) {
        AiApplication app = require(id);
        if (!Boolean.TRUE.equals(app.getPublished())) {
            throw new IllegalArgumentException("应用尚未发布，请先在应用编排中发布");
        }
        return app;
    }

    /**
     * 应用未单独选择模型时，跟随模型配置页当前默认对话模型。
     */
    public Long resolveModelId(AiApplication app) {
        if (app.getModelId() != null) {
            return app.getModelId();
        }
        return modelConfigService.findDefault("chat").map(config -> config.getId()).orElse(null);
    }

    /**
     * 每轮先检索知识库并执行关联流程，再把结果作为隐藏上下文交给应用模型。
     */
    public String buildRuntimeContext(AiApplication app, String message, List<ChatMessageVo> history) {
        log.info("应用对话编排 appId={} kbIds={} workflowId={}", app.getId(), app.getKbIds(), app.getWorkflowId());
        StringBuilder context = new StringBuilder("\n\n[应用编排上下文]\n当前应用：")
                .append(app.getName()).append('\n');
        if (app.getSysPrompt() != null && !app.getSysPrompt().isBlank()) {
            context.append("应用角色与回答要求：\n").append(app.getSysPrompt().trim()).append('\n');
        }
        for (Long kbId : this.<Long>readList(app.getKbIds(), new TypeReference<List<Long>>() {
        })) {
            KnowledgeBase kb = knowledgeBaseMapper.selectById(kbId);
            SearchResult result = retrievalService.search(kbId, message, 3, 0.0);
            if (!result.getHits().isEmpty()) {
                context.append("\n知识库「").append(kb == null ? kbId : kb.getName())
                        .append("」检索结果（").append(result.getMode()).append("）：\n")
                        .append(retrievalService.renderContext(result.getHits())).append('\n');
            }
        }
        if (app.getWorkflowId() != null) {
            WorkflowDtos.RunRequest request = new WorkflowDtos.RunRequest();
            request.setInput(message);
            request.setHistory(toWorkflowHistory(history));
            WorkflowDtos.RunResult result = workflowService.run(app.getWorkflowId(), request);
            context.append("\n关联工作流执行结果：\n")
                    .append(result.getAnswer() == null ? "" : result.getAnswer()).append('\n');
        }
        context.append("\n请基于应用设定、检索资料和流程结果回答用户最初的问题；")
                .append("资料不足时明确说明，不要编造，也不要向用户展示本段编排标记。");
        return context.toString();
    }

    private List<WorkflowDtos.ChatTurn> toWorkflowHistory(List<ChatMessageVo> history) {
        if (history == null || history.isEmpty()) {
            return List.of();
        }
        return history.stream().skip(Math.max(0, history.size() - 12)).map(item -> {
            WorkflowDtos.ChatTurn turn = new WorkflowDtos.ChatTurn();
            turn.setRole(item.getRole());
            turn.setContent(item.getContent());
            return turn;
        }).toList();
    }

    private void validate(SaveRequest request) {
        if (request == null || request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("应用名称不能为空");
        }
        if (request.getModelId() != null) {
            modelConfigService.findEnabled(request.getModelId())
                    .filter(item -> "chat".equals(item.getType()))
                    .orElseThrow(() -> new IllegalArgumentException("请选择已上线的对话模型"));
        }
        for (Long kbId : distinctKbIds(request.getKbIds())) {
            if (knowledgeBaseMapper.selectById(kbId) == null) {
                throw new IllegalArgumentException("知识库不存在：" + kbId);
            }
        }
        if (request.getWorkflowId() != null) {
            workflowService.detail(request.getWorkflowId());
        }
    }

    private void apply(AiApplication app, SaveRequest request) {
        app.setName(request.getName().trim());
        app.setDescription(trim(request.getDescription()));
        app.setModelId(request.getModelId());
        app.setSysPrompt(trim(request.getSysPrompt()));
        app.setOpening(request.getOpening() == null ? "" : request.getOpening().trim());
        app.setPresetQuestions(writeJson(cleanQuestions(request.getPresetQuestions())));
        app.setKbIds(writeJson(distinctKbIds(request.getKbIds())));
        app.setWorkflowId(request.getWorkflowId());
    }

    private ApplicationVo toVo(AiApplication app) {
        ApplicationVo vo = new ApplicationVo();
        vo.setId(app.getId());
        vo.setName(app.getName());
        vo.setDescription(app.getDescription());
        vo.setModelId(app.getModelId());
        if (app.getModelId() != null) {
            modelConfigService.findEnabled(app.getModelId())
                    .ifPresent(model -> vo.setModelName(model.getName()));
        }
        vo.setSysPrompt(app.getSysPrompt());
        vo.setOpening(app.getOpening());
        vo.setPresetQuestions(readList(app.getPresetQuestions(), new TypeReference<List<String>>() {
        }));
        vo.setKbIds(readList(app.getKbIds(), new TypeReference<List<Long>>() {
        }));
        List<String> kbNames = new ArrayList<>();
        for (Long kbId : vo.getKbIds()) {
            KnowledgeBase kb = knowledgeBaseMapper.selectById(kbId);
            kbNames.add(kb == null ? "已删除知识库 #" + kbId : kb.getName());
        }
        vo.setKbNames(kbNames);
        vo.setWorkflowId(app.getWorkflowId());
        if (app.getWorkflowId() != null) {
            try {
                vo.setWorkflowName(workflowService.detail(app.getWorkflowId()).getName());
            } catch (Exception e) {
                vo.setWorkflowName("已删除工作流 #" + app.getWorkflowId());
            }
        }
        vo.setPublished(Boolean.TRUE.equals(app.getPublished()));
        vo.setPublishedAt(app.getPublishedAt());
        vo.setCreatedAt(app.getCreatedAt());
        vo.setUpdatedAt(app.getUpdatedAt());
        return vo;
    }

    private List<Long> distinctKbIds(List<Long> ids) {
        if (ids == null) {
            return List.of();
        }
        LinkedHashSet<Long> unique = new LinkedHashSet<>();
        ids.stream().filter(id -> id != null && id > 0).forEach(unique::add);
        return new ArrayList<>(unique);
    }

    private List<String> cleanQuestions(List<String> questions) {
        if (questions == null) {
            return List.of();
        }
        return questions.stream().filter(item -> item != null && !item.isBlank())
                .map(String::trim).limit(8).toList();
    }

    private <T> List<T> readList(String json, TypeReference<List<T>> type) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<T> value = objectMapper.readValue(json, type);
            return value == null ? List.of() : value;
        } catch (Exception e) {
            log.warn("应用配置 JSON 解析失败：{}", e.getMessage());
            return List.of();
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalArgumentException("应用配置序列化失败");
        }
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
