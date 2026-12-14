package com.heima.dto;

import lombok.Builder;
import lombok.Data;

public final class AvatarDtos {
    private AvatarDtos() {}

    @Data
    @Builder
    public static class AvatarVo {
        private Long id;
        private String name;
        private String fileName;
        private String actionName;
        private Long exhibitId;
        private String sourceType;
        private Long fileSize;
        private Integer width;
        private Integer height;
        private Integer fps;
        private Integer frameCount;
        private Double duration;
        private Boolean loopPlay;
        private Boolean enabled;
        private String remark;
        private Long createdAt;
        private Long updatedAt;
        /** 同源预览地址，浏览器无需直接访问 RustFS，也不要求配置跨域 */
        private String contentUrl;
        private String downloadUrl;
        private String coverUrl;
    }

    @Data
    public static class AvatarSaveRequest {
        private String name;
        private Boolean loopPlay;
        private Boolean enabled;
        private String remark;
    }

    @Data
    @Builder
    public static class StorageStatusVo {
        private String endpoint;
        private String bucket;
        private Boolean connected;
        private String message;
    }
}
