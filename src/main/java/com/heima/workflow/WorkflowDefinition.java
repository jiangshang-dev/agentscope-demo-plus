package com.heima.workflow;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 工作流定义实体（表 wf_workflow）。
 * <p>graphJson 结构：
 * <pre>{"nodes":[{"id":"start","type":"start","title":"开始","x":80,"y":180,
 *   "next":"kb","config":{...}}]}</pre>
 * next 指向下一个节点 id，为空表示流程结束。</p>
 */
@Data
@TableName("wf_workflow")
public class WorkflowDefinition {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;

    private String description;

    /** 节点 + 连线（JSON） */
    private String graphJson;

    private Boolean enabled;

    private Long createdAt;

    private Long updatedAt;
}
