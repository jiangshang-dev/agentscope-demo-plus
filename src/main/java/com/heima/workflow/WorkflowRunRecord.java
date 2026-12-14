package com.heima.workflow;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 工作流运行记录（表 wf_run）。
 */
@Data
@TableName("wf_run")
public class WorkflowRunRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long workflowId;

    private String input;

    private String output;

    private String audioUrl;

    /** 各节点执行明细（JSON 数组） */
    private String stepsJson;

    /** SUCCESS / FAILED */
    private String status;

    private Long elapsedMs;

    private Long createdAt;
}
