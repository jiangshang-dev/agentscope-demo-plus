package com.heima.avatar.pack;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "序列帧打包参数")
public record SequencePackRequest(
        @Schema(description = "是否循环播放")
        boolean loop,
        @Schema(description = "动作名称，同时作为生成的 .pag 文件名")
        String actionName,
        @Schema(description = "展览号，对应展览工作台里的展览 ID")
        Long exhibitId,
        @Schema(description = "帧率，1 到 60，默认 25")
        Integer fps
) {
}
