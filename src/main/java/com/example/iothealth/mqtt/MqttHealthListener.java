package com.example.iothealth.mqtt;

import com.example.iothealth.common.JsonCodec;
import com.example.iothealth.config.MqttProperties;
import com.example.iothealth.domain.HealthReport;
import com.example.iothealth.service.HealthIngestService;
import com.example.iothealth.service.IngestResult;
import jakarta.annotation.PostConstruct;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttAsyncClient;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 订阅 {@code iot/health/+/report}，把消息体交给写入链路。
 * <p>
 * 连接失败不阻塞启动：Paho 自带自动重连，另有一个后台任务兜底重试首次连接。
 */
@Component
public class MqttHealthListener implements MqttCallbackExtended {

    private static final Logger log = LoggerFactory.getLogger(MqttHealthListener.class);

    private final MqttAsyncClient client;
    private final MqttProperties props;
    private final JsonCodec json;
    private final HealthIngestService ingestService;
    private final AtomicBoolean connectWarned = new AtomicBoolean(false);

    public MqttHealthListener(MqttAsyncClient client,
                              MqttProperties props,
                              JsonCodec json,
                              HealthIngestService ingestService) {
        this.client = client;
        this.props = props;
        this.json = json;
        this.ingestService = ingestService;
    }

    @PostConstruct
    void start() {
        client.setCallback(this);
        connect();
    }

    private void connect() {
        MqttConnectOptions options = new MqttConnectOptions();
        options.setAutomaticReconnect(true);
        options.setCleanSession(true);
        options.setConnectionTimeout(5);
        options.setKeepAliveInterval(30);
        try {
            client.connect(options).waitForCompletion(5000);
            log.info("MQTT 已连接：{}", props.url());
            connectWarned.set(false);
            subscribe();
        } catch (MqttException e) {
            if (connectWarned.compareAndSet(false, true)) {
                log.warn("MQTT 连接失败（{}），将在后台每 {}s 重试。mosquitto 起来了吗？",
                        e.getMessage(), props.retrySeconds());
            }
        }
    }

    private void subscribe() throws MqttException {
        client.subscribe(props.subscribeTopic(), props.qos());
        log.info("已订阅主题：{}", props.subscribeTopic());
    }

    /** 兜底：首次连接失败时定时重试（已连上时自动重连由 Paho 负责）。 */
    @Scheduled(initialDelayString = "${app.mqtt.retry-seconds:5}000",
               fixedDelayString = "${app.mqtt.retry-seconds:5}000")
    void retryConnectIfNeeded() {
        if (!client.isConnected()) {
            connect();
        }
    }

    @Override
    public void connectComplete(boolean reconnect, String serverURI) {
        log.info("MQTT 连接就绪（reconnect={}）：{}", reconnect, serverURI);
        try {
            subscribe();
        } catch (MqttException e) {
            log.error("订阅失败：{}", e.getMessage(), e);
        }
    }

    @Override
    public void connectionLost(Throwable cause) {
        log.warn("MQTT 连接断开：{}", cause == null ? "未知原因" : cause.getMessage());
    }

    @Override
    public void messageArrived(String topic, MqttMessage message) {
        // 主题形如 iot/health/{userId}/report
        String[] parts = topic.split("/");
        if (parts.length < 4) {
            log.warn("无法从主题中取出 userId，已忽略：{}", topic);
            return;
        }
        String userId = parts[2];
        try {
            HealthReport report = json.read(message.getPayload(), HealthReport.class);
            IngestResult result = ingestService.ingest(userId, report);
            log.info("收到上报 user={} device={} ts={} duplicate={}",
                    userId, report.deviceId(), result.ts(), result.duplicate());
        } catch (RuntimeException e) {
            // 单条数据有问题不应该影响后续消息，记录后丢弃（生产环境应进死信队列）
            log.error("处理上报失败 topic={}：{}", topic, e.getMessage());
        }
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) {
        // 只订阅不发布，无需处理
    }
}
