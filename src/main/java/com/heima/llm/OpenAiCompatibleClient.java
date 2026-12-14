package com.heima.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.heima.dto.ModelDtos;
import com.heima.config.LlmModelConfig;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * OpenAI 兼容协议客户端：对话、向量、语音合成、连通性测试。
 * <p>工作流的大模型节点 / TTS 节点 / 知识库向量化都走这里，
 * 这样可以自由切换「模型配置」页面里配置的任意模型。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OpenAiCompatibleClient {

    private final ObjectMapper objectMapper;

    /**
     * 强制 HTTP/1.1：部分本地推理服务（vLLM）不支持 HTTP/2
     */
    private final HttpClient http =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(20))
                    .version(HttpClient.Version.HTTP_1_1)
                    .build();

    /**
     * 对话补全（非流式）。
     *
     * @param messages role/content 消息列表
     * @return 模型回复文本
     */
    public String chat(
            LlmModelConfig config,
            List<Map<String, String>> messages,
            Double temperature,
            Integer maxTokens) {
        ObjectNode body = chatBody(config, messages, temperature, maxTokens);
        body.put("stream", false);

        JsonNode response = postJson(config, "/chat/completions", body.toString(), 180);
        JsonNode content = response.path("choices").path(0).path("message").path("content");
        if (content.isMissingNode() || content.isNull()) {
            throw new IllegalStateException("模型未返回内容：" + abbreviate(response.toString(), 300));
        }
        return content.asText("");
    }

    /**
     * 流式对话补全：逐段回调增量文本，返回完整回复。
     * <p>模型服务不支持 SSE（返回 application/json）时自动退化为一次性返回。</p>
     */
    public String chatStream(
            LlmModelConfig config,
            List<Map<String, String>> messages,
            Double temperature,
            Integer maxTokens,
            java.util.function.Consumer<String> onDelta) {
        ObjectNode body = chatBody(config, messages, temperature, maxTokens);
        body.put("stream", true);

        List<String> bases = baseCandidates(config);
        String lastError = null;
        for (String base : bases) {
            HttpRequest request = requestBuilder(base, config, "/chat/completions", 180)
                    .header("Content-Type", "application/json")
                    .header("Accept", "text/event-stream, application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                    .build();
            try {
                HttpResponse<java.io.InputStream> response =
                        http.send(request, HttpResponse.BodyHandlers.ofInputStream());
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    String errorBody = new String(response.body().readAllBytes(), StandardCharsets.UTF_8);
                    lastError = "HTTP " + response.statusCode() + " " + errorMessage(errorBody);
                    continue;
                }
                String contentType = response.headers().firstValue("content-type").orElse("");
                if (!contentType.toLowerCase(Locale.ROOT).contains("event-stream")) {
                    // 不支持流式：按普通 JSON 处理，一次性推送
                    String responseBody = new String(response.body().readAllBytes(), StandardCharsets.UTF_8);
                    JsonNode node = objectMapper.readTree(responseBody);
                    if (node.has("error") && !node.get("error").isNull()) {
                        lastError = errorMessage(responseBody);
                        continue;
                    }
                    String text = node.path("choices").path(0).path("message").path("content").asText("");
                    if (!text.isBlank()) {
                        onDelta.accept(text);
                    }
                    return text;
                }
                StringBuilder full = new StringBuilder();
                try (java.io.BufferedReader reader = new java.io.BufferedReader(
                        new java.io.InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        line = line.trim();
                        if (!line.startsWith("data:")) {
                            continue;
                        }
                        String data = line.substring(5).trim();
                        if (data.isEmpty() || "[DONE]".equals(data)) {
                            continue;
                        }
                        try {
                            JsonNode node = objectMapper.readTree(data);
                            if (node.has("error") && !node.get("error").isNull()) {
                                lastError = errorMessage(data);
                                break;
                            }
                            JsonNode delta = node.path("choices").path(0).path("delta").path("content");
                            if (!delta.isMissingNode() && !delta.isNull()) {
                                String piece = delta.asText("");
                                if (!piece.isEmpty()) {
                                    full.append(piece);
                                    onDelta.accept(piece);
                                }
                            }
                        } catch (Exception ignored) {
                            // 忽略无法解析的行（心跳等）
                        }
                    }
                }
                if (full.length() > 0) {
                    return full.toString();
                }
                lastError = "模型流式返回为空";
            } catch (Exception e) {
                lastError = "请求 " + base + "/chat/completions 失败：" + e.getMessage();
            }
        }
        throw new IllegalStateException(lastError == null ? "模型流式请求失败" : lastError);
    }

    /**
     * 模型标识留空时使用模型名称，兼容只填写名称的本地模型配置。
     */
    private static String requestModelName(LlmModelConfig config) {
        String modelName = config.getModelName();
        if (modelName != null && !modelName.isBlank()) {
            return modelName.trim();
        }
        String name = config.getName();
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("模型名称和模型标识不能同时为空");
        }
        return name.trim();
    }

    /**
     * 组装对话请求体
     */
    private ObjectNode chatBody(
            LlmModelConfig config,
            List<Map<String, String>> messages,
            Double temperature,
            Integer maxTokens) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", requestModelName(config));
        ArrayNode array = body.putArray("messages");
        for (Map<String, String> message : messages) {
            ObjectNode item = array.addObject();
            item.put("role", message.getOrDefault("role", "user"));
            item.put("content", message.getOrDefault("content", ""));
        }
        if (temperature != null) {
            body.put("temperature", temperature);
        }
        if (maxTokens != null && maxTokens > 0) {
            body.put("max_tokens", maxTokens);
        }
        return body;
    }

    /**
     * 文本向量化。
     *
     * @return 与入参顺序一致的向量列表
     */
    public List<float[]> embed(LlmModelConfig config, List<String> texts) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", requestModelName(config));
        ArrayNode input = body.putArray("input");
        texts.forEach(input::add);

        JsonNode response = postJson(config, "/embeddings", body.toString(), 120);
        JsonNode data = response.path("data");
        if (!data.isArray() || data.isEmpty()) {
            throw new IllegalStateException("向量接口未返回数据：" + abbreviate(response.toString(), 300));
        }
        List<float[]> vectors = new ArrayList<>();
        for (JsonNode item : data) {
            JsonNode embedding = item.path("embedding");
            float[] vector = new float[embedding.size()];
            for (int i = 0; i < embedding.size(); i++) {
                vector[i] = (float) embedding.get(i).asDouble();
            }
            vectors.add(vector);
        }
        return vectors;
    }

    /**
     * 语音合成，按 WAV 返回音频二进制。
     */
    public byte[] speech(LlmModelConfig config, String voice, String text, double speed) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", requestModelName(config));
        body.put("input", text);
        // 未指定音色时使用模型配置里的默认音色，其次使用第一条音色
        String selectedVoice = voice == null || voice.isBlank() ? configuredVoice(config) : voice.trim();
        // mlx-audio / speech.cpp 的预设音色使用小写
        body.put("voice", selectedVoice.toLowerCase(Locale.ROOT));
        body.put("response_format", "wav");
        if (speed > 0 && Math.abs(speed - 1.0) > 1e-6) {
            body.put("speed", speed);
        }

        List<String> bases = baseCandidates(config);
        String lastError = null;
        for (String base : bases) {
            HttpRequest request = requestBuilder(base, config, "/audio/speech", 180)
                    .header("Content-Type", "application/json")
                    .header("Accept", "audio/*")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                    .build();
            try {
                HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    lastError = "语音合成失败 HTTP " + response.statusCode() + " "
                            + abbreviate(new String(response.body(), StandardCharsets.UTF_8), 300);
                    continue;
                }
                if (response.body() == null || response.body().length == 0) {
                    lastError = "语音合成返回空音频";
                    continue;
                }
                return response.body();
            } catch (Exception e) {
                lastError = "语音合成请求失败：" + e.getMessage();
            }
        }
        throw new IllegalStateException(lastError == null ? "语音合成失败" : lastError);
    }

    /**
     * 默认音色优先，其次第一条；未配置时使用 vivian
     */
    private String configuredVoice(LlmModelConfig config) {
        String first = null;
        try {
            JsonNode voices = objectMapper.readTree(config.getVoices());
            if (voices.isArray()) {
                for (JsonNode voice : voices) {
                    String code = voice.path("voiceCode").asText("").trim();
                    if (code.isBlank()) {
                        continue;
                    }
                    if (first == null) {
                        first = code;
                    }
                    if (voice.path("isDefault").asBoolean(false)) {
                        return code;
                    }
                }
            }
        } catch (Exception e) {
            log.debug("音色配置解析失败，使用默认音色：{}", e.getMessage());
        }
        return first == null ? "vivian" : first;
    }

    /**
     * 按模型类型做连通性测试。
     */
    public ModelDtos.TestResultVo test(LlmModelConfig config) {
        long start = System.currentTimeMillis();
        try {
            String type = config.getType() == null ? "chat" : config.getType();
            switch (type) {
                case "embedding" -> {
                    List<float[]> vectors = embed(config, List.of("连通性测试"));
                    return ModelDtos.TestResultVo.ok(
                            "向量接口正常，维度=" + vectors.get(0).length, System.currentTimeMillis() - start);
                }
                case "tts" -> {
                    byte[] audio = speech(config, null, "连通性测试", 1.0);
                    return ModelDtos.TestResultVo.ok(
                            "语音合成正常，音频 " + audio.length + " 字节", System.currentTimeMillis() - start);
                }
                default -> {
                    String reply = chat(
                            config,
                            List.of(Map.of("role", "user", "content", "请只回复：OK")),
                            0.0,
                            16);
                    return ModelDtos.TestResultVo.ok(
                            "对话接口正常，返回：" + abbreviate(reply, 60), System.currentTimeMillis() - start);
                }
            }
        } catch (Exception e) {
            return ModelDtos.TestResultVo.fail(e.getMessage(), System.currentTimeMillis() - start);
        }
    }

    /**
     * 发送 JSON POST 并解析响应；未带版本路径的地址会自动补 /v1 重试
     */
    private JsonNode postJson(LlmModelConfig config, String path, String body, int timeoutSeconds) {
        List<String> bases = baseCandidates(config);
        String lastError = null;
        for (String base : bases) {
            HttpRequest request = requestBuilder(base, config, path, timeoutSeconds)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            try {
                HttpResponse<String> response =
                        http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                String responseBody = response.body() == null ? "" : response.body();
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    lastError = "HTTP " + response.statusCode() + " " + errorMessage(responseBody);
                    continue;
                }
                JsonNode node = objectMapper.readTree(responseBody);
                // LM Studio 等本地服务对不支持的路径可能返回 200 + error 体
                if (node.has("error") && !node.get("error").isNull()) {
                    lastError = errorMessage(responseBody);
                    continue;
                }
                return node;
            } catch (Exception e) {
                lastError = "请求 " + base + path + " 失败：" + e.getMessage();
            }
        }
        throw new IllegalStateException(lastError == null ? "模型请求失败" : lastError);
    }

    /**
     * 基础地址候选：配置地址未带版本路径时追加 /v1。
     * <p>LM Studio / Ollama 等服务的 OpenAI 兼容接口要求 /v1/embeddings、/v1/chat/completions。</p>
     */
    private List<String> baseCandidates(LlmModelConfig config) {
        String baseUrl = config.getBaseUrl() == null ? "" : config.getBaseUrl().trim();
        while (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        if (baseUrl.isEmpty()) {
            throw new IllegalStateException("模型地址未配置");
        }
        List<String> bases = new ArrayList<>();
        bases.add(baseUrl);
        if (!baseUrl.toLowerCase(Locale.ROOT).matches(".*/v\\d+[a-z0-9]*$")) {
            bases.add(baseUrl + "/v1");
        }
        return bases;
    }

    /**
     * 组装请求：地址、鉴权头、超时
     */
    private HttpRequest.Builder requestBuilder(
            String baseUrl, LlmModelConfig config, String path, int timeoutSeconds) {
        HttpRequest.Builder builder =
                HttpRequest.newBuilder(URI.create(baseUrl + path))
                        .timeout(Duration.ofSeconds(timeoutSeconds));
        String apiKey = config.getApiKey();
        if (apiKey != null && !apiKey.isBlank()) {
            builder.header("Authorization", "Bearer " + apiKey.trim());
        }
        return builder;
    }

    /**
     * 从错误响应里提取可读信息
     */
    private String errorMessage(String body) {
        try {
            JsonNode node = objectMapper.readTree(body);
            JsonNode error = node.path("error");
            if (error.isObject()) {
                String message = error.path("message").asText("");
                if (!message.isBlank()) {
                    return message;
                }
            }
            String message = node.path("message").asText("");
            if (!message.isBlank()) {
                return message;
            }
        } catch (Exception ignored) {
            // 非 JSON 响应，直接截断展示
        }
        return abbreviate(body, 400);
    }

    private static String abbreviate(String text, int maxLength) {
        if (text == null) {
            return "";
        }
        String normalized = text.replaceAll("\\s+", " ").trim();
        return normalized.length() <= maxLength ? normalized : normalized.substring(0, maxLength) + "…";
    }
}
