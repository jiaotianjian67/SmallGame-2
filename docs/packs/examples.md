# 两个独立示例

[01 游戏包与扩展管理](INDEX.md) · 实施状态见 [交接](../../HANDOFF.md)

作者按 [格式](format.md) 建包，先放入空白隔离服，检查校验和帮助、原版与增强表现、重置及预算。服主审核后备份旧 ZIP，再在本服重载。首版用人工审核，暂不提供上传市场。

TNTRun.zip 声明多层地板，脚下命中后按位置去重、播放原版粒子、延迟移除，越过底界淘汰。ColorParty.zip 声明彩色地板，抽取在场目标，倒计时到期移除不匹配方块，留出坠落期，再补地和缩短时间。两包用同一存活排名策略。修改标题、字段顺序和按钮绑定后重载，旧房不变，新房反映修改。

## 首版参数（由 ZIP 声明）

两包均为 2～8 人。当前开发版公共房全员准备后默认倒计时 7 秒，满员缩短至 3 秒，场地就绪后保留完整最后 3 秒。TNT Run 层数为参赛人数 × 2，即 2 人 4 层、5 人 10 层、8 人 16 层。踩踏后 8 tick 移除。色盲派对使用六色，首轮 6 秒，每轮缩短 0.5 秒，最低 2 秒。错误地板消失后保留 2 秒坠落期，允许跳跃自救，以实际跌出边界为准。两包均在同 tick 全灭时无人获胜。

## 生成与在线编辑

在仓库根目录执行 `./gradlew.bat packTNTRun packColorParty`，或在 PowerShell 使用 `./scripts/Build-Packs.ps1`。两种实现的 ZIP 元数据可能不同，同一轮测试需固定一种构建方式并记录产物 SHA-256。

先将 build/packs/TNTRun.zip 复制到本世界的 smallgame/packs 目录。执行 /sg reload，再执行 /sg game tntrun。保持连接，加入 ColorParty.zip，再次重载并核对 /sg help 和 /sg game colorparty。不要把游戏 ZIP 放进 mods 或 datapacks。

以下操作会在保存后影响新房间。每条命令等待服务端回复再进行下一条。允许替换整个组件数组，字段顺序即显示顺序。

```text
/sg edit tntrun set arena.layers "players * 2"
/sg edit tntrun set rules.events.0.actions.0.delay 12
/sg edit tntrun set manifest.countdown 6
/sg edit tntrun set views.title "疾跑挑战"
/sg edit tntrun set views.fields [{"id":"time","label":"时间"},{"id":"alive","label":"人数"},{"id":"target","label":"目标"}]
/sg edit tntrun set views.buttons.0.action "room"
/sg edit tntrun validate
/sg edit tntrun save
```

验证旧局延迟仍为 8 tick、视图保持旧版，新房为 12 tick 且标题与按钮变化。回退时先保留需排查的包，再用同名备份覆盖 ZIP 并执行 /sg reload。

示例 1.0.1 使用[格式 1 的附加能力](format.md)。TNT Run 默认按人数乘二分层，沙子和沙砾混铺，每层有 TNT 底，表面间隔 5 格。固定六层和调整间距可依次使用 `/sg edit tntrun set arena.layers 6`、`/sg edit tntrun set arena.spacing 6`、validate、save。色盲派对声明目标投影，双端使用前八格显示本轮安全羊毛。
