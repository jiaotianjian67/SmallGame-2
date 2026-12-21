# 雪球大战 1.2.0 · 一铲两片

[玩法与安装](../../README.md) · [验收矩阵](../../checks/连续换格与双片采集.md) · [下载](snowfight.zip) · [校验](SHA256SUMS.txt)

- 需要 SmallGame 0.1.0-rc.13，验证核心 0adbbc2f8e858a6a359aec45e06fdd019d065475，JAR SHA-256 为 6E40CF652A793AA70654A9CF5DD8BB35BABA5AAAF4D9FC1CA68A736045D04BA4。
- ZIP SHA-256 为 CCA3F551965F40412A4B98AF471D7E86346431F747B24E0FCE02C30366BEC7B1。保留 L1、format 1、协议 1.0 和原 requires。
- 只调整版本、说明和 arena.cover 的 holdTicks=1、layersPerHarvest=2。每片补 2 枚，完整一铲补 4 枚，尾片补 2 枚。9–16 片需要 5–8 铲。与 1.1.1 相比，稳定采集时每 tick 处理量变为四倍。奇数列最后单片、换层与转向会影响实际总用时。

## 固定服双端图解

2026-12-15 22:28:11 旧包 1.1.1 对照，22:29:14 新包 1.2.0 开局，已核对完整 revision。由主对话在同一房间使用原版、增强端与协议观测角色。选第 1 格木铲，按住左键挖雪，转向另一列后继续观察快捷栏。下图截自同一局，左下角为连续截图提示。

|时点|原版|增强端|
|---|---|---|
|剩余 117 秒，木铲挥动|![原版持球28](screenshots/new-cross-SGVanilla.png)|![增强端持球24](screenshots/new-cross-SGEnhanced.png)|
|剩余 116 秒，目标出现凹坑|![原版持球52](screenshots/new-stop-SGVanilla.png)|![增强端持球48](screenshots/new-stop-SGEnhanced.png)|

两端持球分别由 28 增至 52、24 增至 48。两端真实长按左键，中途未松手，使用传送定位和指令转向。观测端在 22:29:17.473–17.474 仍收到原列 (515,0)、(509,0) 的下层变化，17.573 收到新列 (516,1)、(508,1) 的表层变化，随后两列都有下层变化。连续扣片间隔有约 50 ms 的样本。另一次单列上层 2 铲、下层 4 铲后落台。截图仅说明画面和库存，时序取自观测记录。未稳定复现自然移动鼠标偶发停铲，未穷举走动扫过三列、快速回扫、满员竞争或主观音效。

## 离线验证与回退

在本游戏目录使用 Java 25，类路径为对应服务器 JAR 与平台 server.cp，编译 checks 下 Java 检查。以下均已执行并退出 0。

- BatchCheck accept 核对四份源码、摘要、1/2/8 tick、八种厚度、跨层及尾片。批量 0、3 冷载拒绝，热载及破损包保留上次有效修订。恢复 1.1.1 后，新旧房仍各自锁定。
- rc.12 运行 BatchCheck reject，冷载报未定义字段 layersPerHarvest，热载保留 1.1.1。rc.13 下 RevisionCheck 和 DigSpeedCheck 回归旧件。
- VerifyPreviousPacks 分别加载 1.1.1 和 1.2.0。SnowFightCheck 分别与示例、独立候选两组其他游戏同载，每次检查 120 组地形、901 格采集、库存、16×2 在途投掷、跌落、超时与回退。离线检查按实际移除片数调用奖励，不替代服内事件验证。

双人局规则更新后又在 rc.13 构建 B0F4D7D1A38D55FF88FC8B59D39B2594D825F04836CE05430F0349097C2D47D0 上重跑上述 rc.13 离线检查。双人局先锁定胜者，再落台或超时均保留胜者，同刻全灭无人胜。三人局剩二人继续，剩一人结算。对照早期立即结算的核心时，给 SnowFightCheck 加 JVM 参数 -Dsnowfight.legacyDuel=true。

升级核心由主对话协调停服备份。确认没有服内待保存编辑后，备份旧包到加载目录外，同名替换唯一 snowfight.zip，执行 /sg reload 并核对新房 revision。回退使用 [1.1.1 原件](../1.1.1/snowfight.zip)，同名重载。旧房结束前保留其绑定。换格处理属于公共核心，回退 ZIP 只恢复单片速度。
