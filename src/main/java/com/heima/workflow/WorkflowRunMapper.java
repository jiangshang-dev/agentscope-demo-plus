package com.heima.workflow;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 工作流运行记录 Mapper
 */
@Mapper
public interface WorkflowRunMapper extends BaseMapper<WorkflowRunRecord> {
}
