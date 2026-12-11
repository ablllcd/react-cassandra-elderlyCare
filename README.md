# iot-health-demo

IoT 健康数据上报的最小闭环：**设备 → MQTT → Spring Boot → Cassandra（历史）+ Redis（热数据）**。

只有两个功能：

| 功能 | 接口 | 链路 |
| --- | --- | --- |
| 上报一条读数 | `POST /api/v1/health/reports` | HTTP → MQTT → 订阅者 → Cassandra + Redis |
| 查询某用户的读数 | `GET /api/v1/health/reports/{userId}` | Redis（仅最新一条）→ Cassandra |

## 架构

```
设备 / 模拟器
    │  publish  iot/health/{userId}/report
    ▼
┌─────────────┐   subscribe    ┌──────────────────────────────┐
│  mosquitto  │ ─────────────► │  Spring Boot                 │
│  (MQTT)     │                │                              │
└─────────────┘                │  MqttHealthListener          │
                               │        │                     │
   HTTP 客户端 ──────────────►  │  HealthIngestService         │
   POST /reports               │        ├── SETNX 去重 (Redis)  │
                               │        ├── INSERT  (Cassandra)│
                               │        └── SET 最新值 (Redis)  │
                               │                              │
   HTTP 客户端 ──────────────►  │  HealthQueryService          │
   GET  /reports/{userId}      │        ├── GET 最新值 (Redis)  │
                               │        └── SELECT   (Cassandra)│
                               └──────────────────────────────┘
```

## 为什么这么分工

**Cassandra 存历史，Redis 只做加速** —— 这是本项目的核心设计，也是前面聊过的结论：

| 数据 | 存哪 | 原因 |
| --- | --- | --- |
| 全部读数（只增不改） | Cassandra | 落盘、便宜、按分区顺序扫描快，TWCS 让过期数据整窗口回收 |
| 某用户最新一条 | Redis | 高频读、单个 key、可丢（丢了下次查询会回填） |
| 去重标记 | Redis | `SETNX + TTL` 一条命令搞定，天然适合 |

关键点：**Redis 故障不影响数据正确性**。去重失败就按"非重复"处理照常落库，最新值缓存失败只是下一次查询多读一次 Cassandra。可以自己 `docker stop iot-redis` 验证这一点。

## 目录结构

```
.
├── pom.xml
├── docker-compose.yml              # mosquitto + redis + cassandra
├── docker/mosquitto/mosquitto.conf
├── scripts/
│   ├── run.ps1                     # Windows 下用 JDK 21 启动
│   ├── simulate.ps1                # 通过 HTTP 灌数据
│   └── simulate.sh                 # 通过 MQTT 灌数据（在 WSL 里跑）
└── src/main/java/com/example/iothealth/
    ├── IotHealthApplication.java
    ├── common/JsonCodec.java
    ├── config/                      # Cassandra / MQTT 配置、建表
    ├── domain/                      # HealthReport / HealthSample / 校验
    ├── mqtt/                        # 订阅者、发布者
    ├── repo/HealthReportRepository  # CQL 读写
    ├── service/                     # 写入链路 / 读取链路
    └── web/                         # 两个 REST 接口
```

## 前置条件

- **Docker**：运行在 WSL 中。本项目开发环境无法直连 WSL，所以 `docker-compose.yml` 尚未实跑过，
  首次 `docker compose up -d` 时请留意输出；镜像首次拉取约 700MB（Cassandra 最大）
- **JDK 17+**：本机已有 `C:\Users\14017\java\jdk-21`，但默认 `JAVA_HOME` 指向 JDK 8，
  所以用 `scripts/run.ps1` 启动，别直接 `mvn spring-boot:run`
- **Maven 3.9+**（已在 PATH 中）

## 启动

### 1. 起中间件（在 WSL 里，项目根目录）

```bash
docker compose up -d
docker compose ps            # 等 cassandra 变成 healthy，约 60~90 秒
docker compose logs -f mosquitto
```

### 2. 起应用（Windows PowerShell，项目根目录）

```powershell
.\scripts\run.ps1
```

看到下面这几行就算成功：

```
Cassandra 已连接：localhost:9042，keyspace=iot
MQTT 已连接：tcp://localhost:1883
已订阅主题：iot/health/+/report
Tomcat started on port 8080
```

> 应用启动时如果 Cassandra 还没就绪，会自动重试最多 90 秒，不会立刻失败。

### 3. 灌数据

方式 A：走 HTTP（Windows）：

```powershell
.\scripts\simulate.ps1 -UserId u1001 -Count 5
```

方式 B：直接模拟设备发 MQTT（WSL）：

```bash
chmod +x scripts/simulate.sh
./scripts/simulate.sh u1001
```

## 验证

### HTTP

```bash
# 上报
curl -i -X POST http://localhost:8080/api/v1/health/reports \
  -H 'Content-Type: application/json' \
  -d '{"userId":"u1001","deviceId":"band-01","ts":1733900000000,"heartRate":72,"systolic":120,"diastolic":80,"temperature":36.6}'

# 查最近 5 条
curl -s 'http://localhost:8080/api/v1/health/reports/u1001?limit=5'

# 查最新一条（走 Redis）
curl -s 'http://localhost:8080/api/v1/health/reports/u1001?limit=1'

# 按时间范围查
curl -s 'http://localhost:8080/api/v1/health/reports/u1001?from=1733890000000&to=1733999999999'

# 参数校验（应该返回 400）
curl -s -X POST http://localhost:8080/api/v1/health/reports \
  -H 'Content-Type: application/json' \
  -d '{"userId":"u1001","deviceId":"band-01","heartRate":999}'
```

> 上面第一条 curl 用的是**固定 ts**，重复执行第二次会被 Redis 去重掉（日志里 `duplicate=true`），
> 这正是 `SETNX` 去重的效果。想每次都写入，把 `ts` 换成当前毫秒时间戳即可。

### 直接看两个存储里到底写了什么

```bash
# Cassandra：历史数据
docker exec -it iot-cassandra cqlsh -e \
  "SELECT user_id, ts, device_id, heart_rate, temperature FROM iot.health_report WHERE user_id='u1001' LIMIT 5;"

# 看看分区和表结构
docker exec -it iot-cassandra cqlsh -e "DESCRIBE TABLE iot.health_report;"

# Redis：去重标记 + 最新值缓存
docker exec -it iot-redis redis-cli keys 'iot:*'
docker exec -it iot-redis redis-cli get iot:latest:u1001
docker exec -it iot-redis redis-cli ttl iot:latest:u1001
```

### 验证"Redis 挂了不影响写入"

```bash
docker stop iot-redis
# 再上报几条，日志里会有「Redis 去重不可用，本次按非重复处理」的 WARN
# 查询仍能返回 Cassandra 的数据
docker start iot-redis
```

## 数据模型

```cql
CREATE TABLE iot.health_report (
    user_id     text,
    ts          bigint,
    device_id   text,
    heart_rate  int,
    systolic    int,
    diastolic   int,
    temperature double,
    PRIMARY KEY ((user_id), ts)
) WITH CLUSTERING ORDER BY (ts DESC)
  AND compaction = {'class': 'TimeWindowCompactionStrategy', ...};
```

- **分区键 `user_id`**：同一用户的数据落在同一分区，按 `ts` 逆序排列，取最新 N 条只扫一个分区。
- **`ts` 作聚簇键 + `CLUSTERING ORDER BY (ts DESC)`**：`LIMIT n` 直接拿到最新的。
- **同 `(user_id, ts)` 重复写入是 upsert**：天然幂等，MQTT 重投也不会产生脏数据。
- **TWCS**：按天滚动压缩，老数据可整窗口回收，避免逐条删除产生 tombstone。

### 生产环境要改的地方

单分区会随时间无限增长（一个用户每天几十条，几年就是几万行，尚可；但每秒多条就不行了）。常见做法是加时间桶：

```cql
PRIMARY KEY ((user_id, bucket), ts)   -- bucket = 20261211（按天）
```

代价是查询必须同时给出 bucket，通常要查多个 bucket 再合并。

## 已知限制（刻意留白）

| 限制 | 说明 |
| --- | --- |
| 单节点 Cassandra | `replication_factor=1`，没有高可用；生产至少 3 节点 `NetworkTopologyStrategy` |
| MQTT 匿名 | `allow_anonymous true`，无 TLS、无鉴权；生产要开 TLS + 用户名密码/证书 |
| 没有设备注册表 | 任何人知道 userId 就能伪造上报 |
| 无死信队列 | 处理失败只记日志，消息丢失；生产应加重试 + DLQ |
| 消费端单线程 | 入库在 Paho 回调线程里同步执行，Cassandra 慢时会堵住后续消息；生产中应丢进线程池或有界队列 |
| 查询最多 200 行 | 故意设的上限，真实分页要用 Cassandra 的 paging state |
| 只有 `limit=1` 走缓存 | 范围查询直连 Cassandra，避免复杂缓存失效逻辑 |

## 下一步可以练什么

1. 给查询加分页（`ResultSet.getExecutionInfo().getPagingState()`）。
2. 加一个"最近 1 小时均值"接口，练 Redis ZSet / 或 Cassandra 预聚合表。
3. 换成设备维度分区（`PRIMARY KEY ((device_id, bucket), ts)`），比较两种模型的差异。
4. 用 Testcontainers 把 Cassandra/Redis 也纳入测试，替代现在的 mock。
