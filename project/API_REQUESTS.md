# 接口需求池

正式申请使用 [API Issue](https://github.com/jiaotianjian67/SmallGame-2/issues/new?template=api_request.yml)，本表仅留作离线草稿。以下示例不分配任务、不承诺版本。现有能力看 [清单](../API_REGISTRY.md)。

|编号|能力和使用场景|提出方 / 依赖任务|状态|目标版本|契约 / 验证证据|
|---|---|---|---|---|---|

## 提交一条需求

旁路对话按[直接交接流程](../CONTRIBUTING.md#旁路直接同步主对话)先查重复用或创建 API Issue，再把链接及以下内容直接发送给主对话，由主对话协调后续状态。同一能力被多个玩法需要时，共用一项并列出所有调用方。

```text
需求名称和来源游戏
原旁路对话地址及接口就绪后的续做事项（仅随本地消息发送，对话地址不贴入 Issue）
基线版本、包 ID、分支或文件位置
最小复现和玩家应看到的行为
已尝试的现有组合及具体缺口
建议的通用事件、条件或动作，参数类型、单位、默认值、触发时机
状态归属、可见范围、权限、每 tick 上限、越界及失败处理
原版路径、增强端差异、旧包和旧客户端如何处理
涉及核心 / 协议 / 格式 / 游戏包中的哪些项，是否需要重启
至少一个成功场景、一个拒绝场景、一项回归及回退方法
不依赖新能力仍可完成的部分
```

## 决策与跟踪

接口验证通过后，主对话按[双向交接流程](../CONTRIBUTING.md#接口完成后回传旁路)通知依赖此接口的原旁路，明确可续做事项和仍需验收的部分。

1. 待评估。能用现有能力表达时，写明组合和示例后关闭。可接受的体验变化由用户决定。
2. 待确认。需要新能力时先定最小契约、调用方、加载等级和测试范围。重大改动交用户确认。未指定版本保持待定。
3. 已确认。把明确授权的实现范围写入 [任务表](PARALLEL_TASKS.md)，分配源码与测试归属，依赖方先用样例对照，不依赖未交付的生产能力。
4. 待验收。集成后复核两个原有示例、目标玩法、旧包和混合客户端。通过后更新清单和首个支持版本，记录验证提交。失败回到实现或评估，延期或拒绝则写明原因。

## 填写示例 · 未立项

某跑酷玩法希望落入区域时记录检查点。现有 step 只能对脚下地板安排移除和粒子，无法保存个人进度。先评估有界区域进入事件，再单独评估重生与传送，避免把整款跑酷写入核心。验收要覆盖持续停留只触发一次、离开再进入可重新触发、两个房间互不触发、结束清理和越界拒绝。

## 方圆切换草案 · 待确认，尚无可执行指令

建议在管理员编辑草稿中新增两个互斥入口，适用于兼容的分层场地。沿用 format 1、原有权限和通信协议，无需新增运行时玩法或识别包名。

|拟议指令|转换结果|
|---|---|
|`/sg edit <id> shape square 17`|显式给奇数边长 9–25，写入 size，删除 shape、radius、outerMargin、maxLayers。方形各人数层数须在 1–16。|
|`/sg edit <id> shape circle 16 3 20`|半径 4–16 必填，外扩 0–6 默认 3，层数上限 1–20 默认 20。删除 size，写入 shape=circle 与圆形参数，按需补 arena:circle。|

现有 set 只能修改已有路径，Schema 对两种场地分别限制字段。直接写 shape=square 会被拒绝。半径 16 的直径超过方形边长上限，转换须明确尺寸。方形恢复原水平边界规则，不能沿用圆形外扩。

1. 在当前草稿副本操作，保留层数表达式、间距、材质、底层、模式和其他能力。转方形时建议保留原能力声明并提示最低平台不会因此降低。提示被删除的圆形参数及转换前后各人数的有效层数，避免静默改变层数。
2. 按全部允许人数验证完整包，含层数、预算、图案和能力依赖。圆形专属上限移除后若公式超限，或已有图案与目标场地冲突，给出原因并保留原草稿，不裁剪、不丢弃玩法字段。
3. 通过后只替换草稿。继续用 `/sg edit <id> validate` 和 `/sg edit <id> save` 备份并热加载，保存前可用 discard 放弃。已占座房间继续锁定原修订。切回圆形需明确参数，旧值可从备份找回。
4. 验收覆盖旧方形包往返、圆形包往返、边界值、越权、失败无副作用、并发编辑、未清空房间与回退。游戏包作者应使用形状中性的介绍，1.0.2 目前写明圆形，核心不自动重写文案。

## rc.54 对照更新

复查上一轮 104 项编号，后续新建的 #163 属于 0.2.0。下表为 rc.52 时的记录，状态更新如下。

- #29、#141、#92 的代码与实测范围见 HANDOFF 的 rc.53。真实弱网、真人连续操作未验，不能按端到端验收关闭。
- #108 已核 11 项计数、五档定时抽取、奖励提示合并、原因和临时个人战报，重连按原期限恢复。rc.53 幸运之柱真实双端命令辅助结算均收到四行计数。实际断线恢复与同刻多奖励表现待复核。
- #152、#154 已接极限跳水 1.0.1，#155、#156 已接疯狂抓狗 1.2.0。高延迟换边、极限距离点击与密集诱导仍待验。#66 现为独立开发夹具，当前天降方块不启用堆积坍塌。
- #6 的旧人数层数要求由 #91 后续六层、层距七替代；#139 的三格由 #143 四格替代。测试统一不采集截图。功能已经接入的历史工单还需按对应 Draft、验收条件和发布状态分别处理。

## 开放 Issue 对照 · 2026-12-18

接手时 103 项，新增 #160，共 104 项。按问题主题对照源码、独立包、历史提交或测试入口。表内入口只说明存在对应实现或相关模块，原提案中的每个参数、限制和验收场景仍以实际契约为准。没有自动关闭 Issue，也没有把尚未合入的 Draft 当成正式发布。

优先复验 #29 持续换格采集、#92 高延迟撤板。#108 的多计数战报与分级反馈尚未核全。#66、#154、#155、#156 已具备核心能力，当前十包没有声明对应新字段，需单独验收旁路修订。#139 的旧距离要求由 #143 更新。

|Issue|主题|核对入口|覆盖范围或待办|
|---|---|---|---|
|[#1](https://github.com/jiaotianjian67/SmallGame-2/issues/1)|旁路提示词授权|docs/1-gamepack-prompts、107f733|旁路模板见独立分支，未据此判定已合入|
|[#3](https://github.com/jiaotianjian67/SmallGame-2/issues/3)|地板图案与模式道具|RoundLayouts、RoundMaterials、TargetDistance|图案、距离与材质规则|
|[#4](https://github.com/jiaotianjian67/SmallGame-2/issues/4)|色盲派对模式|dist/0.1.0-rc.52|十包原始修订纳入兼容回归，玩法验收仍独立|
|[#5](https://github.com/jiaotianjian67/SmallGame-2/issues/5)|TNT Run 申请踩踏音效、圆形场地与外圈限位、按存活时间发放道具|ArenaGeometry、TimedArenaCheck、InsetCheck|圆场、层距及边界|
|[#6](https://github.com/jiaotianjian67/SmallGame-2/issues/6)|TNT Run 1.0.1 后续修订：圆形场地、踩踏音效与经典/派对模式|dist/0.1.0-rc.52|十包原始修订纳入兼容回归，玩法验收仍独立|
|[#9](https://github.com/jiaotianjian67/SmallGame-2/issues/9)|rc.7 修复脚底跨格时可静止卡边持续领取道具|ArenaGeometry、TimedArenaCheck、InsetCheck|圆场、层距及边界|
|[#10](https://github.com/jiaotianjian67/SmallGame-2/issues/10)|rc.7 支持管理员在草稿中切换圆形和方形场地|ShapeCheck、0eddf8a|草稿场地切换|
|[#11](https://github.com/jiaotianjian67/SmallGame-2/issues/11)|rc.7 原版生存时间移至 ActionBar，Boss 条仅显示倒计时|Lobby、Pages、Vanilla、ReportCheck|界面已多轮调整，按最新流程验收|
|[#12](https://github.com/jiaotianjian67/SmallGame-2/issues/12)|rc.7 比赛结束先显示标题和可点击战报，按需打开详情|Lobby、Pages、Vanilla、ReportCheck|界面已多轮调整，按最新流程验收|
|[#13](https://github.com/jiaotianjian67/SmallGame-2/issues/13)|雪球大战 SnowFight 1.0.0 支持定时补给雪球、击退落台与存活判胜|dist/0.1.0-rc.52|十包原始修订纳入兼容回归，玩法验收仍独立|
|[#14](https://github.com/jiaotianjian67/SmallGame-2/issues/14)|按开赛人数确定圆形半径并支持最多 16 名参赛者|Cover、Loadout、CoverCheck|表层与分片采集|
|[#15](https://github.com/jiaotianjian67/SmallGame-2/issues/15)|单层起伏表面按厚度逐层采集，耗尽后形成贯通缺口|Cover、Loadout、CoverCheck|表层与分片采集|
|[#16](https://github.com/jiaotianjian67/SmallGame-2/issues/16)|虚拟工具与多槽消耗品支持开局发放、采集补充和按槽投掷|Cover、Loadout、CoverCheck|表层与分片采集|
|[#18](https://github.com/jiaotianjian67/SmallGame-2/issues/18)|游戏包缺少必需接口时显示核心版本、最低要求和完整中文缺失列表|Schema、CapabilitiesCheck|必需能力和模式约束|
|[#19](https://github.com/jiaotianjian67/SmallGame-2/issues/19)|全平台虚拟雪球命中后水平击退距离提高至约三倍|MatchItems、FlightDisplay、Contact|命中、投射物及受击表现，真人手感待验|
|[#20](https://github.com/jiaotianjian67/SmallGame-2/issues/20)|覆盖层采完后露出分段雪片下层，按住采集并反馈裂纹与破坏音效|Cover、Loadout、CoverCheck|表层与分片采集|
|[#21](https://github.com/jiaotianjian67/SmallGame-2/issues/21)|回合地板按存活玩家位置分阶段提高最近安全格距离|RoundLayouts、RoundMaterials、TargetDistance|图案、距离与材质规则|
|[#22](https://github.com/jiaotianjian67/SmallGame-2/issues/22)|烫手山芋 Hot Potato 1.0.0 支持限时传递与逐轮淘汰|dist/0.1.0-rc.52|十包原始修订纳入兼容回归，玩法验收仍独立|
|[#23](https://github.com/jiaotianjian67/SmallGame-2/issues/23)|房间内随机分配有期限的持有状态，支持转移、到期淘汰与退出重分配|Ownership、HolderDisplay、RelayCheck|四格交接按后续要求，保留反馈|
|[#24](https://github.com/jiaotianjian67/SmallGame-2/issues/24)|以无伤害左键点人移交同房状态，限制重放、重叠与回传|Ownership、HolderDisplay、RelayCheck|四格交接按后续要求，保留反馈|
|[#25](https://github.com/jiaotianjian67/SmallGame-2/issues/25)|按持有状态显示个人与同房提示，支持危险阶段和隐藏精确期限|Ownership、HolderDisplay、RelayCheck|四格交接按后续要求，保留反馈|
|[#26](https://github.com/jiaotianjian67/SmallGame-2/issues/26)|圆形场地可选安全内边界，保持同层追逐且避免圆边缺格跌落|ArenaGeometry、TimedArenaCheck、InsetCheck|圆场、层距及边界|
|[#27](https://github.com/jiaotianjian67/SmallGame-2/issues/27)|局内持有状态可选临时移速修正，移交与恢复时撤销|Ownership、HolderDisplay、RelayCheck|四格交接按后续要求，保留反馈|
|[#29](https://github.com/jiaotianjian67/SmallGame-2/issues/29)|按住采集转向相邻格后可能停铲，需松手重按|DigProgress、0adbbc2|按住换格间歇失效仍需自然鼠标复验|
|[#30](https://github.com/jiaotianjian67/SmallGame-2/issues/30)|分段覆盖层支持一次采集两片，按实际移除数量结算收益|Cover、Loadout、CoverCheck|表层与分片采集|
|[#44](https://github.com/jiaotianjian67/SmallGame-2/issues/44)|统一准备区信息、快捷栏与离房结算去向|Lobby、Pages、Vanilla、ReportCheck|界面已多轮调整，按最新流程验收|
|[#46](https://github.com/jiaotianjian67/SmallGame-2/issues/46)|原版准备区指南针与背包点击失效，增强端主动打开误入房间页|Lobby、Pages、Vanilla、ReportCheck|界面已多轮调整，按最新流程验收|
|[#48](https://github.com/jiaotianjian67/SmallGame-2/issues/48)|原版准备菜单布局拥挤，点击准备后鼠标归中|Lobby、Pages、Vanilla、ReportCheck|界面已多轮调整，按最新流程验收|
|[#50](https://github.com/jiaotianjian67/SmallGame-2/issues/50)|原版模式按钮移至容器左下角，增强端房间与成员列表支持滚动|Lobby、Pages、Vanilla、ReportCheck|界面已多轮调整，按最新流程验收|
|[#52](https://github.com/jiaotianjian67/SmallGame-2/issues/52)|精简双端准备信息，增强端自绘按钮及常驻准备侧栏|Lobby、Pages、Vanilla、ReportCheck|界面已多轮调整，按最新流程验收|
|[#54](https://github.com/jiaotianjian67/SmallGame-2/issues/54)|通用房间人数设置、切模式保留准备与增强面板紧凑布局|Room、LargeCheck|人数配置与席位上限，真人满房未测|
|[#56](https://github.com/jiaotianjian67/SmallGame-2/issues/56)|房间人数 1–128 与增强端文字、悬浮提示及导航|Room、LargeCheck|人数配置与席位上限，真人满房未测|
|[#58](https://github.com/jiaotianjian67/SmallGame-2/issues/58)|原版翻页物品残留与增强端过渡、字体和计时|Lobby、Pages、Vanilla、ReportCheck|界面已多轮调整，按最新流程验收|
|[#60](https://github.com/jiaotianjian67/SmallGame-2/issues/60)|原版跨维度大厅点击失效、区域辨识与单物品切模式|Lobby、Pages、Vanilla、ReportCheck|界面已多轮调整，按最新流程验收|
|[#61](https://github.com/jiaotianjian67/SmallGame-2/issues/61)|天降方块 Block Rain 1.0.0 预警躲避与生存挑战|dist/0.1.0-rc.52|十包原始修订纳入兼容回归，玩法验收仍独立|
|[#62](https://github.com/jiaotianjian67/SmallGame-2/issues/62)|按阶段调度有预警的格区并在到期批量判定|Zones、ZoneDisplay、ZonesCheck|预警、投影与限时生存|
|[#63](https://github.com/jiaotianjian67/SmallGame-2/issues/63)|同房格区按命中时钟显示地面变色与可控下降轨迹|Zones、ZoneDisplay、ZonesCheck|预警、投影与限时生存|
|[#64](https://github.com/jiaotianjian67/SmallGame-2/issues/64)|按开局人数选择限时挑战或末人生存并展示阶段与淘汰原因|Zones、ZoneDisplay、ZonesCheck|预警、投影与限时生存|
|[#66](https://github.com/jiaotianjian67/SmallGame-2/issues/66)|按已结算格区受控改变临时地形并可恢复（后续模式）|Zones、rules:zone_terrain|核心支持临时地形，现包未声明，完整堆积崩塌待验|
|[#68](https://github.com/jiaotianjian67/SmallGame-2/issues/68)|双端统一浏览与换房确认，平滑面板切页|Lobby、Pages、Vanilla、ReportCheck|界面已多轮调整，按最新流程验收|
|[#70](https://github.com/jiaotianjian67/SmallGame-2/issues/70)|双端游戏大厅直达、像素圆角与准备提示|Lobby、Pages、Vanilla、ReportCheck|界面已多轮调整，按最新流程验收|
|[#72](https://github.com/jiaotianjian67/SmallGame-2/issues/72)|独立雪景主城与中心回传|WinterHub、HubSpawn|主城和持久出生点，保留自定义位置|
|[#74](https://github.com/jiaotianjian67/SmallGame-2/issues/74)|雪景主城改在露天冰面出生|WinterHub、HubSpawn|主城和持久出生点，保留自定义位置|
|[#76](https://github.com/jiaotianjian67/SmallGame-2/issues/76)|开场旁观隔离、悬停释放与增强端迟到握手|OpeningCamera、SpectatorView、ReportCheck|按最新准备及结算交互验收|
|[#78](https://github.com/jiaotianjian67/SmallGame-2/issues/78)|雪城 OP 可切换模式建造，游戏区域保持统一规则|WinterHub、HubSpawn|主城和持久出生点，保留自定义位置|
|[#80](https://github.com/jiaotianjian67/SmallGame-2/issues/80)|全服共享主城出生点及管理员设置指令|WinterHub、HubSpawn|主城和持久出生点，保留自定义位置|
|[#82](https://github.com/jiaotianjian67/SmallGame-2/issues/82)|涂色大战 Paint Battle 1.0.0 木锄右键染色与限时领地排名|dist/0.1.0-rc.52|十包原始修订纳入兼容回归，玩法验收仍独立|
|[#84](https://github.com/jiaotianjian67/SmallGame-2/issues/84)|虚拟工具按原版右键方块命中提交有效场地格|Territory、EventScores、Standings|领地、争抢及排名，按各玩法区分同刻裁决|
|[#85](https://github.com/jiaotianjian67/SmallGame-2/issues/85)|房间格归属、同刻争用、区域变更及定时恢复|Territory、EventScores、Standings|领地、争抢及排名，按各玩法区分同刻裁决|
|[#86](https://github.com/jiaotianjian67/SmallGame-2/issues/86)|按个人或队伍累计分值限时排名、并列胜者与双端战报|Territory、EventScores、Standings|领地、争抢及排名，按各玩法区分同刻裁决|
|[#87](https://github.com/jiaotianjian67/SmallGame-2/issues/87)|幸运之柱 Lucky Pillars 1.0.0 高空独立出生、随机补给和搭建生存|dist/0.1.0-rc.52|十包原始修订纳入兼容回归，玩法验收仍独立|
|[#88](https://github.com/jiaotianjian67/SmallGame-2/issues/88)|虚拟雪球投出后看不到飞行中的球，投掷和命中缺少音效|MatchItems、FlightDisplay、Contact|命中、投射物及受击表现，真人手感待验|
|[#89](https://github.com/jiaotianjian67/SmallGame-2/issues/89)|允许单个 L1 游戏包声明并选择第五个房间模式|Schema、CapabilitiesCheck|必需能力和模式约束|
|[#90](https://github.com/jiaotianjian67/SmallGame-2/issues/90)|烫手山芋 1.1.0 经典默认零传递冷却并新增缓冲模式|Ownership、HolderDisplay、RelayCheck|四格交接按后续要求，保留反馈|
|[#91](https://github.com/jiaotianjian67/SmallGame-2/issues/91)|多层场地允许层距 7 格，支持 TNT Run 默认六层|ArenaGeometry、TimedArenaCheck、InsetCheck|圆场、层距及边界|
|[#92](https://github.com/jiaotianjian67/SmallGame-2/issues/92)|高延迟时双层地板撤除可能只消失表层，TNT 仍可见|Arenas、4d987e2|已成对同步，真实高延迟残留未排除|
|[#94](https://github.com/jiaotianjian67/SmallGame-2/issues/94)|回合地板按阶段切换羊毛、混凝土、陶瓦及三材质混铺|RoundLayouts、RoundMaterials、TargetDistance|图案、距离与材质规则|
|[#95](https://github.com/jiaotianjian67/SmallGame-2/issues/95)|单层场地按人数扩至圆形半径 25 或方形奇数边长 45，校验可达格与多房重绘预算|Territory、EventScores、Standings|领地、争抢及排名，按各玩法区分同刻裁决|
|[#97](https://github.com/jiaotianjian67/SmallGame-2/issues/97)|房内限量拾取、虚拟道具主动使用与区域效果|AreaTools、AreaDisplay、TerritoryCheck|区域道具与事件，按玩法验证效果|
|[#98](https://github.com/jiaotianjian67/SmallGame-2/issues/98)|限时房间事件互斥调度、区域效果与主题反馈|AreaTools、AreaDisplay、TerritoryCheck|区域道具与事件，按玩法验证效果|
|[#101](https://github.com/jiaotianjian67/SmallGame-2/issues/101)|按人数生成离散立体平台、独立出生点及受保护中心区|IslandPlan、MatchStorage、SupplyPlan、BuildLedger|独立平台、背包、补给与搭建|
|[#102](https://github.com/jiaotianjian67/SmallGame-2/issues/102)|隔离可整理的比赛背包、限量掉落及断线恢复|IslandPlan、MatchStorage、SupplyPlan、BuildLedger|独立平台、背包、补给与搭建|
|[#103](https://github.com/jiaotianjian67/SmallGame-2/issues/103)|按阶段和模式加权发放物资，支持同步抽取、保底和预告|IslandPlan、MatchStorage、SupplyPlan、BuildLedger|独立平台、背包、补给与搭建|
|[#104](https://github.com/jiaotianjian67/SmallGame-2/issues/104)|受控三维放置拆除、临时建筑归属与批量恢复|IslandPlan、MatchStorage、SupplyPlan、BuildLedger|独立平台、背包、补给与搭建|
|[#105](https://github.com/jiaotianjian67/SmallGame-2/issues/105)|受控生存状态、开局保护和掉线期间的淘汰判定|SurvivalPlan、SupplyRuntime、SupplyRewards|生存曲线与奖励，长局断线待验|
|[#106](https://github.com/jiaotianjian67/SmallGame-2/issues/106)|预警移动淘汰面、限时加赛缩圈与越界结构回收|SurvivalPlan、SupplyRuntime、SupplyRewards|生存曲线与奖励，长局断线待验|
|[#107](https://github.com/jiaotianjian67/SmallGame-2/issues/107)|按轮唯一领取多组奖励、遗物及有条件的局内能力|SurvivalPlan、SupplyRuntime、SupplyRewards|生存曲线与奖励，长局断线待验|
|[#108](https://github.com/jiaotianjian67/SmallGame-2/issues/108)|分级奖励反馈、并行倒计时与个人单局计数战报|MatchReport、Timers、SupplyRewards|部分相关，五档反馈、并行时钟及完整个人计数尚不能判定齐备|
|[#111](https://github.com/jiaotianjian67/SmallGame-2/issues/111)|低 Token 开发 V2 与可复现的上下文测量|scripts/Workflow.mjs、Context.mjs|工具已落地，固定任务同分词器收益待核|
|[#113](https://github.com/jiaotianjian67/SmallGame-2/issues/113)|疯狂抓狗 Dog Hunt 1.0.0 限时追逐、捕捉与积分排名|dist/0.1.0-rc.52|十包原始修订纳入兼容回归，玩法验收仍独立|
|[#114](https://github.com/jiaotianjian67/SmallGame-2/issues/114)|房内真实生物的限量生成、命名、追逃和清理|WolfTargets、CaptureRound、EnclosedLayout|追逃、捕捉及场地；自然移动仍需真人验证|
|[#115](https://github.com/jiaotianjian67/SmallGame-2/issues/115)|空手双键捕捉房间目标、原子归属与贡献事件|WolfTargets、CaptureRound、EnclosedLayout|追逃、捕捉及场地；自然移动仍需真人验证|
|[#116](https://github.com/jiaotianjian67/SmallGame-2/issues/116)|封闭街巷障碍模板、可达区与遮挡校验|WolfTargets、CaptureRound、EnclosedLayout|追逃、捕捉及场地；自然移动仍需真人验证|
|[#117](https://github.com/jiaotianjian67/SmallGame-2/issues/117)|极限跳水 Drop Zone 1.0.0 高空跳水与安全水格消耗|dist/0.1.0-rc.52|十包原始修订纳入兼容回归，玩法验收仍独立|
|[#118](https://github.com/jiaotianjian67/SmallGame-2/issues/118)|事件积分账本、首次达到最终分的时序决胜和单人记录|EventScores、Standings|事件账本与先达规则，按玩法核对同分语义|
|[#119](https://github.com/jiaotianjian67/SmallGame-2/issues/119)|高低分离的起跳区与目标平面，支持无伤回台和重置|LandingArena、LandingRound、LandingMatch|跳台、回台及方向幂等，保留手动起跳回归|
|[#120](https://github.com/jiaotianjian67/SmallGame-2/issues/120)|首次下降穿越目标平面按脚底覆盖判定，支持同刻竞争与一次性封格|LandingArena、LandingRound、LandingMatch|跳台、回台及方向幂等，保留手动起跳回归|
|[#121](https://github.com/jiaotianjian67/SmallGame-2/issues/121)|独立尝试时钟、虚拟次数与免伤重试，支持按剩余目标结束|LandingArena、LandingRound、LandingMatch|跳台、回台及方向幂等，保留手动起跳回归|
|[#124](https://github.com/jiaotianjian67/SmallGame-2/issues/124)|方块躲猫猫 Block Hide 1.0.0 双阵营方块伪装与限时寻找|dist/0.1.0-rc.52|十包原始修订纳入兼容回归，玩法验收仍独立|
|[#125](https://github.com/jiaotianjian67/SmallGame-2/issues/125)|按观察者替换玩家为移动方块外观并恢复原始追踪状态|SearchMatch、SearchDisplay、SearchRound|阵营与外观已接入，感染与异常清理待验|
|[#126](https://github.com/jiaotianjian67/SmallGame-2/issues/126)|支撑格上的静止吸附、独占定格与安全解锁|SearchMatch、SearchDisplay、SearchRound|阵营与外观已接入，感染与异常清理待验|
|[#127](https://github.com/jiaotianjian67/SmallGame-2/issues/127)|限时非对称阵营分配、分阶段放行与角色转换判胜|SearchMatch、SearchDisplay、SearchRound|阵营与外观已接入，感染与异常清理待验|
|[#128](https://github.com/jiaotianjian67/SmallGame-2/issues/128)|服务端射线检查移动代理与固定格、唯一发现及误判成本|SearchMatch、SearchDisplay、SearchRound|阵营与外观已接入，感染与异常清理待验|
|[#129](https://github.com/jiaotianjian67/SmallGame-2/issues/129)|按白名单材质与朝向加载分层装饰地图并安全复制方块外观|SearchMatch、SearchDisplay、SearchRound|阵营与外观已接入，感染与异常清理待验|
|[#130](https://github.com/jiaotianjian67/SmallGame-2/issues/130)|阵营限定的临时方块诱饵、定位铃声与分段距离提示|SearchMatch、SearchDisplay、SearchRound|阵营与外观已接入，感染与异常清理待验|
|[#131](https://github.com/jiaotianjian67/SmallGame-2/issues/131)|全部游戏房间提供默认关闭的 PvP 开关|Room、PlatformCheck|房间开关，跨玩法回归待补|
|[#135](https://github.com/jiaotianjian67/SmallGame-2/issues/135)|受控狼缺少自主游走，玩家反馈疯狂抓狗目标不跑动|WolfTargets、CaptureRound、EnclosedLayout|追逃、捕捉及场地；自然移动仍需真人验证|
|[#137](https://github.com/jiaotianjian67/SmallGame-2/issues/137)|格区下降投影支持按格概率材质与落地撞击声、碎屑反馈|Zones、Cover、ArenaGeometry、MatchItems|材质、场地尺度、羽毛及托底|
|[#138](https://github.com/jiaotianjian67/SmallGame-2/issues/138)|单层可采集圆场支持半径 51 和可调起伏密度|Zones、Cover、ArenaGeometry、MatchItems|材质、场地尺度、羽毛及托底|
|[#139](https://github.com/jiaotianjian67/SmallGame-2/issues/139)|烫手山芋 1.1.1 全模式使用原版 3 格手长并在传递成功时播放声光反馈|Ownership、RelayCheck|三格要求后续由 #143 四格取代，保留声光反馈|
|[#140](https://github.com/jiaotianjian67/SmallGame-2/issues/140)|TNT Run 二段跳羽毛净上升高度提高到原来的 3 倍|Zones、Cover、ArenaGeometry、MatchItems|材质、场地尺度、羽毛及托底|
|[#141](https://github.com/jiaotianjian67/SmallGame-2/issues/141)|分段覆盖层末段采集与实体托底分离，避免可见整块被最后一铲带走|Zones、Cover、ArenaGeometry、MatchItems|材质、场地尺度、羽毛及托底|
|[#142](https://github.com/jiaotianjian67/SmallGame-2/issues/142)|回合地板按开局人数锁定方形边长，并按面积缩放各阶段安全格数|Zones、Cover、ArenaGeometry、MatchItems|材质、场地尺度、羽毛及托底|
|[#143](https://github.com/jiaotianjian67/SmallGame-2/issues/143)|限时持有者可在 4 格内用原版左键交接，移交后恢复实体交互距离|Ownership、rules:holder_reach|四格交接与恢复，网络延迟下仍需验证|
|[#145](https://github.com/jiaotianjian67/SmallGame-2/issues/145)|受控目标随机步速与真实短跳闪避|WolfTargets、CaptureRound、EnclosedLayout|追逃、捕捉及场地；自然移动仍需真人验证|
|[#146](https://github.com/jiaotianjian67/SmallGame-2/issues/146)|真实狼目标按模板穿戴染色狼铠|WolfTargets、CaptureRound、EnclosedLayout|追逃、捕捉及场地；自然移动仍需真人验证|
|[#148](https://github.com/jiaotianjian67/SmallGame-2/issues/148)|击退雪球命中玩家时缺少原版受击动画，保持无伤害|MatchItems、FlightDisplay、Contact|命中、投射物及受击表现，真人手感待验|
|[#150](https://github.com/jiaotianjian67/SmallGame-2/issues/150)|通用建场展示、赛后旁观和双端背包|OpeningCamera、SpectatorView、ReportCheck|按最新准备及结算交互验收|
|[#152](https://github.com/jiaotianjian67/SmallGame-2/issues/152)|极限跳水 1.0.1 按席位区分封格颜色、调整失误扣分并排查起跳闪回|LandingMatch、arena:seat_seals、rules:landing_penalty|核心已提供，当前跳水包未启用新字段|
|[#153](https://github.com/jiaotianjian67/SmallGame-2/issues/153)|跳台重复选当前方向仍触发回传，台面短跳被当成落点失败|LandingArena、LandingRound、LandingMatch|跳台、回台及方向幂等，保留手动起跳回归|
|[#154](https://github.com/jiaotianjian67/SmallGame-2/issues/154)|落点封格支持按席位配色及独立失败分值|LandingMatch、arena:seat_seals、rules:landing_penalty|核心已提供，当前跳水包未启用新字段|
|[#155](https://github.com/jiaotianjian67/SmallGame-2/issues/155)|受控捕捉双键容错选取与四格距离|TargetBoxes、TargetRules、WolfTargets|核心已提供，抓狗新版候选待独立验收|
|[#156](https://github.com/jiaotianjian67/SmallGame-2/issues/156)|受控狼自然多方向游走与独立自主跳跃|TargetBoxes、TargetRules、WolfTargets|核心已提供，抓狗新版候选待独立验收|
|[#160](https://github.com/jiaotianjian67/SmallGame-2/issues/160)|多房间建场、维度配置与接口登记|TerrainBudget、DimensionCheck、LiveTest.ps1|见本版验收结果|
