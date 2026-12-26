# 规则解释与调度

## 1.2.2 可选随机事件

准备阶段房主点房间页的「随机事件」，频率依次切换关闭、标准、欢乐、混乱。逐项设置按当前玩法分页，点击项目切换，返回房间可核对状态。原版及连续派对也可用 /sg events，派对房主在开赛前或局间修改，随后各局继承设置。只在当前房间或派对生效。

新增事件默认关闭。星号标记幸运之柱和疯狂抓捕已有的事件，保持原有节奏。全部关闭会同时关掉星号项目，恢复默认会重新允许原有项目。全部开启在频率关闭时切到标准。房间规则显示允许的项目数，实际抽取还取决于当前模式和 PvP 等条件。

普通场次在开局约 15 至 25 秒后首次预告，3 秒后触发。标准、欢乐、混乱间隔为 60、35、20 秒。持续效果一般为 8 秒，物品和即时效果按各玩法处理。建筑赛只在开局抽一次并向全场公布。离开或结算清除临时属性。

## 1.2.1 服务端玩法

材质地板的 rules.variables.sudden_round 为可选整数（2–100）。从指定轮起每 30 刻换色，其中 20 刻移动、10 刻撤去错误地板。默认此时才开启对战，房主可用 /sg pvp on、off、auto 切换。侦探弓射空后 100 刻补箭，冷却随掉落的弓继承。飞刀一次解锁费用支持 5 或旧包的 10 金。

柱体底部默认虚空。准备时房主可点聊天选项或使用 /sg host floor，参数为 none、glass、bedrock、stone、trapdoor、vines。垂泪藤间隔三格悬挂。圆形基岩墙从半程开始缩圈，到加时停下，末影龙按 80 刻一个周期俯冲，关闭破坏地形的原版战斗 AI。普通模式每局最后 30 秒、极速最后 15 秒为绝杀。常规补给连续九次未出特殊道具，第十次强制发放。同步模式共用进度，保底优先于事件，开局装备和额外奖励不计入次数。

## 局内事件与技能（服务端 1.1.0）

通用地板玩法可在 manifest.requires 增加 rules:kit，在 rules.json 添加 kit 对象。专属场地、区域事件、专用物资、原有模式 grant 或 loadout 不与它混用。事件只影响本局，每局 1–16 条，技能至多 8 个。以下为配置片段，发放物品须声明 items:knockback_snowball 或 items:double_jump_feather。

```json
{"kit":{"scoreWin":true,"events":[
  {"on":"start","points":1},
  {"on":"skill","id":"boost","cooldown":100,"grant":"knockback_snowball"},
  {"on":"survive","every":20,"points":1},
  {"on":"eliminate","points":-2}
]}}
```

start 在开赛时触发。timer 用 after 指定首次刻数，every 可选。survive 每隔 every 刻触发。round 按 from 开始，repeatFrom 可指定重复起点，every 表示间隔轮数。eliminate 只结算本人积分。skill 使用 /sg skill 技能名，冷却按人按技能独立。/sg skill 查看技能和个人分。mode 限定模式。时间单位为刻，after 为 1–72000，时间间隔和冷却为 20–72000。每次积分变化限非零整数 −100 至 100，累计限制在正负一百万。同刻同一虚拟物品槽按最后一次发放为准，离线不补发，禁止脚本和命令。scoreWin 默认关闭，开启后沿用原终局时机，按个人积分判定并列冠军，主动退出者不参评。


[模块索引](INDEX.md) · [包格式](../packs/format.md) · [可运行示例](../packs/examples.md)

Game 为每场比赛保存玩家集合、局变量、地板状态、玩家淘汰时间、随机数和计时器。arena.layers 可填写整数或受限算式。左项为 players 或非负整数，可接一次 +、- 或 * 和非负整数，数字至多四位。校验时遍历 min 到 max 的人数，方形结果须在 1–16，圆形按[单独上限](../packs/format.md#rc4-圆形场地与定时道具)裁剪。开赛人数一经确定，本局层数固定。按层打乱调色板，让每种颜色都出现且格数最多相差一格。

## 声明格式

variables 保存初始整数，键使用小写标识符，禁止覆盖内建字段。events 数组内每项有唯一 on 和有序 actions。入口为 start，step 仅在玩家脚下触及有效地板时发出，可加 when 为 unscheduled 做位置去重。fall 表示玩家脚底低于最底层地板基准两格。其他事件只能由计时器调用，拒绝不可达事件。

|动作 op|参数与执行范围|
|---|---|
|erase|仅 step。delay 为 1–200 tick，同一位置只保留首次排程。|
|sound|仅声明 effects:step_sound 的去重 step，须同时声明 erase，限一次 minecraft:entity.tnt.primed。只发送声音给同房 16 格内参赛者，每人每 tick 合并至一次，不激活方块。|
|particle|仅 step。播放服务端原版粒子。|
|eliminate|仅 fall。冻结个人成绩，记录淘汰。|
|choose|从调色板均匀抽取目标，更新目标名称和方块图标。|
|timer|after 为正整数或局变量名，取值 1–72000 tick，event 为目标事件名，show 为是否显示截止时间。每个事件至多安排一个后续事件。|
|increment|key 指已有局变量，amount 为 -10000 到 10000 的增量，可指定 min 下限。|
|removeOthers|在先前 choose 的基础上移除其余方块，只在定时事件执行。|
|restore|按本局初始布局补齐地板，只在定时事件执行。|

每局最多 64 个声明动作、2048 个待消失位置、每 tick 最多变更 1024 格。加载时估算批量写入规模，运行期仍核对边界。变量溢出或计时器时长失效触发单局中止，由平台恢复。

每 tick 先收集玩家事实并处理所有玩家事件，再执行到期位置和定时器，最后结算。end 支持 lastAlive、[限时生存模式](../packs/format.md) 和下文的 survivalGoal，tie 为 none。剩一名玩家则获胜，全部淘汰或限时结束多人并列时无人胜出。成绩以生存 tick 计，退出与淘汰后冻结。已结束实例忽略后续事件。

## 可选回合布局和选色

原包未声明新参数时保留建场洗牌和独立抽样。excludePrevious 默认 false，启用后按本局上一次结果排除；仅一种可选材质时可重复。无换图且当前有缺格时，仅在仍存在的材质中排除，无合法目标时中止该局。

每次带 patterns 的 choose 从池中等概率选一个模板。stripes 按横轴或纵轴、checker 按两个轴之和、rings 按距中心的切比雪夫距离循环映射打乱的调色板。rc.8 在边长余量内随机平移保留格，行间可独立横移，两轴可互换。相邻保留点沿行间隔不超过 5 格，首尾靠近边界。整除 5 且有富余目标格时，随机移动一整行并补上暴露的边缘。通常任意格中心到最近安全格中心的直线距离不超过 √8 格。只有 15×15 恰好 9 格或 25×25 恰好 25 格时，按每行沿单轴偏移一格，距离上限为 √13。两种配置若坚持 √8，每个保留格必须覆盖完整的 5×5 方块，中心无法移动。此约束描述地板几何，不保证任意倒计时都足以到达。

从 sparseFrom 轮起，若有至少两色，仅保留每块一个目标格，单色不削减。每图保证调色板完整。初始布局用于建场，之后先核算整面预算，再预检坐标和上一次写入状态，仅写有变化的位置。每 tick 最多 1024 次方块写入。异常时反向回滚并中止，未成功不得发布新轮次和目标；恢复失败由平台隔离。

## 散点与目标概率

[rc.5 字段和示例](../packs/format.md#rc5-回合扩展)。scatter 先生成同一套可达性保留格，再洗牌填满其他位置。规律图按需增减非保留格，每色至少保留一格。距离上限同上，适用于 sparseFrom 与 sparseStages。轮换不排除随机连续命中同一位置，单色图案全场同色。安全格计数包含保留格。

repeatChance 是以百分数表示的实际相邻重复概率。首轮均匀选取。其后先判定是否重复，未命中时从排除上次目标后的合法集合均匀抽取。只有一种合法选择时直接使用，无重抽循环。旧目标不存在时按可选集合均匀选择。无图案且地板缺失时只考虑当前仍存在的颜色。各房间独立持有随机源、轮次和已选模式。

## 格区预警和生存目标（rc.35）

格式 1、L1，协议不变。管理员安装，重启核心后加载。以下字段放进 rules，保留 variables、events 和 tie。完整可执行示例见 [ZonesCheck.fixture](../../src/test/java/io/github/jiaotianjian67/smallgame/ZonesCheck.java)，运行 `gradlew verifyZonesCheck` 生成 build/zone_test/packs/zone_test.zip，仅用于验证。

```json
{
  "zones": {
    "height": 8, "heightTenths": 8, "material": "sand", "reason": "落点命中",
    "stages": [
      {"from": 0, "label": "初期", "intervalTicks": 32, "warningTicks": 40,
       "descentTicks": 18, "percent": 5, "patterns": ["scatter", "line"]},
      {"from": 400, "label": "加速", "intervalTicks": 25, "warningTicks": 34,
       "descentTicks": 16, "percent": 8, "patterns": ["sweep", "cross", "rectangle"]}
    ]
  },
  "end": {"type": "survivalGoal", "soloTicks": 2400}
}
```

- #62 和 #63 一起声明 requires 中的 `rules:zones`、`effects:zone_projection`。仅静态单层（layers 数字 1），无支撑、覆盖、道具或动态布局，仅 fall → eliminate。可配圆场及 innerMargin。阶段 1–8 个，from 为放行后的相对 tick，首项 0，严格递增至多 72000。label、reason 为 1–16 个 UTF-16 单位纯文本。intervalTicks 6–200，warningTicks 12–100，descentTicks 6–40 默认 12，严格小于预警。percent 1–100，按有效格数向上取整作为格数上限。每批从非空、不重复的 patterns 随机取一个图案，依次支持散点、直线、推进、十字四臂和 2×2 矩形，受边界、预算裁剪。种子决定同覆盖次数格的顺序，优先少预警格，不读玩家位置。
- 每房每 tick 最多 1 新批、32 新格，合计至多 8 批、64 投影。切段立即尝试新批，不改旧批。按落地 tick 合并，预留 8 tick 反应及 8 tick 移动，前次落地后至少留 8 tick，每个危险格须有四邻可达安全格。保守策略会跳过不足 16 tick 的预警或无解组合。至多尝试 8 次，预算不足、无解或预分配失败记入本局 skipped。只在落地时按脚底中心 floor(x,z) 及场内边界取并集，每人最多判一次。heightTenths 1–20，省略整列，脚底达到格顶加该值的十分之一即免疫。
- height 3–12 默认 8，material 为 sand（默认）、stone 或 gravel。同房含旁观可见，地面黄转红，重叠取红优先。每格仅客户端展示物，按剩余时间插值，落地移除并恢复真实地板，每格最多 2 粒子，每批最多预警和落地各 1 声。未连续收到整段预警的连接免判该批，重连补当前画面，离房或取消清除。服务端按连接可发送状态判断，原生通道无画面回执。无投影接收器的离线 Game 不产生危险，测试用 project 挂接 Probe。发送异常中止本局。
- #64 单独声明 `rules:survival_goal` 启用 survivalGoal，soloTicks 20–72000 默认 2400。放行阵容锁定，单人截止先判落地和跌落，再决定通关或失败，多人最后一人立即胜出，同刻全灭无冠军，退出不改为单人。断线仍受 manifest.grace 约束，即退用 0。views.fields 可加 phase（zones）和 reason（任一能力，本人淘汰原因），保留 target、alive、time。旧包省略新规则保持原行为。回退先撤依赖包再恢复旧核心。

## rc.48 可选能力

- `arena:seat_seals` 允许 `arena.landing.seatSeals` 依开局席位列出 1–16 个不重复的色板键，须覆盖最大人数且不能等于 pool。保留 seal 兼容旧包。同格等距同得，按最小成功席位显示一种颜色，最多 16 格/刻。`rules:landing_penalty` 允许每个模式 landing.penalty 为 0–100 整数。踩已封格或越界只扣一次，不低于 0，默认照扣生命，免费重试不扣。缺省次数模式 0，限时模式 1。声明 `rules:landing_life` 后，各模式可设 `landing.keepLifeOnBadLanding` 布尔值（默认 false）。true 仅对踩封格、越界穿面免扣命，正常清连击、计失败、回台并重置尝试。超时和未穿面失误沿用原规则，限时只扣一次。每席每刻仍至多判定一次，作用于本局，错误类型或缺能力拒载。
- `targets:pick` 允许 targets 的 reachTenths 取 5–40、pickPercent 取 100–200，默认 20 和 100。扩盒锚定脚底，不扩大感知或实体碰撞。同房已追踪且十格内的参与者才接收临时交互实体，每房最多 64 个，不落盘。射线检查盒面与真实中心遮挡。`targets:wander` 允许 wander 为 true（缺省 false），每房每刻最多重选 8 条路线，单次最多 16 个候选，移动中每 40–90 tick 在净空允许时尝试短跳，诱导或定身期间不启动。以上参数用于基础 targets 及每份独立覆盖。非法配置拒载。
- 躲藏方按选取方块键或第一格右键，服务端每人每刻最多复制一次。4.5 格内第一命中须匹配本局原始格，优先读取装饰，其次匹配外观池内真实方块，不复制实体、临时支撑或容器数据。相同外观和朝向、固定期间、次数用尽或不合法均不消耗次数。
