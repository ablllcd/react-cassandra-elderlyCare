package com.example.iothealth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * MQTT 配置，对应 application.yml 里的 app.mqtt。
 */
@ConfigurationProperties(prefix = "app.mqtt")
public record MqttProperties(
        String url,
        String clientId,
        String subscribeTopic,
        String reportTopicTemplate,
        int qos,
        int retrySeconds) {

    /** 拼出某个用户的上报主题，例如 iot/health/u1001/report。 */
    public String topicFor(String userId) {
        return reportTopicTemplate.formatted(userId);
    }
}
