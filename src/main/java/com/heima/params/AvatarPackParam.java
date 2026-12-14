package com.heima.params;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "数字人序列帧打包参数")
public class AvatarPackParam {

    @Schema(description = "是否循环播放", requiredMode = Schema.RequiredMode.REQUIRED)
    private Boolean loop;

    @Schema(description = "动作名称，同时作为生成的 .pag 文件名", requiredMode = Schema.RequiredMode.REQUIRED)
    private String actionName;

    @Schema(description = "展览号，对应展览工作台里的展览 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long exhibitId;

    @Schema(description = "帧率，1 到 60，默认 25")
    private Integer fps;
}
