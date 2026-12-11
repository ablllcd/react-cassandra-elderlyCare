package com.example.iothealth.config;

import com.datastax.oss.driver.api.core.CqlSession;

/**
 * 建表语句。幂等（IF NOT EXISTS），应用每次启动都会执行。
 * <p>
 * 表设计要点：
 * <pre>
 * PRIMARY KEY ((user_id), ts)
 * </pre>
 * <ul>
 *   <li>分区键是 user_id：同一用户的所有读数落在同一个分区里，按 ts 顺序排列。</li>
 *   <li>聚簇键是 ts + CLUSTERING ORDER BY (ts DESC)：查询"某用户最近 N 条"只需顺序扫描。</li>
 *   <li>TWCS（TimeWindowCompactionStrategy）：按天滚动压缩，历史数据可整窗口过期，
 *       避免频繁删除产生大量 tombstone —— 这是时序表的标配压缩策略。</li>
 * </ul>
 * <b>生产注意</b>：如果单个用户写入量极大（如每秒多条、一存几年），单分区会变得巨大。
 * 真实系统通常再加时间桶：{@code PRIMARY KEY ((user_id, bucket), ts)}，
 * bucket 由 ts 按天/小时计算，查询时也要带上 bucket。
 */
final class CassandraSchema {

    private CassandraSchema() {
    }

    static void init(CqlSession session, String keyspace) {
        String ks = requireValidKeyspace(keyspace);
        session.execute("CREATE KEYSPACE IF NOT EXISTS " + ks
                + " WITH replication = {'class': 'SimpleStrategy', 'replication_factor': 1}");
        session.execute("CREATE TABLE IF NOT EXISTS " + ks + ".health_report ("
                + "  user_id     text,"
                + "  ts          bigint,"
                + "  device_id   text,"
                + "  heart_rate  int,"
                + "  systolic    int,"
                + "  diastolic   int,"
                + "  temperature double,"
                + "  PRIMARY KEY ((user_id), ts)"
                + ") WITH CLUSTERING ORDER BY (ts DESC)"
                + "  AND compaction = {'class': 'TimeWindowCompactionStrategy',"
                + "                    'compaction_window_size': '1',"
                + "                    'compaction_window_unit': 'DAYS'}");
    }

    /** keyspace 名会拼进 CQL 字符串，必须白名单校验。 */
    private static String requireValidKeyspace(String keyspace) {
        if (keyspace == null || !keyspace.matches("[a-z][a-z0-9_]{0,47}")) {
            throw new IllegalArgumentException("非法的 keyspace 名：" + keyspace);
        }
        return keyspace;
    }
}
