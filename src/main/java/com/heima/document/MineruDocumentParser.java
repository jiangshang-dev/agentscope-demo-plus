package com.heima.document;

import com.heima.config.KnowledgeProperties;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * MinerU 解析器：适合扫描件、双栏排版、复杂表格的 PDF / 图片。
 * <p>调用本机 mineru-kit 命令行，产出 Markdown：
 * <pre>mineru-kit parse 输入文件 -o result.zip -f zip --pages all --ocr-mode auto --tier basic</pre>
 * 经验：tier=basic 时表格会转成 Markdown 文本；standard 档依赖视觉模型且容易把表格裁成图片。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MineruDocumentParser {

    /**
     * MinerU 支持的文件类型
     */
    private static final List<String> SUPPORTED_TYPES =
            List.of("pdf", "png", "jpg", "jpeg", "bmp", "tif", "tiff", "webp");

    private final KnowledgeProperties properties;

    /**
     * 是否启用 MinerU
     */
    public boolean enabled() {
        return properties.getMineru().isEnabled();
    }

    /**
     * 该文件类型是否可用 MinerU 解析
     */
    public boolean supports(String fileName) {
        return SUPPORTED_TYPES.contains(extension(fileName));
    }

    /**
     * 是否本机可执行（用于自动模式判断）
     */
    public boolean executableAvailable() {
        return Files.isExecutable(Path.of(kitExecutable()));
    }

    /**
     * 解析文件，返回 Markdown 文本。
     */
    public String parse(Path file, String originalName) {
        if (!enabled()) {
            throw new IllegalStateException("MinerU 未启用（agentscope.knowledge.mineru.enabled=false）");
        }
        if (!supports(originalName)) {
            throw new IllegalStateException("MinerU 仅支持 PDF 与图片：" + SUPPORTED_TYPES);
        }
        Path work = null;
        try {
            work = Files.createTempDirectory("mineru-");
            Path input = work.resolve(safeName(originalName));
            Files.copy(file, input);
            Path zip = work.resolve("result.zip");
            String console = invoke(input, zip);
            return fromZip(zip, console);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("MinerU 解析被中断", e);
        } catch (IOException e) {
            String message = e.getMessage() == null ? "" : e.getMessage();
            if (message.contains("No such file") || message.contains("error=2")) {
                throw new IllegalStateException(
                        "未找到 MinerU 命令：" + kitExecutable() + "，请安装 mineru 或配置 MINERU_COMMAND");
            }
            throw new IllegalStateException("MinerU 解析失败：" + message, e);
        } finally {
            delete(work);
        }
    }

    /**
     * 执行 mineru-kit parse 命令
     */
    private String invoke(Path input, Path zip) throws IOException, InterruptedException {
        KnowledgeProperties.Mineru mineru = properties.getMineru();
        List<String> args = new ArrayList<>();
        args.add(kitExecutable());
        args.add("parse");
        args.add(input.toAbsolutePath().toString());
        args.add("-o");
        args.add(zip.toAbsolutePath().toString());
        args.add("-f");
        args.add("zip");
        args.add("--pages");
        args.add("all");
        args.add("--ocr-mode");
        args.add("auto");
        if (mineru.getTier() != null && !mineru.getTier().isBlank()) {
            args.add("--tier");
            args.add(mineru.getTier().trim());
        }
        log.info("执行 MinerU：{}，档位={}", String.join(" ", args), mineru.getTier());

        ProcessBuilder builder = new ProcessBuilder(args).redirectErrorStream(true);
        if (mineru.getServerUrl() != null && !mineru.getServerUrl().isBlank()) {
            builder.environment().put("MINERU_MODEL_VLM_SERVER_URL", mineru.getServerUrl().trim());
        }
        if (mineru.getModel() != null && !mineru.getModel().isBlank()) {
            builder.environment().put("MINERU_MODEL_VLM_MODEL", mineru.getModel().trim());
        }
        if (mineru.getTimeoutSeconds() > 0) {
            builder.environment()
                    .put("MINERU_MODEL_VLM_HTTP_TIMEOUT", String.valueOf(mineru.getTimeoutSeconds()));
        }

        Process process = builder.start();
        StringBuilder console = new StringBuilder();
        Thread reader = new Thread(() -> {
            try {
                console.append(new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                log.warn("读取 MinerU 输出失败：{}", e.getMessage());
            }
        }, "mineru-log");
        reader.start();

        int timeout = Math.max(mineru.getTimeoutSeconds(), 1);
        boolean finished = process.waitFor(timeout, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            reader.join(1000);
            throw new IllegalStateException("MinerU 超过 " + timeout + " 秒仍未结束");
        }
        reader.join(1000);
        String output = console.toString();
        if (process.exitValue() != 0 || !Files.isRegularFile(zip)) {
            throw new IllegalStateException("MinerU 解析失败：" + clip(output));
        }
        return output;
    }

    /**
     * 从产物 zip 里读取 markdown.md
     */
    private String fromZip(Path zip, String console) throws IOException {
        String markdown = "";
        try (ZipInputStream archive = new ZipInputStream(Files.newInputStream(zip))) {
            ZipEntry entry;
            while ((entry = archive.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName().replace('\\', '/');
                if (name.contains("..")) {
                    continue;
                }
                if ("markdown.md".equals(name) || name.endsWith("/markdown.md")) {
                    // 只读取当前条目，不能关闭 archive，否则外层遍历会抛 Stream closed
                    markdown = new String(archive.readAllBytes(), StandardCharsets.UTF_8).strip();
                    break;
                }
            }
        }
        if (markdown.isBlank()) {
            throw new IllegalStateException("MinerU 没有产出 Markdown。" + clip(console));
        }
        return markdown;
    }

    /**
     * 命令行可执行文件：mineru → mineru-kit
     */
    private String kitExecutable() {
        String configured = System.getenv("MINERU_COMMAND");
        String command = configured == null || configured.isBlank()
                ? properties.getMineru().getCommand()
                : configured;
        String token = command == null ? "mineru" : command.trim();
        int space = token.indexOf(' ');
        if (space > 0) {
            token = token.substring(0, space);
        }
        if ((token.endsWith("/mineru") || token.endsWith("\\mineru") || "mineru".equals(token))
                && !token.endsWith("mineru-kit")) {
            return token + "-kit";
        }
        return token;
    }

    private static String extension(String name) {
        if (name == null) {
            return "";
        }
        int index = name.lastIndexOf('.');
        return index < 0 ? "" : name.substring(index + 1).toLowerCase(Locale.ROOT);
    }

    private static String safeName(String name) {
        String file = name == null || name.isBlank() ? "document.pdf" : Path.of(name).getFileName().toString();
        file = file.replaceAll("[^\\w.\\-\\u4e00-\\u9fa5]", "_");
        String lower = file.toLowerCase(Locale.ROOT);
        if (!lower.matches(".*\\.(pdf|png|jpg|jpeg|bmp|tif|tiff|webp)$")) {
            file = file + ".pdf";
        }
        return file;
    }

    private static String clip(String text) {
        if (text == null) {
            return "";
        }
        String value = text.replaceAll("\\s+", " ").trim();
        return value.length() <= 300 ? value : value.substring(0, 300);
    }

    private static void delete(Path root) {
        if (root == null) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // 临时目录清理失败不影响解析结果
                }
            });
        } catch (IOException ignored) {
            // 目录不存在时直接结束
        }
    }
}
