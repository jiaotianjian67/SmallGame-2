# 当前接口和能力清单

核对目标 0.1.0-rc.14。下列为已实现能力索引。新增提案见 [需求池](API_REQUESTS.md)。本文件不会注册新能力。实际可用范围由加载器和运行时代码决定。

## 0.1.0-rc.14 公共接口 #23–27

arena:inner_margin、rules:ownership、items:holder_speed 见[字段契约](docs/packs/format.md#rc14-限时归属与安全内界)。格式与协议不变。

## 0.1.0-rc.11 公共接口 #19–#21

新增 arena:segmented_cover、room:target_distance。[字段契约](docs/packs/format.md#rc11-分段采集与距离阶段)与[公共雪球击退及运行规则](docs/game/runtime.md)。沿用原 format 1 和协议 1.0。核心 435f851b66cede4e3b2ba5e6725fd9186d4418f0。

## 0.1.0-rc.9 公共接口 #14–#16

新增 room:large、arena:radius_steps、arena:cover、items:loadout。[契约及组合示例](docs/packs/format.md#rc9-人数半径表与分层采集)。代码 96d8f2056036de6b6e07b17624956e471e91c8d9，已完成固定服基础双端验收。

## 0.1.0-rc.7 公共框架 #9–#12

[脚底接触](docs/game/runtime.md#脚底接触--rc7)、[方圆转换](docs/packs/format.md#rc7-方形与圆形场地转换)、[计时与结算](docs/server/presentation.md#rc7-消息与结算)、[个人战报](docs/game/gameplay.md#rc7-个人战报)。沿用 format 1 和协议 1.0。内置提示与战报由平台提供，包无需新增字段。

## 0.1.0-rc.5 公共接口 #3 增量

[字段与候选迁移](docs/packs/format.md#rc5-回合扩展)。新增 arena:scatter、rules:repeat_chance、items:repeat_from、room:sparse_stages。核心 2907f499aa0cf2b2e9d33e281f44d04630470455。#8 候选 01 保留原语义，启用新规则须更新 ZIP。

## 0.1.0-rc.4 公共接口 #5

沿用 #3 的模式和雪球。新增 arena:circle、effects:step_sound、items:timed、items:double_jump_feather。见[字段、可复制片段与指令](docs/packs/format.md#rc4-圆形场地与定时道具)。不依赖轮次，首个支持提交 c03cc1805be7e04c76ef221b1037e6a007b7441f。

## 0.1.0-rc.3 公共接口 #3

已实现 [#3](https://github.com/jiaotianjian67/SmallGame-2/issues/3)。按需声明 `arena:patterns`、`rules:exclude_previous`、`room:modes`、`items:knockback_snowball`。参阅[完整 JSON 片段与校验条件](docs/packs/format.md#rc3-回合与房间能力)、[选色规则](docs/game/rules.md)与[房间生命周期](docs/game/runtime.md)。无需更换 format 或自定义网络协议。独立示例仍为 1.0.1。

## ZIP 作者可用的接口

|要做的事|当前可用|主要限制与原始定义|
|---|---|---|
|声明兼容性|format 1、L1、requires 中可识别 core:1、arena:underlay 和 views:hotbar|optional 不会启用新功能。depends 按包 ID 检查，尚无版本范围。[格式](docs/packs/format.md)|
|分配场地|预注册维度，单游戏 4 房，独立准备区|地板为奇数边长正方形或显式声明的圆形，可用人数算层数。不能在 ZIP 指定任意世界或建筑。[场地](docs/server/world.md)|
|监听事件|start、step、fall、定时器可达的自定义事件名|step 可用 unscheduled 去重。自定义名称不会自动监听 Minecraft 事件。[规则](docs/game/rules.md)|
|触发动作|step 用 erase、particle、sound，fall 用 eliminate。其余按规则使用 choose、timer、increment、removeOthers、restore|每次事件最多安排一个后续计时器，禁止任意脚本和命令。[运行时](docs/game/runtime.md)|
|计算与终局|全局局内整数变量、受限层数公式、lastAlive 或限时 survival、tie 为 none|不能写通用算式、任意判胜函数或自定义排行榜。[示例](docs/packs/examples.md)|
|配置 HUD|target、alive、time、已声明变量，图标、顺序、左右分区、可见条件|增强按钮仅 room、leave，原版按顺序降级。无任意前端脚本或自由画布。[表现](docs/server/presentation.md)|
|在线操作|动态别名、选房、帮助、管理员草稿编辑和重载|编辑已有包字段和数组，无法从空白生成整包。[指令树](指令树.md) 与 [编辑说明](docs/packs/api.md)|

**判定示例**　把踩踏延迟改为 12 tick 可直接改 ZIP。希望玩家进入自定义检查点就保存位置时，现有 step 只提供地板事件，且没有按玩家保存位置及传送动作，需要提出接口需求。

## 核心维护者的接入点

以下为内部 Java 集成接口。ZIP 不能导入 Java 类。签名见 [契约](CONTRACTS.md)，目录为 [公共源码](src/main/java/io/github/jiaotianjian67/smallgame) 和 [客户端源码](src/client/java/io/github/jiaotianjian67/smallgame)。

|归属|入口与消费者|建议最低验证|
|---|---|---|
|包加载|Packs.reload、edit → Schema.validate → Api.Pack → Room|verifyPacksCheck，坏包与依赖组回退、旧局固定修订|
|规则与世界|Game.tick → Api.Effects → Arenas，玩家快照由 Arenas 管理|verifyPacksCheck，实服边界、掉线、归还、隔离|
|平台与命令|Routes → SmallGame / Platform → Room、Pages → Vanilla 或 Wire|verifyPlatformCheck，帮助、权限、最后一席及重放|
|增强展示|Wire、Frames ↔ ClientMod，协议 1.0|verifyWireCheck、双端同局、快照缺失、原版回退，[协议](docs/network/protocol.md)|

## 变更记录要求

集成时注明首个支持版本、字段和默认值、失败行为、旧包和旧客户端兼容性、原版替代、测试证据与回退办法。分别判断核心 JAR、协议、格式、玩法版本是否变化。同步修改所属功能文档、示例和受影响的契约。新能力可用前，依赖它的 ZIP 不得标为已兼容当前版本。
