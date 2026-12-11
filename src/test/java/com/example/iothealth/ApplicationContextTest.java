package com.example.iothealth;

import com.datastax.oss.driver.api.core.CqlSession;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;

/**
 * 只验证 Spring 容器能装配起来（不依赖真实的 Cassandra / Redis / MQTT）。
 * 真正的端到端行为需要 docker compose 起来后用 curl 验证，见 README。
 */
@SpringBootTest
class ApplicationContextTest {

    /** 用 mock 顶替真实 CqlSession，避免测试环境去连 Cassandra。 */
    @MockBean
    private CqlSession cqlSession;

    @Test
    void contextLoads() {
        // 能走到这里就说明 bean 装配、配置绑定都没问题
    }
}
