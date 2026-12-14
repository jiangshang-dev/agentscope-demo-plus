package com.heima.avatar;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 数字人资源元数据；PAG、ZIP、封面实际保存在 RustFS。 */
@Data
@TableName("avatar_resource")
public class AvatarResourceEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private String fileName;
    private String actionName;
    private Long exhibitId;
    /** UPLOAD / SEQUENCE */
    private String sourceType;
    private String objectKey;
    private String zipKey;
    private String coverKey;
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
}
