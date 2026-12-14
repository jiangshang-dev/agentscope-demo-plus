package com.heima.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.heima.dto.KbDtos;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.heima.document.KnowledgeBase;
import com.heima.mapper.KnowledgeBaseMapper;
import com.heima.document.KnowledgeChunk;
import com.heima.document.KnowledgeDocument;
import com.heima.mapper.KnowledgeChunkMapper;
import com.heima.mapper.KnowledgeDocumentMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 知识库检索服务。
 * <p>有可用 Embedding 模型且分块已写入 Milvus 时走 COSINE 相似度检索；
 * 否则自动退化为关键词匹配（中文二元组 + 英文单词），保证没有向量服务也能用。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RetrievalService {

    /** 中文噪声二元组（问句常见词，命中意义不大） */
    private static final Set<String> STOP_BIGRAMS =
            Set.of("什么", "怎么", "如何", "哪些", "可以", "是否", "请问", "一下", "这个", "那个", "以及", "我们");

    /** 词语提取：英文/数字串，或连续中文 */
    private static final Pattern TOKEN_PATTERN = Pattern.compile("[a-z0-9_]+|[\\u4e00-\\u9fa5]+");

    private final KnowledgeChunkMapper chunkMapper;
    private final KnowledgeDocumentMapper documentMapper;
    private final KnowledgeBaseMapper knowledgeBaseMapper;
    private final EmbeddingService embeddingService;
    private final MilvusVectorStore milvusVectorStore;

    /**
     * 检索知识库。
     *
     * @param kbId      知识库 id
     * @param query     查询文本
     * @param topK      返回条数
     * @param threshold 分数下限（向量 0~1，关键词 0~1）
     */
    public KbDtos.SearchResult search(Long kbId, String query, Integer topK, Double threshold) {
        long start = System.currentTimeMillis();
        KbDtos.SearchResult result = new KbDtos.SearchResult();
        result.setHits(List.of());
        result.setMode("empty");

        if (kbId == null) {
            result.setElapsedMs(System.currentTimeMillis() - start);
            return result;
        }
        String question = query == null ? "" : query.trim();
        List<KnowledgeChunk> chunks = chunkMapper.selectList(new LambdaQueryWrapper<KnowledgeChunk>()
                .eq(KnowledgeChunk::getKbId, kbId)
                .orderByAsc(KnowledgeChunk::getDocId)
                .orderByAsc(KnowledgeChunk::getSeq));
        result.setTotalChunks(chunks.size());
        if (chunks.isEmpty() || question.isEmpty()) {
            result.setElapsedMs(System.currentTimeMillis() - start);
            return result;
        }

        int limit = topK == null || topK <= 0 ? 4 : Math.min(topK, 20);
        double minScore = threshold == null ? 0.0 : threshold;
        Map<Long, String> docNames = loadDocNames(chunks);

        List<Hit> hits = new ArrayList<>();
        List<KnowledgeChunk> vectorized = chunks.stream()
                .filter(c -> c.getVectorIndexed() != null && c.getVectorIndexed() == 1)
                .toList();

        KnowledgeBase kb = knowledgeBaseMapper.selectById(kbId);
        Long embeddingModelId = kb == null ? null : kb.getEmbeddingModelId();
        Optional<float[]> queryVector =
                vectorized.isEmpty() ? Optional.empty() : embeddingService.embedQuery(embeddingModelId, question);

        boolean useKeyword = true;
        if (queryVector.isPresent()) {
            try {
                Map<Long, KnowledgeChunk> chunksById = vectorized.stream()
                        .collect(Collectors.toMap(KnowledgeChunk::getId, chunk -> chunk));
                // 检索milvus中的向量片段
                List<MilvusVectorStore.VectorHit> vectorHits = milvusVectorStore.search(kbId, queryVector.get(), limit);
                for (MilvusVectorStore.VectorHit vectorHit : vectorHits) {
                    KnowledgeChunk chunk = chunksById.get(vectorHit.chunkId());
                    if (chunk != null && vectorHit.score() > 0) {
                        hits.add(new Hit(chunk, docNames.getOrDefault(chunk.getDocId(), "未知文档"),
                                vectorHit.score()));
                    }
                }
                if (!hits.isEmpty()) {
                    result.setMode("vector");
                    useKeyword = false;
                }
            } catch (Exception e) {
                log.warn("Milvus 检索失败 kbId={}，退化为关键词检索：{}", kbId, e.getMessage());
            }
        }
        if (useKeyword) {
            result.setMode("keyword");
            for (KnowledgeChunk chunk : chunks) {
                double score = keywordScore(question, chunk.getContent());
                if (score > 0) {
                    hits.add(new Hit(chunk, docNames.getOrDefault(chunk.getDocId(), "未知文档"), score));
                }
            }
        }

        List<KbDtos.SearchHit> finalHits = hits.stream()
                .filter(h -> h.score() >= minScore)
                .sorted(Comparator.comparingDouble(Hit::score).reversed())
                .limit(limit)
                .map(h -> {
                    KbDtos.SearchHit hit = new KbDtos.SearchHit();
                    hit.setDocId(h.chunk().getDocId());
                    hit.setDocName(h.docName());
                    hit.setSeq(h.chunk().getSeq() == null ? 0 : h.chunk().getSeq());
                    hit.setScore(Math.round(h.score() * 1000) / 1000.0);
                    hit.setContent(h.chunk().getContent());
                    return hit;
                })
                .collect(Collectors.toList());
        result.setHits(finalHits);
        result.setElapsedMs(System.currentTimeMillis() - start);
        log.info("知识库检索 kbId={} mode={} query={} 命中={} 耗时={}ms",
                kbId, result.getMode(), question, finalHits.size(), result.getElapsedMs());
        return result;
    }

    /** 拼成给大模型看的参考资料文本 */
    public String renderContext(List<KbDtos.SearchHit> hits) {
        if (hits == null || hits.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < hits.size(); i++) {
            KbDtos.SearchHit hit = hits.get(i);
            builder.append("【片段").append(i + 1).append("】来源：").append(hit.getDocName())
                    .append("（第").append(hit.getSeq()).append("块，相似度").append(hit.getScore()).append("）\n");
            builder.append(hit.getContent()).append("\n\n");
        }
        return builder.toString().trim();
    }

    private Map<Long, String> loadDocNames(List<KnowledgeChunk> chunks) {
        Set<Long> ids = chunks.stream().map(KnowledgeChunk::getDocId).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        List<KnowledgeDocument> docs =
                documentMapper.selectList(new LambdaQueryWrapper<KnowledgeDocument>()
                        .select(KnowledgeDocument::getId, KnowledgeDocument::getName)
                        .in(KnowledgeDocument::getId, ids));
        return docs.stream()
                .filter(d -> d.getId() != null)
                .collect(Collectors.toMap(KnowledgeDocument::getId,
                        d -> d.getName() == null ? "未知文档" : d.getName(), (a, b) -> a));
    }

    /** 关键词打分：命中词占比 + 整句命中加成 */
    private double keywordScore(String query, String content) {
        if (content == null || content.isBlank()) {
            return 0;
        }
        List<String> tokens = tokenize(query);
        if (tokens.isEmpty()) {
            return 0;
        }
        String lower = content.toLowerCase();
        long matched = tokens.stream().filter(lower::contains).count();
        double score = (double) matched / tokens.size();
        if (lower.contains(query.toLowerCase())) {
            score = Math.min(1.0, score + 0.25);
        }
        return score;
    }

    /** 中文二元组 + 英文数字词 */
    private List<String> tokenize(String text) {
        Set<String> tokens = new LinkedHashSet<>();
        Matcher matcher = TOKEN_PATTERN.matcher(text.toLowerCase());
        while (matcher.find()) {
            String token = matcher.group();
            if (token.matches("[\\u4e00-\\u9fa5]+")) {
                if (token.length() == 1) {
                    tokens.add(token);
                } else {
                    for (int i = 0; i + 2 <= token.length(); i++) {
                        String bigram = token.substring(i, i + 2);
                        if (!STOP_BIGRAMS.contains(bigram)) {
                            tokens.add(bigram);
                        }
                    }
                }
            } else if (token.length() >= 2) {
                tokens.add(token);
            }
        }
        return new ArrayList<>(tokens);
    }

    /** 内部打分载体 */
    private record Hit(KnowledgeChunk chunk, String docName, double score) {}
}
