package com.example.iothealth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Redis 缓存时间配置，对应 application.yml 里的 app.cache。
 */
@ConfigurationProperties(prefix = "app.cache")
public record CacheProperties(
        long latestTtlSeconds,
        long dedupTtlSeconds) {
}
