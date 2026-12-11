# 用 JDK 21 启动（本机默认 JAVA_HOME 指向 JDK 8，Spring Boot 3 需要 17+）
$ErrorActionPreference = 'Stop'

$jdk = "$env:USERPROFILE\java\jdk-21"
if (-not (Test-Path "$jdk\bin\java.exe")) {
    $jdk = $env:JAVA_HOME
}
if (-not $jdk -or -not (Test-Path "$jdk\bin\java.exe")) {
    throw "找不到 JDK 17+，请设置 JAVA_HOME 或把 JDK 放到 %USERPROFILE%\java\jdk-21"
}

$env:JAVA_HOME = $jdk
Write-Host "JAVA_HOME = $jdk"
& mvn spring-boot:run
