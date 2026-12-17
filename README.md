# SmallGame 0.1.0-rc.40

Minecraft Java 26.1.2 的 Fabric 小游戏平台。服主通过一个核心 JAR 在线装载玩法 ZIP。玩家可用纯原版进入，与安装相同 JAR 的增强客户端同局。

**仅用于独立测试服和测试角色。** 进入房间时会暂存并清空背包，快照位于内存。进程崩溃、强杀、断电可能造成物品或世界数据丢失。不要在正式生存世界使用。

## 候选与原服试玩

rc.40 全部游戏支持[房间 PvP 开关](docs/server/platform.md#房间-pvp)，新房默认禁止。

rc.39 开场使用 [24 条镜头轨迹](docs/server/presentation.md#rc13-开场镜头)，空中倒计时恢复第一人称与玩家互见。

rc.38 支持[分阶段换材质与混铺](docs/packs/format.md)。部署状态以本地验收记录为准。

rc.9 提供[大房间、动态半径、采集与多槽道具](docs/packs/format.md#rc9-人数半径表与分层采集)。原服已部署 rc.13，提供[开场环绕](docs/server/presentation.md#rc13-开场镜头)、[双人局继续挑战](docs/game/gameplay.md#rc13-双人局)和[批量采集](docs/packs/format.md#rc13-每次采集片数)，提供[持续采集、位置距离阶段](docs/packs/format.md#rc11-分段采集与距离阶段)和公共击退调整。试玩包为雪球大战 1.2.0、色盲派对 1.0.2 candidate-03、TNT Run 1.0.2。双端试玩范围见 [HANDOFF](HANDOFF.md)。

rc.8 调整公共回合地板的保留格分布，消除 17×17 的固定安全点。沿用原有 ZIP 和网络协议。查看[生成规则](docs/game/rules.md)及本版实测范围。

rc.7 修复跨格踩踏，支持[管理员方圆转换](docs/packs/format.md#rc7-方形与圆形场地转换)。原版已生存时间在快捷栏上方，倒计时仍在顶部。结束时查看全屏提示和聊天战报，点击详细战报或输入 /sg report 查看详情。保留 rc.6 大厅布局。

rc.5 新增[散点轮换、连色概率、按轮补给起点及分模式安全格](docs/packs/format.md#rc5-回合扩展)。rc.4 支持[圆形场地、踩踏音效及无回合定时道具](docs/packs/format.md#rc4-圆形场地与定时道具)。两个随附 ZIP 维持 1.0.1，需由包作者显式接入新能力。

专用服加载玩法后默认进入大厅模式。非比赛时右键第 1 格指南针，比赛时右键第 9 格。物品均为客户端投影。原版仍能打开本地背包，服务器拒绝操作。增强端更新到同版后拦截背包界面。大厅模式也限制使用物品、破坏、攻击和实体交互。混合用途服务器可用 JVM 参数 `-Dsmallgame.serverLobby=false` 将限制和指南针缩到游戏大厅和房间内。

本机固定试玩服沿用 127.0.0.1:25585 和 .local/server/world，无需重新初始化。后续使用脱敏文字验收记录，不再采集截图或制作图文报告。从 rc.1 升级时先停服备份、替换 JAR，再同名替换两个示例 ZIP。自行编辑过的包先比对内容，旧包可保留。

## 项目协作

[开发入口](START_HERE.md) · [旁路对话](CONTRIBUTING.md) · [游戏包开发](GAMEPACK_GUIDE.md) · [Issue 规范](ISSUE_POLICY.md) · [PR 规范](PR_POLICY.md) · [发布规范](RELEASE_POLICY.md)

## 快速安装

1. 准备新测试世界或可完整还原的副本，停服备份整个世界及 mods。使用 Java 25、Fabric Loader 0.19.3、Fabric API 0.154.0+26.1.2。将 Fabric API 与 smallgame-0.1.0-rc.38.jar 放进服务端 mods，勿保留多份核心。启动服务器。
2. 无需安装游戏包即可执行 `/sg` 查看空大厅。管理员执行 `/sg init`，仅在预注册空白维度启用场地。每款玩法独占一个维度，四个房间各有准备平台和独立比赛区域。默认 8 个可分配维度，映射保存在世界目录。
3. 将 TNTRun.zip 原样放入 `<世界目录>/smallgame/packs/`。不是模组目录，也无需解压。管理员执行 `/sg reload`，等待回复。执行 `/sg status` 查看加载情况。
4. 一位玩家使用原版 26.1.2，另一位安装上述 Loader、Fabric API 和同一 SmallGame JAR。无需专门资源包。两人通过 `/sg` 查看玩法并选同一房间，也可执行 `/sg join tntrun:1`。在准备区右键第 5 格或在原版背包点击准备物品或执行 `/sg ready`。
5. 进入游戏前可以 `/sg unready` 中止倒计时。Esc 关闭菜单后用 `/sg` 重开。增强端按 G 打开首页，再点当前房间查看操作。使用 `/sg leave` 申请离开，比赛中需点击确认或执行 `/sg confirm`，也可用 `/sg cancel` 取消。结算后可再玩或返回。
6. 保持两端在线，放入 ColorParty.zip，执行 `/sg reload`。从大厅选色盲派对，或用 `/sg join colorparty:1`。两人全准备后开始。观察目标羊毛、轮次、逐轮缩短的倒计时和地板恢复。

## 指令与维护

游戏内 `/sg help`、`/sg help 2` 等按权限分页。管理员通常为权限等级 3 及以上的 OP 或控制台。根目录[指令树](指令树.md)按两个示例生成，世界内 `smallgame/指令树.md` 在启动和目录更新时生成，列全量指令和当前玩法房号。不要直接编辑生成文件。

```text
/sg edit tntrun set arena.layers 6
/sg edit tntrun set arena.spacing 5
/sg edit tntrun set views.title "疾跑挑战"
/sg edit tntrun validate
/sg edit tntrun save
```

层数可设 1–16，恢复默认用 `/sg edit tntrun set arena.layers "players * 2"`。层顶间距 4–7 格。每条命令等上一条返回后再执行。修改已有的 manifest、arena、rules、views 字段或数组，数字不带引号，文本用 JSON 双引号，数组下标从 0 起。草稿按包共享，重启丢失。放弃草稿用 `/sg edit tntrun discard`。保存前检查磁盘修订，备份至同目录 .zip.bak。热更新只影响新房，旧房清空前继续使用原修订。

## 回退与已知限制

- 包级回退可用原始 ZIP 或 .bak 覆盖同名 ZIP，再执行 `/sg reload`。坏包只在当前进程保留旧修订，重启前必须修好磁盘文件。停用时把 ZIP 移出目录并重载。
- 平台回退先让玩家退出，正常停服，恢复成套世界备份和原 mods 后重启。首版没有跨进程恢复。遇到场地隔离时保留日志并恢复测试备份，避免直接将损坏区域重新开放。
- 建场和清理同步运行，观察到单 tick 平台耗时峰值约 67 ms。当前环境未完成所有 GUI 缩放、真人鼠标操作、拒绝外部资源包和公网认证测试。

开发者入口为 [START_HERE.md](START_HERE.md)，复测和限制见 [HANDOFF.md](HANDOFF.md)。本地交付位于 dist/0.1.0-rc.38，详见其中的验证记录。
