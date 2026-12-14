package com.heima.avatar.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "avatar.pack")
public class AvatarPackProperties {
    /** PAGConvertor 可执行文件路径。为空时只输出规整后的序列帧和 action.json，不生成 .pag。 */
    private String convertor = "";
    private int defaultFps = 25;
    /**
     * 默认播放时长（秒）。请求未传 fps 且该值大于 0 时，按 帧数/时长 反算帧率。
     * PAGConvertor 本身没有时长参数，只能通过帧率拉长或缩短播放。
     */
    private double defaultDurationSeconds = 0;
    private int timeoutSeconds = 300;
    private long maxZipBytes = 200L * 1024 * 1024;
    /** 直接上传的 PAG 文件大小上限。 */
    private long maxPagBytes = 100L * 1024 * 1024;
    /** 解压后总字节上限，防止压缩炸弹。 */
    private long maxUnpackedBytes = 1024L * 1024 * 1024;
    private int maxFrames = 3000;
    /** MinIO 对象前缀。 */
    private String objectPrefix = "avatar-pack";

    public String getConvertor() {
        return convertor;
    }

    public void setConvertor(String convertor) {
        this.convertor = convertor;
    }

    public int getDefaultFps() {
        return defaultFps;
    }

    public void setDefaultFps(int defaultFps) {
        this.defaultFps = defaultFps;
    }

    public double getDefaultDurationSeconds() {
        return defaultDurationSeconds;
    }

    public void setDefaultDurationSeconds(double defaultDurationSeconds) {
        this.defaultDurationSeconds = defaultDurationSeconds;
    }

    public int getTimeoutSeconds() {
        return timeoutSeconds;
    }

    public void setTimeoutSeconds(int timeoutSeconds) {
        this.timeoutSeconds = timeoutSeconds;
    }

    public long getMaxZipBytes() {
        return maxZipBytes;
    }

    public void setMaxZipBytes(long maxZipBytes) {
        this.maxZipBytes = maxZipBytes;
    }

    public long getMaxPagBytes() {
        return maxPagBytes;
    }

    public void setMaxPagBytes(long maxPagBytes) {
        this.maxPagBytes = maxPagBytes;
    }

    public long getMaxUnpackedBytes() {
        return maxUnpackedBytes;
    }

    public void setMaxUnpackedBytes(long maxUnpackedBytes) {
        this.maxUnpackedBytes = maxUnpackedBytes;
    }

    public int getMaxFrames() {
        return maxFrames;
    }

    public void setMaxFrames(int maxFrames) {
        this.maxFrames = maxFrames;
    }

    public String getObjectPrefix() {
        return objectPrefix;
    }

    public void setObjectPrefix(String objectPrefix) {
        this.objectPrefix = objectPrefix;
    }
}
