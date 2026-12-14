package com.heima.avatar.pack;

import com.heima.avatar.config.AvatarPackProperties;
import com.heima.common.exception.ServiceException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 调用 PAGConvertor 把一个序列帧目录转成同级的同名 .pag。
 * 只认「输入目录 → 输出文件」，以后改成异步任务时整类搬走即可。
 */
@Slf4j
@Component
public class PagConvertor {
    private static final Pattern PERCENT = Pattern.compile("\\[(\\d{1,3})%]");

    private final AvatarPackProperties properties;

    public PagConvertor(AvatarPackProperties properties) {
        this.properties = properties;
    }

    public boolean enabled() {
        return !command().isEmpty();
    }

    /**
     * @param framesRoot 序列帧目录的上级目录，作为进程工作目录
     * @param dirName    序列帧目录名，只含字母、数字、下划线和短横线
     * @return 生成的 .pag 文件
     */
    public Path convert(Path framesRoot, String dirName, int fps) throws IOException, InterruptedException {
        return convert(framesRoot, dirName, fps, percent -> {
        });
    }

    /**
     * @param onPercent 转换器进度条里的百分比（0~100），每次变化回调一次
     */
    public Path convert(Path framesRoot, String dirName, int fps, IntConsumer onPercent)
            throws IOException, InterruptedException {
        String binary = command();
        if (!binary.matches("[A-Za-z0-9_./\\\\:-]+")) {
            throw new ServiceException("PAGConvertor 路径不合法");
        }
        if (!dirName.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new ServiceException("动作目录名不合法");
        }
        String rate = String.valueOf(fps);
        if (!rate.matches("[0-9]{1,3}")) {
            throw new ServiceException("帧率不合法");
        }
        Path output = framesRoot.resolve(dirName + ".pag");
        Process process = null;
        try {
            ProcessBuilder builder = new ProcessBuilder(binary, dirName, rate);
            builder.directory(framesRoot.toFile());
            builder.redirectErrorStream(true);
            process = builder.start();
            StringBuilder console = new StringBuilder();
            Process running = process;
            Thread reader = new Thread(() -> {
                try (Reader in = new InputStreamReader(running.getInputStream(), StandardCharsets.UTF_8)) {
                    char[] buffer = new char[4096];
                    int read;
                    int last = -1;
                    while ((read = in.read(buffer)) != -1) {
                        console.append(buffer, 0, read);
                        int percent = lastPercent(console);
                        if (percent > last) {
                            last = percent;
                            onPercent.accept(percent);
                        }
                    }
                } catch (IOException e) {
                    log.warn("PAGConvertor 读取输出时出错: {}", e.getMessage());
                }
            }, "pag-convertor-log");
            reader.start();
            boolean finished = process.waitFor(Math.max(properties.getTimeoutSeconds(), 1), TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                reader.join(1000);
                throw new ServiceException("PAG 转换超过 " + properties.getTimeoutSeconds() + " 秒仍未结束");
            }
            reader.join(1000);
            if (process.exitValue() != 0 || !Files.isRegularFile(output) || Files.size(output) == 0) {
                throw new ServiceException("PAG 转换失败：" + clip(console.toString()));
            }
            return output;
        } catch (IOException e) {
            String message = e.getMessage() == null ? "" : e.getMessage();
            if (message.contains("No such file") || message.contains("error=2") || message.contains("error=13")) {
                throw new ServiceException("找不到可执行的 PAGConvertor，请检查 avatar.pack.convertor / PAG_CONVERTOR", e);
            }
            throw e;
        } finally {
            if (process != null) {
                process.destroy();
            }
        }
    }

    private String command() {
        String value = properties.getConvertor();
        return value == null ? "" : value.strip();
    }

    /** 进度条形如 ====>> [45%]，没有换行，只看末尾一小段。 */
    private static int lastPercent(StringBuilder console) {
        Matcher matcher = PERCENT.matcher(console.subSequence(Math.max(0, console.length() - 32), console.length()));
        int percent = -1;
        while (matcher.find()) {
            percent = Math.min(100, Integer.parseInt(matcher.group(1)));
        }
        return percent;
    }

    /** 转换器会刷进度条，只保留最后一段。 */
    private static String clip(String text) {
        String value = text == null ? "" : text.replaceAll("=+>*\\s*\\[\\d+%]", " ").strip().replaceAll("\\s+", " ");
        return value.length() <= 300 ? value : value.substring(value.length() - 300);
    }
}
