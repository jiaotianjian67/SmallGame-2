# 雪球大战 1.1.0 · 分段雪面验收候选

[任务 #13](https://github.com/jiaotianjian67/SmallGame-2/issues/13) · [Draft PR #17](https://github.com/jiaotianjian67/SmallGame-2/pull/17) · [中文操作说明](../../README.md) · [分段挖掘与击退复验](../../checks/分段挖掘与击退.md)

|版本|SHA-256|用途|
|---|---|---|
|[1.1.0](snowfight.zip)|`810A5BC53AAD9C29908180A0D610FB0EA3AA14FB922A278E21885A8B600C687C`|0.1.0-rc.11 原服双端验收件|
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

最终验证使用核心 435f851b66cede4e3b2ba5e6725fd9186d4418f0，rc.11 JAR 的 SHA-256 为 6E9BD8C42FA059A11B4073A2F4A4CD433E67EAA7C22BE2D760D9A4C5E9547F4C。用 rc.11 和 accept 重跑上方命令，再执行以下命令。所有检查退出码均为 0。

```powershell
$dist = "$core/dist/0.1.0-rc.11"
$cp = "$dist/smallgame-0.1.0-rc.11.jar;" + (Get-Content "$core/.local/server.cp" -Raw).Trim()
javac -encoding UTF-8 -proc:none -cp $cp -d checks/build checks/SnowFightCheck.java
foreach ($v in '1.0.0','1.1.0') {
    java -ea -cp $cp "$core/scripts/VerifyPreviousPacks.java" "releases/$v"
    java -ea "-Dsnowfight.version=$v" -cp "checks/build;$cp" io.github.jiaotianjian67.smallgame.SnowFightCheck "$core/build/packs/TNTRun.zip" "$core/build/packs/ColorParty.zip"
}
java -ea '-Dsnowfight.version=1.1.0' -cp "checks/build;$cp" io.github.jiaotianjian67.smallgame.SnowFightCheck "$dist/TNTRun.zip" "$dist/ColorParty.zip"
```

两版本各测 2–16 人 × 8 个地形种子、库存、投掷额度、胜负、损坏文件回退与卸载。1.1.0 的 901 个位置均从上层切换到下层并逐片耗尽。两版本分别搭配内置 1.0.1 和 rc.10 时的两款 1.0.2 做共存检查。另用 rc.11 交付的两款包验证 1.1.0 共存。新旧房锁定与同名回退在隔离目录执行。

## 主对话原服取证

固定服 127.0.0.1:25585，1.1.0 游戏包提交 242098830b7e159dde42a8fb12970d419ba8982a。[双端 F2 对照](../../README.md#按住左键时的裂纹)已复核。截图下方的保存提示来自连续取图，未覆盖目标方块。

- 表层厚度 1、2、8 片分别需 9、10、16 次成功采集。可见裂纹，松手与切槽能中断，下层最后一片可站立，耗尽后撤去支撑并落台。观测端两局分别收到 25 和 20 次破坏音效包。未主观试听。
- #19 单独使用平坦雪面做对照。每版原版、增强端各投 3 次，水平位移从约 1.785 格增至 5.368 格，约 3.007 倍，生命值保持 20。该结果不代表在坡面、移动、碰撞或边界限位下每次都移动相同距离。
- 16 人仅离线。尚未在本包实机逐项重验跨房、满载、各游戏副手的位移比例和全部结算入口。远端 main 仍需集成所依赖的公共核心，保留 Draft。
