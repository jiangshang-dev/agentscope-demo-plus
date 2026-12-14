package com.heima.dto;

import java.util.List;
import lombok.Data;

/**
 * 知识库相关 DTO。
 */
public final class KbDtos {

    private KbDtos() {}

    /** 知识库列表项 */
    @Data
    public static class KbVo {
        private Long id;
        private String name;
        private String description;
        private Long embeddingModelId;
        /** 向量模型名称（页面展示，未配置时提示"关键词检索"） */
        private String embeddingModelName;
        private Integer chunkSize;
        private Integer chunkOverlap;
        private long docCount;
        private long chunkCount;
        private long charCount;
        private Long updatedAt;
    }

    /** 新建 / 编辑知识库请求 */
    @Data
    public static class KbSaveRequest {
        private String name;
        private String description;
        private Long embeddingModelId;
        private Integer chunkSize;
        private Integer chunkOverlap;
    }

    /** 文档列表项 */
    @Data
    public static class DocVo {
        private Long id;
        private Long kbId;
        private String name;
        private String fileType;
        private Long fileSize;
        private String parseMode;
        private String parserUsed;
        private String status;
        private String statusLabel;
        private String errorMessage;
        private Integer charCount;
        private Integer chunkCount;
        private Long elapsedMs;
        private Long createdAt;
    }

    /** 文档详情：正文 + 分块 */
    @Data
    public static class DocDetailVo {
        private DocVo doc;
        private String contentMd;
        private List<ChunkVo> chunks;
    }

    /** 分块预览 */
    @Data
    public static class ChunkVo {
        private Long id;
        private int seq;
        private String content;
        private int length;
        private boolean embedded;
    }

    /** 检索测试请求 */
    @Data
    public static class SearchRequest {
        private String query;
        private Integer topK;
        private Double threshold;
    }

    /** 单条召回片段 */
    @Data
    public static class SearchHit {
        private Long docId;
        private String docName;
        private int seq;
        private double score;
        private String content;
    }

    /** 检索结果 */
    @Data
    public static class SearchResult {
        /** vector=向量检索；keyword=关键词兜底；empty=知识库暂无分块 */
        private String mode;
        private long elapsedMs;
        private int totalChunks;
        private List<SearchHit> hits;
    }
}
