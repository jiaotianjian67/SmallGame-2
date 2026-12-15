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

由主对话协调，核对服内编辑后将旧包备份到加载目录外，同名替换并执行 /sg reload，核对新房 Started 摘要。已占座房间保持旧速度。退回时恢复 1.1.0 同名原件后重载。rc.11 无需更换核心。新版实机时序、裂纹可见性和声音待核对。
