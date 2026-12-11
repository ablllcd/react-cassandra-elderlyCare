package com.example.iothealth.web;

import com.example.iothealth.domain.HealthReport;
import com.example.iothealth.domain.HealthReportValidator;
import com.example.iothealth.domain.HealthSample;
import com.example.iothealth.mqtt.MqttPublisher;
import com.example.iothealth.repo.HealthReportRepository;
import com.example.iothealth.service.HealthQueryService;
import com.example.iothealth.web.dto.ReportRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 只提供两个功能：上报、查询。
 *
 * <ul>
 *   <li>POST /api/v1/health/reports —— 上报（走 MQTT，异步落库）</li>
 *   <li>GET  /api/v1/health/reports/{userId} —— 查询（Redis 缓存 + Cassandra 历史）</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    private final MqttPublisher publisher;
    private final HealthQueryService queryService;

    public HealthController(MqttPublisher publisher, HealthQueryService queryService) {
        this.publisher = publisher;
        this.queryService = queryService;
    }

    /**
     * 上报一条读数。这里不直接写库，而是发到 MQTT，
     * 由订阅者统一入库 —— 保证 HTTP 与真实设备走同一条路径。
     *
     * @return 202 Accepted：消息已投递到 broker，落库是异步的
     */
    @PostMapping("/reports")
    public ResponseEntity<Map<String, Object>> report(@RequestBody ReportRequest request) {
        HealthReport report = request.toReport();
        HealthReportValidator.validate(request.userId(), report);

        String topic = publisher.publish(request.userId(), report);
        return ResponseEntity.accepted().body(Map.of(
                "status", "accepted",
                "userId", request.userId(),
                "topic", topic));
    }

    /**
     * 查询某用户的读数。
     *
     * @param from  起始时间（epoch 毫秒，含），可省略
     * @param to    结束时间（epoch 毫秒，含），可省略
     * @param limit 最多返回条数，默认 20；limit=1 且不带时间范围时走 Redis 缓存
     */
    @GetMapping("/reports/{userId}")
    public List<HealthSample> list(@PathVariable String userId,
                                   @RequestParam(required = false) Long from,
                                   @RequestParam(required = false) Long to,
                                   @RequestParam(defaultValue = "20") int limit) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("userId 不能为空");
        }
        if (limit < 1) {
            throw new IllegalArgumentException("limit 必须 >= 1");
        }
        int capped = Math.min(limit, HealthReportRepository.MAX_FETCH);
        return queryService.query(userId, from, to, capped);
    }
}
