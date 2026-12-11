# 通过 HTTP 接口灌数据（走完整链路：HTTP -> MQTT -> 消费 -> Cassandra + Redis）
param(
    [string]$UserId = "u1001",
    [string]$DeviceId = "band-01",
    [int]$Count = 5,
    [string]$BaseUrl = "http://localhost:8080"
)

for ($i = 0; $i -lt $Count; $i++) {
    $ts = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
    $body = @{
        userId      = $UserId
        deviceId    = $DeviceId
        ts          = $ts
        heartRate   = 70 + $i
        systolic    = 118 + $i
        diastolic   = 78
        temperature = 36.6
    } | ConvertTo-Json -Compress

    try {
        $resp = Invoke-RestMethod -Uri "$BaseUrl/api/v1/health/reports" `
            -Method Post -ContentType "application/json" -Body $body
        Write-Host ("[{0}] 已投递 ts={1} -> {2}" -f $i, $ts, $resp.topic)
    }
    catch {
        Write-Host ("[{0}] 上报失败：{1}" -f $i, $_.Exception.Message) -ForegroundColor Red
    }

    Start-Sleep -Seconds 1
}

Write-Host "`n查询验证：$BaseUrl/api/v1/health/reports/$UserId?limit=5"
