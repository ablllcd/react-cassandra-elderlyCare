package com.example.iothealth.web;

import com.datastax.oss.driver.api.core.CqlSession;
import com.example.iothealth.domain.HealthSample;
import com.example.iothealth.mqtt.MqttPublisher;
import com.example.iothealth.repo.HealthReportRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * 不依赖任何中间件的接口测试：把 CqlSession / Repository / MQTT 发布器换成 mock，
 * 验证 API 契约（状态码、JSON 结构、参数校验）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HealthApiTest {

    @MockBean
    private CqlSession cqlSession;

    @MockBean
    private HealthReportRepository repository;

    @MockBean
    private MqttPublisher publisher;

    @Autowired
    private TestRestTemplate rest;

    @BeforeEach
    void stubPublisher() {
        when(publisher.publish(anyString(), any())).thenAnswer(inv ->
                "iot/health/" + inv.getArgument(0) + "/report");
    }

    @Test
    void reportReturns202() {
        Map<String, Object> body = Map.of(
                "userId", "u1001",
                "deviceId", "band-01",
                "ts", 1733900000000L,
                "heartRate", 72,
                "systolic", 120,
                "diastolic", 80,
                "temperature", 36.6);

        ResponseEntity<Map> response = rest.postForEntity("/api/v1/health/reports", body, Map.class);

        assertEquals(HttpStatus.ACCEPTED, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("accepted", response.getBody().get("status"));
        assertEquals("iot/health/u1001/report", response.getBody().get("topic"));
    }

    @Test
    void reportRejectsInvalidMetrics() {
        Map<String, Object> body = Map.of(
                "userId", "u1001",
                "deviceId", "band-01",
                "heartRate", 999,
                "systolic", 120,
                "diastolic", 80);

        ResponseEntity<Map> response = rest.postForEntity("/api/v1/health/reports", body, Map.class);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("BAD_REQUEST", response.getBody().get("error"));
    }

    @Test
    void queryReturnsSamplesFromRepository() {
        when(repository.find(eq("u1001"), any(), any(), anyInt()))
                .thenReturn(List.of(new HealthSample("u1001", "band-01", 1733900000000L, 72, 120, 80, 36.6)));

        ResponseEntity<HealthSample[]> response =
                rest.getForEntity("/api/v1/health/reports/u1001", HealthSample[].class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(1, response.getBody().length);
        assertEquals("band-01", response.getBody()[0].deviceId());
    }

    @Test
    void queryRejectsNonPositiveLimit() {
        ResponseEntity<Map> response =
                rest.getForEntity("/api/v1/health/reports/u1001?limit=0", Map.class);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }
}
