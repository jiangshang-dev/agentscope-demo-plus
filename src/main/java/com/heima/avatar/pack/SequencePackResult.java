package com.heima.avatar.pack;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "序列帧打包结果")
public record SequencePackResult(
        @Schema(description = "展览号")
        Long exhibitId,
        @Schema(description = "入库后的动作 ID，绑定失败时为空")
        String actionId,
        @Schema(description = "动作名称")
        String actionName,
        @Schema(description = "是否循环")
        boolean loop,
        @Schema(description = "帧率")
        int fps,
        @Schema(description = "是否已生成 .pag。转换器未配置时为 false")
        boolean converted,
        @Schema(description = "zip 相对路径")
        String relativeUrl,
        @Schema(description = "zip 下载地址，带有效期")
        String fileUrl,
        @Schema(description = ".pag 相对路径，未转换时为空；入库优先保存这个地址")
        String pagRelativeUrl,
        @Schema(description = ".pag 预览地址，未转换时为空")
        String pagUrl,
        @Schema(description = "第一帧图片相对路径，可作封面")
        String coverRelativeUrl,
        @Schema(description = "第一帧图片预览地址，带有效期")
        String coverUrl,
        @Schema(description = "帧数")
        int frameCount,
        @Schema(description = "宽度（像素）")
        int width,
        @Schema(description = "高度（像素）")
        int height,
        @Schema(description = "时长（秒）")
        double duration,
        @Schema(description = "被忽略的文件等提示")
        List<String> warnings
) {
}
