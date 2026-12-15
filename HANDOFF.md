# 0.1.0-rc.1 交接 · 2026-12-15

分支 codex/0.1-foundation，需求原文 5889922，运行代码 9650b49，测试脚本 556bf0b。用户已确认 Q1–13，后续文档提交以 git log 为准。根目录 [开发入口](START_HERE.md) 和 [模块索引](docs/INDEX.md)。开发阶段未发布。用户随后授权首次推送至 [私有仓库](https://github.com/jiaotianjian67/SmallGame-2)，保留开发分支并将完整基线导入 main。未打标签或进入 0.2.0。

## 构建与结果

本机 Windows、JDK 25.0.1、Gradle Wrapper 9.5.1、Loom 1.16.3，游戏依赖见 [安装说明](README.md)。默认 Java 17 不适用。在本机有完整 Gradle 缓存时使用下列 PowerShell 命令。新环境去掉 --offline。临时目录用于规避本机 JDK 使用 Windows 短路径时的 UnixDomainSockets connect 异常。

```powershell
$env:JAVA_HOME="$env:APPDATA\.minecraft\runtime\java-runtime-epsilon"
New-Item -ItemType Directory -Force "$HOME\sg-temp" | Out-Null
$env:JAVA_TOOL_OPTIONS="-Djdk.net.unixdomain.tmpdir=$HOME\sg-temp"
.\gradlew.bat --offline --max-workers=2 clean build paths
```

- 首次 test 因未发现 JUnit 测试失败。已将三个带断言的 Java 主程序绑定到 test 和 check，任务失败会阻断构建。候选干净构建与最终重建均退出 0，JAR、两个 ZIP 和指令树逐字节一致，PacksCheck 36、PlatformCheck、WireCheck 通过。重新生成的指令树与根文件一致。
- 本机专服 scripts/Server.ps1 使用 127.0.0.1:25585 和独立 .local/server，客户端 scripts/Clients.ps1 可经 scripts/Traffic.mjs 的 25586 计量。测试进程已结束。用户同意此隔离测试的 EULA。严禁对外开放离线测试端口。已将故障注入世界归档为 .local/server/rc1-fault-injection-world，复测使用新测试世界。
- 候选专服和三个协议探针进程正常退出，退出码 0。真实客户端使用临时身份，正常停服后结束测试进程。离线身份触发 Realms、用户属性和密钥请求失败，未阻止回环入服。计量进程采集完成后主动结束。原始工作记录在 .local/rc-build.log、s3.log、p3.log、p5.log、traffic.log 和 clients 下两个 1447 开头时间批次，交付只含筛选证据。
- 交付目录 dist/0.1.0-rc.1，JAR SHA-256 为 6D559D820F20B2D0955F030E54D76A8634D7F1967FDDE0285324BE55C73D5C5B。其余文件见 SHA256SUMS.txt。按 [README](README.md) 部署及回退。示例包可从 [examples](examples) 重建。

## 未完全验收

候选版可用于本机试玩。详见 [验收矩阵](docs/testing/acceptance.md) 和 [性能记录](docs/testing/performance.md)。截图捕获返回其他前台应用，未向前台注入鼠标和按键。真实双端以专服命令驱动，真实鼠标点击、缩放后排版、拒绝外部资源包、真实客户端重连、命令补全下拉显示待人工或专用前台环境复核。已用协议模拟点击、重连、旧操作及回退。先复测这些项目并保留截图或真实客户端日志，再决定是否冻结正式 0.1.0。优先处理同步建场耗时尖峰。内存快照无法承受进程崩溃，禁止生产部署。
