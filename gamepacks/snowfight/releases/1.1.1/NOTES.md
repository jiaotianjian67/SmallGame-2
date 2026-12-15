# 雪球大战 1.1.1 · 默认挖掘速度提高至四倍

[任务 #13](https://github.com/jiaotianjian67/SmallGame-2/issues/13) · [Draft PR #17](https://github.com/jiaotianjian67/SmallGame-2/pull/17) · [四倍速验收用例](../../checks/分段挖掘与击退.md)

|文件|SHA-256|
|---|---|
|[1.1.1](snowfight.zip)|`31877DAC3DCF863D788EF064188B6BEFF551A81A0328DD44D5E8A2724FDC0951`|
|[1.1.0](../1.1.0/snowfight.zip)|`810A5BC53AAD9C29908180A0D610FB0EA3AA14FB922A278E21885A8B600C687C`|

对应原服包与 1.1.0 归档摘要一致。相对原件仅修改 manifest.version 与 arena.cover.holdTicks，8 → 2。第一片也有耗时，按住左键持续挖掘，松手取消剩余进度。上下层均每片得 2 枚。击退、库存、场地和终局保持原样。

|表层 + 下层|原有效用时|新有效用时（20 TPS）|
|---|---|---|
|1 + 8|72 tick|18 tick，0.9 秒|
|2 + 8|80 tick|20 tick，1 秒|
|8 + 8|128 tick|32 tick，1.6 秒|

## 离线验证

Java 25，实际 rc.11 核心 435f851b66cede4e3b2ba5e6725fd9186d4418f0。以游戏目录为工作目录，$core 指向已构建的主工程。

```powershell
$dist = "$core/dist/0.1.0-rc.11"
$cp = "$dist/smallgame-0.1.0-rc.11.jar;" + (Get-Content "$core/.local/server.cp" -Raw).Trim()
javac -encoding UTF-8 -proc:none -cp $cp -d checks/build checks/RevisionCheck.java checks/DigSpeedCheck.java checks/SnowFightCheck.java
java -ea -cp "checks/build;$cp" io.github.jiaotianjian67.smallgame.DigSpeedCheck
java -ea -cp $cp "$core/scripts/VerifyPreviousPacks.java" releases/1.1.1
java -ea '-Dsnowfight.version=1.1.1' -cp "checks/build;$cp" io.github.jiaotianjian67.smallgame.SnowFightCheck "$dist/TNTRun.zip" "$dist/ColorParty.zip"
```

各项退出码 0。实际加载器读取 ZIP，核对四文件和摘要，逐人数 2–16 人共 120 种场地组合，测试库存、同名更新、修订锁定、坏包和回退。DigSpeedCheck 调用核心 DigProgress.stage 检查 1–8 片表层各自完整挖穿流程的每个 tick，模拟写入与收益。未用模拟计时替代真实操作测量。

## 原服验收与回退

原服在 rc.12 上于 22:10:38 开启 snowfight:1，Started 摘要与 1.1.1 ZIP 完全一致。在服核心 SHA-256 为 C6D7FCEAF06B208CBCF7ED7169F0BB9DBD94DCD01D964A9132A4399AC022A8B4。以同摘要 JAR 重跑计时、加载、共存和同名回退检查均退出 0。

进入游戏后选第 1 格木铲，瞄准雪面按住左键。以下为同局剩余 102 秒时的双端截图。增强端正在采集，可见裂纹与 16 + 2 枚雪球，原版此帧未挥铲，持有 8 枚。单帧不用于推算速度。每片 2 tick 来自核心计时检查，未在本轮单独试听破坏音效。

|原版|增强端|
|---|---|
|![原版同局](screenshots/digging-SGVanilla.png)|![增强端采集](screenshots/digging-SGEnhanced.png)|

同名更新前由主对话协调，核对服内编辑后将旧包备份到加载目录外。同名替换并执行 /sg reload，核对新房 Started 摘要。已占座房间保持旧速度。退回时恢复 1.1.0 同名原件后重载。rc.11 及 rc.12 均无需为此更换核心。
