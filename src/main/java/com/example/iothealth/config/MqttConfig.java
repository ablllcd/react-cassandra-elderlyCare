package com.example.iothealth.config;

import org.eclipse.paho.client.mqttv3.MqttAsyncClient;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MQTT 客户端（异步版）。
 * <p>
 * 这里只创建客户端、不连接，连接和重连由 {@code MqttHealthListener} 负责，
 * 这样 broker 没起来时应用仍能正常启动。
 */
@Configuration
public class MqttConfig {

    @Bean(destroyMethod = "close")
    public MqttAsyncClient mqttAsyncClient(MqttProperties props) throws MqttException {
        return new MqttAsyncClient(props.url(), props.clientId(), new MemoryPersistence());
    }
}
