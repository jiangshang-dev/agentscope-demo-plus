package com.heima.workflow;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.heima.dto.ChatDtos.ApiResponse;
import com.heima.dto.WorkflowDtos;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

/**
 * 工作流接口：CRUD、启停、运行 / 测试对话。
 */
@Slf4j
@RestController
@RequestMapping("/api/workflows")
@RequiredArgsConstructor
public class WorkflowController {

    private final WorkflowService workflowService;
    private final ObjectMapper objectMapper;

    /** 列表 */
    @GetMapping
    public ApiResponse<List<WorkflowDtos.WorkflowVo>> list() {
        return ApiResponse.ok(workflowService.list());
    }

    /** 详情（含画布 graphJson） */
    @GetMapping("/{id}")
    public ApiResponse<WorkflowDtos.WorkflowVo> detail(@PathVariable Long id) {
        return ApiResponse.ok(workflowService.detail(id));
    }

    /** 新建 */
    @PostMapping
    public ApiResponse<WorkflowDtos.WorkflowVo> create(@RequestBody WorkflowDtos.WorkflowSaveRequest request) {
        return ApiResponse.ok(workflowService.create(request));
    }

    /** 保存画布 */
    @PutMapping("/{id}")
    public ApiResponse<WorkflowDtos.WorkflowVo> update(
            @PathVariable Long id, @RequestBody WorkflowDtos.WorkflowSaveRequest request) {
        return ApiResponse.ok(workflowService.update(id, request));
    }

    /** 删除 */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        workflowService.delete(id);
        return ApiResponse.ok(null);
    }

    /** 启用 / 停用 */
    @PostMapping("/{id}/enabled")
    public ApiResponse<WorkflowDtos.WorkflowVo> setEnabled(
            @PathVariable Long id, @RequestParam("enabled") boolean enabled) {
        return ApiResponse.ok(workflowService.setEnabled(id, enabled));
    }

    /** 调试运行（右侧「运行」按钮） */
    @PostMapping("/{id}/run")
    public ApiResponse<WorkflowDtos.RunResult> run(
            @PathVariable Long id, @RequestBody WorkflowDtos.RunRequest request) {
        return ApiResponse.ok(workflowService.run(id, request));
    }

    /** 测试对话：带历史消息，一次提问执行一次流程 */
    @PostMapping("/{id}/chat")
    public ApiResponse<WorkflowDtos.RunResult> chat(
            @PathVariable Long id, @RequestBody WorkflowDtos.RunRequest request) {
        return ApiResponse.ok(workflowService.run(id, request));
    }

    /**
     * 测试对话（SSE 流式）：大模型节点逐字返回。
     * <p>事件：NODE_START / TEXT_DELTA / ANSWER / ERROR</p>
     */
    @GetMapping(value = "/{id}/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> chatStream(
            @PathVariable Long id,
            @RequestParam("input") String input,
            @RequestParam(value = "history", required = false) String historyJson) {
        return Flux.create(sink -> {
            ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
                Thread thread = new Thread(r, "wf-chat-stream-" + id);
                thread.setDaemon(true);
                return thread;
            });
            sink.onDispose(executor::shutdownNow);
            executor.submit(() -> {
                try {
                    WorkflowDtos.RunRequest request = new WorkflowDtos.RunRequest();
                    request.setInput(input);
                    request.setHistory(parseHistory(historyJson));
                    WorkflowDtos.RunResult result = workflowService.runStream(id, request,
                            new WorkflowEngine.StreamListener() {
                                @Override
                                public void onNodeStart(String nodeId, String nodeType, String title) {
                                    Map<String, Object> data = new LinkedHashMap<>();
                                    data.put("nodeId", nodeId);
                                    data.put("nodeType", nodeType);
                                    data.put("title", title);
                                    sink.next(event("NODE_START", data));
                                }

                                @Override
                                public void onDelta(String text) {
                                    sink.next(event("TEXT_DELTA", Map.of("delta", text)));
                                }
                            });
                    sink.next(event("ANSWER", result));
                    sink.complete();
                } catch (Exception e) {
                    log.warn("工作流流式执行失败 workflowId={}：{}", id, e.getMessage());
                    sink.next(event("ERROR", Map.of("message",
                            e.getMessage() == null ? "执行失败" : e.getMessage())));
                    sink.complete();
                }
            });
        });
    }

    /** history 参数是 JSON 数组字符串，例如 [{"role":"user","content":"..."}] */
    private List<WorkflowDtos.ChatTurn> parseHistory(String historyJson) {
        if (historyJson == null || historyJson.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(historyJson,
                    objectMapper.getTypeFactory()
                            .constructCollectionType(List.class, WorkflowDtos.ChatTurn.class));
        } catch (Exception e) {
            log.warn("测试对话历史解析失败，按无历史处理：{}", e.getMessage());
            return List.of();
        }
    }

    private ServerSentEvent<String> event(String name, Object payload) {
        try {
            return ServerSentEvent.<String>builder()
                    .event(name)
                    .data(objectMapper.writeValueAsString(payload))
                    .build();
        } catch (Exception e) {
            return ServerSentEvent.<String>builder().event("ERROR")
                    .data("{\"message\":\"序列化失败\"}").build();
        }
    }
}
