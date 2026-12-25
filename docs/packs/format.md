# ZIP 格式与兼容

## 建筑赛接口 #263（宿主显式开启）

离线用 `new Packs(root,true)`、`reload()`、`BuildPlan.read(packs.all().get(id))`。Platform 显式启用 ContestHost。未启用的独立加载器拒载并保留旧修订。仅供可信核心调用，不运行包内代码。四文件示例见 gamepacks/buildmaster/src，测试入口 scripts/BuildContestCheck.java 直接读取源码。测试版本号仅供临时校验。

- manifest.json 继续使用格式 1、L1、4～32 席、grace 30 秒。requires 为 core:1、room:large、arena:plots、items:creative、actors:floor、rules:topics、rules:jury、rules:podium、views:plot_screen、storage:exhibits。views.json 使用 target、alive、time 和 leave。
- arena.json 形如 `{"plots":{"stride":64,"template":"generated"}}`。间距 48～128，模板为小写字母开头的字母数字下划线标识，最多 32 位。每席 27×27 底板，上层 32 格。锚点相对各席原点，原点相对房间，宿主验证只读模板、保护区、落点和复租状态。
- rules.json 仅含 topics 与 contest。topics 包含 revision 字符串、mode（普通、生电、节日）、level（1～3）、可选 categories 数组（默认全部）和 rows。每题为 [id,分类,题面,难度,权重,启用,近义组,提示]，例如 `["mob_001","生物","苦力怕",1,1,1,"苦力怕","突出轮廓"]`。id 为小写字母、下划线与三位数字，题面最多 32 字符，提示最多 96，难度 1～3、权重 1～100、启用 0 或 1 均为整数。题库快照按本局固定，近期候选降到四分之一权重，排除传入历史最后三次获胜题。五个不同近义组不足则拒绝开局。
- 轮换猜题按玩法和模式分别记入世界下的 smallgame/guess-history。同模式多房间共用进度。手选与超时自动选题均在开始建造时记一次，换题和未选候选不计入。剩余不足五题时只显示未用题，全部出完再开始下一轮。题键应跨修订保持稳定。标准答案及别名命中计分，接近词和三字以上单字偏差只私下提示。
- contest 推荐 `{"voteTicks":600,"buildTicks":4800,"reviewTicks":200,"statsTicks":100,"revealTicks":160,"minimumBlocks":5,"archiveDays":30}`。依次允许 100～1200、200～12000、100～600、20～400、20～400、1～23328、1～90。
- BuildRound 每刻 tick 一次。vote 槽号 0～4，rate 作品编号从 1 开始、评分档 0～4。screen 仅给指定玩家，pollDisplay 仅限本房，最多每 5 刻更新且合并重复内容。PlotField.edit 每房每刻 128 次，floor 每席每刻最多 32 格，菜单和手持均走同一入口。剩余不足 24 刻拒绝新选择并通过 floorNotice 反馈，保留前次任务。写入失败在原预算内重试，截止仍未完成则撤权取消、要求恢复，不进入评审。menu 接收宿主白名单，按分类、最近、常用或名称搜索，每页 27。冻结后拒绝编辑。settle 的 award 由宿主按局与账号持久化去重。结束或取消后反复调用 restore 至成功才能复租。
- ExhibitStore 独占本地目录，结束后由宿主调度 save，作品独立于原地皮。expire 清过期，gallery、pin、export 校验管理员。导出匿名投影，危险和重力方块用石头替代，不含实体及方块实体。总容量最多 1 GiB，单件 8 MiB。宿主须单独处理写入失败和重试。
- ContestHost 在游戏绑定的独立维度预检各席空间，按席位写入底板、外圈、屏幕及村民，仅清理本局仍匹配的写入。其他模板使用 templates 内的只读投影，最多 4096 个方块，仅在距原点水平切比雪夫距离 17～18、Y=2～32 的外圈布景，避开正北和正南锚点。遇外来方块拒绝覆盖。异常停机会丢失未落盘的本局改动清单，复用时检测占位并停止，须管理员核对场地。
- 主题与评分阶段自动弹窗。原版为容器菜单，增强端为专用界面，/sgbuild 重开。右键自己的村民换底，空手选材，/sgbuild find oak 按材质英文名或 ID 筛选。创造栏仅接受经筛选后重新构造的物品，含数据的方块、真实水和岩浆不开放。按游戏内实际方块数判断作品是否有效。
- /sgbuild points 查询建筑累计积分，比赛外管理员使用 /sgbuild gallery 管理作品，导出到存档 smallgame/exports。作品馆面板最近 12 件。大屏与倒计时只展示主题和公开阶段，投票只返回本人选择及汇总，评审结束后逆序揭晓。


[模块索引](INDEX.md) · [源码示例](../../examples/TNTRun) · [执行语义](../game/rules.md)

格式 1 使用无注释 ZIP，根目录只放四个小写文件，UTF-8 无 BOM，标准 JSON。拒绝重复键、额外目录和未知字段。修改文件内容即更换 SHA-256 修订，与作者指定的 version 分开判断。

|文件|字段与约束|
|---|---|
|manifest.json|format 固定 1，id 和 alias 以小写字母开头，后续为小写字母、数字或下划线，共 1–24 字符。version 为 x.y.z。name、mode、icon 最长 48 字符，description 最长 160。icon 为 minecraft: 物品标识，加载器仅做语法校验。min、max 为房间初值，省略分别取 2、16，均为 1–128 的整数且 min 不大于 max，countdown 为 1–60 秒，grace 为 0–60 秒。|
|arena.json|默认方形的 size 为 9–25 的奇数边长，spacing 为 4–7 格（首末层顶跨度不超过 90 格），layers 为整数或表达式。palette 将原版方块短名映射到最长 20 字符的目标提示。基础材质支持全色羊毛、sandstone、stone、glass、quartz_block、smooth_stone、gold_block。|
|rules.json|variables、events、end 和 tie，使用[事件和动作](../game/rules.md)定义比赛。|
|views.json|title 和目标文字 goal，按数组顺序排列 fields 与 buttons。每个字段包含 id 和 label，必须提供 target、alive 和 time，额外字段绑定局变量，合计最多 8 个。按钮含 label、action、icon，动作限 room、leave，各至多一次，调用同一服务端入口。|

清单还需提供 level、requires、optional、depends。首版仅执行 L1，基础能力为 core:1。optional 可列出额外能力，当前忽略不支持项。depends 填同目录所依赖的包 ID，不支持版本范围或自依赖。框架不从 ZIP 加载 Java 类、脚本、资源包或命令。

L2 需要启动期注册，L3 需要服务端扩展，L4 有额外双端效果并保留原版操作，L5 仅允许安装所需扩展的客户端参与对应玩法。当前遇到高等级或未知格式会拒绝更新并提示。

## 个性化 HUD

每个 fields 元素还可声明以下三个可选字段。

|字段|默认值|含义|
|---|---|---|
|icon|空|原版物品标识，如 minecraft:clock。target 当前有随机目标时使用对应方块，避免静态图标误导玩家。|
|visible|always|always 始终展示，alive 仅向存活者展示，eliminated 仅向已淘汰者展示。服务端按玩家筛选后再发送。|
|region|right|增强端支持 left、right 两侧区域。原版采用统一侧栏，按声明顺序显示同一批可见文本。|

以下示例将时间放在左侧，仅将轮次展示给存活者。轮次需要 rules.variables 中的 round 变量。建议关键目标和成绩保持默认可见性。

```json
[
  {"id":"target","label":"目标"},
  {"id":"alive","label":"存活"},
  {"id":"round","label":"轮次","visible":"alive"},
  {"id":"time","label":"生存","region":"left","icon":"minecraft:clock"}
]
```

## 限时生存模式

rules.end 默认为示例中的字符串 lastAlive，也支持对象 `{"type":"survival","timeout":1200}`。timeout 为从开赛起计算的 1–72000 个服务端 tick。两种模式均须指定 tie 为 none。限时模式优先显示当前阶段截止时间和整局时限两者中较早者。仅余一名玩家即获胜，全员淘汰或超时时仍有多人存活均无人获胜。截止 tick 的跌落先计入本轮判定。

可用 `/sg edit tntrun set rules.end {"type":"survival","timeout":1200}` 试验，接着执行 validate 和 save。要恢复原规则，设置 `rules.end "lastAlive"` 并保存。

## rc.2 新增能力与旧包

格式仍为 1。保留原四个文件与既有字段。只在实际使用新字段时向 manifest.requires 追加对应项。旧核心遇到不认识的必需能力会拒绝该修订。旧包省略新字段，仍按原地板规则运行。

|requires 追加项|声明|作用与限制|
|---|---|---|
|arena:underlay|arena.json 中 `"underlay": "tnt"`|每格增加一层同步消失和恢复的底层。只有此时 palette 可包含 sand 和 gravel。一次变更按两块计预算。|
|views:hotbar|views.json 中 `"hotbar": "target"`|规则用 choose 产生目标后，两端前八格投影目标物品。第九格由平台保留。|

兼容验收应直接加载上一版原始 ZIP，并验证省略附加字段时的行为和缺少必需能力时的拒绝路径。若必须破坏旧格式，先提出迁移、回退方案并征得确认。

## rc.3 回合与房间能力

[公共接口申请 #3](https://github.com/jiaotianjian67/SmallGame-2/issues/3) 由 0.1.0-rc.3 首次支持。仍用 format 1、L1。每个新字段均按下表在 manifest.requires 声明能力，保留原有项。旧核心会明确拒绝未知必需能力。仅列入 optional 不会启用新字段。

|能力|使用位置|含义|
|---|---|---|
|arena:patterns|choose.patterns 与可选 sparseFrom|按回合换图，自动补齐缺格|
|rules:exclude_previous|choose.excludePrevious|排除上次目标，值为布尔型|
|room:modes|rules.modes|按房间选择预设，第一项默认|
|items:knockback_snowball|rules.modes[].grant|需要同时声明 room:modes。按轮只接受 knockback_snowball|

以下为三个独立片段。先把需要的能力追加到 manifest.json 的数组。

```json
["core:1","views:hotbar","arena:patterns","rules:exclude_previous","room:modes","items:knockback_snowball"]
```

在 rules.json 的 start 和每轮开始事件中使用同一形式的动作。换图自动补齐地板，须移除同一事件里的 restore。保留计时结束事件中的 removeOthers。sparseFrom 为可选的稀疏阶段起点，省略则不启用。

```json
{"op":"choose","patterns":["stripes","checker","rings"],"excludePrevious":true,"sparseFrom":11}
```

在 rules.json 根对象增加 modes。以下示例在完成第十轮后首次发放，以后每轮补至一枚。只发放一次可将 every 设为大于预期对局轮数的整数。未使用的道具不累积。

```json
{
  "modes": [
    {"id":"classic","label":"经典"},
    {"id":"challenge","label":"挑战","grant":{"item":"knockback_snowball","from":11,"every":1}}
  ]
}
```

- patterns 含 1–3 个不重复名称。图案只支持单层、无 underlay、无 erase。调色板上限为 8 与 (size+1)/2 中较小者。须在 start 选择图案，所有 choose 都要声明图案。禁止与 restore 或 removeOthers 放入同一事件。
- modes 含 1–5 个对象（rc.37 起支持第 5 项，编辑下标为 4）。id 遵循包 ID 规则，label 为 1–12 个字符，各自唯一。每个模式可省略 grant。rc.3 的 sparseFrom 由所有模式共享。分模式的阶段配置见下文 rc.5。
- from 必填，every 默认 1。from、every、sparseFrom 均为 1–1000000 的整数。按轮发放要求存在可达的 choose。开启图案、去重或按轮发放时，每个事件最多执行一次 choose。第 1 次 choose 记为第 1 轮，不读取作者自定义变量。
- 缺少声明、越界、重复模式或图案、未知道具和错误时序在加载时拒绝。热加载失败保留上次有效修订。具体语义见[回合](../game/rules.md)和[房间](../game/runtime.md)。

## 0.2.0-dev.15 阵营扩展 #184、#185

两个可选布尔值放在 rules.json 的 search 对象内，作用于整局所有街巷尺寸，默认 false。配置时分别声明对应能力。旧包不改。无需新增网络消息。

- `scoredCapture` 对应 `rules:scored_capture`。第 1 格虚拟金剑左键 3 格内无遮挡检查。命中 +5 分、冷却 20 刻、能量 +2 封顶 5。误查方块或诱饵 −2 分、冷却 60 刻、能量 −1，允许负分。每 60 刻恢复 1 能量。空挥、重复目标、越权及冷却拒绝不计分。HUD 可用 `captureScore` 替换 `found`，原发现数独立保留，战报含两项。watch 被捕者个人判负并旁观，convert 等待 160 刻再转队，按初始阵营胜负。
- `roleTools` 对应 `items:role_tools`。寻找期右键，每席每种一次，重连不重置。寻找者第 4 格冲刺 60 刻加速 20%，第 5 格一次性提示最近在线躲藏者的水平八方位，等距取最小席号，无目标不耗。躲藏者第 5 格消音下一次自动铃，最后一次自动铃后不可用，主动铃不受影响。第 6 格在使用点产生 40 刻烟雾，每 5 刻一组 12 粒，限同房附近 16 格，纯视觉。原道具及第 9 格不变。

## 0.2.0-dev.14 持续道具池 #169

圆形踩踏底板模式声明 `items:retained_pool`、`items:double_jump_feather` 和 `items:knockback_snowball`。模式内 `itemPool` 独占道具配置，禁止与 grant、loadout 等并用。grantTicks 100–72000，dropTicks 40–72000，expireTicks 20–1200，maxDrops 1–8。items 为非空数组，每项 id 不重复，weight 1–100，均为整数权重。开局满一个周期才发放，地图每次在有人支撑的层最多尝试 96 个安全位置，失败跳过。八个虚拟槽按空位发放，满栏自动奖励先进先出，地面拾取成功才移除。右键每人每刻最多消费一件。第九格保持指南针。仅本房本局，离线不发，重连不重发。

- double_jump_feather 空中二段跳，knockback_snowball 击退，freeze_snowball 命中减速 40% 共 60 刻。每席同时一枚投射物，全房最多 16 枚。
- speed_sugar 加速 40% 共 100 刻，减速优先。slow_fall_membrane 80 刻下落低重力，shield 100 刻免道具击退，wind_charge 沿视线每 0.25 格检查碰撞至多 5 格。ghost_boots 80 刻不触发自身新撤板。
- blast_charge 命中移除同层 3×3，repair_block 复原脚下同层 3×3 并取消旧排程。按有效格裁剪，跳过会埋人的修复，重走可重新触发。只经场地写入路径变更地表和支撑。

## rc.4 圆形场地与定时道具

[申请 #5](https://github.com/jiaotianjian67/SmallGame-2/issues/5) 从 0.1.0-rc.4 起支持，沿用 format 1、L1、协议 1.0。以下是可组合片段，完整四文件仍须通过原校验。[#6](https://github.com/jiaotianjian67/SmallGame-2/issues/6) 的玩法参数由 ZIP 作者声明。平台不按游戏 ID 自动启用。

**manifest.json** 保留原有必需能力，按使用情况合并去重。这里使用了双层地板、圆形、音效、房间模式、定时器及两件道具。

```json
{"requires":["core:1","arena:underlay","arena:circle","effects:step_sound","room:modes","items:timed","items:knockback_snowball","items:double_jump_feather"]}
```

**arena.json** 圆形用 shape 和 radius 取代 size。半径 4–16 必填，outerMargin 为 0–6，省略取 3。maxLayers 为 1–20，省略取 20。固定层数为 1–20，按人数表达式须对所有人数为正，实际层数取计算值与 maxLayers 的较小者。spacing 为层顶间距 4–7，首末层顶跨度不超过 114 格。圆形不支持 patterns。方形仍沿用原限制。

```json
{"shape":"circle","radius":16,"outerMargin":3,"layers":"players * 2","maxLayers":20,"spacing":6,"underlay":"tnt","palette":{"sand":"沙子","gravel":"沙砾"}}
```

**rules.json** 在根对象设置 modes，第一项默认。经典省略 grant。以下为无回合示例，step 对同格仅首次排程时播放一次，sound 必须与 erase 同事件且有 unscheduled，至多一个，白名单仅下例资源。保留原 fall。无需 choose 或伪造轮次。

```json
{
  "modes":[
    {"id":"classic","label":"经典"},
    {"id":"party","label":"派对","grant":{"intervalTicks":400,"pool":["knockback_snowball","double_jump_feather"]}}
  ],
  "events":[
    {"on":"step","when":"unscheduled","actions":[{"op":"erase","delay":8},{"op":"particle"},{"op":"sound","sound":"minecraft:entity.tnt.primed"}]},
    {"on":"fall","actions":[{"op":"eliminate"}]}
  ],
  "variables":{},"end":"lastAlive","tie":"none"
}
```

定时 grant 只接收 intervalTicks 和 pool，二者必填。间隔为 20–72000 的整数，池内取上述 1–2 项，不可重复，必须声明每项对应的 items 能力。禁止与按轮的 item、from、every 混写。每名在线存活者各自等概率抽一件，新道具替换旧道具。参阅[局内时序](../game/runtime.md)。views 保留原必需字段。计时和提示自动生成，勿自建同名变量。

**管理员草稿** 只编辑已存在的字段。建议显式写出可选默认值以便服内调整。第二个模式的数组下标为 1。逐条执行，等待每条回复，最后校验、保存。新修订只对新房生效。

```text
/sg edit <id> set arena.radius 16
/sg edit <id> set arena.outerMargin 3
/sg edit <id> set arena.layers "players * 2"
/sg edit <id> set arena.maxLayers 20
/sg edit <id> set arena.spacing 6
/sg edit <id> set rules.modes.1.grant.intervalTicks 400
/sg edit <id> validate
/sg edit <id> save
```

## rc.5 回合扩展

首次支持 0.1.0-rc.5，format 1、L1、协议 1.0 不变。所有新字段显式声明到 manifest.requires。以下是 [#3](https://github.com/jiaotianjian67/SmallGame-2/issues/3) 的增量。各能力可独立启用。

|能力|字段|兼容与限制|
|---|---|---|
|arena:scatter|choose.patterns 中的 scatter|还需 arena:patterns。1–4 项不重复，混合池奇数轮散点，偶数轮在其余模板中等概率抽取。单独 scatter 每轮重排。纯规律池仍按旧规则抽取。|
|rules:repeat_chance|choose.repeatChance|整数百分比 0–100，与 excludePrevious 同一动作互斥。0 禁止重复，100 必重复，前提是上次目标仍合法且至少有两种选择。|
|items:repeat_from|modes[].grant.repeatFrom|需要 room:modes 和 items:knockback_snowball。按轮 grant 的 from 为首次，repeatFrom 严格大于 from，最大 1000000，every 默认 1。省略 repeatFrom 后仍从 from 按 every 递推。与定时 grant 互斥。|
|room:sparse_stages|modes[].sparseStages|需要 room:modes 和图案 choose。按模式设置，1–16 项，至少两色。若任意模式使用，本包所有 choose 都须移除全局 sparseFrom。未配置阶段的模式保持正常布局。|

### 从候选 01 迁移

以 [Draft PR #8](https://github.com/jiaotianjian67/SmallGame-2/pull/8) 为例，保留其他清单字段。移除不再使用的 rules:exclude_previous。下列是合并后所需的能力数组。

```json
["core:1","views:hotbar","arena:patterns","room:modes","items:knockback_snowball",
 "arena:scatter","rules:repeat_chance","items:repeat_from","room:sparse_stages"]
```

在 start 和 next 中都替换 choose，保留原有其他动作。每次成功 choose 推进一轮，首轮为 1。模板池按当次动作读取。要持续交替，在每个 choose 都写同一混合池。

```json
{"op":"choose","patterns":["scatter","stripes","checker","rings"],"repeatChance":5}
```

rules.modes 示例。第 11 轮首发，之后为 16、19、22、25、28、31……。未使用的雪球上限仍为一枚。稀疏阶段数值是示例，玩法作者可调。

```json
[
  {"id":"classic","label":"经典"},
  {"id":"party","label":"派对",
   "grant":{"item":"knockback_snowball","from":11,"repeatFrom":16,"every":3},
   "sparseStages":[{"from":21,"safeCells":36},{"from":26,"safeCells":24},{"from":31,"safeCells":16}]}
]
```

阶段 from 是包含起始轮的整数 1–1000000，严格递增。safeCells 为该轮目标色的准确总格数，严格递减。边长 S、色数 N 时范围为 ceil(S/5)² 至 floor(S²/N)。17×17 六色可配 16–48。首阶段前保证正常布局的安全格多于阶段上限，最后阶段持续到结束。保留全色和可达性。rc.8 起[公共布点规则](../game/rules.md)对满铺极限配置采用 √13 格上限（15×15 共 9 格、25×25 共 25 格），其余仍为 √8。安全格数量、字段与格式不变。无效修订拒绝且不覆盖有效目录。

已有字段支持草稿编辑，例如 `/sg edit <id> set rules.modes.1.grant.repeatFrom 16` 和 `/sg edit <id> set rules.modes.1.sparseStages.0.safeCells 36`。数组下标从 0 开始。选择动作的概率须逐处修改。校验并保存后新房生效，旧房仍锁定原修订。

## rc.7 方形与圆形场地转换

管理员可在现有编辑草稿上整体转换场地。以下两条 shape 任选一条，每步等待服务器返回。只有 save 才会替换当前 ZIP。

```text
/sg edit <id> shape square 17
/sg edit <id> shape circle 16 3 20
/sg edit <id> validate
/sg edit <id> save
```

|参数|转换到 format 1 的规则|
|---|---|
|square 边长|奇数 9–25，写入 size，删除 shape、radius、outerMargin、maxLayers。各人数的层数必须在 1–16。保留已有能力声明，因此最低平台不会因改回方形而自动降低。|
|circle 半径 [外扩] [层数上限]|半径 4–16，外扩 0–6，层数上限 1–20。省略时分别写入默认值 3、20。删除 size，写入 shape=circle、radius、outerMargin、maxLayers，按需补充 requires 中的 arena:circle。|

参数为一至两位十进制整数。显式指定尺寸，保留层数表达式、间距、调色板、底层、规则和模式。建议使用不限定形状的描述。shape 在副本上执行完整校验，成功时显示每种允许人数转换前后的有效层数，特别注意方形不再受圆形上限裁剪。图案要求方形、层数或写入预算超限、依赖冲突、磁盘修订变化等导致校验失败时，保留转换前的草稿与有效目录。直接 set 不能增删字段，方形不写 shape=square。

保存前可用 /sg edit <id> discard 丢弃整个草稿。保存后已占座房间仍锁定原修订。要恢复上次保存前的包，核对同目录 .zip.bak 摘要，留存当前文件后用备份同名替换 ZIP，再执行 /sg reload 并在空房验证。备份只保留最近一次保存前的版本。

## rc.9 人数半径表与分层采集

#14、#15、#16 沿用 L1、format 1、协议 1.0。以下为组合示例。manifest.requires 采用下列数组，min 为 2、max 为 16。字段均严格校验，旧核心遇到未知必需能力会拒载。

```json
["core:1","room:large","arena:circle","arena:radius_steps","arena:underlay","arena:cover","room:modes","items:loadout","items:knockback_snowball"]
```

arena.json 示例

```json
{
  "shape":"circle","layers":1,"spacing":4,"outerMargin":3,
  "radiusSteps":[{"from":2,"radius":12},{"from":9,"radius":13},{"from":11,"radius":14},
                 {"from":12,"radius":15},{"from":14,"radius":16},{"from":16,"radius":17}],
  "palette":{"snow":"雪层"},"underlay":"minecraft:snow_block",
  "cover":{"material":"minecraft:snow","min":1,"max":8,"cooldownTicks":8}
}
```

rules.json 示例

```json
{
  "variables":{},"events":[{"on":"fall","actions":[{"op":"eliminate"}]}],
  "end":{"type":"survival","timeout":2400},"tie":"none",
  "modes":[{"id":"classic","label":"经典","loadout":{
    "tool":"wooden_shovel","toolSlot":1,"item":"knockback_snowball",
    "firstSlot":2,"lastSlot":8,"initial":8,"yield":2
  }}]
}
```

- room:large 兼容旧包。实际连接仍受服务端限制，调整人数不修改包，场地公式在初值范围外使用最近端点，出生点不足拒绝提高上限。单人不自动获胜。使用 radiusSteps 或 cover 时要求单层。模式可选 description（最长 160 字），省略时悬浮提示使用包说明。人数和档位参数均为整数。每个合法人数的出生点必须在场内且不重复。
- arena:radius_steps 要求圆形。非空表第一项 from 等于 min，其后严格递增且不超过 max。radius 为 4–17 非递减整数。取不大于开局人数的最后一档，本局锁定。与固定 radius 和 maxLayers 互斥。外扩 0–6，默认 3。管理员 shape 转换会移除动态表。未使用表的圆形半径仍为 4–16。
- arena:cover 支持方形和圆形。材质、调色板键、支撑按示例，1 ≤ min ≤ max ≤ 8，cooldownTicks 为 1–40。覆盖层和每个模式的 loadout 必须一起出现。禁止 step、choose、removeOthers、restore、grant、sparseStages 及 views.hotbar。每局起伏相邻差至多 2 层，厚度 1 靠实心支撑站立。左键沿视线 4.5 格内一次减一层，允许挖其他玩家脚下。最后一层连支撑一起移除，整局不回填。建场、恢复与采集共享每 tick 1024 写预算，采集预留两次写。写入冲突中止并隔离。
- items:loadout 当前白名单为示例中的工具和投掷物。槽号均按 1–8，firstSlot 至 lastSlot 包含两端且不可包含 toolSlot，第 9 格保留指南针。每组 16，initial 为 0 至容量，yield 为 1–16。仅成功采集后从左到右补齐，满仓可继续挖，溢出丢弃。工具和弹药只投影给本人，不进存档或副手。断线清空弹药，恢复席位不重新发放。
- 右键只消耗选中的非空弹药格。间隔 6 tick，个人最多 2 枚、房间最多 32 枚在途。副手模式 max 超过 8 时个人 1 枚、房间 16 枚，其余旧副手模式仍为全房 8 枚。虚拟投掷只击退同房其他存活者，按覆盖层轮廓裁剪，粒子轮转最多 8 条轨迹。离开、淘汰或结束后清理。

## rc.11 分段采集与距离阶段

格式仍为 L1、format 1、协议 1.0。下面是两个独立的可选扩展，均须把能力放进 manifest.requires。旧核心拒绝无法实现的新要求，加载失败保留已生效修订。公共虚拟雪球的击退调整不需要新增字段。

### arena:segmented_cover

沿用 [rc.9 的 arena:cover 和 items:loadout](#rc9-人数半径表与分层采集)，额外声明 arena:segmented_cover，替换 arena.cover 对象。underlay 仍为 minecraft:snow_block。

```json
{"material":"minecraft:snow","min":1,"max":8,"lowerLayers":8,"holdTicks":8}
```

- lowerLayers 和 holdTicks 必须同时出现，分别为整数 8 和 1–40。上层 min、max 仍为 1–8，min ≤ max。两个新键与 cooldownTicks 互斥。只使用 cooldownTicks 的旧包保留点击即挖、最后一片同时清支撑的行为。
- 各模式继续配置 loadout，JSON 键 yield 表示每片的奖励数量。上层、下层均按每片计算，托底不奖励。满栏仍可挖，超过上限的部分丢弃。
- 第一片也必须按满 holdTicks。持有虚拟工具沿视线挖掘，距离不超过 4.5 格。松开、换目标、失去资格或切走工具会取消未完成的进度。上层挖尽才露出下层。下层最后一片挖完连同托底移除。碰撞和事务见[运行时](../game/runtime.md)。

### room:target_distance

先声明 room:sparse_stages，再声明 room:target_distance。在每个模式的 sparseStages 数组内按阶段增加可选整数 minDistanceTenths，范围 0–28，单位 0.1 格。省略或 0 沿用原布局。示例为 17×17、6 色。

```json
[
  {"from":1,"safeCells":48},
  {"from":5,"safeCells":44,"minDistanceTenths":10},
  {"from":9,"safeCells":40,"minDistanceTenths":12},
  {"from":13,"safeCells":36,"minDistanceTenths":14},
  {"from":17,"safeCells":32,"minDistanceTenths":16},
  {"from":21,"safeCells":28,"minDistanceTenths":18},
  {"from":25,"safeCells":24,"minDistanceTenths":20},
  {"from":29,"safeCells":20,"minDistanceTenths":22},
  {"from":33,"safeCells":16,"minDistanceTenths":24}
]
```

仅在 choose 取本房在线存活者的脚中心快照，计算到最近目标格中心的水平欧氏距离。首轮若没有足位快照则按普通布局。精确格数、可达覆盖和避免永久站位优先，在候选中尽量提高所有人中最小的距离，达到阶段目标即视作满足。此值是期望下限，无法保证每人每轮实际距离单调增加。沿用原有轮速和发放配置。

日志 TargetDistance 包含 round、safeCells、requestedTenths、actualMilli（开赛顺序过滤后各人的距离向下取整至千分格，空数组表示没有快照）、degraded（正目标下无快照或有人未达标）。不附身份、坐标，不发给客户端。

## rc.13 每次采集片数

格式 1、L1，沿用 arena:segmented_cover。在 arena.cover 内可写 layersPerHarvest，整数 1 或 2，默认 1，仅与 lowerLayers 和 holdTicks 同用。非法配置拒载。每满 holdTicks 同列原子移除至多指定片数，可从上层余一片接着消耗下层第一片，不跨列。剩余不足按实际片数乘以 yield 计奖。写失败不给奖。升级先换核心，降级先换旧包。

## rc.14 限时归属与安全内界

沿用格式 1。在 requires 中按需添加 `arena:inner_margin`、`rules:ownership`、`items:holder_speed`。旧包省略新字段保持原行为。旧核心缺少必需能力应拒绝新版包。

- arena.innerMargin 为 1 或 2 格，限半径至少 6 的单层实心圆形地面。显式指定 outerMargin=0，无 underlay 或 cover。按每种人数验证出生点，玩家中心限制在半径减内缩量以内。
- 内界或归属仅支持静态地面与 fall 淘汰。归属要求 grace=0、end=lastAlive、空 variables、无 views.hotbar 和 cover。全部模式只含 id、label、ownership。不可混用 grant、loadout、sparseStages。
- 每个 rules.modes[].ownership 的完整示例如下。

```json
{
  "startTicks": 400,
  "decreaseTicks": 40,
  "minTicks": 120,
  "randomMinPercent": 100,
  "hidden": false,
  "counts": [
    {
      "from": 2,
      "count": 1
    }
  ],
  "rangeTenths": 25,
  "cooldownTicks": 10,
  "immunityTicks": 30,
  "duelImmunityTicks": 15,
  "speedPercent": 10,
  "item": "minecraft:baked_potato",
  "warningTicks": [
    100,
    40
  ]
}
```

所有时间以服务器 tick 计。除 speedPercent 可省略外，示例字段均必填，越界或未知字段拒绝加载。

| 字段 | 参数及含义 |
| --- | --- |
| startTicks / decreaseTicks / minTicks | 首轮 1–72000，每轮扣 0–72000，最低 1 至首轮值。先扣减再应用下限得本轮上限。 |
| randomMinPercent / hidden | 1–100。取上限乘百分比向上取整与 minTicks 的较大值作下限，在闭区间均匀抽取整数。布尔 hidden 为 true 时不向客户端提供本轮截止时刻。 |
| counts | 1–15 档，from 从 2 严格递增至不超过包人数上限。count 为 1 至 min(4, from−1)。按轮初存活数选档，无放回抽取。 |
| rangeTenths | 1–30，十分之一格，服务端视线首个有效目标。rc.43 声明 `rules:holder_reach` 后上限 40，仅持有期间临时扩展实体触及距离，失去标记即撤销。 |
| assist | 可选，需声明 `rules:transfer_assist`。对象必须含以下六项。horizontal、vertical 为每侧百分之一格整数，范围分别 0–25、0–15。rewind 为回看上限 0–3 刻。angle 为主手空挥辅助角度 0–8 整度，0 关闭空挥。overlapLock 为布尔值。feedbackTicks 为个人失败提示与节流时长 1–20 刻。省略对象沿用原精确攻击和重叠锁。|
| cooldownTicks / immunityTicks / duelImmunityTicks | 各 0–100。交接后冷却、传出者免接、仅余两人时的免接。即使冷却为零，同一枚同 tick 也不能再次转移。 |
| speedPercent | 0–30，省略为 0，显式配置需 items:holder_speed。 |
| item | minecraft:baked_potato、minecraft:amethyst_shard 或 minecraft:blaze_powder，虚拟副手标记。 |
| warningTicks | 1–4 个严格递减的整数，范围 1 至 startTicks。进入阈值提升危险等级。 |

## 回合材质（rc.38）

声明 `arena:material_stages` 和 `arena:patterns`，在 arena.json 中增加以下数组。仅支持单层、无支撑的方形图案，每次 choose 都要声明 patterns。

```json
"materialStages": [
  {"from":1, "materials":["wool"]},
  {"from":6, "materials":["concrete"]},
  {"from":11, "materials":["terracotta"]},
  {"from":16, "materials":["wool","concrete","terracotta"]}
]
```

阶段 1–16 项，from 从第 1 轮起严格递增，上限 1000000。materials 非空，只接受示例中的三种名称，禁止重复。基础 palette 使用至少两种现有羊毛颜色，建议写完整中文名，如 red_wool 对应红色羊毛。移除末尾的羊毛后拼接材质名，每项不超过 20 字符。缺能力、越界或未知材质拒绝加载，重载失败保留原修订。

开局只预注册本局可能用到的方块。每轮从启用的颜色和材质组合中选精确目标，先按基础色生成安全区及距离，再把其他位置换成非目标方块。相同颜色不同材质会被撤去。沿用 sparseStages、原有计时、发放与 1024 写预算，提示和快捷栏使用目标完整名称和物品。省略 materialStages 保留旧布局。运行 verifyMaterialsCheck 验证切段，回退先恢复旧版 ZIP。

## 柱群与局内物资（开发分支，#101–108）

仅限受信 L1 包。rc.41 不支持这些能力。示例和非法输入见 IslandPackCheck、SupplyCheck、BuildingCheck。须使用独立 ZIP 和匹配核心，回退前先移除依赖包。配置在开局锁定。

- arena:islands 按 1–16 人逐档提供 radius、width 和 seats，柱顶按 tops 顺序。采用单层、独立出生，中心与柱身材料由 center、body 指定。准确 JSON 以 IslandPackCheck.arena 为准。
- items:storage 和 items:supply 同时声明才可在柱群设置 rules.supply。服务端维护 8 快捷格、27 主槽、护甲、副手与光标，第 9 格留给菜单。丢弃记录仅在本局可领，最多 64 堆，300 tick 失效。暂存 3 奖次，整批试放，淘汰或退出清理。入场前必须存在原状态快照，放行时持久化原背包。异常待恢复记录位于存档 smallgame/pending-inventory，恢复失败禁止继续入局。
- supply.pool 为 1–150 项，id 为白名单短名，category 为小写英文分类，build 用于建材，fun 用于娱乐。tier 取 0–4，weight 取 1–10000，min 和 max 不超过物品堆叠上限。支持 after 含起点、until 不含终点、modes 筛选及 label。每阶段保留低档常驻建材和非娱乐非建材。initial 为 0–3 组，每组 count 配 id 或 16 项 bySeat。phases 为 1–5 个从 0 起递增的 from、interval（30–100 tick）和五项 weights。shared 指定基础序列是否同步。模式内 supply 可覆盖 initial、phases、shared、survival 和建材减量 buildReduction。
- items:building 配 building=true。服务端复核 4.5 格命中面和占用，受控搭拆期间向玩家显示生存模式，服务端继续拦截合成、外部拾取、容器及未授权编辑。临时格相对高度 −8 至 16，半径为柱环半径加 8，个人 512、房间 4096，每 tick 共 128 写。水流沿用原版流体计划刻与选路，限本局允许写入的空气格或本局水格，每房 128 格。空桶只能收回本场水源，冰转换为浮冰。临时格按工具和原版掉落表结算，挖掘产物 10 tick 后、玩家丢弃物 40 tick 后可在同局拾取，满包不消耗。
- rules:survival_curve 配 survival 和 survivalGoal。damage 控制比赛武器和跌落伤害，push 可显式开启独立击退，普通 PvP 继续沿用房间设置。protection、duration、overtime 使用 tick，finalRadius 为加时最终半径。curve 为 2–8 个 tick 和 height 节点，首点 (0,−24)，末点在加时结束，高度单调且不超过 16。先合并危险再结算，挂起位置随虚空判定。
- items:rewards 配 rewards=true。能力和效果 ID 见 SupplyPlan.powers、effects，必须带 label。额外奖励不触发连抽，救援在加时禁用。骰子重抽副手，主手右键使用道具。恢复物资按局内生命结算，弓弩即时消耗箭，弹道每房最多 32 条、最长 40 tick，珍珠只接受安全顶面。装饰品不开放原版交互。
- 视图可声明 stage、center、void_line、preview，单格柱生存模式还可声明 safe_radius，含原字段最多 8 项。局内计时和短卡复用已有通道，个人战报保留五档物资和搭拆、使用、中央、遗物与救援次数。

### rc.43 可选能力

- `arena:size_steps` 限单层方形稀疏图案。size 为密度基数，sizeSteps 含 1–9 个 {from,size}，from 自 1 严格递增至多 128，边长为严格递增奇数 9–25。开局按实到人数锁定。各阶段安全格按面积比四舍五入，夹在 ceil(边长/5) 的平方与面积除颜色数向下取整之间。
- `arena:large_cover` 仅单层 radiusSteps 采集圆面允许半径 51，最多 8173 列。cover.relief 布尔值启用更密的起伏。沿用全服每 tick 1024 写入预算和分批恢复。
- `effects:zone_materials` 允许 zones.materials 替代 material。每项 material 不重复，支持 sand、stone、gravel、anvil、pointed_dripstone，weight 为 1–100 的整数且总和 100。按种子、落点时钟和格坐标独立选择，同房重连共用模型。落地每格 6 粒碎屑，同音同 tick 合并。原单材质包保留原反馈。
- 房内真实目标在仲裁后逐 tick 移动。空手近距离无遮挡瞄准每只最多每 40 tick 尝试一次，四分之一概率加速 5 tick，狗粮和定身优先。归属转交成功时同房接收点 8 粒，同房同 tick 最多一声。羽毛竖直初速 0.776125。均无新增必填项。
- `arena:harvest_base` 允许 cover.baseLayers=8，要求分段采集且 layersPerHarvest=2。中段挖完才暴露底雪，底雪按 8、6、4、2、空转换，不额外增加支撑或改变淘汰线。

### 四侧跳台与落点（dev.3）

声明 `arena:landing`、`rules:landing`、`room:modes`，人数 1–16。单层 size 为池面奇数边长 9–15，spacing 4–7。arena.landing 包含 height（30–50）、pool、platform、seal，后三项为 palette 键，pool 与 seal 不同。四边各 3×2 格跳台，预检净空，沿用房间建撤。规则使用空变量、单一 fall/eliminate、lastAlive、none，各模式 landing 提供 window（20–600 tick）、lives（1–16 且 limit 为 0，或 0 且 limit 为 20–72000 tick）。每席每刻取一个脚底样本，脚印碰已封格失败，同格最近者得分，等距共享且只写一次，未抢到者免费重跳。限时含截止刻，未完成的空中尝试不扣分。1–4 格右键换北东南西，不重置时钟。可展示 points、lives、remaining、attempt、side。仅同房可见，修改失败走房间中止清理。示例见 LandingPackCheck。

### 单层领地（dev.3）

声明 arena:territory、items:floor_tool、rules:territory、room:modes。2–16 人。arena 仅 layers=1、spacing、palette 与 territory。territory.shape 为 circle 或 square，steps 为按开局人数递增的 1–16 档 {from,size}，首档 1，size 为奇数直径 11–51 或方形边长 11–45，每档至少增 2。base 中立块，colors 不重复，覆盖人数上限，全部引用 palette 键。外围出生，最多 2025 格。模式 territory 含 policy（neutral、steal、fade）、duration（20–72000 tick）、teams（0 个人或 2–4 队，按席轮分，不超人数）。空变量、单一 fall/eliminate、lastAlive、none。HUD 可加 points、rank、remaining、color。

第一格木锄主手右键，服务端 4.5 格可见射线复核，每人每 tick 一格，按到方块中心距离仲裁，同队去重，不同归属等距维持原状。fade 先过期再仲裁，300 tick 刷新。每格一分，neutral 满图或截止结算，末刻先算命中，最高分并列。退出清个人领地，队伍保留。每房每刻最多 128 次显示写入，仅房内，失败中止清理。完整示例 TerritoryCheck。

跳台每侧两排，宽 max(3,ceil(人数/2))，同侧各席独占回台点。可选视图 rank、sequence、streak 为名次、尝试序号、连中数。单层 enclosure 奇数边长 27–39 需追加 arena:large_enclosure，保留 3200 格总预算，每房每刻最多 128 写。

领地支持 1–10 模式。teams=-1 按 2–5/6–8/9–16 人分 2/3/4 队，显式 2–4 队以人数为上限，可另列模式供房主切换。countdown 为剩余秒，share 占比，lead 与最佳对手分差，standing 合并名次、占比、差值。高台 progress 合并尝试序号、连中及本次倒计时。HUD 仍限 8 项。

个人中立模式（teams=0、policy=neutral）可声明 rules:territory_expansion 并设 territory.expandFromSpawn=true。开局按实际出生地板每席一格一分，冲突或缺格拒绝开局。之后只允许占同层己方八邻的中立地板，按提交前归属过滤后裁决，每人每刻一笔、最多八次查询。旧包省略字段保留自由点选。第二槽按工具分别显示画笔、桶、糖、盾、海绵、荧光墨囊、箱子、下界之星、雪球、羽毛，仍为虚拟使用。

领地争夺模式可声明 territory.festival 为 party 或 winter 并同时要求 items:area_tools 和 rules:area_events。每 160 刻刷新，上限 8，同格席序唯一领取，第二槽右键，成功后冷却 40 刻。每次至多 25 格按玩家与格中心距离仲裁。每 400 刻调度 120 刻互斥事件，最后 200 刻固定冲刺，event 视图显示名称。拾取点同房每五刻最多 16 粒子。

rules:zone_terrain 允许 rules.zones.terrain 取 raise 或 collapse。限单层无托底≤1024格，需 heightTenths。命中后逐列最多加一或撤一，每房每刻最多检查16列。跳过预警及邻格、玩家占位、割裂路径与外来方块；增高后跳跃阈值相对新顶面。正常清场沿用本局原块记录。

活动池追加 SHOT 与 DASH。服务端最多 36 段预测无伤抛物线，命中地板顶面才接受，落点 3×3。冲刺每 0.25 格查支撑与净空，最多 6 格。winter 增加 ICE 事件及同房雪花、礼物光点和铃声，冰面通过短时惯性实现，不替换地板。

单层 enclosure 搜寻模式追加 rules:search、views:disguise、room:modes。rules.search.pool 为 1–64 个不同的 {block,facing?}，取 SearchRound.Shape 白名单，原木 x/y/z，容器四方位。decor 为 [{x,y,z,index}]，仅替换已有障碍外观，索引从 0 起，禁止相邻箱。可选 compact={max,size,enclosure,decor} 切换小图。每模式 caught=watch 或 convert，空 variables、单一 fall 淘汰、lastAlive。视图 role,status,clock,hidden,found。第1槽左键3格检查、右键4.5格复制，蹲键固定，第2–4槽阵营道具。700刻后放行，5500刻先检查后结算，感染等待160刻。开局身份判胜，结算100刻。仅开发版验证。

### 受控狼的移动和装备

基础及模式覆盖的 targets.templates 可选 agile 布尔值、armorColor 六位 RGB 十六进制字符串（无井号）。开启 agile 需 targets:agility，每只独立间隔 15–35 刻重选 85%–120% 速度，6 刻平滑过渡，游走系数 0.85，主动水平位移每刻不超过 0.42 格。近距离空手可见瞄准沿用每 40 刻一次 25% 闪避，在仲裁后检查整段净空及支撑，允许时 6 刻短跳，目标峰值 0.6 格，否则仅尝试加速。诱导和定身禁止新跳，定身会停止水平位移并落回起跳高度。

指定 armorColor 需 targets:armor，仅在房间受控狼生成时装备零掉落原版狼铠，不写入普通宠物。原版 26.1.2 不渲染幼狼狼铠。仅带铠幼年模板使用半尺寸成年模型，保持碰撞尺寸与模板身份。缺省不穿铠、不变速、不跳。非法类型、颜色或缺能力拒载并保留旧修订。每房上限仍为 64，只向原追踪范围同步。

## 0.2.0-rc.6 限时生存

普通 survival 的 rules.end 可声明布尔 finishOnLastAlive，出现时 requires 需含 rules:finish_on_last_alive，不与 targets 共用。true 时按开赛名单确定多人局，合并同 tick 退出与跌落后仅剩一人立即结算。timeout 保持有效，截止时仅一人存活则获胜，全灭或仍有多人均无冠军。单人不会自动获胜。缺省或 false 保留双人锁胜后继续的行为。

## 0.2.0-rc.6 图案地板轮廓

arena.shapePool 需 arena:shape_pool、arena:patterns 和 sizeSteps。1–4 个不重复的 square、circle、diamond、octagon。每局从独立种子均匀抽一次，省略沿用方场。单层，至多 16 人和 8 色，各档奇数边长 19–25，r 为半边向下取整。外接方形内以中心格为原点，圆场 x²+z²≤r²，菱形 |x|+|z|≤r，八边形 |x|+|z|≤round(√2 r)。
池内各形状的稀疏目标为 round(safeCells × 有效面积 / arena.size²)，下限为非空分区数，上限为有效面积除以颜色数向下取整。每轴按 floor(格序 × ceil(边长 / 5) / 边长) 分区，分区随轮次旋转。每区可由邻区锚点覆盖，中心距至多 √13，兼顾与玩家的距离和连续站立支撑。包边按轮廓名选图，scene border 命令可在半径位置填轮廓名。

## 0.2.0-rc.6 覆盖层地形

arena.cover.terrain 需 arena:cover_terrain、半径档位 36–51、分段采集及底雪。hills 为闭区间 [最低,最高]，取 2–4，spires 同理取 3–6。按本局种子生成 5–8 条山脊，中心和默认出生环保持低地。每格额外积雪 8 片，逐层挖穿。最多 floor(半径 / 3) 根蓝冰锥，雪球或工具命中、顶面连续站立 40 tick 时整根碎裂，无奖励。写入及清理计入原房预算，外部修改导致冲突时停止。自定义比赛区域需容纳最高冰锥，出生点勿置于生成山体内。

## 0.2.0-rc.6 争夺道具

工具模式可选 pickups 且需 items:field_pickups 与分段底雪。first 20–2400 tick，interval 100–2400 tick，1≤min≤max≤5。开局人数每 4 人向上取整加 1 后夹在 min 与 max 间。items 为不重复的非空白名单，double_jump 为空中二段跳，impact 为 1.5 倍单目标冲击雪球，guard 为 60 tick 减免 80% 雪球击退。每次最多尝试 96 次，远离默认出生环和缺口，按真实雪面重定位，不足跳过。同房显示，触碰唯一领取，每人最多一件，交换副手键使用，条件不足不扣。无真实物品和掉落，离线、离开和结算清除。原工具栏不变。

## 0.2.0-rc.6 混合落点

模式 landing.mixedLanding 为可选布尔，出现须声明 rules:mixed_landing。true 时按穿面中心向下取整，命中水格只参与该格原仲裁。中心封闭或越界时，若脚印与任一有效水格有正面积交集，免费重跳，不加减分、不扣命、不封格。贴边不算。按同刻封格前状态计算。缺省或 false 沿用完整脚印检查。

模式 landing 可同时设置 health（1–100）和 damage（1–health），需 rules:landing_health 和限时模式 lives=0，不与 keepLifeOnBadLanding 同用。lives 视图展示虚拟血量。无水的封格和池外扣血，失误和超时不扣血，原计分保留。血量为零淘汰，剩一人继续，全灭无冠军。截止刻先结算当刻落点，再按未离场存活者积分并列判胜，余血不破同分。

## 0.2.0-dev.2 单件补给

沿用 items:supply。按模式过滤后的完整候选池若每条 min=max=1，连续两次非建筑后的下一次仅选建筑且只发一件。仍须每阶段有可用的常驻低档建筑和非娱乐非建筑候选。任何条目允许多件时，保底建筑仍要求上限至少 12，原数量和权重规则不变。initial 可为空，首抽从第 0 tick 开始。此项不改变独立的额外奖励。

### 单格基岩柱（0.2.0-dev.3）

保留 arena:islands 并声明 arena:pillars，arena.pillars=true，每档 width=0，删除 center、body 和 tops，保留 palette 和柱距、座标。半径 30，Y135 玻璃底，Y141–160 基岩柱，可搭至 Y319。等待区重叠时拒建。无中央补给，包侧移除中央倒计时。

### 收缩与熔岩面（0.2.0-dev.4）

在 arena:pillars 上声明 rules:rising_lava，在基础和需要的模式 survival 各设 risingLava=true。沿用 curve（局部高度，Y160 为零），从常规半程线性缩至加时末 finalRadius。保护期后每 20 tick 圈外扣 2、脚低于熔岩面扣 4，重叠取高，独立于 PvP 和 damage。跌出玻璃底仍淘汰。房间私有岩浆块展示，不改世界流体。

#### 仅缩圈（#106，开发中）

单格柱场地沿用 `arena:pillars` 和 `rules:survival_curve`。基础及各模式实际使用的 survival 省略 `risingLava`，curve 的全部 height 固定为 -24。所有模式都不启用熔岩时移除 `rules:rising_lava`。不需要新能力。常规赛半程前 100 tick 预警，自半程线性缩至加时末的 finalRadius。只保留水平边界，每 10 tick 更新边界显示。圈外不扣血，不生成底板或岩浆。低于 -24 时先判救援，未获救则直接淘汰。非柱体及原上涨曲线沿用旧逻辑。

在 views.fields 中以 `{"id":"safe_radius","label":"安全半径"}` 替换 void_line，按格显示一位小数。仅单格柱且有生存曲线时提供，已有同名变量优先。旧核心不支持该新显示字段，回退须同时恢复旧包。

### 单轮随机补给事件（0.2.0-dev.5）

声明 items:supply_events，基础 supply.eventInterval 为 300–72000 的整百 tick，模式 supply 可覆盖。空初始、全池单件、每阶段间隔 100，不含 hourglass。随机事件不连重，建筑和同物只覆盖本轮低档抽取，保底优先，预告锁定。低重力持续 100 tick，重力减半。同步模式不抽同物。

### 柱群避让准备区（0.2.0-dev.6）

柱群按房间在比赛区域与原租区内选离原点最近且避开默认、已绑定准备区的整数中心；预留 1 格，出生和比赛坐标同步移动。没有合法中心时拒建，世界非空仍按原有预检拒建，不替换服内编辑。

### 限时持有空间警示音（0.2.0-dev.7）

复用 rules:ownership 的 warningTicks，进入首档每 10 tick 一声，第二档起每 5 tick 一声并升调。按当前档位开始刻对齐，隐时不增加档位。同房听者优先本人，否则取最近在线持有者，移交和到期音优先，旧包不改。

### 限时归属传递辅助 #187

每席每刻至多一次。显式攻击优先且不改投，物理命中优先于容差；再按服务端延迟向上折算每 50 毫秒一刻，最多回看 rewind 刻同轮完整快照。现时仍需同房在场、面向前方、真实碰撞箱在触及距离内且路径未受阻。历史不回滚归属、保护、冷却或截止。关闭重叠锁后仍执行保护。

主手挥手延至本刻末判定，显式攻击、交互、用物和挖掘压制同刻和下一刻挥手。仅接受无方块命中的空挥，按视线与目标箱夹角、距离、席位次序选择，物理前排挡住后排。原版独立挥手包不带动机，无法识别与主动挥手完全相同的自动输入。失败原因只给本人，过期恢复原显示，隐时不显示截止时刻。结算只汇总分类次数。

### 限时落点覆盖 #190

在 requires 增加 `rules:landing_capture`，沿用分席配色、中心落点和扣分能力声明。模式 landing.capture 为可选布尔值，默认 false。开启时须设 lives=0、limit 为 20–72000 刻、mixedLanding=true、penalty=0，使用 seatSeals，不可带保命或虚拟血量字段。错误组合拒载。
每席每刻最多一个样本，每格最多一次改色，最多 16 席和 225 格。同刻以中心到格心最近者独占，最近等距保持原状。落自己格不增分，夺格原持有人减一，积分等于持格数。超时、失误和出界不扣分。满池仍可争抢，截止刻落点计入，离场者不参与胜负，最高分并列同胜。复用同房同步与恢复。

### 静态落区半径 #95

复用 arena:radius_steps。单层圆场使用 rules.zones，无 terrain、cover、underlay、innerMargin，outerMargin 为 0 或省略时，radiusSteps 上限为 20（1257 格）。其余上限不变。每批 32、同时 64 的预警预算不变。

### 房间目标预设 #191、#192

声明 room:target_profiles 与 targets:species，沿用原受控狼及计分能力。rules.targetProfiles.default 为默认短键，choices 含 1–8 个唯一 id、label、entity、looks。id 和模板 key 为小写字母开头的 1–24 位小写字母、数字或下划线。每模式模板 key 不能重复，所有预设必须逐一覆盖全包目标模板键的并集。旧包不填预设和 key。

每个 look 含 key、name。minecraft:wolf 沿用模板狼铠，禁 variant。minecraft:cat 选择原版十一种猫的 variant 短键，minecraft:fox 仅 red 或 snow。color 可选六位 RGB 十六进制字符串，可选 particle 为 true 时必须提供 color。仅本房已追踪且 16 格内玩家可见粒子，每只至少间隔 10 刻，每房每刻最多 8 只。

首位在线成员在建场前用房间菜单或 /sg species <profile> 切换，每刻至多一次，不改变模式、准备或倒计时。非法组合拒载，换包沿用房间原修订。

### 捕捉计分与受控状态 #176、#180

声明 targets:feedback 后，模板 feedback 可选 normal、baby、fast、gold、rainbow、lucky、ice、bomb、giant。带 feedback 时 points 范围为 −100 至 100，负分不翻倍。每刻按席汇总、按队入账，最低 0 分。本人提示显示个人贡献实际变化，持续 20 刻。每房每刻至多 16 处完成反馈，每处 12 粒，仅 16 格内同房在线参赛者可见，音效仅给捕捉者，每席每刻只播放首个完成反馈。luckyBoth 仅适用于 lucky，true 时总会抽取 2–5 分，可同时赠送道具；不填沿用旧包二选一。

声明 targets:self_status 和既有 targets:effects 后，可配置 selfStatus。kind 为 freeze 时配 slow，fire 时配 blast。ticks 为 1–200，damage 为 0–20 HP，slowPercent 为 0–80。只给本人，击退沿用 blast。每刻合计扣血一次，至少保留 1 HP；并存减速取最强，同种状态保留至最晚到期。不放开原版环境伤害，房间退出清理本局效果，恢复入场存档。旧快照缺火焰和冻结字段时按零处理。

### 扩展街巷

启用寻找阵营并声明 arena:large_enclosure 与 arena:expanded_enclosure 时，沿用主场与 search.compact 结构。奇数边长至 63、内部半径至 30，各档至多 96 个矩形、6144 个实体方块、192 个装饰。坐标受对应场地和实际障碍格约束，仍要求 3×3 净宽可达、出生可用。仅两个障碍数组和两个装饰数组放宽，单文件 32 KiB 不变。不声明新能力时沿用原限制。

## 地图私密阵营组合

身份玩法可在 rules.json 顶层设布尔值 `retainFigure`，默认 false，其他类型拒载。启用后仅正式比赛中存活者意外断线保留原位替身，每人最多一个站立替身，仅同房可见，不执行自主动作，替身可受击。重连校验原局副本、排除区和落点安全后接管，越界或不安全时拒绝回到场内。被淘汰后不可复活，局末清除。准备期仍按 grace，主动退出不保留。旧核不认识该字段，回退需用不含此字段的原包。

L1 需要 core:1、room:modes、room:large、arena:map_pool、rules:private_roles、items:ground_drops。arena.json 仅含 mapPool，字段 pool、voteTicks、choices、avoidRepeat。rules.json 的 modes 每项含 id、label、roles，roles 用 attackers 和 investigators 配席数。roundTicks 含 prepare、reveal、protect、play、result。groundDrops 含 interval、pointCooldown、lifetime、spacing、steps，人数档按 min 递增定义 initial、batch、cap。精确边界和互斥检查见 RolePlan、RoleRoundCheck。地图归管理员维护，字段见[场景](../server/world.md)。按实际席位不放回抽取，未抽中相应身份提升权重至多 10，抽中重置 1，仍有连续抽中可能。身份历史位于 world/smallgame/role-history，按包 ID 和 UUID 隔离。仅本人的等待页显示估算。房内投射由服务端计算首碰，客户端显示物品，不能等同于原版箭实体。

## 伪装扩展与自由观察（#252、#253，rc.15）

rules.search.extendedShapes 为布尔值，出现时要求 views:extended_shapes。开启后 pool 仍最多 64 项。新增 spruce_slab spruce_stairs stone_slab stone_brick_stairs spruce_fence cobblestone_wall glass_pane lantern trapped_chest ender_chest shulker_box hopper smoker blast_furnace crafting_table anvil spruce_leaves oak_leaves spruce_sapling short_grass fern poppy dandelion red_mushroom。楼梯、陷阱箱、末影箱、烟熏炉、高炉、铁砧可传水平 facing，缺省使用原版默认值，其他新增外观省略朝向。紧凑与普通布局共用池，在现有障碍布置同房装饰，各档按原预算最多 192 格。中键或第一格右键以服务端 4.5 格视线、原障碍格和当前布局核验，按整格裁决。只有外观，不放真实容器或植被，不转移 NBT。箱类和潜影盒移动模型采用物品展示实体。所有固定外观使用一格屏障支撑。

rules.search.freeLook 为布尔值，出现时要求 rules:free_look。两字段独立，默认均关闭。单房最多 16 个席位，每席最多一个固定格和一个自由视角。两端均使用 Shift。smallgame:pin_v1 空载荷仅提示本人的固定请求，每刻最多处理一次，两端均支持才用此键。原版和旧端使用 Shift。固定后允许在场地边界内、相对脚高 1 至 12 格穿墙观察，越界回本体。首次固定按住不计，松开后再按 Shift 立即返回，本人快捷栏上方显示解除进度，连续 60 刻（3 秒）解除，提前松开清零并保持固定。解除时先撤掉支撑，再回到安全地面。解除后最多 10 刻内可缓存一次新的固定按键，落地重新检查位置和占用。一直按住不会自动固定。捕捉、探测、铃声、末段揭晓及重连按固定位置。捕捉、退出与结算释放支撑。
