package com.example.iothealth.config;

import com.datastax.oss.driver.api.core.CqlSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.InetSocketAddress;
import java.time.Duration;

/**
 * 直接使用 DataStax driver 的 CqlSession（不引入 Spring Data Cassandra）。
 * <p>
 * 这里带重试：docker compose 里 Cassandra 需要 60~90 秒才真正可用，
 * 应用先启动也不会直接失败，而是等到超时为止。
 */
@Configuration
public class CassandraConfig {

    private static final Logger log = LoggerFactory.getLogger(CassandraConfig.class);

    @Bean(destroyMethod = "close")
    public CqlSession cqlSession(CassandraProperties props) throws InterruptedException {
        InetSocketAddress contactPoint = new InetSocketAddress(props.contactPoints(), props.port());
        long deadline = System.nanoTime() + Duration.ofSeconds(props.connectTimeoutSeconds()).toNanos();
        RuntimeException lastFailure = null;

        while (System.nanoTime() < deadline) {
            try {
                CqlSession session = CqlSession.builder()
                        .addContactPoint(contactPoint)
                        .withLocalDatacenter(props.localDatacenter())
                        .build();
                if (props.initSchema()) {
                    CassandraSchema.init(session, props.keyspace());
                }
                log.info("Cassandra 已连接：{}:{}，keyspace={}", props.contactPoints(), props.port(), props.keyspace());
                return session;
            } catch (RuntimeException e) {
                lastFailure = e;
                log.warn("Cassandra 暂不可用（{}:{}），2 秒后重试……", props.contactPoints(), props.port());
                Thread.sleep(2000L);
            }
        }

        throw new IllegalStateException(
                "无法连接 Cassandra " + props.contactPoints() + ":" + props.port()
                        + "，请先在 WSL 里执行 `docker compose up -d` 并等健康检查通过", lastFailure);
    }
}
