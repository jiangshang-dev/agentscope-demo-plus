package com.heima.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.heima.document.KnowledgeDocument;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 知识库文档 Mapper。content_md 体积大，列表查询不返回，详情单独查。
 */
@Mapper
public interface KnowledgeDocumentMapper extends BaseMapper<KnowledgeDocument> {

    /**
     * 单独读取解析后的 Markdown 正文
     */
    @Select("SELECT content_md FROM kb_document WHERE id = #{id}")
    String selectContentMd(@Param("id") Long id);
}
