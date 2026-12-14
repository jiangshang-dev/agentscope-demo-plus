package com.heima.workflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.heima.dto.KbDtos;
import com.heima.dto.WorkflowDtos;
import com.heima.service.RetrievalService;
import com.heima.llm.OpenAiCompatibleClient;
import com.heima.llm.TtsService;
import com.heima.mcp.McpConnectionManager;
import com.heima.config.LlmModelConfig;
import com.heima.service.LlmModelConfigService;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 工作流执行引擎（简易链路式执行）。
 * <p>支持的节点：
 * <ul>
 *   <li>start：开始，输出用户输入</li>
 *   <li>knowledge：检索知识库，变量 knowledge=检索到的参考资料</li>
 *   <li>llm：调用大模型，输入取模板渲染结果</li>
 *   <li>tts：语音合成，输出音频 URL</li>
 *   <li>reply：直接回复，输出最终答案文本</li>
 * </ul>
 * 模板变量：{{query}} 用户输入、{{input}} 上游节点输出、{{knowledge}} 知识库内容、
 * {{answer}} 大模型回复、{{audioUrl}} 语音地址。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowEngine {

    /**
     * 单次运行最多执行节点数，防止 next 配错造成死循环
     */
    private static final int MAX_STEPS = 30;

    /**
     * 测试对话带入的历史轮数
     */
    private static final int MAX_HISTORY_TURNS = 10;

    private final ObjectMapper objectMapper;
    private final RetrievalService retrievalService;
    private final LlmModelConfigService modelConfigService;
    private final OpenAiCompatibleClient client;
    private final TtsService ttsService;
    private final McpConnectionManager mcpConnectionManager;

    /**
     * 流式执行监听：节点开始 + 大模型增量文本
     */
    public interface StreamListener {
        void onNodeStart(String nodeId, String nodeType, String title);

        void onDelta(String text);
    }

    /**
     * 执行工作流。
     *
     * @param workflow 工作流定义
     * @param input    用户输入
     * @param history  历史对话（测试对话页使用，可为 null）
     * @return 运行结果（含每个节点的执行明细）
     */
    public WorkflowDtos.RunResult run(
            WorkflowDefinition workflow, String input, List<WorkflowDtos.ChatTurn> history) {
        return run(workflow, input, history, null);
    }

    /**
     * 执行工作流（可选流式监听）。
     * <p>传 listener 时大模型节点走 SSE 增量输出，其余节点行为不变。</p>
     */
    public WorkflowDtos.RunResult run(WorkflowDefinition workflow, String input, List<WorkflowDtos.ChatTurn> history, StreamListener listener) {
        long start = System.currentTimeMillis();
        WorkflowDtos.RunResult result = new WorkflowDtos.RunResult();
        List<WorkflowDtos.NodeStep> steps = new ArrayList<>();
        result.setSteps(steps);
        result.setStatus("SUCCESS");

        Map<String, String> vars = new HashMap<>();
        vars.put("query", input == null ? "" : input);
        vars.put("knowledge", "");
        vars.put("answer", "");
        vars.put("audioUrl", "");

        JsonNode graph;
        Map<String, JsonNode> nodeMap = new LinkedHashMap<>();
        String startNodeId = null;
        try {
            graph = objectMapper.readTree(workflow.getGraphJson());
            for (JsonNode node : graph.path("nodes")) {
                String id = node.path("id").asText("");
                if (id.isBlank()) {
                    continue;
                }
                nodeMap.put(id, node);
                if (startNodeId == null && "start".equals(node.path("type").asText())) {
                    startNodeId = id;
                }
            }
        } catch (Exception e) {
            result.setStatus("FAILED");
            result.setElapsedMs(System.currentTimeMillis() - start);
            result.setAnswer("工作流配置解析失败：" + e.getMessage());
            return result;
        }
        if (startNodeId == null && !nodeMap.isEmpty()) {
            startNodeId = nodeMap.keySet().iterator().next();
        }
        if (startNodeId == null) {
            result.setStatus("FAILED");
            result.setElapsedMs(System.currentTimeMillis() - start);
            result.setAnswer("工作流没有可用节点，请先添加节点并保存");
            return result;
        }

        String upstream = input == null ? "" : input;
        String answer = null;
        String currentId = startNodeId;
        int guard = 0;

        while (currentId != null && guard++ < MAX_STEPS) {
            JsonNode node = nodeMap.get(currentId);
            if (node == null) {
                break;
            }
            String type = node.path("type").asText("");
            String title = node.path("title").asText(type);
            JsonNode config = node.path("config");

            WorkflowDtos.NodeStep step = new WorkflowDtos.NodeStep();
            step.setNodeId(currentId);
            step.setNodeType(type);
            step.setTitle(title);
            step.setInput(abbreviate(upstream, 2000));
            long nodeStart = System.currentTimeMillis();
            if (listener != null) {
                listener.onNodeStart(currentId, type, title);
            }

            String output;
            try {
                switch (type) {
                    case "start" -> output = upstream;
                    case "knowledge" -> output = runKnowledge(config, vars);
                    case "llm" -> output = runLlm(config, vars, upstream, history, listener);
                    case "mcp" -> output = runMcp(config, vars, upstream);
                    case "tts" -> output = runTts(config, vars, upstream);
                    case "reply" -> {
                        String text = render(text(config, "text"), vars, upstream);
                        output = text;
                        answer = text;
                        vars.put("answer", text);
                    }
                    default -> output = upstream;
                }
                step.setStatus("SUCCESS");
                step.setOutput(abbreviate(output, 4000));
            } catch (Exception e) {
                boolean ignoreError = "true".equals(config.path("ignoreError").asText("false"));
                step.setStatus(ignoreError ? "SKIPPED" : "FAILED");
                step.setError(e.getMessage());
                step.setOutput(abbreviate(upstream, 4000));
                step.setElapsedMs(System.currentTimeMillis() - nodeStart);
                steps.add(step);
                log.warn("工作流节点执行失败 node={} type={}：{}", currentId, type, e.getMessage());
                if (!ignoreError) {
                    result.setStatus("FAILED");
                    result.setAnswer("节点「" + title + "」执行失败：" + e.getMessage());
                    result.setAudioUrl(vars.get("audioUrl"));
                    result.setKnowledge(vars.get("knowledge"));
                    result.setElapsedMs(System.currentTimeMillis() - start);
                    return result;
                }
                // 忽略错误：沿用上游输出继续
                output = upstream;
            }
            step.setElapsedMs(step.getElapsedMs() > 0 ? step.getElapsedMs() : System.currentTimeMillis() - nodeStart);
            if (!"SKIPPED".equals(step.getStatus())) {
                steps.add(step);
            }
            vars.put("input", output);
            upstream = output;
            String next = node.path("next").asText("");
            currentId = next.isBlank() ? null : next;
        }

        String finalAnswer = answer != null ? answer : upstream;
        vars.put("answer", finalAnswer);
        result.setAnswer(finalAnswer);
        result.setAudioUrl(emptyToNull(vars.get("audioUrl")));
        result.setKnowledge(emptyToNull(vars.get("knowledge")));
        result.setElapsedMs(System.currentTimeMillis() - start);
        return result;
    }

    /**
     * 知识库检索节点
     */
    private String runKnowledge(JsonNode config, Map<String, String> vars) {
        Long kbId = longValue(config.path("kbId").asText(""));
        if (kbId == null) {
            throw new IllegalStateException("请先在节点配置中选择知识库");
        }
        int topK = intValue(config.path("topK").asText("4"), 4);
        double threshold = doubleValue(config.path("threshold").asText("0.2"), 0.2);
        String query = render(text(config, "query"), vars, vars.getOrDefault("input", ""));
        if (query.isBlank()) {
            query = vars.getOrDefault("query", "");
        }
        KbDtos.SearchResult search = retrievalService.search(kbId, query, topK, threshold);
        String context = retrievalService.renderContext(search.getHits());
        vars.put("knowledge", context);
        vars.put("searchMode", search.getMode());
        return context;
    }

    /**
     * 大模型节点
     */
    private String runLlm(
            JsonNode config,
            Map<String, String> vars,
            String upstream,
            List<WorkflowDtos.ChatTurn> history,
            StreamListener listener) {
        Long modelId = longValue(config.path("modelId").asText(""));
        LlmModelConfig model = modelConfigService.findEnabled(modelId)
                .or(() -> modelConfigService.findDefault("chat"))
                .orElseThrow(() -> new IllegalStateException("没有可用的对话模型，请到「模型配置」新增并上线"));

        String systemPrompt = text(config, "systemPrompt");
        String userPrompt = render(text(config, "userPrompt"), vars, upstream);
        if (userPrompt.isBlank()) {
            userPrompt = upstream;
        }

        List<Map<String, String>> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(Map.of("role", "system", "content", systemPrompt));
        }
        if (history != null && !history.isEmpty()) {
            List<WorkflowDtos.ChatTurn> recent = history.subList(
                    Math.max(0, history.size() - MAX_HISTORY_TURNS), history.size());
            for (WorkflowDtos.ChatTurn turn : recent) {
                if (turn == null || turn.getContent() == null || turn.getContent().isBlank()) {
                    continue;
                }
                String role = "assistant".equalsIgnoreCase(turn.getRole()) ? "assistant" : "user";
                messages.add(Map.of("role", role, "content", turn.getContent()));
            }
        }
        messages.add(Map.of("role", "user", "content", userPrompt));

        double temperature = doubleValue(config.path("temperature").asText("0.7"), 0.7);
        int maxTokens = intValue(config.path("maxTokens").asText("0"), 0);
        String content = listener != null
                ? client.chatStream(model, messages, temperature, maxTokens > 0 ? maxTokens : null, listener::onDelta)
                : client.chat(model, messages, temperature, maxTokens > 0 ? maxTokens : null);
        vars.put("answer", content);
        return content;
    }

    /**
     * MCP 工具调用节点
     */
    private String runMcp(JsonNode config, Map<String, String> vars, String upstream) {
        Long serverId = longValue(config.path("serverId").asText(""));
        if (serverId == null) {
            throw new IllegalStateException("请先在节点配置中选择 MCP 服务");
        }
        String toolName = text(config, "toolName");
        if (toolName.isBlank()) {
            throw new IllegalStateException("请先在节点配置中选择 MCP 工具");
        }
        String template = text(config, "arguments");
        Map<String, Object> arguments = parseArguments(render(template, vars, upstream));
        String result = mcpConnectionManager.callTool(serverId, toolName, arguments);
        vars.put("toolResult", result);
        return result;
    }

    /**
     * 把渲染后的参数模板解析成 Map，空串视为无参数
     */
    private Map<String, Object> parseArguments(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            if (!node.isObject()) {
                throw new IllegalStateException("MCP 参数必须是 JSON 对象，如 {\"city\":\"北京\"}");
            }
            return objectMapper.convertValue(node,
                    new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {
                    });
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("MCP 参数不是合法 JSON：" + e.getMessage());
        }
    }

    /**
     * 语音合成节点
     */
    private String runTts(JsonNode config, Map<String, String> vars, String upstream) {
        String content = render(text(config, "text"), vars, upstream);
        if (content.isBlank()) {
            throw new IllegalStateException("合成文本为空");
        }
        Long modelId = longValue(config.path("modelId").asText(""));
        String voice = text(config, "voice");
        double speed = doubleValue(config.path("speed").asText("1.0"), 1.0);
        TtsService.TtsResult tts = ttsService.synthesize(
                modelId, content, voice == null || voice.isBlank() ? "Cherry" : voice, speed);
        if (!tts.success()) {
            throw new IllegalStateException(tts.message());
        }
        vars.put("audioUrl", tts.audioUrl());
        return tts.audioUrl();
    }

    /**
     * 渲染模板变量
     */
    private String render(String template, Map<String, String> vars, String upstream) {
        if (template == null) {
            return "";
        }
        String value = template;
        value = value.replace("{{query}}", vars.getOrDefault("query", ""));
        value = value.replace("{{knowledge}}", vars.getOrDefault("knowledge", ""));
        value = value.replace("{{answer}}", vars.getOrDefault("answer", ""));
        value = value.replace("{{toolResult}}", vars.getOrDefault("toolResult", ""));
        value = value.replace("{{audioUrl}}", vars.getOrDefault("audioUrl", ""));
        value = value.replace("{{input}}", upstream == null ? "" : upstream);
        return value;
    }

    private static String text(JsonNode config, String field) {
        JsonNode node = config.path(field);
        return node.isMissingNode() || node.isNull() ? "" : node.asText("");
    }

    private static Long longValue(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(text.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int intValue(String text, int defaultValue) {
        try {
            return text == null || text.isBlank() ? defaultValue : Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private static double doubleValue(String text, double defaultValue) {
        try {
            return text == null || text.isBlank() ? defaultValue : Double.parseDouble(text.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private static String emptyToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static String abbreviate(String text, int maxLength) {
        if (text == null) {
            return "";
        }
        return text.length() <= maxLength ? text : text.substring(0, maxLength) + "…(已截断)";
    }
}
