package com.example.iothealth.service;

import com.example.iothealth.common.JsonCodec;
import com.example.iothealth.config.CacheProperties;
import com.example.iothealth.domain.HealthReport;
import com.example.iothealth.domain.HealthReportValidator;
import com.example.iothealth.domain.HealthSample;
import com.example.iothealth.repo.HealthReportRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * 写入链路：校验 -> Redis 去重 -> Cassandra 落库 -> Redis 更新"最新值"。
 * <p>
 * Redis 在这里是<b>加速器</b>而不是真相源，所以 Redis 故障时降级放行，
 * 不能因为缓存挂了就丢掉设备上报。
 */
@Service
public class HealthIngestService {

    private static final Logger log = LoggerFactory.getLogger(HealthIngestService.class);

    private static final String DEDUP_KEY_PREFIX = "iot:dedup:";
    private static final String LATEST_KEY_PREFIX = "iot:latest:";

    private final HealthReportRepository repository;
    private final StringRedisTemplate redis;
    private final CacheProperties cache;
    private final JsonCodec json;

    public HealthIngestService(HealthReportRepository repository,
                               StringRedisTemplate redis,
                               CacheProperties cache,
                               JsonCodec json) {
        this.repository = repository;
        this.redis = redis;
        this.cache = cache;
        this.json = json;
    }

    public IngestResult ingest(String userId, HealthReport raw) {
        long ts = raw.ts() == null ? System.currentTimeMillis() : raw.ts();
        HealthReport report = new HealthReport(
                raw.deviceId(), ts, raw.heartRate(), raw.systolic(), raw.diastolic(), raw.temperature());
        HealthReportValidator.validate(userId, report);

        String dedupKey = DEDUP_KEY_PREFIX + report.deviceId() + ":" + ts;
        if (isDuplicate(dedupKey)) {
            return new IngestResult(userId, ts, true);
        }

        try {
            repository.insert(userId, report, ts);
        } catch (RuntimeException e) {
            releaseDedupMarker(dedupKey);
            throw new IllegalStateException("写入 Cassandra 失败：" + e.getMessage(), e);
        }

        cacheLatest(userId, new HealthSample(
                userId, report.deviceId(), ts,
                report.heartRate(), report.systolic(), report.diastolic(), report.temperature()));

        return new IngestResult(userId, ts, false);
    }

    /**
     * SETNX + TTL：同一个 deviceId + ts 重复上报（MQTT QoS1 会重投）只处理一次。
     * Redis 不可用时返回 false（不当作重复），让数据照常落库。
     */
    private boolean isDuplicate(String dedupKey) {
        try {
            Boolean acquired = redis.opsForValue()
                    .setIfAbsent(dedupKey, "1", Duration.ofSeconds(cache.dedupTtlSeconds()));
            return !Boolean.TRUE.equals(acquired);
        } catch (RuntimeException e) {
            log.warn("Redis 去重不可用，本次按非重复处理：{}", e.getMessage());
            return false;
        }
    }

    private void releaseDedupMarker(String dedupKey) {
        try {
            redis.delete(dedupKey);
        } catch (RuntimeException e) {
            log.warn("释放去重标记失败（不影响数据）：{}", e.getMessage());
        }
    }

    private void cacheLatest(String userId, HealthSample sample) {
        try {
            redis.opsForValue().set(
                    LATEST_KEY_PREFIX + userId,
                    json.write(sample),
                    Duration.ofSeconds(cache.latestTtlSeconds()));
        } catch (RuntimeException e) {
            log.warn("写入最新值缓存失败（不影响数据）：{}", e.getMessage());
        }
    }
}
