package com.heima.document;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 知识库实体（表 kb_knowledge_base）。
 */
@Data
@TableName("kb_knowledge_base")
public class KnowledgeBase {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 知识库名称
     */
    private String name;

    /**
     * 简介
     */
    private String description;

    /**
     * 向量模型 id；为空时用全局默认 Embedding 模型
     */
    private Long embeddingModelId;

    /**
     * 分块长度（字符）
     */
    private Integer chunkSize;

    /**
     * 分块重叠（字符）
     */
    private Integer chunkOverlap;

    private Long createdAt;

    private Long updatedAt;
}
