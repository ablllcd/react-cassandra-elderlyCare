package com.example.iothealth.mqtt;

import com.example.iothealth.common.JsonCodec;
import com.example.iothealth.config.MqttProperties;
import com.example.iothealth.domain.HealthReport;
import org.eclipse.paho.client.mqttv3.MqttAsyncClient;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.springframework.stereotype.Component;

/**
 * 发布上报消息。<b>HTTP 接口和模拟设备都走这里</b>，
 * 这样接口层与设备用的是同一条链路，不会出现"接口能存、设备存不进"的分叉。
 */
@Component
public class MqttPublisher {

    private final MqttAsyncClient client;
    private final MqttProperties props;
    private final JsonCodec json;

    public MqttPublisher(MqttAsyncClient client, MqttProperties props, JsonCodec json) {
        this.client = client;
        this.props = props;
        this.json = json;
    }

    public String publish(String userId, HealthReport report) {
        String topic = props.topicFor(userId);
        try {
            client.publish(topic, json.write(report).getBytes(), props.qos(), false)
                    .waitForCompletion(3000);
            return topic;
        } catch (MqttException e) {
            throw new IllegalStateException("MQTT 发布失败（broker 是否已启动？）：" + e.getMessage(), e);
        }
    }
}
