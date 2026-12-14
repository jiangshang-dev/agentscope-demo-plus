package com.heima.service;

import com.heima.common.exception.ServiceException;
import com.heima.config.KnowledgeProperties;
import com.heima.document.KnowledgeChunk;
import io.milvus.client.MilvusServiceClient;
import io.milvus.common.clientenum.ConsistencyLevelEnum;
import io.milvus.grpc.DataType;
import io.milvus.grpc.DeleteRequest;
import io.milvus.grpc.DescribeCollectionResponse;
import io.milvus.grpc.ErrorCode;
import io.milvus.grpc.FieldSchema;
import io.milvus.grpc.KeyValuePair;
import io.milvus.grpc.MsgBase;
import io.milvus.grpc.MsgType;
import io.milvus.grpc.MutationResult;
import io.milvus.grpc.SearchRequest;
import io.milvus.grpc.SearchResults;
import io.milvus.grpc.UpsertRequest;
import io.milvus.param.ConnectParam;
import io.milvus.param.IndexType;
import io.milvus.param.MetricType;
import io.milvus.param.ParamUtils;
import io.milvus.param.R;
import io.milvus.param.collection.CreateCollectionParam;
import io.milvus.param.collection.CreateDatabaseParam;
import io.milvus.param.collection.DescribeCollectionParam;
import io.milvus.param.collection.FieldType;
import io.milvus.param.collection.FlushParam;
import io.milvus.param.collection.HasCollectionParam;
import io.milvus.param.collection.LoadCollectionParam;
import io.milvus.param.dml.InsertParam;
import io.milvus.param.dml.SearchParam;
import io.milvus.param.dml.UpsertParam;
import io.milvus.param.index.CreateIndexParam;
import io.milvus.response.DescCollResponseWrapper;
import io.milvus.response.SearchResultsWrapper;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Milvus 知识库向量仓库：每个分块一行，保存正文、向量与关联 ID。
 * <p>MySQL 仍是分块正文与索引状态的主存储；Milvus 中的 content 便于在 Attu 里直接查看分块内容。</p>
 */
@Slf4j
@Component
public class MilvusVectorStore {

    private static final String ID_FIELD = "id";
    private static final String KB_ID_FIELD = "kb_id";
    private static final String DOC_ID_FIELD = "doc_id";
    private static final String CONTENT_FIELD = "content";
    private static final String EMBEDDING_FIELD = "embedding";
    private static final int CONTENT_MAX_LENGTH = 65535;
    private static final String INDEX_PARAMS = "{\"M\":16,\"efConstruction\":200}";
    private static final String SEARCH_PARAMS = "{\"ef\":64}";

    private final String host;
    private final int port;
    private final String database;
    private final String collectionName;
    private final int configuredDimension;

    private volatile DbClient client;
    private volatile boolean ready;
    private int dimension;

    public MilvusVectorStore(KnowledgeProperties properties) {
        KnowledgeProperties.Milvus config = properties.getMilvus();
        this.host = config.getHost();
        this.port = config.getPort();
        this.database = config.getDatabase();
        this.collectionName = config.getCollection();
        this.configuredDimension = config.getDimension();
    }

    /** 批量写入分块正文与向量（按分块 ID 覆盖写）。 */
    public void upsert(List<KnowledgeChunk> chunks, List<float[]> vectors) {
        if (chunks == null || chunks.isEmpty()) {
            return;
        }
        if (vectors == null || chunks.size() != vectors.size()) {
            throw new ServiceException("Milvus 写入失败：分块与向量数量不一致");
        }
        int vectorDimension = validateVectors(vectors);
        ensureCollection(vectorDimension);

        List<String> ids = new ArrayList<>(chunks.size());
        List<Long> kbIds = new ArrayList<>(chunks.size());
        List<Long> docIds = new ArrayList<>(chunks.size());
        List<String> contents = new ArrayList<>(chunks.size());
        List<List<Float>> floatVectors = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            KnowledgeChunk chunk = chunks.get(i);
            if (chunk.getId() == null || chunk.getKbId() == null || chunk.getDocId() == null) {
                throw new ServiceException("Milvus 写入失败：分块关联 ID 不完整");
            }
            ids.add(String.valueOf(chunk.getId()));
            kbIds.add(chunk.getKbId());
            docIds.add(chunk.getDocId());
            contents.add(clipContent(chunk.getContent()));
            floatVectors.add(toFloatList(vectors.get(i)));
        }

        List<InsertParam.Field> fields = List.of(
                new InsertParam.Field(ID_FIELD, ids),
                new InsertParam.Field(KB_ID_FIELD, kbIds),
                new InsertParam.Field(DOC_ID_FIELD, docIds),
                new InsertParam.Field(CONTENT_FIELD, contents),
                new InsertParam.Field(EMBEDDING_FIELD, floatVectors)
        );
        R<DescribeCollectionResponse> schema = client().describeCollection(DescribeCollectionParam.newBuilder()
                .withDatabaseName(database)
                .withCollectionName(collectionName)
                .build());
        check(schema, "读取 Milvus 集合结构");
        MutationResult result = client().upsertInDatabase(database, collectionName, fields, schema.getData());
        if (result.getStatus().getErrorCode() != ErrorCode.Success) {
            throw new ServiceException("写入 Milvus 向量失败：" + result.getStatus().getReason());
        }
        flush();
    }

    /** 在指定知识库内检索，返回 MySQL 分块 ID 与 COSINE 相似度。 */
    public List<VectorHit> search(Long kbId, float[] queryVector, int topK) {
        if (kbId == null || queryVector == null || queryVector.length == 0 || topK <= 0) {
            return List.of();
        }
        if (!collectionExists()) {
            return List.of();
        }
        ensureCollection(queryVector.length);

        SearchParam param = SearchParam.newBuilder()
                .withCollectionName(collectionName)
                .withConsistencyLevel(ConsistencyLevelEnum.STRONG)
                .withMetricType(MetricType.COSINE)
                .withVectorFieldName(EMBEDDING_FIELD)
                .withVectors(Collections.singletonList(toFloatList(queryVector)))
                .withTopK(topK)
                .withExpr(KB_ID_FIELD + " == " + kbId)
                .withParams(SEARCH_PARAMS)
                .withOutFields(List.of(ID_FIELD))
                .build();
        SearchResults data = client().searchInDatabase(database, param);
        if (data.getStatus().getErrorCode() != ErrorCode.Success) {
            throw new ServiceException("检索 Milvus 向量失败：" + data.getStatus().getReason());
        }
        if (data.getResults().getScoresCount() == 0) {
            return List.of();
        }

        List<SearchResultsWrapper.IDScore> scores =
                new SearchResultsWrapper(data.getResults()).getIDScore(0);
        List<VectorHit> hits = new ArrayList<>(scores.size());
        for (SearchResultsWrapper.IDScore score : scores) {
            hits.add(new VectorHit(Long.valueOf(score.getStrID()), score.getScore()));
        }
        return hits;
    }

    public void deleteByDocId(Long docId) {
        if (docId != null && collectionExists()) {
            delete(DOC_ID_FIELD + " == " + docId, "删除文档 Milvus 向量");
        }
    }

    public void deleteByKbId(Long kbId) {
        if (kbId != null && collectionExists()) {
            delete(KB_ID_FIELD + " == " + kbId, "删除知识库 Milvus 向量");
        }
    }

    private void delete(String expression, String action) {
        MutationResult result = client().deleteInDatabase(database, collectionName, expression);
        if (result.getStatus().getErrorCode() != ErrorCode.Success) {
            throw new ServiceException(action + "失败：" + result.getStatus().getReason());
        }
        flush();
    }

    private int validateVectors(List<float[]> vectors) {
        int vectorDimension = vectors.get(0) == null ? 0 : vectors.get(0).length;
        if (vectorDimension <= 0) {
            throw new ServiceException("Milvus 写入失败：向量维度为空");
        }
        for (float[] vector : vectors) {
            if (vector == null || vector.length != vectorDimension) {
                throw new ServiceException("Milvus 写入失败：向量维度不一致");
            }
            for (float value : vector) {
                if (!Float.isFinite(value)) {
                    throw new ServiceException("Milvus 写入失败：向量包含非有限数值");
                }
            }
        }
        return vectorDimension;
    }

    private void ensureCollection(int actualDimension) {
        if (ready) {
            assertDimension(actualDimension);
            return;
        }
        synchronized (this) {
            if (ready) {
                assertDimension(actualDimension);
                return;
            }
            if (configuredDimension > 0 && configuredDimension != actualDimension) {
                throw new ServiceException("agentscope.knowledge.milvus.dimension=" + configuredDimension
                        + " 与向量实际维度 " + actualDimension + " 不一致");
            }
            if (collectionExists()) {
                dimension = describedDimension();
                assertDimension(actualDimension);
            } else {
                dimension = actualDimension;
                createCollection(actualDimension);
                createIndex();
                log.info("Milvus 集合已创建 database={} collection={} dimension={}",
                        database, collectionName, actualDimension);
            }
            loadCollection();
            ready = true;
        }
    }

    private void assertDimension(int actualDimension) {
        if (dimension > 0 && dimension != actualDimension) {
            throw new ServiceException("向量维度 " + actualDimension + " 与 Milvus 集合维度 " + dimension + " 不一致");
        }
    }

    private boolean collectionExists() {
        R<Boolean> response = client().hasCollection(HasCollectionParam.newBuilder()
                .withDatabaseName(database)
                .withCollectionName(collectionName)
                .build());
        check(response, "检查 Milvus 集合");
        return Boolean.TRUE.equals(response.getData());
    }

    private int describedDimension() {
        R<DescribeCollectionResponse> response = client().describeCollection(DescribeCollectionParam.newBuilder()
                .withDatabaseName(database)
                .withCollectionName(collectionName)
                .build());
        check(response, "读取 Milvus 集合");
        for (FieldSchema field : response.getData().getSchema().getFieldsList()) {
            if (!EMBEDDING_FIELD.equals(field.getName())) {
                continue;
            }
            for (KeyValuePair pair : field.getTypeParamsList()) {
                if ("dim".equals(pair.getKey())) {
                    return Integer.parseInt(pair.getValue());
                }
            }
        }
        throw new ServiceException("Milvus 集合 " + collectionName + " 缺少 embedding 字段");
    }

    private void createCollection(int vectorDimension) {
        FieldType idField = FieldType.newBuilder()
                .withName(ID_FIELD)
                .withDataType(DataType.VarChar)
                .withMaxLength(32)
                .withPrimaryKey(true)
                .withAutoID(false)
                .build();
        FieldType kbIdField = FieldType.newBuilder()
                .withName(KB_ID_FIELD)
                .withDataType(DataType.Int64)
                .build();
        FieldType docIdField = FieldType.newBuilder()
                .withName(DOC_ID_FIELD)
                .withDataType(DataType.Int64)
                .build();
        FieldType contentField = FieldType.newBuilder()
                .withName(CONTENT_FIELD)
                .withDataType(DataType.VarChar)
                .withMaxLength(CONTENT_MAX_LENGTH)
                .build();
        FieldType embeddingField = FieldType.newBuilder()
                .withName(EMBEDDING_FIELD)
                .withDataType(DataType.FloatVector)
                .withDimension(vectorDimension)
                .build();

        R<?> response = client().createCollection(CreateCollectionParam.newBuilder()
                .withDatabaseName(database)
                .withCollectionName(collectionName)
                .withDescription("AgentScope knowledge chunk vectors")
                .addFieldType(idField)
                .addFieldType(kbIdField)
                .addFieldType(docIdField)
                .addFieldType(contentField)
                .addFieldType(embeddingField)
                .build());
        check(response, "创建 Milvus 集合");
    }

    private void createIndex() {
        R<?> response = client().createIndex(CreateIndexParam.newBuilder()
                .withDatabaseName(database)
                .withCollectionName(collectionName)
                .withFieldName(EMBEDDING_FIELD)
                .withIndexType(IndexType.HNSW)
                .withMetricType(MetricType.COSINE)
                .withExtraParam(INDEX_PARAMS)
                .withSyncMode(Boolean.TRUE)
                .build());
        check(response, "创建 Milvus 索引");
    }

    private void loadCollection() {
        R<?> response = client().loadCollection(LoadCollectionParam.newBuilder()
                .withDatabaseName(database)
                .withCollectionName(collectionName)
                .withSyncLoad(Boolean.TRUE)
                .build());
        if (!alreadyExists(response)) {
            check(response, "加载 Milvus 集合");
        }
    }

    private void flush() {
        R<?> response = client().flush(FlushParam.newBuilder()
                .withDatabaseName(database)
                .withCollectionNames(Collections.singletonList(collectionName))
                .withSyncFlush(Boolean.TRUE)
                .build());
        check(response, "刷新 Milvus 向量");
    }

    /**
     * 懒连接：首次使用时才建立连接，并保证目标数据库存在。
     * <p>Milvus 不可用不影响应用启动，写入/检索调用方各自降级。</p>
     */
    private DbClient client() {
        DbClient current = client;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (client == null) {
                ensureDatabase();
                client = new DbClient(connect(database));
            }
            return client;
        }
    }

    /** 用默认数据库连接检查目标库，不存在则创建。 */
    private void ensureDatabase() {
        if (database == null || database.isBlank() || "default".equals(database)) {
            return;
        }
        MilvusServiceClient bootstrap = new MilvusServiceClient(connect(null));
        try {
            R<?> databases = bootstrap.listDatabases();
            check(databases, "读取 Milvus 数据库列表");
            boolean exists = bootstrap.listDatabases().getData().getDbNamesList().stream()
                    .anyMatch(name -> database.equalsIgnoreCase(name));
            if (exists) {
                return;
            }
            R<?> created = bootstrap.createDatabase(CreateDatabaseParam.newBuilder()
                    .withDatabaseName(database)
                    .build());
            if (alreadyExists(created)) {
                return;
            }
            check(created, "创建 Milvus 数据库");
            log.info("Milvus 数据库已创建 database={}", database);
        } finally {
            bootstrap.close();
        }
    }

    private ConnectParam connect(String databaseName) {
        ConnectParam.Builder builder = ConnectParam.newBuilder()
                .withHost(host)
                .withPort(port);
        if (databaseName != null && !databaseName.isBlank()) {
            builder.withDatabaseName(databaseName);
        }
        return builder.build();
    }

    private static String clipContent(String content) {
        if (content == null) {
            return "";
        }
        return content.length() <= CONTENT_MAX_LENGTH ? content : content.substring(0, CONTENT_MAX_LENGTH);
    }

    private static List<Float> toFloatList(float[] values) {
        List<Float> result = new ArrayList<>(values.length);
        for (float value : values) {
            result.add(value);
        }
        return result;
    }

    private static boolean alreadyExists(R<?> response) {
        if (response == null || response.getStatus() == R.Status.Success.getCode()) {
            return false;
        }
        String message = response.getMessage() == null ? "" : response.getMessage().toLowerCase();
        return message.contains("already");
    }

    private static void check(R<?> response, String action) {
        if (response == null) {
            throw new ServiceException(action + "失败：Milvus 无响应");
        }
        if (response.getStatus() != R.Status.Success.getCode()) {
            throw new ServiceException(action + "失败：" + response.getMessage());
        }
    }

    @PreDestroy
    public void close() {
        DbClient current = client;
        if (current != null) {
            current.close();
        }
    }

    /**
     * milvus-sdk-java 2.3.1 的 SearchParam / DeleteParam 未暴露 databaseName，检索与删除会固定打到 default 库。
     * <p>这里复用 SDK 的 blockingStub，在请求里显式带上 db_name，保证读写落在同一个数据库。</p>
     */
    private static final class DbClient extends MilvusServiceClient {

        private DbClient(ConnectParam connectParam) {
            super(connectParam);
        }

        private SearchResults searchInDatabase(String databaseName, SearchParam param) {
            SearchRequest request = ParamUtils.convertSearchParam(param).toBuilder()
                    .setDbName(databaseName == null ? "" : databaseName)
                    .build();
            return blockingStub().search(request);
        }

        private MutationResult deleteInDatabase(String databaseName, String collection, String expression) {
            DeleteRequest request = DeleteRequest.newBuilder()
                    .setBase(MsgBase.newBuilder().setMsgType(MsgType.Delete).build())
                    .setDbName(databaseName == null ? "" : databaseName)
                    .setCollectionName(collection)
                    .setExpr(expression)
                    .build();
            return blockingStub().delete(request);
        }

        /**
         * SDK 的 UpsertParam 在带 databaseName 时会把值写到空的 insertBuilder 上导致 NPE，
         * 这里先按无库名构造，再补 db_name 发送。
         */
        private MutationResult upsertInDatabase(String databaseName, String collection,
                                                List<InsertParam.Field> fields, DescribeCollectionResponse schema) {
            UpsertParam param = UpsertParam.newBuilder()
                    .withCollectionName(collection)
                    .withFields(fields)
                    .build();
            ParamUtils.InsertBuilderWrapper wrapper =
                    new ParamUtils.InsertBuilderWrapper(param, new DescCollResponseWrapper(schema));
            UpsertRequest request = wrapper.buildUpsertRequest().toBuilder()
                    .setDbName(databaseName == null ? "" : databaseName)
                    .build();
            return blockingStub().upsert(request);
        }
    }

    public record VectorHit(Long chunkId, double score) {
    }
}
