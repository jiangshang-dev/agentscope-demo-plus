package com.heima.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.heima.config.LlmModelConfig;
import org.apache.ibatis.annotations.Mapper;

/**
 * 大模型配置 Mapper：继承 BaseMapper 即可获得 CRUD 能力。
 */
@Mapper
public interface LlmModelConfigMapper extends BaseMapper<LlmModelConfig> {
}
