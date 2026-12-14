package com.heima.controller;

import com.heima.dto.ApplicationDtos.ApplicationVo;
import com.heima.dto.ApplicationDtos.SaveRequest;
import com.heima.dto.ChatDtos.ApiResponse;
import com.heima.dto.ChatDtos.ChatHistoryResult;
import com.heima.dto.ChatDtos.SessionCreateResult;
import com.heima.dto.ChatDtos.SessionVo;
import com.heima.dto.ChatDtos.StopChatRequest;
import com.heima.model.AiApplication;
import com.heima.service.AiApplicationService;
import com.heima.service.ChatService;

import java.util.List;

import lombok.RequiredArgsConstructor;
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
 * 应用管理、发布后的独立演示，以及按应用隔离的会话接口。
 */
@RestController
@RequestMapping("/api/apps")
@RequiredArgsConstructor
public class AiApplicationController {

    private final AiApplicationService applicationService;
    private final ChatService chatService;

    @GetMapping
    public ApiResponse<List<ApplicationVo>> list(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "published", required = false) Boolean published) {
        return ApiResponse.ok(applicationService.list(keyword, published));
    }

    @PostMapping
    public ApiResponse<ApplicationVo> create(@RequestBody SaveRequest request) {
        return ApiResponse.ok(applicationService.create(request));
    }

    @GetMapping("/{id}")
    public ApiResponse<ApplicationVo> detail(@PathVariable Long id) {
        return ApiResponse.ok(applicationService.detail(id));
    }

    @PutMapping("/{id}")
    public ApiResponse<ApplicationVo> update(@PathVariable Long id, @RequestBody SaveRequest request) {
        return ApiResponse.ok(applicationService.update(id, request));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        applicationService.delete(id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/{id}/publish")
    public ApiResponse<ApplicationVo> publish(@PathVariable Long id, @RequestParam boolean published) {
        return ApiResponse.ok(applicationService.publish(id, published));
    }

    @PostMapping("/{id}/copy")
    public ApiResponse<ApplicationVo> copy(@PathVariable Long id) {
        return ApiResponse.ok(applicationService.copy(id));
    }

    @GetMapping("/{id}/demo")
    public ApiResponse<ApplicationVo> demo(
            @PathVariable Long id, @RequestParam(defaultValue = "false") boolean preview) {
        AiApplication app = preview ? applicationService.require(id) : applicationService.requirePublished(id);
        return ApiResponse.ok(applicationService.detail(app.getId()));
    }

    @PostMapping("/{id}/sessions")
    public ApiResponse<SessionCreateResult> createSession(
            @PathVariable Long id, @RequestParam(defaultValue = "demo-user") String userId,
            @RequestParam(defaultValue = "false") boolean preview) {
        checkAccessible(id, preview);
        return ApiResponse.ok(chatService.createSession(appUserId(id, userId)));
    }

    @GetMapping("/{id}/sessions")
    public ApiResponse<List<SessionVo>> sessions(
            @PathVariable Long id, @RequestParam(defaultValue = "demo-user") String userId,
            @RequestParam(defaultValue = "false") boolean preview) {
        checkAccessible(id, preview);
        return ApiResponse.ok(chatService.listSessions(appUserId(id, userId)));
    }

    @GetMapping("/{id}/sessions/history")
    public ApiResponse<ChatHistoryResult> history(
            @PathVariable Long id, @RequestParam(defaultValue = "demo-user") String userId,
            @RequestParam String sessionId, @RequestParam(defaultValue = "false") boolean preview) {
        checkAccessible(id, preview);
        return ApiResponse.ok(chatService.getHistory(appUserId(id, userId), sessionId, "display"));
    }

    @DeleteMapping("/{id}/sessions")
    public ApiResponse<Void> deleteSession(
            @PathVariable Long id, @RequestParam(defaultValue = "demo-user") String userId,
            @RequestParam String sessionId, @RequestParam(defaultValue = "false") boolean preview) {
        checkAccessible(id, preview);
        chatService.deleteSession(appUserId(id, userId), sessionId);
        return ApiResponse.ok(null);
    }

    @GetMapping(value = "/{id}/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> stream(
            @PathVariable Long id, @RequestParam(defaultValue = "demo-user") String userId,
            @RequestParam String sessionId, @RequestParam String message,
            @RequestParam(defaultValue = "false") boolean preview) {
        checkAccessible(id, preview);
        return chatService.streamChat(appUserId(id, userId), sessionId, message, false,
                "sandbox", null, null, null, id);
    }

    @GetMapping(value = "/{id}/chat/confirm", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> confirm(
            @PathVariable Long id, @RequestParam(defaultValue = "demo-user") String userId,
            @RequestParam String sessionId, @RequestParam(defaultValue = "true") boolean confirmed,
            @RequestParam(defaultValue = "false") boolean preview) {
        checkAccessible(id, preview);
        return chatService.confirmPendingTools(appUserId(id, userId), sessionId, confirmed, null);
    }

    @PostMapping("/{id}/chat/stop")
    public ApiResponse<Void> stop(@PathVariable Long id, @RequestBody StopChatRequest request,
                                  @RequestParam(defaultValue = "false") boolean preview) {
        checkAccessible(id, preview);
        chatService.stopChat(appUserId(id, request.getUserId()), request.getSessionId());
        return ApiResponse.ok(null);
    }

    private void checkAccessible(Long id, boolean preview) {
        if (preview) {
            applicationService.require(id);
        } else {
            applicationService.requirePublished(id);
        }
    }

    private static String appUserId(Long appId, String userId) {
        String value = userId == null || userId.isBlank() ? "demo-user" : userId.trim();
        return "app-" + appId + "-" + value;
    }
}
