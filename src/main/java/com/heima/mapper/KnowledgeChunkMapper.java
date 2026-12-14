package com.heima.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;

import java.util.List;

import com.heima.document.KnowledgeChunk;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 知识库分块 Mapper。向量正文由 Milvus 管理，这里仅查询 MySQL 元数据。
 */
@Mapper
public interface KnowledgeChunkMapper extends BaseMapper<KnowledgeChunk> {

    /** 文档详情用：返回分块及 Milvus 索引状态。 */
    @Select("SELECT id, kb_id, doc_id, seq, content, vector_indexed "
            + "FROM kb_chunk WHERE doc_id = #{docId} ORDER BY seq")
    List<KnowledgeChunk> selectByDoc(@Param("docId") Long docId);
}
