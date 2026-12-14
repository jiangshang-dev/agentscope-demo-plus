package com.heima.service;

import com.heima.llm.OpenAiCompatibleClient;
import com.heima.config.LlmModelConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 向量化服务：把文本转成向量。
 * <p>优先使用知识库指定的 Embedding 模型，其次使用全局默认 Embedding 模型；
 * 两者都没有时返回空集合，调用方自动退化为关键词检索。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmbeddingService {

    /**
     * 单次请求最多提交的文本条数
     */
    private static final int BATCH_SIZE = 10;

    private final LlmModelConfigService modelConfigService;
    private final OpenAiCompatibleClient client;

    /**
     * 解析要使用的向量模型
     */
    public Optional<LlmModelConfig> resolveModel(Long kbEmbeddingModelId) {
        if (kbEmbeddingModelId != null) {
            Optional<LlmModelConfig> specified = modelConfigService.findEnabled(kbEmbeddingModelId);
            if (specified.isPresent() && "embedding".equals(specified.get().getType())) {
                return specified;
            }
        }
        return modelConfigService.findDefault("embedding");
    }

    /**
     * 批量向量化。
     *
     * @return 与入参顺序一致的向量；模型不可用或调用失败时返回空列表
     */
    public List<float[]> embedAll(Long kbEmbeddingModelId, List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        Optional<LlmModelConfig> model = resolveModel(kbEmbeddingModelId);
        if (model.isEmpty()) {
            return List.of();
        }
        try {
            List<float[]> vectors = new ArrayList<>(texts.size());
            for (int i = 0; i < texts.size(); i += BATCH_SIZE) {
                List<String> batch = texts.subList(i, Math.min(i + BATCH_SIZE, texts.size()));
                vectors.addAll(client.embed(model.get(), batch));
            }
            return vectors;
        } catch (Exception e) {
            log.warn("文本向量化失败，将退化为关键词检索：{}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 向量化单条查询语句
     */
    public Optional<float[]> embedQuery(Long kbEmbeddingModelId, String query) {
        List<float[]> vectors = embedAll(kbEmbeddingModelId, List.of(query));
        return vectors.isEmpty() ? Optional.empty() : Optional.of(vectors.get(0));
    }
}
