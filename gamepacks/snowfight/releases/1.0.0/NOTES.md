# 雪球大战 1.0.0 · 经典模式验收候选

[任务 #13](https://github.com/jiaotianjian67/SmallGame-2/issues/13) · [Draft PR #17](https://github.com/jiaotianjian67/SmallGame-2/pull/17) · [中文操作图解、安装和回退](../../README.md) · [验收步骤](../../checks/验收.md)

仅将 [snowfight.zip](snowfight.zip) 作为 L1 输入。大小 2490 字节，SHA-256 `056B0FF6E011A206B5EAA3BCC74B704F248DB6D83E132F32D6028A95929DBD73`。使用本地 0.1.0-rc.9 核心 96d8f2056036de6b6e07b17624956e471e91c8d9，JAR 摘要 C396EE7A00715B07B4DAC1D695A049382A757FF27E96837743D72A91682A1C47，契约 077974df8f6f79ab1c380bb413153259ef891354。保留 format 1、协议 1.0。依赖 #14、#15、#16，尚未合入 main。旧核心无法通过重载 ZIP 获得这些能力。

## 离线验证

Java 25.0.1，rc.9 JAR 在类路径首位。下列命令从游戏目录执行，$core 指向已构建 rc.9 的工程，$t 和 $c 分别指向 PR #7 原件及 PR #8 candidate-02 的 ZIP。测试代码不参与游戏运行。

```powershell
$dist = Join-Path $core 'dist/0.1.0-rc.9'
$cp = "$dist/smallgame-0.1.0-rc.9.jar;" + (Get-Content -Raw "$core/.local/server.cp").Trim()
java -ea -cp $cp "$core/scripts/VerifyPreviousPacks.java" releases/1.0.0
javac -encoding UTF-8 -proc:none -cp $cp -d checks/build checks/SnowFightCheck.java
java -ea -cp "checks/build;$cp" io.github.jiaotianjian67.smallgame.SnowFightCheck "$dist/TNTRun.zip" "$dist/ColorParty.zip"
java -ea -cp "checks/build;$cp" io.github.jiaotianjian67.smallgame.SnowFightCheck $t $c
```

- 上述检查退出码均为 0。实际加载器读取交付 ZIP，摘要与四文件内容一致（源码换行按 LF 比较）。2–16 人各 8 个地形种子，验证半径、满铺、1–8 层厚度和相邻差、存活字段及校时。两种共存组合均通过，含损坏文件回退与移出目录。1.0.2 的两个输入摘要前缀分别为 1EF041A1、B29C6C4C。
- 通过包配置构造房间，模拟逐层采集，写入回调检查厚度，调用收益入口检查跨格、满仓、溢出及两房隔离。测试错误槽、6 tick 间隔、16 人各 2 枚在途及超额不扣。验证 2400 tick 超时、单人及同时跌落、断线清空入口、结束去重。没有模拟网络或写入真实世界。
- 首次打包在生成 ZIP 前停止，PowerShell 字符串比较误判 BOM。改用 Ordinal 后重跑成功，归档仅含四个 JSON。后续新版本更新 manifest.version 后运行 checks/Pack.ps1。禁止覆盖本目录。

## 待实机

固定服由主对话协调。先核对无人、服内编辑、备份、配套核心及绑定。开局记录须与上述完整 ZIP 摘要一致。原服连接上限 12，16 人只做离线验证。待核对两端画面和手感、按键预测及投影、实际击退和遮挡、最后一片与支撑同步撤除、跨房、断线恢复、清场重租及性能。待附两端 F2 真实截图。未获实机结果前保持 Draft。
