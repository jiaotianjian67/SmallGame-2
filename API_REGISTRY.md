# 当前接口和能力清单

## 挂件名册

世界 smallgame/player-roster.txt 保存有效 Java 名，按大小写无关去重。首次从世界玩家数据与 usercache 交集及现有战绩补录。仅向已握手且声明 smallgame:players_v1 的增强端单向发送，每连接每 4 刻最多一批 64 个名字，携带起始偏移及后续批次标记。断开时清空接收缓存，新连接从头同步。不接受客户端上报名单。

## #264 轮换猜题开发接口

显式 Packs(root,true,true) 验证，线上两参入口关闭。新增 rules:rotation、rules:answers、chat:room_guess，完整依赖见 GuessPlan.REQUIRED。沿用四文件和 plots 预算，依赖唯一的主题提供包，按共享 topics 的 revision 和 Gson 紧凑 JSON SHA-256 锁定，引用启用题 ID 或 local 增补。GuessPlan.read 在依赖组件校验时检查答案冲突、五段提示和各池最少 17 个不同组。字段样例见 GuessCheck.fixture。最多 1024 题，别名、近似、排除上限分别 32、16、16。

每局在服务端线程创建独立 GuessRound，注入历史建造顺序及上局首位。轮次与私选 token 绑定当前实例。先 advance，再检查 canBuild。只向本人展示 prompt，board 用于公开信息。宿主必须取消原始聊天事件，仅向 chat 返回的接收者发送系统消息，空列表也禁止回落到公共聊天。每 15 刻一次，最多 96 码点。CLEAN 阶段由宿主撤权、复原完成后以当前轮号调用 cleaned，取消时 cancel。results 的 elapsed 为累计有效耗时，按命中数相同时比较。

0.3.0-dev.6 #234 #205 #207 新增 [rules:role_field](docs/server/world.md#大型身份副本)。

0.3.0-dev.5 #207 #209。开发核新增 [rules:role_pursuit](docs/server/world.md#身份赛追踪)，支持延迟发剑、末段追踪、飞刀扣金和原投影标题。已随 rc.14 接入。

0.3.0-dev.4 #232 #210。身份模式可选 rules:role_environment，rules.json 顶层 environment.waterDeath 为私发提示（1–48 字符），blockUse=false 禁止方块和设施交互。默认不启用水淘汰且允许原设施。地图可配 maps/<地图ID>.water，UTF-8 每行局部 x y z level（原版水等级 0–15），192 KiB、8192 格、合计最多 65536 格，不能重叠建筑、出生、观战、拾取和设施点及其上方两格。仅在声明遇水淘汰的房间加入静态水格。

先查下表，再查[需求池](project/API_REQUESTS.md)和对应 Issue。实际可用范围由加载器和运行时代码决定。下方历史分段保留原始契约。

0.2.0-rc.4 新增 [#167 动态外围与模块包边](docs/server/world.md#外围装饰的三种用法)，读取实际 Board，复用投影、预览、场地租约和恢复日志。管理员配置，不新增 ZIP requires。

0.2.0-dev.17 开发中，#204 / #209 仅提供服务端 MapMarkers 与 MapVote 离线入口。mapPool 尚未登记为可加载能力，禁止依赖它发包。#205–207、#210–213 待接入。

0.2.0-dev.18 #204–207 开发核支持 arena:map_pool、rules:private_roles、items:ground_drops 三项联合声明，复用 core:1、room:modes、room:large。仅加载、人数、身份与结算离线可验，未绑定安全地图的房间禁止进入。未计入交付统计。

<!-- usage:start -->
## 0.3.0-rc.16 接口复用统计

交付 11 款，已实现 91 项，跨游戏复用 9 项，单游戏使用 78 项，未使用 4 项。

按候选 ZIP 的 `requires` 去重计数，含基础能力，不统计可选项、运行次数或无需声明的框架行为。未写全版本号的首版为 0.1.0 系列。计划含按玩法推定的候选项，在研状态依据[登记数据](scripts/Interfaces.csv)，均不计入使用量。

未使用接口　rules:exclude_previous、items:timed、rules:landing_life、rules:zone_terrain

### 按游戏查找

|游戏 ID|复用接口|仅本游戏声明|
|---|---|---|
|blockhide|arena:enclosure、core:1、room:large、room:modes|arena:expanded_enclosure、arena:large_enclosure、items:role_tools、rules:free_look、rules:scored_capture、rules:search、views:disguise、views:extended_shapes|
|blockrain|arena:circle、arena:radius_steps、core:1、room:large、rules:survival_goal|effects:zone_materials、effects:zone_projection、rules:zones|
|colorparty|core:1、items:knockback_snowball、room:modes|arena:material_stages、arena:patterns、arena:scatter、arena:shape_pool、arena:size_steps、items:repeat_from、room:sparse_stages、room:target_distance、rules:repeat_chance、views:hotbar|
|doghunt|arena:enclosure、core:1、room:modes|room:target_profiles、scores:events、targets:agility、targets:armor、targets:capture、targets:effects、targets:events、targets:feedback、targets:pick、targets:self_status、targets:species、targets:wander、targets:wolf|
|dropzone|core:1、room:large、room:modes|arena:landing、arena:seat_seals、rules:landing、rules:landing_capture、rules:landing_health、rules:landing_penalty、rules:mixed_landing|
|hotpotato|arena:circle、arena:radius_steps、core:1、room:large、room:modes|arena:inner_margin、items:holder_speed、rules:holder_reach、rules:ownership、rules:transfer_assist|
|luckypillars|core:1、room:large、room:modes、rules:survival_goal|arena:islands、arena:pillars、items:building、items:rewards、items:storage、items:supply、items:supply_events、rules:rising_lava、rules:survival_curve|
|paintwar|core:1、room:modes|arena:territory、items:area_tools、items:floor_tool、rules:area_events、rules:territory、rules:territory_expansion|
|shadowmanor|core:1、room:large、room:modes|arena:map_pool、items:ground_drops、rules:private_roles、rules:role_environment、rules:role_field、rules:role_pursuit|
|snowfight|arena:circle、arena:radius_steps、arena:underlay、core:1、items:knockback_snowball、room:large、room:modes|arena:cover、arena:cover_terrain、arena:harvest_base、arena:large_cover、arena:segmented_cover、items:field_pickups、items:loadout、rules:finish_on_last_alive|
|tntrun|arena:circle、arena:underlay、core:1、items:knockback_snowball、room:modes|effects:step_sound、items:double_jump_feather、items:retained_pool|

### 按接口查找

|接口或申请|功能|首版|状态|游戏数|已使用游戏|计划复用|
|---|---|---|---|---:|---|---|
|core:1|基础包格式与运行契约|rc.1|已实现|11|blockhide、blockrain、colorparty、doghunt、dropzone、hotpotato、luckypillars、paintwar、shadowmanor、snowfight、tntrun|—|
|arena:underlay|场地下层联动撤板|rc.2|已实现|2|snowfight、tntrun|—|
|views:hotbar|目标物品快捷栏提示|rc.2|已实现|1|colorparty|—|
|arena:patterns|目标格布局图案|rc.3|已实现|1|colorparty|—|
|rules:exclude_previous|排除上一轮目标|rc.3|已实现|0|—|—|
|room:modes|房间模式切换|rc.3|已实现|10|blockhide、colorparty、doghunt、dropzone、hotpotato、luckypillars、paintwar、shadowmanor、snowfight、tntrun|—|
|items:knockback_snowball|击退雪球|rc.3|已实现|3|colorparty、snowfight、tntrun|—|
|arena:circle|圆形场地|rc.4|已实现|4|blockrain、hotpotato、snowfight、tntrun|paintwar|
|effects:step_sound|踩踏音效|rc.4|已实现|1|tntrun|—|
|items:timed|定时道具发放|rc.4|已实现|0|—|—|
|items:double_jump_feather|二段跳羽毛|rc.4|已实现|1|tntrun|—|
|arena:scatter|分散目标格|rc.5|已实现|1|colorparty|—|
|rules:repeat_chance|目标重复概率|rc.5|已实现|1|colorparty|—|
|items:repeat_from|按轮次重复发放|rc.5|已实现|1|colorparty|—|
|room:sparse_stages|分阶段减少安全格|rc.5|已实现|1|colorparty|—|
|room:large|扩展房间人数|rc.9|已实现|7|blockhide、blockrain、dropzone、hotpotato、luckypillars、shadowmanor、snowfight|—|
|arena:radius_steps|按人数调整半径|rc.9|已实现|3|blockrain、hotpotato、snowfight|paintwar|
|arena:cover|覆盖层采集|rc.9|已实现|1|snowfight|—|
|items:loadout|工具与初始装备|rc.9|已实现|1|snowfight|—|
|arena:segmented_cover|分段采集覆盖层|rc.11|已实现|1|snowfight|—|
|room:target_distance|分阶段目标距离|rc.11|已实现|1|colorparty|—|
|arena:inner_margin|场地安全内缩|rc.14|已实现|1|hotpotato|—|
|rules:ownership|限时归属与转交及分档警示音 #181|rc.14|已实现|1|hotpotato|—|
|items:holder_speed|持有者速度|rc.14|已实现|1|hotpotato|—|
|rules:zones|多批预警与落点判定|rc.35|已实现|1|blockrain|—|
|effects:zone_projection|房内预警投影|rc.35|已实现|1|blockrain|—|
|rules:survival_goal|限时生存与多人终局|rc.35|已实现|2|blockrain、luckypillars|—|
|arena:material_stages|按轮次切换目标材质|rc.38|已实现|1|colorparty|—|
|arena:enclosure|封闭街巷及可达区|rc.41|已实现|2|blockhide、doghunt|—|
|targets:wolf|真实狼生成与逃跑|rc.41|已实现|1|doghunt|—|
|targets:capture|目标捕捉与贡献仲裁|rc.41|已实现|1|doghunt|—|
|scores:events|事件积分与先达判胜|rc.41|已实现|1|doghunt|—|
|targets:effects|捕捉道具效果|rc.41|已实现|1|doghunt|—|
|targets:events|捕捉事件|rc.41|已实现|1|doghunt|—|
|arena:islands|独立柱群与出生点|rc.42|已实现|1|luckypillars|—|
|items:storage|比赛背包隔离与恢复|rc.42|已实现|1|luckypillars|—|
|items:supply|定时权重补给与单件保底 #103|rc.42|已实现|1|luckypillars|—|
|items:building|受控搭建与拆除|rc.42|已实现|1|luckypillars|—|
|rules:survival_curve|生存与加时曲线（#106 固定底线仅缩圈开发中）|rc.42|已实现|1|luckypillars|—|
|items:rewards|有限奖励与能力|rc.42|已实现|1|luckypillars|—|
|arena:size_steps|按开局人数锁定方形边长及安全格密度|rc.43|已实现|1|colorparty|—|
|arena:large_cover|单层大半径采集与起伏|rc.43|已实现|1|snowfight|—|
|effects:zone_materials|按格权重投影与落地声光|rc.43|已实现|1|blockrain|—|
|arena:harvest_base|末段托底分片采集|rc.43|已实现|1|snowfight|—|
|rules:holder_reach|持有者临时触及距离|rc.43|已实现|1|hotpotato|—|
|targets:agility|目标变速与短跳 #145|rc.44|已实现|1|doghunt|—|
|targets:armor|染色狼铠 #146|rc.44|已实现|1|doghunt|—|
|arena:large_enclosure|大型封闭场地 #129|rc.44|已实现|1|blockhide|—|
|arena:landing|跳台与回台 #119|rc.44|已实现|1|dropzone|—|
|rules:landing|穿面封格和尝试结算 #120 #121|rc.44|已实现|1|dropzone|—|
|arena:territory|单层领地与外围出生 #95|rc.44|已实现|1|paintwar|—|
|items:floor_tool|右键地面工具 #84|rc.44|已实现|1|paintwar|—|
|rules:territory|格争用与并列排名 #85 #86|rc.44|已实现|1|paintwar|—|
|rules:search|阵营放行与代理查找 #127 #128|rc.44|已实现|1|blockhide|—|
|views:disguise|观察者伪装与定格 #125 #126 #129|rc.44|已实现|1|blockhide|—|
|items:area_tools|区域道具、图标及探测 #97 #130 #178|rc.44|已实现|1|paintwar|—|
|rules:area_events|互斥事件 #98|rc.44|已实现|1|paintwar|—|
|rules:zone_terrain|受控临时地形 #66|rc.44|已实现|0|—|—|
|targets:pick|双键选取与交互距离 #155|rc.48|已实现|1|doghunt|—|
|targets:wander|多方向漫步与自主跳 #156|rc.48|已实现|1|doghunt|—|
|arena:seat_seals|按席封格 #154|rc.48|已实现|1|dropzone|—|
|rules:landing_penalty|落点失误扣分 #154|rc.48|已实现|1|dropzone|—|
|rules:landing_life|封格和越界免扣命 #154|rc.54|已实现|0|—|dropzone|
|rules:finish_on_last_alive|限时生存剩一人即终局 #170|0.2.0-rc.6|已实现|1|snowfight|—|
|arena:shape_pool|按局固定图案轮廓 #171|0.2.0-rc.6|已实现|1|colorparty|—|
|arena:cover_terrain|分层山脊与可碎冰锥 #172|0.2.0-rc.6|已实现|1|snowfight|—|
|items:field_pickups|动态覆盖层争夺道具 #173|0.2.0-rc.6|已实现|1|snowfight|—|
|rules:mixed_landing|中心命中与脚印重跳 #175|0.2.0-rc.6|已实现|1|dropzone|—|
|rules:landing_health|限时虚拟血量 #177|0.2.0-rc.6|已实现|1|dropzone|—|
|items:retained_pool|多层地板持续道具栏与地图拾取 #169|0.2.0-rc.12|已实现|1|tntrun|—|
|rules:territory_expansion|实际出生格与八邻扩张 #179|0.2.0-rc.11|已实现|1|paintwar|—|
|arena:expanded_enclosure|双档街巷与装饰扩容 #183|0.2.0-rc.11|已实现|1|blockhide|—|
|rules:scored_capture|工具捕捉与个人胜负 #184|0.2.0-rc.12|已实现|1|blockhide|—|
|items:role_tools|阵营一次性道具与烟雾 #185|0.2.0-rc.12|已实现|1|blockhide|—|
|arena:pillars|单格基岩柱和等待区避让 #101|0.2.0-rc.7|已实现|1|luckypillars|—|
|rules:rising_lava|熔岩面和圈外伤害 #106|0.2.0-rc.7|已实现|1|luckypillars|—|
|items:supply_events|单轮随机补给事件 #98|0.2.0-rc.7|已实现|1|luckypillars|—|
|rules:transfer_assist|限时归属传递辅助 #187|0.2.0-rc.8|已实现|1|hotpotato|—|
|rules:landing_capture|限时落点覆盖与实时持有数 #190|0.2.0-rc.10|已实现|1|dropzone|—|
|room:target_profiles|房间目标预设 #191|0.2.0-rc.10|已实现|1|doghunt|—|
|targets:species|受控目标物种 #192|0.2.0-rc.10|已实现|1|doghunt|—|
|targets:feedback|捕捉反馈及有符号计分 #176|0.2.0-rc.10|已实现|1|doghunt|—|
|targets:self_status|捕捉者受控状态 #180|0.2.0-rc.10|已实现|1|doghunt|—|
|arena:map_pool|地图池与席位投票及副本点区 #204 #209 #210|0.2.0-rc.14|已实现|1|shadowmanor|—|
|rules:role_pursuit|身份赛追踪及延迟发剑与投影标题 #207 #209|0.3.0-rc.14|已实现|1|shadowmanor|—|
|rules:role_field|大型身份副本与金块独立抽签及铁剑冷却 #234 #205 #207|0.3.0-rc.14|已实现|1|shadowmanor|—|
|rules:role_environment|身份副本静态水域与禁用交互 #232 #210|0.3.0-rc.13|已实现|1|shadowmanor|—|
|rules:private_roles|私密身份与同刻裁定及替身观战和历史权重 #206 #211 #212 #213|0.2.0-rc.14|已实现|1|shadowmanor|—|
|items:ground_drops|房间受控掉落继承与角色投射 #205 #207|0.2.0-rc.14|已实现|1|shadowmanor|—|
|views:extended_shapes|扩展伪装与装饰外观 #252|0.3.0-rc.15|已实现|1|blockhide|—|
|rules:free_look|定格观察与返回解锁 #253|0.3.0-rc.15|已实现|1|blockhide|—|

### 潜在重复接口

按登记的相近用途分组，仅供查重，是否可替换需核对契约。

- 场地扩容　arena:radius_steps、arena:size_steps、arena:large_cover、arena:territory
- 定时发放　items:timed、items:repeat_from、items:supply
- 封格仲裁　rules:landing、rules:territory、arena:seat_seals、rules:landing_life、rules:mixed_landing、rules:landing_health
- 高台　arena:islands、arena:landing
- 目标检查　targets:capture、rules:search、targets:pick
- 目标重复　rules:exclude_previous、rules:repeat_chance
- 限时事件　targets:events、rules:area_events
- 小镇场地　arena:enclosure、arena:large_enclosure
- 主动道具　targets:effects、items:rewards、items:floor_tool、items:area_tools
<!-- usage:end -->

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
|声明兼容性|format 1、L1、requires 支持项见上方自动统计|optional 不会启用新功能。depends 按包 ID 检查，尚无版本范围。[格式](docs/packs/format.md)|
|分配场地|预注册维度，单游戏 4 房，独立准备区|地板为奇数边长正方形或显式声明的圆形，可用人数算层数。不能在 ZIP 指定任意世界或建筑。[场地](docs/server/world.md)|
|监听事件|start、step、fall、定时器可达的自定义事件名|step 可用 unscheduled 去重。自定义名称不会自动监听 Minecraft 事件。[规则](docs/game/rules.md)|
|触发动作|step 用 erase、particle、sound，fall 用 eliminate。其余按规则使用 choose、timer、increment、removeOthers、restore|每次事件最多安排一个后续计时器，禁止任意脚本和命令。[运行时](docs/game/runtime.md)|
|计算与终局|全局局内整数变量、受限层数公式、lastAlive 或限时 survival、tie 为 none|不能写通用算式、任意判胜函数或自定义排行榜。[示例](docs/packs/examples.md)|
|配置 HUD|target、alive、time、已声明变量，图标、顺序、左右分区、可见条件|增强按钮仅 room、leave，原版按顺序降级。无任意前端脚本或自由画布。[表现](docs/server/presentation.md)|
|在线操作|动态别名、选房、帮助、管理员草稿编辑和重载|编辑已有包字段和数组，无法从空白生成整包。[指令树](指令树.md) 与 [编辑说明](docs/packs/api.md)|

**判定示例**　把踩踏延迟改为 12 tick 可直接改 ZIP。希望玩家进入自定义检查点就保存位置时，现有 step 只提供地板事件，且没有按玩家保存位置及传送动作，需要提出接口需求。

## 核心维护者的接入点

以下为内部 Java 集成接口。ZIP 不能导入 Java 类。签名见 [契约](project/CONTRACTS.md)，目录为 [公共源码](src/main/java/io/github/jiaotianjian67/smallgame) 和 [客户端源码](src/client/java/io/github/jiaotianjian67/smallgame)。

|归属|入口与消费者|建议最低验证|
|---|---|---|
|包加载|Packs.reload、edit → Schema.validate → Api.Pack → Room|verifyPacksCheck，坏包与依赖组回退、旧局固定修订|
|规则与世界|Game.tick → Api.Effects → Arenas，玩家快照由 Arenas 管理|verifyPacksCheck，实服边界、掉线、归还、隔离|
|平台与命令|Routes → SmallGame / Platform → Room、Pages → Vanilla 或 Wire|verifyPlatformCheck，帮助、权限、最后一席及重放|
|增强展示|Wire、Frames ↔ ClientMod，协议 1.0|verifyWireCheck、双端同局、快照缺失、原版回退，[协议](docs/network/protocol.md)|

## 变更记录要求

集成时注明首个支持版本、字段和默认值、失败行为、旧包和旧客户端兼容性、原版替代、测试证据与回退办法。分别判断核心 JAR、协议、格式、玩法版本是否变化。同步修改所属功能文档、示例和受影响的契约。新能力可用前，依赖它的 ZIP 不得标为已兼容当前版本。
