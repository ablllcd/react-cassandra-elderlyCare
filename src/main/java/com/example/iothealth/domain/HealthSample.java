package com.example.iothealth.domain;

/**
 * 落库 / 返回给调用方的一条读数（比 {@link HealthReport} 多了 userId）。
 */
public record HealthSample(
        String userId,
        String deviceId,
        long ts,
        Integer heartRate,
        Integer systolic,
        Integer diastolic,
        Double temperature) {
}
