package com.heima.avatar.pack;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.heima.common.exception.ServiceException;
import org.springframework.stereotype.Component;
import redis.clients.jedis.JedisPooled;
import redis.clients.jedis.params.SetParams;

/**
 * 打包任务进度存 Redis，多实例部署时查询请求落到哪台都能查到。
 */
@Component
public class SequencePackTaskStore {
    private static final String KEY_PREFIX = "avatar:pack:task:";
    private static final long TTL_SECONDS = 24 * 60 * 60;

    private final JedisPooled redis;
    private final ObjectMapper json;

    public SequencePackTaskStore(JedisPooled redis, ObjectMapper json) {
        this.redis = redis;
        this.json = json;
    }

    public void save(SequencePackTask task) {
        String value;
        try {
            // tenantId 不返回前端，但要存下来做归属校验
            value = json.writeValueAsString(new Stored(task.tenantId(), task));
        } catch (JsonProcessingException e) {
            throw new ServiceException("保存打包进度失败", e);
        }
        redis.set(KEY_PREFIX + task.taskId(), value, SetParams.setParams().ex(TTL_SECONDS));
    }

    /** 不存在或已过期时返回 null。 */
    public SequencePackTask get(String taskId) {
        if (taskId == null || !taskId.matches("[0-9a-f]{32}")) {
            return null;
        }
        String value = redis.get(KEY_PREFIX + taskId);
        if (value == null) {
            return null;
        }
        try {
            Stored stored = json.readValue(value, Stored.class);
            SequencePackTask task = stored.task();
            return new SequencePackTask(task.taskId(), stored.tenantId(), task.status(), task.stage(), task.percent(),
                    task.message(), task.result(), task.createTime(), task.updateTime());
        } catch (JsonProcessingException e) {
            throw new ServiceException("读取打包进度失败", e);
        }
    }

    record Stored(Long tenantId, SequencePackTask task) {
    }
}
