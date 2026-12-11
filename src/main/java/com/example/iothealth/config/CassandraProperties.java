package com.example.iothealth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cassandra 连接配置，对应 application.yml 里的 app.cassandra。
 */
@ConfigurationProperties(prefix = "app.cassandra")
public record CassandraProperties(
        String contactPoints,
        int port,
        String localDatacenter,
        String keyspace,
        boolean initSchema,
        int connectTimeoutSeconds) {
}
