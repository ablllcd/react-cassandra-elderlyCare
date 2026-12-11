package com.example.iothealth.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HealthReportValidatorTest {

    private static HealthReport normal() {
        return new HealthReport("band-01", 1733900000000L, 72, 120, 80, 36.6);
    }

    @Test
    void acceptsNormalReport() {
        assertDoesNotThrow(() -> HealthReportValidator.validate("u1001", normal()));
    }

    @Test
    void allowsNullableMetrics() {
        HealthReport onlyHeartRate = new HealthReport("band-01", null, 72, null, null, null);
        assertDoesNotThrow(() -> HealthReportValidator.validate("u1001", onlyHeartRate));
    }

    @Test
    void rejectsMissingUserId() {
        assertThrows(IllegalArgumentException.class,
                () -> HealthReportValidator.validate(" ", normal()));
    }

    @Test
    void rejectsMissingDeviceId() {
        HealthReport report = new HealthReport(null, 1733900000000L, 72, 120, 80, 36.6);
        assertThrows(IllegalArgumentException.class,
                () -> HealthReportValidator.validate("u1001", report));
    }

    @Test
    void rejectsOutOfRangeHeartRate() {
        HealthReport report = new HealthReport("band-01", 1733900000000L, 400, 120, 80, 36.6);
        assertThrows(IllegalArgumentException.class,
                () -> HealthReportValidator.validate("u1001", report));
    }

    @Test
    void rejectsSystolicNotGreaterThanDiastolic() {
        HealthReport report = new HealthReport("band-01", 1733900000000L, 72, 80, 120, 36.6);
        assertThrows(IllegalArgumentException.class,
                () -> HealthReportValidator.validate("u1001", report));
    }

    @Test
    void rejectsOutOfRangeTemperature() {
        HealthReport report = new HealthReport("band-01", 1733900000000L, 72, 120, 80, 99.9);
        assertThrows(IllegalArgumentException.class,
                () -> HealthReportValidator.validate("u1001", report));
    }
}
