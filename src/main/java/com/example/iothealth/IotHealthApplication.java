package com.example.iothealth;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * IoT 健康数据 demo。
 *
 * <pre>
 *  设备 --MQTT--> mosquitto --(订阅)--> 本应用 --写--> Cassandra（历史）
 *                                            \--写--> Redis（最新值 / 去重）
 *  客户端 --HTTP--> 本应用 --读--> Redis（命中则返回，未命中再查 Cassandra）
 * </pre>
 */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class IotHealthApplication {

    public static void main(String[] args) {
        SpringApplication.run(IotHealthApplication.class, args);
    }
}
