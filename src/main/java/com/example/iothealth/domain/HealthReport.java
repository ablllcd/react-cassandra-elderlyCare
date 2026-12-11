package com.example.iothealth.domain;

/**
 * 设备上报的一条健康读数，也是 MQTT 消息体。
 *
 * @param deviceId    设备编号，例如 band-01
 * @param ts          采集时间（epoch 毫秒），为空则由服务端补当前时间
 * @param heartRate   心率（次/分）
 * @param systolic    收缩压（高压）
 * @param diastolic   舒张压（低压）
 * @param temperature 体温（摄氏度）
 */
public record HealthReport(
        String deviceId,
        Long ts,
        Integer heartRate,
        Integer systolic,
        Integer diastolic,
        Double temperature) {
}
