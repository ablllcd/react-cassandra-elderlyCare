package com.example.iothealth.service;

import com.example.iothealth.common.JsonCodec;
import com.example.iothealth.config.CacheProperties;
import com.example.iothealth.domain.HealthSample;
import com.example.iothealth.repo.HealthReportRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

/**
 * 读取链路：只有"取最新一条"这种热点查询才走 Redis，范围查询直接打 Cassandra。
 * <p>
 * 这是典型的 Cache-Aside：先读缓存，未命中读库，再回填缓存。
 * 缓存故障时自动退化为直接查库。
 */
@Service
public class HealthQueryService {

    private static final Logger log = LoggerFactory.getLogger(HealthQueryService.class);

    private static final String LATEST_KEY_PREFIX = "iot:latest:";

    private final HealthReportRepository repository;
    private final StringRedisTemplate redis;
    private final CacheProperties cache;
    private final JsonCodec json;

    public HealthQueryService(HealthReportRepository repository,
                              StringRedisTemplate redis,
                              CacheProperties cache,
                              JsonCodec json) {
        this.repository = repository;
        this.redis = redis;
        this.cache = cache;
        this.json = json;
    }

    public List<HealthSample> query(String userId, Long from, Long to, int limit) {
        boolean latestOnly = from == null && to == null && limit == 1;

        if (latestOnly) {
            HealthSample cached = readCachedLatest(userId);
            if (cached != null) {
                return List.of(cached);
            }
        }

        List<HealthSample> rows = repository.find(userId, from, to, limit);

        if (latestOnly && !rows.isEmpty()) {
            writeCachedLatest(userId, rows.get(0));
        }
        return rows;
    }

    private HealthSample readCachedLatest(String userId) {
        try {
            String jsonText = redis.opsForValue().get(LATEST_KEY_PREFIX + userId);
            return jsonText == null ? null : json.read(jsonText, HealthSample.class);
        } catch (RuntimeException e) {
            log.warn("读取最新值缓存失败，回退 Cassandra：{}", e.getMessage());
            return null;
        }
    }

    private void writeCachedLatest(String userId, HealthSample sample) {
        try {
            redis.opsForValue().set(
                    LATEST_KEY_PREFIX + userId,
                    json.write(sample),
                    Duration.ofSeconds(cache.latestTtlSeconds()));
        } catch (RuntimeException e) {
            log.warn("回填最新值缓存失败：{}", e.getMessage());
        }
    }
}
