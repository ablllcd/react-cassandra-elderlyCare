package com.example.iothealth.domain;

/**
 * 上报数据的基本校验。IoT 设备不可信，脏数据最好在入口就挡掉，
 * 而不是等写进 Cassandra 之后才发现。
 */
public final class HealthReportValidator {

    private HealthReportValidator() {
    }

    public static void validate(String userId, HealthReport report) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("userId 不能为空");
        }
        if (report == null) {
            throw new IllegalArgumentException("上报内容不能为空");
        }
        if (report.deviceId() == null || report.deviceId().isBlank()) {
            throw new IllegalArgumentException("deviceId 不能为空");
        }
        if (report.ts() != null && report.ts() <= 0) {
            throw new IllegalArgumentException("ts 必须是正的 epoch 毫秒");
        }
        if (report.heartRate() != null && (report.heartRate() < 20 || report.heartRate() > 250)) {
            throw new IllegalArgumentException("heartRate 超出合理范围 [20, 250]：" + report.heartRate());
        }
        if (report.systolic() != null && (report.systolic() < 40 || report.systolic() > 300)) {
            throw new IllegalArgumentException("systolic 超出合理范围 [40, 300]：" + report.systolic());
        }
        if (report.diastolic() != null && (report.diastolic() < 20 || report.diastolic() > 200)) {
            throw new IllegalArgumentException("diastolic 超出合理范围 [20, 200]：" + report.diastolic());
        }
        if (report.systolic() != null && report.diastolic() != null
                && report.systolic() <= report.diastolic()) {
            throw new IllegalArgumentException("systolic 必须大于 diastolic："
                    + report.systolic() + " <= " + report.diastolic());
        }
        if (report.temperature() != null && (report.temperature() < 30 || report.temperature() > 45)) {
            throw new IllegalArgumentException("temperature 超出合理范围 [30, 45]：" + report.temperature());
        }
    }
}
