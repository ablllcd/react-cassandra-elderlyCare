package com.example.iothealth.repo;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.cql.PreparedStatement;
import com.datastax.oss.driver.api.core.cql.ResultSet;
import com.datastax.oss.driver.api.core.cql.Row;
import com.example.iothealth.config.CassandraProperties;
import com.example.iothealth.domain.HealthReport;
import com.example.iothealth.domain.HealthSample;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

/**
 * 时序读写。
 * <p>
 * 写入用 upsert 语义：同样的 (user_id, ts) 再写一次会覆盖，天然幂等。
 */
@Repository
public class HealthReportRepository {

    /** 单次查询最多从 Cassandra 取这么多行，再按调用方 limit 截断。 */
    public static final int MAX_FETCH = 200;

    private final CqlSession session;
    private final String insertCql;
    private final String selectCql;

    private volatile PreparedStatement insertStatement;
    private volatile PreparedStatement selectStatement;

    public HealthReportRepository(CqlSession session, CassandraProperties props) {
        this.session = session;
        String table = props.keyspace() + ".health_report";
        this.insertCql = "INSERT INTO " + table
                + " (user_id, ts, device_id, heart_rate, systolic, diastolic, temperature)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?)";
        // 时间范围用 Long.MIN_VALUE / Long.MAX_VALUE 表示"不限"，一条语句覆盖所有情况
        this.selectCql = "SELECT user_id, ts, device_id, heart_rate, systolic, diastolic, temperature"
                + " FROM " + table
                + " WHERE user_id = ? AND ts >= ? AND ts <= ?"
                + " LIMIT " + MAX_FETCH;
    }

    public void insert(String userId, HealthReport report, long ts) {
        session.execute(preparedInsert().bind(
                userId,
                ts,
                report.deviceId(),
                report.heartRate(),
                report.systolic(),
                report.diastolic(),
                report.temperature()));
    }

    /**
     * @param fromTs 起始时间（含），null 表示不限
     * @param toTs   结束时间（含），null 表示不限
     * @param limit  最多返回多少条
     */
    public List<HealthSample> find(String userId, Long fromTs, Long toTs, int limit) {
        long lo = fromTs == null ? Long.MIN_VALUE : fromTs;
        long hi = toTs == null ? Long.MAX_VALUE : toTs;

        ResultSet resultSet = session.execute(preparedSelect().bind(userId, lo, hi));
        List<HealthSample> samples = new ArrayList<>(Math.min(limit, 32));
        for (Row row : resultSet) {
            samples.add(toSample(row));
            if (samples.size() >= limit) {
                break;
            }
        }
        return samples;
    }

    private PreparedStatement preparedInsert() {
        PreparedStatement ps = insertStatement;
        if (ps == null) {
            synchronized (this) {
                ps = insertStatement;
                if (ps == null) {
                    ps = session.prepare(insertCql);
                    insertStatement = ps;
                }
            }
        }
        return ps;
    }

    private PreparedStatement preparedSelect() {
        PreparedStatement ps = selectStatement;
        if (ps == null) {
            synchronized (this) {
                ps = selectStatement;
                if (ps == null) {
                    ps = session.prepare(selectCql);
                    selectStatement = ps;
                }
            }
        }
        return ps;
    }

    private static HealthSample toSample(Row row) {
        return new HealthSample(
                row.getString("user_id"),
                row.getString("device_id"),
                row.getLong("ts"),
                row.isNull("heart_rate") ? null : row.getInt("heart_rate"),
                row.isNull("systolic") ? null : row.getInt("systolic"),
                row.isNull("diastolic") ? null : row.getInt("diastolic"),
                row.isNull("temperature") ? null : row.getDouble("temperature"));
    }
}
