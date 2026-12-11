package com.example.iothealth.web.dto;

import com.example.iothealth.domain.HealthReport;

/**
 * 上报接口的请求体：设备读数字段 + userId。
 * userId 也可以视为"数据归属的用户"，设备本身不直接持有。
 */
public record ReportRequest(
        String userId,
        String deviceId,
        Long ts,
        Integer heartRate,
        Integer systolic,
        Integer diastolic,
        Double temperature) {

    public HealthReport toReport() {
        return new HealthReport(deviceId, ts, heartRate, systolic, diastolic, temperature);
    }
}
