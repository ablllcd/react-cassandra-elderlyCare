package com.example.iothealth.service;

/**
 * 一次上报的处理结果。
 *
 * @param duplicate true 表示 Redis 判定为重复上报（同一个 deviceId + ts 已处理过），已跳过写库
 */
public record IngestResult(String userId, long ts, boolean duplicate) {
}
