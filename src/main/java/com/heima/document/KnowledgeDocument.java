package com.heima.document;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 知识库文档实体（表 kb_document）。
 * <p>contentMd 体积较大，默认不参与查询，详情接口按需单独读取。</p>
 */
@Data
@TableName("kb_document")
public class KnowledgeDocument {

    /**
     * 解析状态：待解析
     */
    public static final String STATUS_PENDING = "PENDING";
    /**
     * 解析状态：解析中
     */
    public static final String STATUS_PARSING = "PARSING";
    /**
     * 解析状态：成功
     */
    public static final String STATUS_SUCCESS = "SUCCESS";
    /**
     * 解析状态：失败
     */
    public static final String STATUS_FAILED = "FAILED";

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long kbId;

    /**
     * 原始文件名
     */
    private String name;

    /**
     * 原件在磁盘上的路径
     */
    private String filePath;

    private Long fileSize;

    /**
     * 扩展名，如 pdf
     */
    private String fileType;

    /**
     * 用户选择的解析方式：auto / tika / mineru
     */
    private String parseMode;

    /**
     * 实际使用的解析器：tika / mineru
     */
    private String parserUsed;

    /**
     * PENDING / PARSING / SUCCESS / FAILED
     */
    private String status;

    private String errorMessage;

    /**
     * 解析出的 Markdown 正文（列表查询不返回）
     */
    @TableField(select = false)
    private String contentMd;

    private Integer charCount;

    private Integer chunkCount;

    private Long elapsedMs;

    private Long createdAt;

    private Long updatedAt;
}
