# 雪球大战 1.1.0 · 分段雪面验收候选

[任务 #13](https://github.com/jiaotianjian67/SmallGame-2/issues/13) · [Draft PR #17](https://github.com/jiaotianjian67/SmallGame-2/pull/17) · [中文操作说明](../../README.md) · [分段挖掘与击退复验](../../checks/分段挖掘与击退.md)

|版本|SHA-256|用途|
|---|---|---|
|[1.1.0](snowfight.zip)|`810A5BC53AAD9C29908180A0D610FB0EA3AA14FB922A278E21885A8B600C687C`|目标 0.1.0-rc.11，待正向验证|
|[1.0.0](../1.0.0/snowfight.zip)|`056B0FF6E011A206B5EAA3BCC74B704F248DB6D83E132F32D6028A95929DBD73`|原服 rc.10 基线与同名回退|

## 相对 1.0.0 的变化

- manifest 更新版本、中文介绍，新增必需能力 `arena:segmented_cover`。继续使用 format 1、L1 和协议 1.0。包 ID、别名和文件名均不变。
- arena.cover 去除 cooldownTicks，改为 lowerLayers=8、holdTicks=8。上层仍为 1–8 片。underlay 保持 minecraft:snow_block，由核心管理支撑及露出的下层雪片。第一片也要花时间，挖掉表层后还有 8 片，最后才贯穿。
- rules、views 未变。每片成功采集得 2 枚，开局 8 枚，最多 112 枚。击退由核心统一决定，不在 ZIP 定义倍数。
- 先备份再更换核心，在新核心上同名替换 ZIP 并重载。回退先恢复 1.0.0 原件，重载并核对新房摘要。若同时退回旧核心须等旧局结束后按平台说明正常停服恢复。仅回退游戏包不会恢复旧击退力度。

## 离线验证

Java 25，使用待测核心 JAR 作为类路径第一项。以下命令在游戏目录中运行，$core 指向对应构建工程。旧核心使用 reject，新核心使用 accept。

```powershell
$version = '0.1.0-rc.10'
$mode = 'reject'
$cp = "$core/dist/$version/smallgame-$version.jar;" + (Get-Content "$core/.local/server.cp" -Raw).Trim()
javac -encoding UTF-8 -proc:none -cp $cp -d checks/build checks/RevisionCheck.java
java -ea -cp "checks/build;$cp" io.github.jiaotianjian67.smallgame.RevisionCheck $mode releases/1.1.0/snowfight.zip
```

rc.10 核心 5d7bd7ce1e9ccc76d775c3798cd3819cebe958c4，实服 1.0.0 摘要与归档一致。RevisionCheck 退出 0，核对新 ZIP 四文件、摘要与允许的字段差异。旧核心冷加载拒绝缺少 arena:segmented_cover 的候选，热更保留旧修订，恢复旧文件成功。SnowFightCheck 在原包下分别与两款内置示例及两款 1.0.2 同目录加载，退出 0。

预检使用开发中 rc.11 的加载、场地、房间与规则源码，独立输出至 checks/build/pre11，缺少的依赖来自 rc.10。RevisionCheck accept 和 SnowFightCheck（-Dsnowfight.version=1.1.0）均退出 0。已覆盖同名替换、占座修订隔离、非法 ZIP 回退、2–16 人与 8 种子、901 个位置从上层到下层再逐片耗尽、库存和终局。预检调用采集回调，不覆盖真实按键时序、世界写入和客户端。仍需配套完整 JAR 复验。

## 待验收

rc.11 加载、同名升级与旧房锁定、双端持续挖掘与松手、裂纹音效、实际击退距离、支撑撤除、清场及重租待核对。未部署，不能将原版实测结果用于本版。
