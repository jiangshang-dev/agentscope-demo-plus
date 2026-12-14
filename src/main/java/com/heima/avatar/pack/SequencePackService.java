package com.heima.avatar.pack;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.heima.service.RustFsStorageService;
import com.heima.avatar.config.AvatarPackProperties;
import com.heima.common.exception.ServiceException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * 数字人序列帧打包：解压校验 → 规整帧序号 → 生成 action.json → 转 .pag → 打 zip 上传 MinIO。
 * 一次请求只打一个动作，动作名和 .pag 文件名由入参指定。
 */
@Slf4j
@Service
public class SequencePackService {
    private static final Set<String> FRAME_TYPES = Set.of("png", "jpg", "jpeg");
    private static final Pattern TRAILING_NUMBER = Pattern.compile("^(.*?)(\\d{1,18})\\.[^.]+$");
    private static final int MAX_SIDE = 4096;

    private final AvatarPackProperties properties;
    private final PagConvertor convertor;
    private final RustFsStorageService storage;
    private final ObjectMapper json;

    public SequencePackService(AvatarPackProperties properties, PagConvertor convertor,
                               RustFsStorageService storage, ObjectMapper json) {
        this.properties = properties;
        this.convertor = convertor;
        this.storage = storage;
        this.json = json;
    }

    public SequencePackResult pack(MultipartFile file, SequencePackRequest request) {
        assertRequest(request);
        return packUploaded(receive(file), request, PackProgress.NONE);
    }

    /**
     * 校验参数，异步打包前在请求线程里先调用，参数错误直接返回给前端
     */
    public void validate(SequencePackRequest request) {
        assertRequest(request);
    }

    /**
     * 把上传的 zip 落到独立临时目录。请求结束后 MultipartFile 会被清理，异步打包必须先调用这个方法。
     * 返回的文件交给 {@link #packUploaded}，打包结束后连同所在目录一起删除。
     */
    public Path receive(MultipartFile file) {
        assertZip(file);
        Path work = null;
        try {
            work = Files.createTempDirectory("avatar-pack-");
            Path upload = work.resolve("upload.zip");
            file.transferTo(upload);
            return upload;
        } catch (IOException e) {
            delete(work);
            throw new ServiceException("保存序列帧压缩包失败：" + e.getMessage());
        }
    }

    /**
     * 丢弃 {@link #receive} 落盘的文件，任务没能提交时调用
     */
    public void discard(Path upload) {
        if (upload != null) {
            delete(upload.getParent());
        }
    }

    /**
     * 打包已落盘的 zip，结束后删除临时目录。进度：解压 10、校验 20、规整 30、转 PAG 30~85、生成清单 88、上传 90。
     */
    public SequencePackResult packUploaded(Path upload, SequencePackRequest request, PackProgress progress) {
        assertRequest(request);
        String actionName = request.actionName().strip();
        Path work = upload.getParent();
        try {
            progress.report("解压序列帧", 10);
            List<String> warnings = new ArrayList<>();
            List<Frame> frames = unzipFrames(upload, work.resolve("unpack"), warnings);
            frames.sort((a, b) -> compareFrameName(a.fileName(), b.fileName()));
            progress.report("校验序列帧", 20);
            int[] size = checkFrames(actionName, frames);
            String format = frames.get(0).format();
            int rate = resolveFps(request.fps(), frames.size(), warnings);

            progress.report("规整帧序号", 30);
            Path out = work.resolve("out");
            Path framesRoot = out.resolve("frames");
            Files.createDirectories(framesRoot);
            String key = asciiKey(actionName, 1, new HashSet<>());
            Path dir = Files.createDirectories(framesRoot.resolve(key));
            for (int i = 0; i < frames.size(); i++) {
                Files.move(frames.get(i).file(), dir.resolve(String.format("%05d.%s", i, format)));
            }

            boolean convert = convertor.enabled();
            String pagFile = null;
            if (!convert) {
                warnings.add("未配置 PAGConvertor，本次只输出规整后的序列帧和 action.json");
            } else {
                progress.report("转换 PAG", 30);
                Path pag = convertor.convert(framesRoot, key, rate,
                        percent -> progress.report("转换 PAG", 30 + percent * 55 / 100));
                pagFile = key + ".pag";
                Files.move(pag, out.resolve(pagFile), StandardCopyOption.REPLACE_EXISTING);
            }

            progress.report("生成 action.json", 88);
            Packed packed = new Packed(actionName, key, frames.size(), size[0], size[1], format, pagFile);
            writeManifest(out.resolve("action.json"), request, rate, packed);
            Path result = work.resolve("result.zip");
            zipDirectory(out, result);
            progress.report("上传文件", 90);
            return upload(request, rate, convert, out, result, packed, warnings);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceException("序列帧打包被中断" + e.getMessage());
        } catch (IOException e) {
            throw new ServiceException("序列帧打包失败：" + e.getMessage());
        } finally {
            delete(work);
        }
    }

    /**
     * 优先用接口传入的 fps；否则按配置的播放时长反算；再否则用默认帧率。
     * 时长 = 帧数 / 帧率，PAGConvertor 没有单独的时长参数。
     */
    private int resolveFps(Integer requestFps, int frameCount, List<String> warnings) {
        int rate;
        if (requestFps != null) {
            rate = requestFps;
        } else if (properties.getDefaultDurationSeconds() > 0) {
            rate = (int) Math.round(frameCount / properties.getDefaultDurationSeconds());
            rate = Math.max(1, Math.min(60, rate));
            warnings.add("按配置播放时长 " + properties.getDefaultDurationSeconds()
                    + " 秒、帧数 " + frameCount + " 反算帧率为 " + rate);
        } else {
            rate = properties.getDefaultFps();
        }
        if (rate < 1 || rate > 60) {
            throw new ServiceException("帧率只能在 1 到 60 之间");
        }
        return rate;
    }

    private void assertZip(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ServiceException("请上传序列帧压缩包");
        }
        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        if (!original.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            throw new ServiceException("只支持 zip 压缩包");
        }
        if (file.getSize() > properties.getMaxZipBytes()) {
            throw new ServiceException("压缩包不能超过 " + properties.getMaxZipBytes() / 1024 / 1024 + "MB");
        }
    }

    private static void assertRequest(SequencePackRequest request) {
        if (request == null) {
            throw new ServiceException("请填写打包参数");
        }
        if (request.exhibitId() == null || request.exhibitId() <= 0) {
            throw new ServiceException("请填写展览号");
        }
        if (!StringUtils.hasText(request.actionName())) {
            throw new ServiceException("请填写动作名称");
        }
        if (request.actionName().strip().length() > 64) {
            throw new ServiceException("动作名称不能超过 64 个字符");
        }
    }

    /**
     * 帧文件按顺序写到临时目录，磁盘上不使用压缩包里的文件名
     */
    private List<Frame> unzipFrames(Path zipPath, Path target, List<String> warnings) throws IOException {
        Files.createDirectories(target);
        List<Frame> frames = new ArrayList<>();
        List<String> ignored = new ArrayList<>();
        long total = 0;
        int count = 0;
        try (ZipFile zip = openZip(zipPath)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                String path = entry.getName().replace('\\', '/');
                if (path.startsWith("/") || path.matches("^[A-Za-z]:.*") || List.of(path.split("/")).contains("..")) {
                    throw new ServiceException("压缩包里有非法路径：" + path);
                }
                String[] segments = path.split("/");
                if ("__MACOSX".equals(segments[0]) || Stream.of(segments).anyMatch(s -> s.startsWith("."))) {
                    continue;
                }
                String fileName = segments[segments.length - 1];
                String ext = extension(fileName);
                if (!FRAME_TYPES.contains(ext)) {
                    ignored.add(path);
                    continue;
                }
                if (++count > properties.getMaxFrames()) {
                    throw new ServiceException("帧数不能超过 " + properties.getMaxFrames());
                }
                String format = "jpeg".equals(ext) ? "jpg" : ext;
                Path file = target.resolve(count + "." + format);
                try (InputStream in = zip.getInputStream(entry)) {
                    total += copyLimited(in, file, properties.getMaxUnpackedBytes() - total);
                }
                frames.add(new Frame(fileName, file, format));
            }
        }
        if (frames.isEmpty()) {
            throw new ServiceException("压缩包里没有 png 或 jpg 序列帧");
        }
        if (!ignored.isEmpty()) {
            String sample = String.join("、", ignored.subList(0, Math.min(5, ignored.size())));
            warnings.add("已忽略 " + ignored.size() + " 个非序列帧文件：" + sample + (ignored.size() > 5 ? " 等" : ""));
        }
        return frames;
    }

    /**
     * Mac 和新版压缩工具用 UTF-8 文件名，Windows 自带压缩常用 GBK
     */
    private static ZipFile openZip(Path zipPath) throws IOException {
        try {
            ZipFile zip = new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8);
            try {
                zip.stream().forEach(ZipEntry::getName);
                return zip;
            } catch (IllegalArgumentException e) {
                zip.close();
            }
        } catch (ZipException e) {
            if (!String.valueOf(e.getMessage()).contains("bad entry name")) {
                throw new ServiceException("压缩包已损坏或不是 zip 格式", e);
            }
        }
        return new ZipFile(zipPath.toFile(), Charset.forName("GBK"));
    }

    private long copyLimited(InputStream in, Path file, long remaining) throws IOException {
        long written = 0;
        byte[] buffer = new byte[64 * 1024];
        try (OutputStream out = Files.newOutputStream(file)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                written += read;
                if (written > remaining) {
                    throw new ServiceException("解压后的内容超过 " + properties.getMaxUnpackedBytes() / 1024 / 1024 + "MB");
                }
                out.write(buffer, 0, read);
            }
        }
        return written;
    }

    /**
     * 目录名和 .pag 文件名只用字母、数字、下划线和短横线，中文动作名保留在 action.json 里
     */
    private static String asciiKey(String name, int index, Set<String> used) {
        String key = name.replaceAll("[^A-Za-z0-9_-]", "_").replaceAll("_+", "_").replaceAll("^_|_$", "");
        if (key.isEmpty()) {
            key = "action_" + index;
        }
        if (key.length() > 48) {
            key = key.substring(0, 48);
        }
        String unique = key;
        int suffix = 2;
        while (!used.add(unique.toLowerCase(Locale.ROOT))) {
            unique = key + "_" + suffix++;
        }
        return unique;
    }

    /**
     * 同一动作的帧必须格式一致、尺寸一致
     */
    private static int[] checkFrames(String actionName, List<Frame> frames) throws IOException {
        if (frames.size() < 2) {
            throw new ServiceException("动作「" + actionName + "」至少需要 2 帧");
        }
        String format = frames.get(0).format();
        int[] first = null;
        for (Frame frame : frames) {
            if (!format.equals(frame.format())) {
                throw new ServiceException("动作「" + actionName + "」里同时有 png 和 jpg，请统一格式");
            }
            int[] size = imageSize(frame);
            if (size[0] > MAX_SIDE || size[1] > MAX_SIDE) {
                throw new ServiceException("动作「" + actionName + "」的帧 " + frame.fileName() + " 超过 " + MAX_SIDE + " 像素");
            }
            if (first == null) {
                first = size;
            } else if (first[0] != size[0] || first[1] != size[1]) {
                throw new ServiceException("动作「" + actionName + "」的帧尺寸不一致：" + frame.fileName()
                        + " 是 " + size[0] + "x" + size[1] + "，第一帧是 " + first[0] + "x" + first[1]);
            }
        }
        return first;
    }

    private static int[] imageSize(Frame frame) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(frame.file().toFile())) {
            Iterator<ImageReader> readers = in == null ? null : ImageIO.getImageReaders(in);
            if (readers == null || !readers.hasNext()) {
                throw new ServiceException("无法读取图片：" + frame.fileName());
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                return new int[]{reader.getWidth(0), reader.getHeight(0)};
            } catch (IOException e) {
                throw new ServiceException("图片已损坏：" + frame.fileName());
            } finally {
                reader.dispose();
            }
        }
    }

    /**
     * 按文件名末尾的数字排序，walk_2 排在 walk_10 前面
     */
    static int compareFrameName(String a, String b) {
        Matcher left = TRAILING_NUMBER.matcher(a);
        Matcher right = TRAILING_NUMBER.matcher(b);
        if (left.matches() && right.matches()) {
            int prefix = left.group(1).compareTo(right.group(1));
            if (prefix != 0) {
                return prefix;
            }
            int number = Long.compare(Long.parseLong(left.group(2)), Long.parseLong(right.group(2)));
            if (number != 0) {
                return number;
            }
        }
        return a.compareTo(b);
    }

    private void writeManifest(Path file, SequencePackRequest request, int fps, Packed packed) throws IOException {
        Map<String, Object> action = new LinkedHashMap<>();
        action.put("name", packed.name());
        action.put("key", packed.key());
        action.put("loop", request.loop());
        action.put("frameCount", packed.frameCount());
        action.put("width", packed.width());
        action.put("height", packed.height());
        action.put("duration", duration(packed.frameCount(), fps));
        action.put("format", packed.format());
        action.put("frames", "frames/" + packed.key() + "/");
        action.put("pag", packed.pagFile());

        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("version", 1);
        manifest.put("exhibitId", request.exhibitId());
        manifest.put("actionName", packed.name());
        manifest.put("loop", request.loop());
        manifest.put("fps", fps);
        manifest.put("createTime", OffsetDateTime.now().toString());
        manifest.put("actions", List.of(action));
        json.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), manifest);
    }

    private static void zipDirectory(Path dir, Path target) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(target), StandardCharsets.UTF_8);
             Stream<Path> walk = Files.walk(dir)) {
            for (Path path : walk.filter(Files::isRegularFile).sorted().toList()) {
                zip.putNextEntry(new ZipEntry(dir.relativize(path).toString().replace('\\', '/')));
                Files.copy(path, zip);
                zip.closeEntry();
            }
        }
    }

    private SequencePackResult upload(SequencePackRequest request, int fps, boolean converted,
                                      Path out, Path zip, Packed packed, List<String> warnings) throws IOException {
        String base = properties.getObjectPrefix() + "/" + request.exhibitId() + "/"
                + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + "/" + UUID.randomUUID().toString().replace("-", "");
        String pagRelative = null;
        String pagUrl = null;
        if (packed.pagFile() != null) {
            Path pag = out.resolve(packed.pagFile());
            String key = base + "/" + packed.pagFile();
            storage.upload(key, () -> Files.newInputStream(pag), Files.size(pag), "application/octet-stream");
            pagRelative = key;
            pagUrl = storage.presign(key);
        }
        String coverFile = String.format("%05d.%s", 0, packed.format());
        Path cover = out.resolve("frames").resolve(packed.key()).resolve(coverFile);
        String coverKey = base + "/" + packed.key() + "_cover." + packed.format();
        storage.upload(coverKey, () -> Files.newInputStream(cover), Files.size(cover),
                "png".equals(packed.format()) ? "image/png" : "image/jpeg");
        String zipKey = base + "/" + packed.key() + ".zip";
        storage.upload(zipKey, () -> Files.newInputStream(zip), Files.size(zip), "application/zip");
        log.info("序列帧打包完成：exhibit={}, action={}, object={}", request.exhibitId(), packed.name(), zipKey);
        return new SequencePackResult(request.exhibitId(),
                null,
                packed.name(),
                request.loop(),
                fps,
                converted,
                zipKey,
                storage.presign(zipKey),
                pagRelative,
                pagUrl,
                coverKey,
                storage.presign(coverKey),
                packed.frameCount(),
                packed.width(), packed.height(),
                duration(packed.frameCount(), fps),
                warnings);
    }

    private static double duration(int frameCount, int fps) {
        return Math.round(frameCount * 1000.0 / fps) / 1000.0;
    }

    private static String extension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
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
                    // 临时目录清理失败不影响打包结果
                }
            });
        } catch (IOException ignored) {
            // 临时目录不存在时直接结束
        }
    }

    private record Frame(String fileName, Path file, String format) {
    }

    private record Packed(String name, String key, int frameCount, int width, int height, String format, String pagFile) {
    }
}
