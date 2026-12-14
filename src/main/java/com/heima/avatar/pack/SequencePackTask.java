package com.heima.avatar.pack;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "序列帧打包任务进度")
public record SequencePackTask(
        @Schema(description = "任务 ID")
        String taskId,
        @JsonIgnore
        Long tenantId,
        @Schema(description = "状态：WAITING 排队中，RUNNING 打包中，SUCCESS 成功，FAILED 失败")
        String status,
        @Schema(description = "当前阶段，例如 解压序列帧、转换 PAG、上传文件")
        String stage,
        @Schema(description = "进度 0~100")
        int percent,
        @Schema(description = "失败原因，成功时为空")
        String message,
        @Schema(description = "打包结果，成功后才有")
        SequencePackResult result,
        @Schema(description = "创建时间，毫秒时间戳")
        long createTime,
        @Schema(description = "最后更新时间，毫秒时间戳")
        long updateTime
) {
    public static final String WAITING = "WAITING";
    public static final String RUNNING = "RUNNING";
    public static final String SUCCESS = "SUCCESS";
    public static final String FAILED = "FAILED";

    public static SequencePackTask waiting(String taskId, Long tenantId) {
        long now = System.currentTimeMillis();
        return new SequencePackTask(taskId, tenantId, WAITING, "排队中", 0, null, null, now, now);
    }

    public SequencePackTask running(String stage, int percent) {
        return new SequencePackTask(taskId, tenantId, RUNNING, stage, Math.max(this.percent, percent),
                null, null, createTime, System.currentTimeMillis());
    }

    public SequencePackTask succeeded(SequencePackResult result) {
        return new SequencePackTask(taskId, tenantId, SUCCESS, "完成", 100, null, result,
                createTime, System.currentTimeMillis());
    }

    public SequencePackTask failed(String message) {
        return new SequencePackTask(taskId, tenantId, FAILED, stage, percent, message, null,
                createTime, System.currentTimeMillis());
    }

    @JsonIgnore
    public boolean finished() {
        return SUCCESS.equals(status) || FAILED.equals(status);
    }
}
