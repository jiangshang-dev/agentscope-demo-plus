package com.heima.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.heima.config.KnowledgeProperties;
import com.heima.dto.KbDtos;
import com.heima.document.*;
import com.heima.mapper.KnowledgeBaseMapper;
import com.heima.mapper.KnowledgeChunkMapper;
import com.heima.mapper.KnowledgeDocumentMapper;
import com.heima.config.LlmModelConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.heima.utils.IdGeneratorUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 知识库业务：知识库 CRUD、文档上传 / 重解析 / 删除、分块预览、检索测试。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeService {

    private final KnowledgeBaseMapper knowledgeBaseMapper;
    private final KnowledgeDocumentMapper documentMapper;
    private final KnowledgeChunkMapper chunkMapper;
    private final DocumentParseService documentParseService;
    private final LlmModelConfigService modelConfigService;
    private final RetrievalService retrievalService;
    private final EmbeddingService embeddingService;
    private final MilvusVectorStore milvusVectorStore;
    private final KnowledgeProperties properties;

    /**
     * 知识库列表（带文档/分块统计）
     */
    public List<KbDtos.KbVo> list() {
        return knowledgeBaseMapper
                .selectList(new LambdaQueryWrapper<KnowledgeBase>().orderByDesc(KnowledgeBase::getId))
                .stream()
                .map(this::toVo)
                .toList();
    }

    /**
     * 单个知识库
     */
    public KbDtos.KbVo detail(Long id) {
        return toVo(requireKb(id));
    }

    /**
     * 新建知识库
     */
    public KbDtos.KbVo create(KbDtos.KbSaveRequest request) {
        validate(request);
        KnowledgeBase kb = new KnowledgeBase();
        apply(kb, request);
        long now = System.currentTimeMillis();
        kb.setCreatedAt(now);
        kb.setUpdatedAt(now);
        knowledgeBaseMapper.insert(kb);
        return toVo(kb);
    }

    /**
     * 编辑知识库
     */
    public KbDtos.KbVo update(Long id, KbDtos.KbSaveRequest request) {
        KnowledgeBase kb = requireKb(id);
        validate(request);
        apply(kb, request);
        kb.setUpdatedAt(System.currentTimeMillis());
        knowledgeBaseMapper.updateById(kb);
        return toVo(kb);
    }

    /**
     * 删除知识库（连带文档、分块、原件）
     */
    public void delete(Long id) {
        requireKb(id);
        List<KnowledgeDocument> docs = documentMapper.selectList(
                new LambdaQueryWrapper<KnowledgeDocument>().eq(KnowledgeDocument::getKbId, id));
        long vectorCount = chunkMapper.selectCount(new LambdaQueryWrapper<KnowledgeChunk>()
                .eq(KnowledgeChunk::getKbId, id)
                .eq(KnowledgeChunk::getVectorIndexed, 1));
        if (vectorCount > 0) {
            milvusVectorStore.deleteByKbId(id);
        }
        docs.forEach(doc -> deleteFile(doc.getFilePath()));
        documentMapper.delete(new LambdaQueryWrapper<KnowledgeDocument>().eq(KnowledgeDocument::getKbId, id));
        chunkMapper.delete(new LambdaQueryWrapper<KnowledgeChunk>().eq(KnowledgeChunk::getKbId, id));
        knowledgeBaseMapper.deleteById(id);
    }

    /**
     * 某知识库的文档列表（新上传的在前）
     */
    public List<KbDtos.DocVo> listDocs(Long kbId) {
        requireKb(kbId);
        return documentMapper
                .selectList(new LambdaQueryWrapper<KnowledgeDocument>()
                        .eq(KnowledgeDocument::getKbId, kbId)
                        .orderByDesc(KnowledgeDocument::getId))
                .stream()
                .map(this::toDocVo)
                .toList();
    }

    /**
     * 上传文档并触发解析。
     *
     * @param parseMode auto / tika / mineru
     */
    public KbDtos.DocVo upload(Long kbId, MultipartFile file, String parseMode) {
        requireKb(kbId);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择要上传的文件");
        }
        String original = file.getOriginalFilename() == null ? "unnamed" : Path.of(file.getOriginalFilename()).getFileName().toString();
        String extension = extension(original);

        try {
            Path dir = storageRoot().resolve("kb-" + kbId);
            Files.createDirectories(dir);
            String storedName = IdGeneratorUtil.getSnowflakeNextIdStr() + (extension.isEmpty() ? "" : "." + extension);
            Path target = dir.resolve(storedName);
            file.transferTo(target);

            KnowledgeDocument doc = new KnowledgeDocument();
            doc.setKbId(kbId);
            doc.setName(original);
            doc.setFilePath(target.toAbsolutePath().toString());
            doc.setFileSize(file.getSize());
            doc.setFileType(extension);
            doc.setParseMode(normalizeMode(parseMode));
            doc.setStatus(KnowledgeDocument.STATUS_PENDING);
            doc.setCharCount(0);
            doc.setChunkCount(0);
            doc.setElapsedMs(0L);
            long now = System.currentTimeMillis();
            doc.setCreatedAt(now);
            doc.setUpdatedAt(now);
            documentMapper.insert(doc);

            documentParseService.submit(doc.getId(), doc.getParseMode());
            log.info("文档已上传 kbId={} docId={} name={} mode={}", kbId, doc.getId(), original, doc.getParseMode());
            return toDocVo(doc);
        } catch (IOException e) {
            throw new IllegalStateException("保存上传文件失败：" + e.getMessage(), e);
        }
    }

    /**
     * 重新解析（可换解析方式）
     */
    public KbDtos.DocVo reparse(Long docId, String parseMode) {
        KnowledgeDocument doc = requireDoc(docId);
        String mode = normalizeMode(parseMode == null ? doc.getParseMode() : parseMode);
        KnowledgeDocument patch = new KnowledgeDocument();
        patch.setId(docId);
        patch.setParseMode(mode);
        patch.setStatus(KnowledgeDocument.STATUS_PENDING);
        patch.setErrorMessage(null);
        patch.setUpdatedAt(System.currentTimeMillis());
        documentMapper.updateById(patch);
        documentParseService.submit(docId, mode);
        return toDocVo(requireDoc(docId));
    }

    /**
     * 删除文档（连带分块与原件）
     */
    public void deleteDoc(Long docId) {
        KnowledgeDocument doc = requireDoc(docId);
        long vectorCount = chunkMapper.selectCount(new LambdaQueryWrapper<KnowledgeChunk>()
                .eq(KnowledgeChunk::getDocId, docId)
                .eq(KnowledgeChunk::getVectorIndexed, 1));
        if (vectorCount > 0) {
            milvusVectorStore.deleteByDocId(docId);
        }
        chunkMapper.delete(new LambdaQueryWrapper<KnowledgeChunk>().eq(KnowledgeChunk::getDocId, docId));
        documentMapper.deleteById(docId);
        deleteFile(doc.getFilePath());
    }

    /**
     * 文档详情：解析正文 + 分块列表
     */
    public KbDtos.DocDetailVo docDetail(Long docId) {
        KnowledgeDocument doc = requireDoc(docId);
        KbDtos.DocDetailVo detail = new KbDtos.DocDetailVo();
        detail.setDoc(toDocVo(doc));
        detail.setContentMd(documentMapper.selectContentMd(docId));
        detail.setChunks(chunkMapper.selectByDoc(docId).stream()
                .map(chunk -> {
                    KbDtos.ChunkVo vo = new KbDtos.ChunkVo();
                    vo.setId(chunk.getId());
                    vo.setSeq(chunk.getSeq() == null ? 0 : chunk.getSeq());
                    vo.setContent(chunk.getContent());
                    vo.setLength(chunk.getContent() == null ? 0 : chunk.getContent().length());
                    vo.setEmbedded(chunk.getVectorIndexed() != null && chunk.getVectorIndexed() == 1);
                    return vo;
                })
                .toList());
        return detail;
    }

    /**
     * 检索测试
     */
    public KbDtos.SearchResult search(Long kbId, KbDtos.SearchRequest request) {
        requireKb(kbId);
        if (request == null || request.getQuery() == null || request.getQuery().isBlank()) {
            throw new IllegalArgumentException("检索内容不能为空");
        }
        return retrievalService.search(
                kbId,
                request.getQuery(),
                request.getTopK() == null ? 4 : request.getTopK(),
                request.getThreshold() == null ? 0.0 : request.getThreshold());
    }

    /**
     * 重建向量索引：用 MySQL 里已有的分块正文重新向量化并写入 Milvus。
     * <p>换 Embedding 模型、换 Milvus 库或旧数据只有关键词索引时使用，无需重新解析原件。</p>
     *
     * @return 写入 Milvus 的分块数
     */
    public int reindex(Long kbId) {
        KnowledgeBase kb = requireKb(kbId);
        List<KnowledgeChunk> chunks = chunkMapper.selectList(new LambdaQueryWrapper<KnowledgeChunk>()
                .eq(KnowledgeChunk::getKbId, kbId)
                .orderByAsc(KnowledgeChunk::getDocId)
                .orderByAsc(KnowledgeChunk::getSeq));
        if (chunks.isEmpty()) {
            return 0;
        }
        List<float[]> vectors = embeddingService.embedAll(kb.getEmbeddingModelId(),
                chunks.stream().map(KnowledgeChunk::getContent).toList());
        if (vectors.size() != chunks.size()) {
            throw new IllegalStateException("向量化失败，请检查 Embedding 模型配置与调用日志");
        }

        markVectorIndexed(kbId, 0);
        milvusVectorStore.deleteByKbId(kbId);
        milvusVectorStore.upsert(chunks, vectors);
        markVectorIndexed(kbId, 1);
        log.info("知识库向量重建完成 kbId={} chunks={}", kbId, chunks.size());
        return chunks.size();
    }

    private void markVectorIndexed(Long kbId, int value) {
        chunkMapper.update(null, new LambdaUpdateWrapper<KnowledgeChunk>()
                .eq(KnowledgeChunk::getKbId, kbId)
                .set(KnowledgeChunk::getVectorIndexed, value));
    }

    /**
     * 实体转列表项（带统计）
     */
    public KbDtos.KbVo toVo(KnowledgeBase kb) {
        KbDtos.KbVo vo = new KbDtos.KbVo();
        vo.setId(kb.getId());
        vo.setName(kb.getName());
        vo.setDescription(kb.getDescription());
        vo.setEmbeddingModelId(kb.getEmbeddingModelId());
        vo.setEmbeddingModelName(modelConfigService.findEnabled(kb.getEmbeddingModelId())
                .map(LlmModelConfig::getName)
                .orElseGet(() -> modelConfigService.findDefault("embedding")
                        .map(model -> model.getName() + "（默认）")
                        .orElse("未配置（关键词检索）")));
        vo.setChunkSize(kb.getChunkSize());
        vo.setChunkOverlap(kb.getChunkOverlap());
        vo.setDocCount(documentMapper.selectCount(
                new LambdaQueryWrapper<KnowledgeDocument>().eq(KnowledgeDocument::getKbId, kb.getId())));
        vo.setChunkCount(chunkMapper.selectCount(
                new LambdaQueryWrapper<KnowledgeChunk>().eq(KnowledgeChunk::getKbId, kb.getId())));
        long chars = documentMapper
                .selectList(new LambdaQueryWrapper<KnowledgeDocument>()
                        .select(KnowledgeDocument::getCharCount)
                        .eq(KnowledgeDocument::getKbId, kb.getId()))
                .stream()
                .mapToLong(d -> d.getCharCount() == null ? 0 : d.getCharCount())
                .sum();
        vo.setCharCount(chars);
        vo.setUpdatedAt(kb.getUpdatedAt());
        return vo;
    }

    /**
     * 文档实体转展示对象
     */
    public KbDtos.DocVo toDocVo(KnowledgeDocument doc) {
        KbDtos.DocVo vo = new KbDtos.DocVo();
        vo.setId(doc.getId());
        vo.setKbId(doc.getKbId());
        vo.setName(doc.getName());
        vo.setFileType(doc.getFileType());
        vo.setFileSize(doc.getFileSize());
        vo.setParseMode(doc.getParseMode());
        vo.setParserUsed(doc.getParserUsed());
        vo.setStatus(doc.getStatus());
        vo.setStatusLabel(statusLabel(doc.getStatus()));
        vo.setErrorMessage(doc.getErrorMessage());
        vo.setCharCount(doc.getCharCount());
        vo.setChunkCount(doc.getChunkCount());
        vo.setElapsedMs(doc.getElapsedMs());
        vo.setCreatedAt(doc.getCreatedAt());
        return vo;
    }

    private static String statusLabel(String status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case KnowledgeDocument.STATUS_PENDING -> "待解析";
            case KnowledgeDocument.STATUS_PARSING -> "解析中";
            case KnowledgeDocument.STATUS_SUCCESS -> "解析成功";
            case KnowledgeDocument.STATUS_FAILED -> "解析失败";
            default -> status;
        };
    }

    private void apply(KnowledgeBase kb, KbDtos.KbSaveRequest request) {
        kb.setName(request.getName().trim());
        kb.setDescription(request.getDescription());
        kb.setEmbeddingModelId(request.getEmbeddingModelId());
        kb.setChunkSize(request.getChunkSize() == null || request.getChunkSize() <= 0
                ? properties.getChunkSize()
                : request.getChunkSize());
        kb.setChunkOverlap(request.getChunkOverlap() == null || request.getChunkOverlap() < 0
                ? properties.getChunkOverlap()
                : request.getChunkOverlap());
    }

    private void validate(KbDtos.KbSaveRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        if (request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("知识库名称不能为空");
        }
    }

    private KnowledgeBase requireKb(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("知识库 id 不能为空");
        }
        KnowledgeBase kb = knowledgeBaseMapper.selectById(id);
        if (kb == null) {
            throw new IllegalArgumentException("知识库不存在：" + id);
        }
        return kb;
    }

    private KnowledgeDocument requireDoc(Long docId) {
        if (docId == null) {
            throw new IllegalArgumentException("文档 id 不能为空");
        }
        KnowledgeDocument doc = documentMapper.selectById(docId);
        if (doc == null) {
            throw new IllegalArgumentException("文档不存在：" + docId);
        }
        return doc;
    }

    private Path storageRoot() {
        return Path.of(properties.getStorageDir()).toAbsolutePath().normalize();
    }

    private static String extension(String name) {
        if (name == null) {
            return "";
        }
        int index = name.lastIndexOf('.');
        return index < 0 ? "" : name.substring(index + 1).toLowerCase(Locale.ROOT);
    }

    private static String normalizeMode(String mode) {
        if (mode == null || mode.isBlank()) {
            return "auto";
        }
        String value = mode.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "tika", "mineru", "auto" -> value;
            default -> "auto";
        };
    }

    private void deleteFile(String path) {
        if (path == null || path.isBlank()) {
            return;
        }
        try {
            Files.deleteIfExists(Path.of(path));
        } catch (Exception e) {
            log.warn("删除原件失败：{}", path);
        }
    }
}
