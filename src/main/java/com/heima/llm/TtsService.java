package com.heima.llm;

import com.heima.config.WorkflowProperties;
import com.heima.config.LlmModelConfig;
import com.heima.service.LlmModelConfigService;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 语音合成服务。
 * <p>优先调用「模型配置」里 type=tts 的模型（OpenAI 兼容 /audio/speech）；
 * 没有可用模型或调用失败时，可用 macOS 自带 say 命令兜底生成 wav，
 * 保证工作流的 TTS 节点在本机也能跑通。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TtsService {

    private final LlmModelConfigService modelConfigService;
    private final OpenAiCompatibleClient client;
    private final WorkflowProperties properties;

    /**
     * 语音合成结果
     */
    public record TtsResult(
            boolean success,
            String audioUrl,
            String fileName,
            String provider,
            String message) {
    }

    /**
     * 合成语音。
     *
     * @param modelId 节点指定的 TTS 模型 id，可为空（用默认 TTS 模型）
     * @param text    待合成文本
     * @param voice   音色，如 Cherry
     * @param speed   语速，0.5 ~ 2.0
     */
    public TtsResult synthesize(Long modelId, String text, String voice, double speed) {
        if (text == null || text.isBlank()) {
            return new TtsResult(false, null, null, null, "合成文本为空");
        }
        String content = text.trim();

        Optional<LlmModelConfig> model = resolveModel(modelId);
        String failure = null;
        if (model.isPresent()) {
            try {
                byte[] audio = client.speech(model.get(), voice, content, speed);
                String fileName = "tts-" + UUID.randomUUID().toString().replace("-", "") + ".wav";
                save(fileName, audio);
                return new TtsResult(
                        true,
                        "/api/tts/audio/" + fileName,
                        fileName,
                        "模型：" + model.get().getName(),
                        "合成成功，音频 " + audio.length + " 字节");
            } catch (Exception e) {
                failure = e.getMessage();
                log.warn("TTS 模型调用失败，尝试本地兜底：{}", failure);
            }
        } else {
            failure = "未配置可用的语音合成模型";
        }

        // 兜底：macOS say（仅本机开发环境）
        if (properties.isMacosSayFallback() && isMac()) {
            try {
                String fileName = "tts-" + UUID.randomUUID().toString().replace("-", "") + ".wav";
                Path target = audioDir().resolve(fileName);
                Files.createDirectories(target.getParent());
                Process process = new ProcessBuilder(
                        "/usr/bin/say",
                        "-o", target.toAbsolutePath().toString(),
                        "--data-format=LEI16@22050",
                        content.length() > 3000 ? content.substring(0, 3000) : content)
                        .redirectErrorStream(true)
                        .start();
                boolean finished = process.waitFor(120, TimeUnit.SECONDS);
                if (!finished) {
                    process.destroyForcibly();
                    return new TtsResult(false, null, null, null, "本地语音合成超时");
                }
                if (process.exitValue() != 0 || !Files.isRegularFile(target) || Files.size(target) == 0) {
                    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                    return new TtsResult(false, null, null, null,
                            "本地语音合成失败：" + failure + "；say 输出：" + clip(output));
                }
                return new TtsResult(
                        true,
                        "/api/tts/audio/" + fileName,
                        fileName,
                        "macOS say（兜底）",
                        "合成成功（未使用云端 TTS 模型" + (failure == null ? "" : "：" + failure) + "）");
            } catch (Exception e) {
                return new TtsResult(false, null, null, null, "本地语音合成失败：" + e.getMessage());
            }
        }
        return new TtsResult(false, null, null, null, failure == null ? "语音合成失败" : failure);
    }

    /**
     * 语音文件目录（绝对路径）
     */
    public Path audioDir() {
        return Path.of(properties.getAudioDir()).toAbsolutePath().normalize();
    }

    private Optional<LlmModelConfig> resolveModel(Long modelId) {
        if (modelId != null) {
            Optional<LlmModelConfig> specified = modelConfigService.findEnabled(modelId);
            if (specified.isPresent() && "tts".equals(specified.get().getType())) {
                return specified;
            }
        }
        return modelConfigService.findDefault("tts");
    }

    private void save(String fileName, byte[] audio) throws IOException {
        Path dir = audioDir();
        Files.createDirectories(dir);
        Files.write(dir.resolve(fileName), audio);
        cleanOldFiles(dir);
    }

    /**
     * 只保留最近 200 个语音文件，避免目录无限增长
     */
    private void cleanOldFiles(Path dir) {
        try (var stream = Files.list(dir)) {
            var files = stream.filter(Files::isRegularFile)
                    .sorted(Comparator.comparingLong(TtsService::lastModified).reversed())
                    .toList();
            for (int i = 200; i < files.size(); i++) {
                Files.deleteIfExists(files.get(i));
            }
        } catch (Exception e) {
            log.debug("清理旧语音文件失败：{}", e.getMessage());
        }
    }

    private static long lastModified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException e) {
            return 0L;
        }
    }

    private static boolean isMac() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");
    }

    private static String clip(String text) {
        if (text == null) {
            return "";
        }
        String normalized = text.replaceAll("\\s+", " ").trim();
        return normalized.length() <= 200 ? normalized : normalized.substring(0, 200) + "…";
    }
}
