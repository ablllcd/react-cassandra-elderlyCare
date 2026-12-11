#!/usr/bin/env bash
# 直接模拟设备发 MQTT（跳过 HTTP 层，验证"设备 -> broker -> 应用"这条主链路）
# 用法：./scripts/simulate.sh [userId] [count]
set -euo pipefail

USER_ID="${1:-u1001}"
COUNT="${2:-5}"
CONTAINER="${MQTT_CONTAINER:-iot-mqtt}"

for i in $(seq 1 "$COUNT"); do
  TS=$(date +%s%3N)
  PAYLOAD="{\"deviceId\":\"band-01\",\"ts\":${TS},\"heartRate\":$((70 + i)),\"systolic\":120,\"diastolic\":80,\"temperature\":36.6}"

  docker exec "$CONTAINER" mosquitto_pub \
    -h localhost -p 1883 \
    -t "iot/health/${USER_ID}/report" \
    -q 1 \
    -m "$PAYLOAD"

  echo "[$i] 已发布 topic=iot/health/${USER_ID}/report ts=${TS}"
  sleep 1
done
