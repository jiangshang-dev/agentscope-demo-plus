package com.heima.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** AI 应用编排配置，对应 ai_application 表。 */
@Data
@TableName("ai_application")
public class AiApplication {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;
    private String description;
    private Long modelId;
    private String sysPrompt;
    private String opening;
    /** JSON 字符串数组 */
    private String presetQuestions;
    /** JSON Long 数组 */
    private String kbIds;
    private Long workflowId;
    private Boolean published;
    private Long publishedAt;
    private Long createdAt;
    private Long updatedAt;
}
