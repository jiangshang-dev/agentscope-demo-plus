package com.heima.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.heima.config.KnowledgeProperties;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.heima.document.*;
import com.heima.mapper.KnowledgeBaseMapper;
import com.heima.mapper.KnowledgeChunkMapper;
import com.heima.mapper.KnowledgeDocumentMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 文档解析编排：选择解析器 → 抽取文本 → 分块 → 向量化 → 落库。
 * <p>解析在后台线程池执行，接口上传后立即返回，前端轮询文档状态。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentParseService {

    private final KnowledgeDocumentMapper documentMapper;
    private final KnowledgeChunkMapper chunkMapper;
    private final KnowledgeBaseMapper knowledgeBaseMapper;
    private final TikaDocumentParser tikaParser;
    private final MineruDocumentParser mineruParser;
    private final ChunkSplitter chunkSplitter;
    private final EmbeddingService embeddingService;
    private final KnowledgeProperties properties;
    private final MilvusVectorStore milvusVectorStore;

    /**
     * 解析线程池：固定 2 线程，避免 MinaU/OCR 把 CPU 打满
     */
    private final ExecutorService executor = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "kb-parse");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * 异步提交解析任务
     */
    public void submit(Long docId, String parseMode) {
        executor.submit(() -> {
            try {
                parse(docId, parseMode);
            } catch (Exception e) {
                log.error("文档解析异常 docId={}", docId, e);
            }
        });
    }

    /**
     * 执行解析（同步，供后台线程调用）。
     */
    public void parse(Long docId, String parseMode) {
        KnowledgeDocument doc = documentMapper.selectById(docId);
        if (doc == null) {
            return;
        }
        long start = System.currentTimeMillis();
        String mode = normalizeMode(parseMode);

        KnowledgeDocument parsing = new KnowledgeDocument();
        parsing.setId(docId);
        parsing.setParseMode(mode);
        parsing.setStatus(KnowledgeDocument.STATUS_PARSING);
        parsing.setErrorMessage(null);
        parsing.setUpdatedAt(start);
        documentMapper.updateById(parsing);

        try {
            Path file = Path.of(doc.getFilePath());
            if (!Files.isRegularFile(file)) {
                throw new IllegalStateException("原件不存在：" + file);
            }
            // 判断是否为扫描件，走mineru解析或tika解析
            Parsed parsed = extract(file, doc.getName(), mode);
            String content = parsed.content();
            if (content == null || content.isBlank()) {
                throw new IllegalStateException("解析结果为空，若为扫描件请改用 MinerU 解析");
            }

            KnowledgeBase kb = knowledgeBaseMapper.selectById(doc.getKbId());
            int size = kb != null && kb.getChunkSize() != null && kb.getChunkSize() > 0
                    ? kb.getChunkSize()
                    : properties.getChunkSize();
            int overlap = kb != null && kb.getChunkOverlap() != null && kb.getChunkOverlap() >= 0
                    ? kb.getChunkOverlap()
                    : properties.getChunkOverlap();
            List<String> pieces = chunkSplitter.split(content, size, overlap);
            if (pieces.isEmpty()) {
                pieces = List.of(content);
            }

            // 向量化（没有 Embedding 模型时返回空，分块照常保存，检索走关键词）
            Long embeddingModelId = kb == null ? null : kb.getEmbeddingModelId();
            List<float[]> vectors = embeddingService.embedAll(embeddingModelId, pieces);

            // 旧向量仍被检索使用时，必须先成功删除 Milvus 数据，避免重解析产生孤儿向量。
            long previousVectorCount = chunkMapper.selectCount(new LambdaQueryWrapper<KnowledgeChunk>()
                    .eq(KnowledgeChunk::getDocId, docId)
                    .eq(KnowledgeChunk::getVectorIndexed, 1));
            if (previousVectorCount > 0) {
                milvusVectorStore.deleteByDocId(docId);
            }
            LambdaQueryWrapper<KnowledgeChunk> wrapper = new LambdaQueryWrapper<KnowledgeChunk>().eq(KnowledgeChunk::getDocId, docId);
            chunkMapper.delete(wrapper);

            long now = System.currentTimeMillis();
            List<KnowledgeChunk> chunks = new ArrayList<>(pieces.size());
            for (int i = 0; i < pieces.size(); i++) {
                KnowledgeChunk chunk = new KnowledgeChunk();
                chunk.setKbId(doc.getKbId());
                chunk.setDocId(docId);
                chunk.setSeq(i + 1);
                chunk.setContent(pieces.get(i));
                chunk.setVectorIndexed(0);
                chunk.setCreatedAt(now);
                chunkMapper.insert(chunk);
                chunks.add(chunk);
            }

            if (vectors.size() == pieces.size()) {
                try {
                    milvusVectorStore.upsert(chunks, vectors);
                    for (KnowledgeChunk chunk : chunks) {
                        KnowledgeChunk indexed = new KnowledgeChunk();
                        indexed.setId(chunk.getId());
                        indexed.setVectorIndexed(1);
                        chunkMapper.updateById(indexed);
                    }
                } catch (Exception e) {
                    log.warn("Milvus 向量写入失败 docId={}，本次保留关键词检索：{}", docId, e.getMessage());
                }
            }

            KnowledgeDocument success = new KnowledgeDocument();
            success.setId(docId);
            success.setStatus(KnowledgeDocument.STATUS_SUCCESS);
            success.setParserUsed(parsed.parserUsed());
            success.setContentMd(content);
            success.setCharCount(content.length());
            success.setChunkCount(pieces.size());
            success.setElapsedMs(System.currentTimeMillis() - start);
            success.setUpdatedAt(System.currentTimeMillis());
            documentMapper.updateById(success);

            log.info("文档解析成功 docId={} parser={} chars={} chunks={} 耗时={}ms",
                    docId, parsed.parserUsed(), content.length(), pieces.size(),
                    System.currentTimeMillis() - start);
        } catch (Exception e) {
            log.warn("文档解析失败 docId={}：{}", docId, e.getMessage());
            KnowledgeDocument failed = new KnowledgeDocument();
            failed.setId(docId);
            failed.setStatus(KnowledgeDocument.STATUS_FAILED);
            failed.setErrorMessage(clip(e.getMessage()));
            failed.setElapsedMs(System.currentTimeMillis() - start);
            failed.setUpdatedAt(System.currentTimeMillis());
            documentMapper.updateById(failed);
        }
    }

    /**
     * 按模式抽取文本
     */
    private Parsed extract(Path file, String fileName, String mode) {
        if ("mineru".equals(mode)) {
            if (!mineruParser.enabled()) {
                throw new IllegalStateException("MinerU 未启用，请开启 agentscope.knowledge.mineru.enabled");
            }
            if (!mineruParser.supports(fileName)) {
                throw new IllegalStateException("MinerU 仅支持 PDF / 图片，当前文件：" + fileName);
            }
            return new Parsed(mineruParser.parse(file, fileName), "mineru");
        }
        if ("tika".equals(mode)) {
            return new Parsed(tikaParser.parse(file), "tika");
        }
        // auto：PDF / 图片优先 MinerU（扫描件、表格识别更好），失败或不可用则回落 Tika
        boolean tryMineru = mineruParser.enabled()
                && mineruParser.supports(fileName)
                && mineruParser.executableAvailable();
        if (tryMineru) {
            try {
                return new Parsed(mineruParser.parse(file, fileName), "mineru");
            } catch (Exception e) {
                log.warn("MinerU 解析失败，自动回落到 Tika：{}", e.getMessage());
            }
        }
        return new Parsed(tikaParser.parse(file), "tika");
    }

    /**
     * 空值/异常值统一成 auto
     */
    private String normalizeMode(String parseMode) {
        if (parseMode == null || parseMode.isBlank()) {
            return "auto";
        }
        String mode = parseMode.trim().toLowerCase();
        return switch (mode) {
            case "tika", "mineru" -> mode;
            default -> "auto";
        };
    }

    private static String clip(String text) {
        if (text == null) {
            return "解析失败";
        }
        String value = text.replaceAll("\\s+", " ").trim();
        return value.length() <= 1000 ? value : value.substring(0, 1000) + "…";
    }

    /**
     * 抽取结果：正文 + 实际使用的解析器
     */
    private record Parsed(String content, String parserUsed) {
    }
}
