package com.heima.config;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 大模型配置实体（对应表 llm_model_config）。
 * type 取值：chat（对话）、embedding（向量）、tts（语音合成）、vl（视觉）。
 */
@Data
@TableName("llm_model_config")
public class LlmModelConfig {

    /**
     * 主键，数据库自增
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 模型名称（页面展示）
     */
    private String name;

    /**
     * 所属供应商，如：阿里云百炼 / 本地vLLM
     */
    private String provider;

    /**
     * OpenAI 兼容接口地址，如 https://xxx/compatible-mode/v1
     */
    private String baseUrl;

    /**
     * 接口密钥，本地模型可填 EMPTY
     */
    private String apiKey;

    /**
     * 请求体里的 model 字段
     */
    private String modelName;

    /**
     * TTS 音色配置 JSON 数组；其它模型类型为空数组
     */
    private String voices;

    /**
     * 模型类型：chat / embedding / tts / vl
     */
    private String type;

    /**
     * 是否上线（true 才可被选中使用）
     */
    private Boolean enabled;

    /**
     * 是否同类型默认模型
     */
    private Boolean isDefault;

    /**
     * 备注
     */
    private String remark;

    private Long createdAt;

    private Long updatedAt;
}
