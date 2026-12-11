# Redis 核心要点速通

> 目标：用最短时间建立"能看懂、能写、能答面试"的 Redis 知识骨架。
> 建议阅读方式：先通读一遍（约 30 分钟），然后打开 `redis-cli` 把第 3 章的命令亲手敲一遍。
> 环境：本文命令基于 Redis 7.x，客户端示例用 Java（Spring Boot）。

---

## 目录

1. [Redis 是什么，为什么招聘都要](#1-redis-是什么为什么招聘都要)
2. [5 分钟跑起来](#2-5-分钟跑起来)
3. [核心数据结构与命令（重点）](#3-核心数据结构与命令重点)
4. [典型应用场景](#4-典型应用场景)
5. [缓存使用的核心问题](#5-缓存使用的核心问题)
6. [持久化：RDB 与 AOF](#6-持久化rdb-与-aof)
7. [过期删除与内存淘汰](#7-过期删除与内存淘汰)
8. [Pipeline、事务、Lua 脚本](#8-pipeline事务lua-脚本)
9. [分布式锁](#9-分布式锁)
10. [高可用：主从、哨兵、集群](#10-高可用主从哨兵集群)
11. [生产环境常见坑](#11-生产环境常见坑)
12. [Java / Spring Boot 接入](#12-java--spring-boot-接入)
13. [面试高频问题自测](#13-面试高频问题自测)
14. [下一步：实战小项目](#14-下一步实战小项目)

> **选型疑问**（"为什么不直接用 Cassandra 存时序"）→ 见第 1 章的 [Redis vs Cassandra](#redis-vs-cassandra)。

---

## 1. Redis 是什么，为什么招聘都要

**一句话**：Redis 是一个**基于内存**的 **Key-Value** 数据库，读写性能极高（十万级 QPS），常被用作**缓存**，同时也能做计数器、排行榜、分布式锁、消息队列等。

### 为什么招聘要求里几乎都有它

| 原因 | 说明 |
| --- | --- |
| 后端性能标配 | 几乎所有互联网业务的读请求都先走 Redis，扛住数据库压力 |
| 解决的是真问题 | 热点数据、高并发、秒杀、登录态，绕不开它 |
| 面试必考 | 缓存三大问题、持久化、分布式锁，几乎是八股文核心 |
| 上手快 | 命令简单，一周能上手，但要**用好**需要理解原理 |

### 它快的根本原因（面试常问）

1. **纯内存操作**：不碰磁盘，纳秒级访问。
2. **单线程处理命令**：无锁、无上下文切换，避免并发竞争。
3. **IO 多路复用**：epoll 模型，单线程可管理大量连接。
4. **高效数据结构**：SDS、跳表、压缩列表、intset 等针对场景优化。

> 注意：Redis 6.0 起网络 IO 读写改成了**多线程**，但**命令执行**仍是单线程。
> 也正因单线程，**一条慢命令会阻塞所有请求** —— 所以生产禁用 `keys *`、`flushall`、大 key 上的 `hgetall`。

### Redis vs Cassandra

> 常见疑问：*"既然 Cassandra 也是 NoSQL，为什么还要用 Redis？我想用时序数据库存指标，直接上 Cassandra 不行吗？"*

#### 二者不是竞品

"NoSQL" 是个极宽的类别，里面的东西差异比"MySQL 和 MongoDB"还大：

- **Redis** = 内存里的**数据结构服务器 + 缓存层**。按 key 定位、亚毫秒延迟、持久化只是附加保障。
- **Cassandra** = 分布式**宽列存储**。写吞吐高、可线性扩容到 PB 级、按 partition key 建模、延迟是毫秒级。

类比：Redis 像**楼下快递柜**（拿得快，只能存小件）；Cassandra 像**区域大仓**（能堆海量货，取一次要走流程）。

#### 关键维度对比

| 维度 | Redis | Cassandra |
| --- | --- | --- |
| 存储介质 | 内存（持久化是附加保障） | SSD/HDD，数据落盘 |
| 延迟 | 亚毫秒（p99 通常 < 1ms） | 毫秒级（p99 约 1~10ms，取决于一致性级别） |
| 单实例吞吐 | 10w+ QPS | 单节点约 1w~5w 写/s |
| 扩容 | 主从/集群分片；单实例受内存限制（建议 ≤ 16GB） | 加节点线性扩容，可到 PB 级 |
| 存储成本 | 内存单价约为 SSD 的 50~100 倍/GB | 便宜，适合海量历史数据 |
| 数据模型 | String/Hash/List/Set/ZSet，**自带业务语义** | 宽表（partition key + clustering key） |
| 查询能力 | 只能按 key 取 + 结构内操作，没有 SQL | CQL，支持按分区键范围扫描，但**不能随意 where / join** |
| 一致性 | 单机强一致；主从异步复制 | 可调（ONE / QUORUM / ALL） |
| 原子操作 | 单线程，`INCR`/`SETNX`/Lua 天然原子 | 有 counter（坑多）、LWT 走 Paxos（**很慢**） |
| 典型定位 | 缓存、会话、锁、计数器、排行榜、限流 | 时序、日志、消息、海量写入 |

#### Redis 真正解决的四类需求

招聘之所以要求它，不是因为它是"最好的 NoSQL"，而是因为这些需求恰好全踩在它的长板上：

1. **读多写少的热点数据** → 缓存挡住 90%+ 的读请求，Redis 是标准件。
2. **需要原子语义的短操作** → 库存扣减、`SETNX` 幂等、`INCR` 限流。
3. **需要极低延迟** → 登录态校验、风控判断，每次都查 Cassandra 慢一个数量级。
4. **需要业务语义结构** → 排行榜（ZSet）、共同好友（Set 交集）、延时队列（ZSet 按时间戳）。

这些 Cassandra 都做不好：延迟高、没有数据结构、做分布式锁要走 Paxos。

#### 纯时序场景：Cassandra 可能才是对的

如果负载是"**高吞吐写入 + 按时间范围扫海量历史**"（指标、日志、IoT 上报、行情快照），那么：

- **主存储不该是 Redis**：内存成本高、单实例容量有限、持久化弱（可能丢数据）。
- Cassandra / InfluxDB / TimescaleDB / ClickHouse 更合适。
- Cassandra 做时序是标准玩法：`PRIMARY KEY ((device_id), ts)` + **TWCS**（TimeWindowCompactionStrategy），按时间窗口滚动过期，读写放大都可控。

Redis 在这个架构里的定位是**前沿热窗口**：只缓存最近 N 分钟/小时的数据供实时查询和聚合，历史落 Cassandra。

> Redis 也有 `RedisTimeSeries` 模块（`TS.ADD`/`TS.RANGE`、降采样、保留期），但它**受内存约束**，只适合"最近热数据"，不适合当海量历史主存储。

#### 三问决策

1. **是不是"按已知 key 取数据"？** 是 → Redis 合适；需要范围扫描/复杂过滤 → 不该用 Redis。
2. **数据量是 GB 还是 TB/PB？** GB 级热数据 → Redis 可当主存储；TB 级历史 → 落 Cassandra。
3. **能不能接受丢数据？** 缓存可以丢 → Redis；审计/账单/指标不能丢 → Cassandra。

> **结论**：Redis 和 Cassandra 不是二选一，而是常一起用 —— **Redis 做热缓存与原子操作，Cassandra 做海量持久化与时序**。

---

## 2. 5 分钟跑起来

### 方式一：Docker（推荐）

```bash
docker run -d --name redis -p 6379:6379 redis:7-alpine
docker exec -it redis redis-cli
```

### 方式二：Windows 直接装

- 官方不提供 Windows 版，可用微软的移植版（Redis for Windows）或 **WSL2 + apt install redis-server**。
- 学习阶段最省事的是 Docker Desktop。

### 客户端基本操作

```bash
redis-cli                     # 进入交互
redis-cli -h 127.0.0.1 -p 6379 -a 密码
PING                          # -> PONG，测试连通
SELECT 1                      # 切库（默认 16 个库，0-15）
DBSIZE                        # 当前库 key 数量
INFO                          # 查看运行状态
MONITOR                       # 实时打印所有命令（调试用，生产慎用）
```

> 生产环境一般**只用 0 号库**，靠 key 前缀区分业务，不建议用多库。

---

## 3. 核心数据结构与命令（重点）

Redis 有 5 种基础类型 + 若干高级类型。**90% 的日常开发只用前 5 种**。

### 3.1 String（字符串）

最基础，可存文本、数字、二进制（最大 512MB）。

```bash
SET user:1:name "张三"
GET user:1:name

SETNX lock:order:1 1          # 不存在才设置（实现锁的基础）
SET lock:order:1 1 NX EX 10   # 原子：不存在才设 + 10 秒过期 ★

INCR article:1:views          # 自增，原子操作
INCRBY article:1:views 10
DECR stock:1001

MSET k1 v1 k2 v2              # 批量设置
MGET k1 k2                    # 批量获取
```

**典型用途**：缓存对象（JSON 序列化后存）、计数器、分布式锁、Session。

### 3.2 Hash（哈希）

一个 key 下存多个 field-value，适合存对象，可单独改某个字段。

```bash
HSET user:1 name "张三" age 25 city "杭州"
HGET user:1 name
HGETALL user:1                # 取全部（大 hash 慎用）
HMGET user:1 name age
HINCRBY user:1 age 1
HDEL user:1 city
HLEN user:1
```

**典型用途**：用户信息、购物车（`cart:{userId}` 下 field 是商品 id，value 是数量）。

> **和 String 存 JSON 的区别**：Hash 能只更新单个字段、省内存（小 hash 用 ziplist 编码），但嵌套结构不好表达。

### 3.3 List（列表）

双向链表，可从两端 push/pop。

```bash
LPUSH queue:task "task1"      # 左侧插入
RPUSH queue:task "task2"      # 右侧插入
LRANGE queue:task 0 -1        # 查看全部
LPOP queue:task               # 左弹出（阻塞版 BLPOP）
RPOPLPUSH src dst             # 原子地从 src 弹出并推入 dst（可靠队列）
LLEN queue:task
```

**典型用途**：消息队列（简易）、最新列表、栈/队列。

> 生产做消息队列更推荐 **Stream** 或专业 MQ（RocketMQ/Kafka），List 只适合轻量场景。

### 3.4 Set（集合）

无序、去重。

```bash
SADD article:1:likes 1001 1002 1003
SMEMBERS article:1:likes
SISMEMBER article:1:likes 1001   # 是否存在，O(1)
SCARD article:1:likes            # 基数
SINTER set:a set:b              # 交集（共同好友）
SUNION / SDIFF                   # 并集 / 差集
SPOP article:1:likes 1          # 随机弹出一个（抽奖）
```

**典型用途**：点赞去重、共同关注、抽奖、标签。

### 3.5 ZSet（有序集合）★

每个成员带一个 score，按 score 排序。**面试和实战都极重要**。

```bash
ZADD rank 100 "玩家A" 200 "玩家B" 150 "玩家C"
ZRANGE rank 0 -1 WITHSCORES      # 正序
ZREVRANGE rank 0 2 WITHSCORES    # 倒序取前三（排行榜）
ZSCORE rank "玩家A"               # 查分数
ZINCRBY rank 10 "玩家A"           # 加分
ZRANK rank "玩家A"                # 排名（从 0 开始）
ZRANGEBYSCORE rank 100 200       # 按分数区间查
ZREMRANGEBYSCORE rank 0 99       # 删除区间
ZCARD rank
```

**典型用途**：排行榜、延时队列（score 存时间戳）、滑动窗口限流。

### 3.6 其他类型（了解即可）

| 类型 | 命令前缀 | 用途 |
| --- | --- | --- |
| Bitmap | `SETBIT` / `GETBIT` / `BITCOUNT` | 签到、活跃用户统计（省内存） |
| HyperLogLog | `PFADD` / `PFCOUNT` | 基数统计（UV），误差 0.81%，极省内存 |
| GEO | `GEOADD` / `GEOSEARCH` | 附近的人、距离计算 |
| Stream | `XADD` / `XREADGROUP` | 正经消息队列，支持消费组和 ACK |

### 3.7 通用命令

```bash
KEYS user:*        # ⚠️ 生产禁用！会阻塞。改用 SCAN
SCAN 0 MATCH user:* COUNT 100    # 游标分批遍历
EXISTS key
TYPE key
DEL key
UNLINK key         # 异步删除，大 key 用它
EXPIRE key 60      # 设置过期（秒）
TTL key            # 剩余时间，-1 永不过期，-2 已不存在
PERSIST key        # 移除过期
```

---

## 4. 典型应用场景

| 场景 | 用法 |
| --- | --- |
| **缓存** | String/Hash 存热点数据，减轻 DB 压力（最主流） |
| **分布式锁** | `SET key val NX EX` + Lua 释放 |
| **计数器 / 限流** | `INCR`、`EXPIRE`、ZSet 滑动窗口 |
| **排行榜** | ZSet，`ZREVRANGE` 取 TopN |
| **Session / 登录态** | String 存 token → userId，设 TTL |
| **点赞 / 关注** | Set 去重，`SINTER` 算共同好友 |
| **购物车** | Hash，field=商品id，value=数量 |
| **简易消息队列** | List `LPUSH/BRPOP`，或 Stream |
| **签到 / UV** | Bitmap、HyperLogLog |
| **附近的人** | GEO |

---

## 5. 缓存使用的核心问题

这是**面试重灾区**，也是项目里真正会踩的坑。

### 5.1 缓存穿透（查不存在的数据）

**现象**：请求的 key 在缓存和 DB 里都不存在，每次都打到 DB（常见于恶意攻击，如用不存在的 id 刷接口）。

**解决**：
- **缓存空值**：查不到也存一个空标记，设较短 TTL（如 60s）。
- **布隆过滤器**：请求前先判断 key 是否可能存在，不存在直接返回。
- **参数校验**：id 格式、范围先挡一层。

### 5.2 缓存击穿（热点 key 突然失效）

**现象**：某个**超热点** key 过期瞬间，大量并发请求同时打到 DB。

**解决**：
- **互斥锁**：只让一个线程去查 DB 重建缓存，其余等待（`SETNX` 或 Redisson）。
- **逻辑过期**：value 里存过期时间，不设 Redis TTL，发现逻辑过期后异步重建，返回旧数据。

### 5.3 缓存雪崩（大量 key 同时失效 / Redis 宕机）

**现象**：大批 key 在同一时刻过期，或 Redis 整体挂了，DB 瞬间被打崩。

**解决**：
- **TTL 加随机值**：`基础时间 + random(0~300s)`，打散过期点。
- **多级缓存**：本地缓存（Caffeine）+ Redis。
- **高可用**：哨兵/集群，避免单点。
- **熔断降级**：DB 压力过大时直接返回兜底数据。

### 5.4 双写一致性（缓存和 DB 怎么同步）

**推荐做法（Cache Aside）**：

- **读**：先读缓存，未命中读 DB，再写回缓存。
- **写**：**先更新 DB，再删除缓存**（不是更新缓存）。

为什么是删而不是更新：更新缓存并发下容易产生脏数据，且很多缓存值计算成本高、可能根本没被读过。

**延迟双删**（应对极端并发）：更新 DB 前删一次 → 更新 DB → 延迟 500ms~1s 再删一次。

> 想更强一致，用 **Canal 订阅 MySQL binlog** 异步刷新缓存，或直接用分布式锁串行化。

---

## 6. 持久化：RDB 与 AOF

Redis 是内存数据库，重启会丢数据，靠持久化恢复。

| | RDB | AOF |
| --- | --- | --- |
| 原理 | 定时把内存**快照**写成二进制文件 | 记录每条**写命令**日志 |
| 文件 | `dump.rdb`，体积小 | `appendonly.aof`，体积大 |
| 恢复速度 | 快 | 慢（要重放命令） |
| 数据安全 | 可能丢最后一次快照后的数据 | 按 `appendfsync` 策略，最多丢 1s |
| 性能影响 | fork 子进程，可能卡顿 | 持续写盘，有 IO 开销 |

**配置建议**：

```
save 900 1          # 900 秒内至少 1 次写就触发 RDB
save 300 10
save 60 10000
appendonly yes      # 开启 AOF
appendfsync everysec  # 每秒刷盘（推荐，兼顾性能与安全）
aof-use-rdb-preamble yes  # 混合持久化（Redis 4.0+，推荐）
```

> **混合持久化**：AOF 重写时前半段用 RDB 格式，后半段追加命令，兼顾恢复速度和数据安全 —— 生产推荐开启。
> **fork 阻塞**：RDB 时 fork 大内存实例会阻塞主线程，所以单实例内存别太大（建议 ≤ 10GB）。

---

## 7. 过期删除与内存淘汰

### 7.1 过期键怎么删

Redis 用**惰性删除 + 定期删除**组合：

- **惰性删除**：访问 key 时才检查是否过期，过期就删。
- **定期删除**：每隔 100ms 随机抽查一批 key，删掉过期的。

> 所以**过期 key 不会立刻被清理**，内存可能暂时偏高。

### 7.2 内存满了怎么办（maxmemory-policy）

```
maxmemory 2gb
maxmemory-policy allkeys-lru
```

| 策略 | 含义 |
| --- | --- |
| `noeviction` | 不淘汰，写入直接报错（默认） |
| `allkeys-lru` | 所有 key 中淘汰**最久未使用**的 ★ 缓存场景首选 |
| `volatile-lru` | 只在**设了过期时间**的 key 中淘汰 LRU |
| `allkeys-lfu` | 淘汰**访问频率最低**的（Redis 4.0+，抗突发流量更好） |
| `volatile-lfu` | 同上，仅限有过期时间的 key |
| `allkeys-random` | 随机淘汰 |
| `volatile-ttl` | 优先淘汰**快过期**的 |

> 纯缓存场景用 `allkeys-lru` 或 `allkeys-lfu`；如果 Redis 里还存了不能丢的数据，用 `volatile-*` 并给缓存 key 都设 TTL。

---

## 8. Pipeline、事务、Lua 脚本

### 8.1 Pipeline（管道）

一次网络往返发多条命令，**减少 RTT**，大幅提升批量操作性能。

```bash
# redis-cli 里测试：批量执行 1000 次 SET
# 用 Pipeline 比逐条快 10 倍以上
```

Java 示例：

```java
redisTemplate.executePipelined((RedisCallback<Object>) conn -> {
    for (int i = 0; i < 1000; i++) {
        conn.set(("k:" + i).getBytes(), "v".getBytes());
    }
    return null;
});
```

> 注意：Pipeline 里的命令**不保证原子性**，中间可能插入别的客户端命令。

### 8.2 事务（MULTI / EXEC）

```bash
MULTI
SET a 1
INCR a
EXEC          # 一起执行
DISCARD       # 放弃
```

**关键特点**：
- 命令入队后**统一执行**，执行期间不插入其他命令。
- **不支持回滚**！某条命令运行时报错（如类型错误），其他命令仍会执行。
- 语法错误（入队时就报错）会导致整个事务不执行。
- 想用 `WATCH` 实现乐观锁：`WATCH key` → `MULTI` → 操作 → `EXEC`，若 key 被改则 EXEC 返回 nil。

### 8.3 Lua 脚本（原子操作的正确姿势）

**一段 Lua 在 Redis 中原子执行**，适合"判断 + 操作"必须一起完成的场景（如释放锁）。

```lua
-- 释放锁：只有 value 匹配才删，防止误删别人的锁
if redis.call('get', KEYS[1]) == ARGV[1] then
    return redis.call('del', KEYS[1])
else
    return 0
end
```

```bash
EVAL "return redis.call('set', KEYS[1], ARGV[1])" 1 mykey myvalue
```

> Lua 脚本执行期间会阻塞其他命令，**脚本要短小**，别写循环几十万次的逻辑。

---

## 9. 分布式锁

### 9.1 最简实现（SET NX EX）

```bash
# 加锁：key 不存在才设置，10 秒自动过期，value 用唯一标识（如 UUID）
SET lock:order:1001 "uuid-abc" NX EX 10
```

```bash
# 解锁：必须用 Lua 保证"判断 + 删除"原子
EVAL "if redis.call('get',KEYS[1])==ARGV[1] then return redis.call('del',KEYS[1]) else return 0 end" 1 lock:order:1001 "uuid-abc"
```

**三个必须注意的点**：

1. **必须设过期时间**，否则宕机后锁永远不释放（死锁）。
2. **value 必须唯一**，否则可能误删别人的锁。
3. **释放必须用 Lua**，`GET` + `DEL` 两条命令之间可能被别人抢到锁。

### 9.2 生产用 Redisson

自己写锁坑很多（续期、可重入、锁等待、集群脑裂）。生产直接用 **Redisson**：

```java
RLock lock = redissonClient.getLock("lock:order:" + orderId);
try {
    // 最多等 3 秒，锁 10 秒自动续期（看门狗机制）
    if (lock.tryLock(3, 10, TimeUnit.SECONDS)) {
        // 业务逻辑
    }
} finally {
    if (lock.isHeldByCurrentThread()) {
        lock.unlock();
    }
}
```

**Redisson 看门狗**：默认锁 30s，后台每 10s 续期一次，业务没执行完也不会提前释放。

### 9.3 分布式锁的局限

- Redis 主从是**异步复制**：主节点加锁成功但未同步就宕机，从节点升主后锁丢失 → 两个客户端同时持锁。
- 强一致场景用 **ZooKeeper** 或 Redisson 的 **RedLock**（仍有争议）。

---

## 10. 高可用：主从、哨兵、集群

### 10.1 主从复制

- 主节点写，从节点读（读写分离，分担读压力）。
- **异步复制**：主节点写完立即返回，从节点可能还没同步 → **可能丢数据**。

### 10.2 哨兵（Sentinel）

- 监控主从节点，主节点挂了**自动选举**从节点升主。
- 解决"单点故障"，但**不解决容量问题**（还是单主写）。

### 10.3 集群（Cluster）

- 数据分片：**16384 个哈希槽**，key 通过 `CRC16(key) % 16384` 定位槽。
- 多主多从，水平扩容，支持更大数据量。
- 限制：**不支持多 key 跨槽操作**（除非用 `{hash tag}` 让 key 落同一槽）。

```
# hash tag 示例：这两个 key 会落在同一个槽
user:{1001}:name
user:{1001}:age
```

---

## 11. 生产环境常见坑

| 坑 | 说明与对策 |
| --- | --- |
| **大 key** | 单个 String > 10KB，或 Hash/List/Set 元素 > 5000。删除/读取会阻塞。用 `UNLINK` 异步删，拆分 key |
| **热 key** | 某个 key QPS 极高（如秒杀商品），打爆单节点。做本地缓存、key 拆分、限流 |
| **`KEYS *`** | O(N) 阻塞全库。用 `SCAN` 分批遍历 |
| **`FLUSHALL`** | 生产禁用手滑。可用 `rename-command` 禁用危险命令 |
| **没设 TTL** | 缓存 key 忘设过期，内存只涨不降，最终触发淘汰把热数据挤掉 |
| **缓存与 DB 不一致** | 先更 DB 再删缓存；高一致要求用 binlog 订阅 |
| **忘设 maxmemory** | 内存打满导致 OOM 或频繁淘汰，务必配置 `maxmemory` + 淘汰策略 |
| **持久化 fork 阻塞** | 大实例 fork 卡顿，控制单实例内存，或用 `appendfsync everysec` |
| **连接数耗尽** | 客户端连接池配置不当，注意 `maxclients` 和连接泄漏 |

---

## 12. Java / Spring Boot 接入

### 12.1 依赖

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-redis</artifactId>
</dependency>
<dependency>
    <groupId>org.redisson</groupId>
    <artifactId>redisson-spring-boot-starter</artifactId>
    <version>3.27.0</version>
</dependency>
```

### 12.2 配置

```yaml
spring:
  data:
    redis:
      host: 127.0.0.1
      port: 6379
      password: 
      database: 0
      timeout: 3s
      lettuce:
        pool:
          max-active: 8
          max-idle: 8
          min-idle: 2
```

### 12.3 简化封装：RedisTemplate vs StringRedisTemplate

- `StringRedisTemplate`：key/value 都是 String，**推荐**（可读性好，序列化稳定）。
- `RedisTemplate`：默认 JDK 序列化，存进去是乱码二进制，跨语言不友好。要用需自定义序列化器。

```java
@Autowired
private StringRedisTemplate redis;

// String
redis.opsForValue().set("user:1:name", "张三", Duration.ofMinutes(30));
String name = redis.opsForValue().get("user:1:name");

// Hash
redis.opsForHash().put("user:1", "age", "25");
Object age = redis.opsForHash().get("user:1", "age");

// ZSet 排行榜
redis.opsForZSet().add("rank", "玩家A", 100);
Set<String> top3 = redis.opsForZSet().reverseRange("rank", 0, 2);

// 计数器
Long views = redis.opsForValue().increment("article:1:views");
```

### 12.4 加个缓存注解（最省事）

```java
@Cacheable(value = "user", key = "#id", unless = "#result == null")
public User getUser(Long id) {
    return userMapper.selectById(id);
}

@CacheEvict(value = "user", key = "#user.id")
public void updateUser(User user) { ... }
```

> 需要 `@EnableCaching`，并配置 `RedisCacheManager` 的序列化方式和 TTL。

---

## 13. 面试高频问题自测

能用自己的话答上来，就基本过关了：

- [ ] Redis 为什么快？单线程还是多线程？
- [ ] Redis 的 5 种基础数据类型分别适合什么场景？
- [ ] 缓存穿透 / 击穿 / 雪崩的区别和解决方案？
- [ ] 缓存和数据库怎么保证一致性？为什么是"删缓存"而不是"更新缓存"？
- [ ] RDB 和 AOF 的区别？混合持久化是什么？
- [ ] 过期键的删除策略？内存淘汰策略有哪些？LRU 和 LFU 区别？
- [ ] 怎么用 Redis 实现分布式锁？value 为什么要唯一？为什么要用 Lua 释放？
- [ ] Redisson 看门狗机制是什么？
- [ ] Redis 事务和 MySQL 事务的区别？为什么不支持回滚？
- [ ] 什么是大 key / 热 key？怎么发现、怎么解决？
- [ ] 主从、哨兵、集群的区别？集群为什么是 16384 个槽？
- [ ] 如何用 Redis 实现延时队列 / 限流 / 排行榜？

---

## 14. 下一步：实战小项目

学完上面内容，建议做一个**"商品秒杀 + 排行榜 + 缓存"**的小项目，能一次性串起 80% 的核心知识点：

| 模块 | 用到的知识 |
| --- | --- |
| 商品详情缓存 | String/Hash 缓存、TTL、缓存穿透防护 |
| 库存扣减 | Lua 脚本原子扣减、分布式锁 |
| 秒杀限流 | `INCR` + 过期、ZSet 滑动窗口 |
| 下单防重 | `SETNX` 幂等 |
| 销量排行榜 | ZSet |
| 热点数据 | 缓存预热、大 key 拆分 |

> 具体技术栈（Spring Boot / Node.js / Go）和功能范围，等你学完这份文档我们再一起定。

---

## 附：推荐学习路径

1. **第 1 天**：装好 Redis，把第 3 章命令全部敲一遍（`redis-cli`）。
2. **第 2-3 天**：读懂第 5、6、7 章（缓存问题、持久化、淘汰策略）。
3. **第 4 天**：跑通第 12 章的 Spring Boot 示例，写一个简单的缓存接口。
4. **第 5 天起**：开始做第 14 章的小项目。

**参考资源**
- 官方文档：https://redis.io/docs/
- 命令速查：https://redis.io/commands/
- 交互式练习：https://try.redis.io/
- 《Redis 设计与实现》（黄健宏）—— 想深入原理看这本
