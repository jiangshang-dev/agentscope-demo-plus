package com.heima.workflow;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.heima.dto.WorkflowDtos;
import jakarta.annotation.PostConstruct;

import java.util.List;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 工作流业务：CRUD、启停、运行（测试对话）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowService {

    private final WorkflowMapper workflowMapper;
    private final WorkflowRunMapper runMapper;
    private final WorkflowEngine workflowEngine;
    private final ObjectMapper objectMapper;

    /**
     * 首次启动时创建一条「知识库问答 + 语音播报」示例流程
     */
    @PostConstruct
    public void seedDefaultWorkflow() {
        Long count = workflowMapper.selectCount(new LambdaQueryWrapper<>());
        if (count != null && count > 0) {
            return;
        }
        WorkflowDefinition workflow = new WorkflowDefinition();
        workflow.setName("知识库问答（含语音播报）");
        workflow.setDescription("开始 → 检索知识库 → 大模型 → 语音合成 → 直接回复，可在此基础上增删节点");
        workflow.setGraphJson(defaultGraph());
        workflow.setEnabled(true);
        long now = System.currentTimeMillis();
        workflow.setCreatedAt(now);
        workflow.setUpdatedAt(now);
        workflowMapper.insert(workflow);
        log.info("已创建示例工作流：{}", workflow.getName());
    }

    /**
     * 工作流列表
     */
    public List<WorkflowDtos.WorkflowVo> list() {
        return workflowMapper
                .selectList(new LambdaQueryWrapper<WorkflowDefinition>().orderByDesc(WorkflowDefinition::getId))
                .stream()
                .map(this::toVo)
                .toList();
    }

    /**
     * 工作流详情
     */
    public WorkflowDtos.WorkflowVo detail(Long id) {
        return toVo(require(id));
    }

    /**
     * 新建
     */
    public WorkflowDtos.WorkflowVo create(WorkflowDtos.WorkflowSaveRequest request) {
        validate(request);
        WorkflowDefinition workflow = new WorkflowDefinition();
        apply(workflow, request);
        long now = System.currentTimeMillis();
        workflow.setCreatedAt(now);
        workflow.setUpdatedAt(now);
        workflowMapper.insert(workflow);
        return toVo(workflow);
    }

    /**
     * 编辑（保存画布）
     */
    public WorkflowDtos.WorkflowVo update(Long id, WorkflowDtos.WorkflowSaveRequest request) {
        WorkflowDefinition workflow = require(id);
        validate(request);
        apply(workflow, request);
        workflow.setUpdatedAt(System.currentTimeMillis());
        workflowMapper.updateById(workflow);
        return toVo(workflow);
    }

    /**
     * 删除
     */
    public void delete(Long id) {
        require(id);
        workflowMapper.deleteById(id);
    }

    /**
     * 启用 / 停用
     */
    public WorkflowDtos.WorkflowVo setEnabled(Long id, boolean enabled) {
        WorkflowDefinition workflow = require(id);
        workflow.setEnabled(enabled);
        workflow.setUpdatedAt(System.currentTimeMillis());
        workflowMapper.updateById(workflow);
        return toVo(workflow);
    }

    /**
     * 运行工作流（调试运行与测试对话共用）。
     */
    public WorkflowDtos.RunResult run(Long id, WorkflowDtos.RunRequest request) {
        return runStream(id, request, null);
    }

    /**
     * 流式运行工作流：大模型节点通过 listener 增量推送，其余逻辑与同步运行一致。
     */
    public WorkflowDtos.RunResult runStream(
            Long id, WorkflowDtos.RunRequest request, WorkflowEngine.StreamListener listener) {
        WorkflowDefinition workflow = require(id);
        if (request == null || request.getInput() == null || request.getInput().isBlank()) {
            throw new IllegalArgumentException("请输入内容");
        }
        WorkflowDtos.RunResult result = workflowEngine.run(workflow, request.getInput().trim(), request.getHistory(), listener);
        saveRun(workflow.getId(), request.getInput().trim(), result);
        return result;
    }

    /**
     * 运行记录落库，便于回溯
     */
    private void saveRun(Long workflowId, String input, WorkflowDtos.RunResult result) {
        try {
            WorkflowRunRecord record = new WorkflowRunRecord();
            record.setWorkflowId(workflowId);
            record.setInput(input);
            record.setOutput(result.getAnswer());
            record.setAudioUrl(result.getAudioUrl());
            record.setStepsJson(objectMapper.writeValueAsString(result.getSteps()));
            record.setStatus(result.getStatus());
            record.setElapsedMs(result.getElapsedMs());
            record.setCreatedAt(System.currentTimeMillis());
            runMapper.insert(record);
            result.setRunId(record.getId());
        } catch (Exception e) {
            log.warn("保存工作流运行记录失败：{}", e.getMessage());
        }
    }

    private WorkflowDefinition require(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("工作流 id 不能为空");
        }
        WorkflowDefinition workflow = workflowMapper.selectById(id);
        if (workflow == null) {
            throw new IllegalArgumentException("工作流不存在：" + id);
        }
        return workflow;
    }

    private void validate(WorkflowDtos.WorkflowSaveRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        if (request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("工作流名称不能为空");
        }
        if (request.getGraphJson() == null || request.getGraphJson().isBlank()) {
            throw new IllegalArgumentException("画布内容不能为空");
        }
        try {
            JsonNode graph = objectMapper.readTree(request.getGraphJson());
            if (!graph.path("nodes").isArray() || graph.path("nodes").isEmpty()) {
                throw new IllegalArgumentException("画布至少需要一个节点");
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("画布 JSON 格式不正确：" + e.getMessage());
        }
    }

    private void apply(WorkflowDefinition workflow, WorkflowDtos.WorkflowSaveRequest request) {
        workflow.setName(request.getName().trim());
        workflow.setDescription(request.getDescription());
        workflow.setGraphJson(request.getGraphJson());
        workflow.setEnabled(request.getEnabled() == null || request.getEnabled());
    }

    private WorkflowDtos.WorkflowVo toVo(WorkflowDefinition workflow) {
        WorkflowDtos.WorkflowVo vo = new WorkflowDtos.WorkflowVo();
        vo.setId(workflow.getId());
        vo.setName(workflow.getName());
        vo.setDescription(workflow.getDescription());
        vo.setGraphJson(workflow.getGraphJson());
        vo.setEnabled(workflow.getEnabled());
        vo.setUpdatedAt(workflow.getUpdatedAt());
        vo.setNodeCount(countNodes(workflow.getGraphJson()));
        return vo;
    }

    private int countNodes(String graphJson) {
        try {
            JsonNode nodes = objectMapper.readTree(graphJson).path("nodes");
            return nodes.isArray() ? nodes.size() : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    /**
     * 示例流程：开始 → 知识库检索 → 大模型 → 语音合成 → 直接回复
     */
    private String defaultGraph() {
        return """
                {
                  "nodes": [
                    {"id": "start", "type": "start", "title": "开始", "x": 70, "y": 210, "next": "kb",
                     "config": {}},
                    {"id": "kb", "type": "knowledge", "title": "知识库检索", "x": 300, "y": 210, "next": "llm",
                     "config": {"kbId": "", "topK": "4", "threshold": "0.2", "query": "{{query}}"}},
                    {"id": "llm", "type": "llm", "title": "大模型", "x": 540, "y": 210, "next": "tts",
                     "config": {"modelId": "", "temperature": "0.7", "maxTokens": "0",
                                "systemPrompt": "你是一个严谨的知识库问答助手。回答必须基于给定的参考资料，资料中没有的信息要明确说明，不要编造。",
                                "userPrompt": "用户问题：{{query}}\\n\\n知识库参考资料：\\n{{knowledge}}\\n\\n请用中文简洁回答，并在末尾标注引用的片段编号。"}},
                    {"id": "tts", "type": "tts", "title": "语音合成", "x": 780, "y": 210, "next": "reply",
                     "config": {"modelId": "", "text": "{{input}}", "voice": "Cherry", "speed": "1.0", "ignoreError": "true"}},
                    {"id": "reply", "type": "reply", "title": "直接回复", "x": 1020, "y": 210,
                     "config": {"text": "{{input}}"}}
                  ]
                }
                """;
    }
}
