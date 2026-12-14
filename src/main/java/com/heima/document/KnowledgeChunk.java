package com.heima.document;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 知识库分块实体（表 kb_chunk）。
 * <p>正文与索引状态存 MySQL，向量存 Milvus，通过分块 ID 关联。</p>
 */
@Data
@TableName("kb_chunk")
public class KnowledgeChunk {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long kbId;

    private Long docId;

    /** 分块序号，从 1 开始 */
    private Integer seq;

    /** 分块正文 */
    private String content;

    /** 是否已写入 Milvus（1=已索引，0=仅关键词检索） */
    private Integer vectorIndexed;

    private Long createdAt;
}
