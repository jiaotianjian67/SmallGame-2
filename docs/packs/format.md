# ZIP 格式与兼容

[模块索引](INDEX.md) · [源码示例](../../examples/TNTRun) · [执行语义](../game/rules.md)

格式 1 使用无注释 ZIP，根目录只放四个小写文件，UTF-8 无 BOM，标准 JSON。拒绝重复键、额外目录和未知字段。修改文件内容即更换 SHA-256 修订，与作者指定的 version 分开判断。

|文件|字段与约束|
|---|---|
|manifest.json|format 固定 1，id 和 alias 以小写字母开头，后续为小写字母、数字或下划线，共 1–24 字符。version 为 x.y.z。name、mode、icon 最长 48 字符，description 最长 160。icon 为 minecraft: 物品标识，加载器仅做语法校验。min、max 为 2–8，countdown 为 1–60 秒，grace 为 0–60 秒。|
|arena.json|size 为 9–25 的奇数边长，spacing 为 4–6 格，layers 为整数或表达式。palette 将原版方块短名映射到最长 20 字符的目标提示。基础材质支持全色羊毛、sandstone、stone、glass、quartz_block、smooth_stone、gold_block。|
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
|items:knockback_snowball|rules.modes[].grant|需要同时声明 room:modes。白名单只接受 knockback_snowball|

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
- modes 含 1–4 个对象。id 遵循包 ID 规则，label 为 1–12 个字符，各自唯一。每个模式可省略 grant。当前预设控制道具策略，图案与稀疏起点属于 choose，所有模式共享。
- from 必填，every 默认 1。from、every、sparseFrom 均为 1–1000000 的整数。发放要求存在可达的 choose。开启图案、去重或道具发放时，每个事件最多执行一次 choose。第 1 次 choose 记为第 1 轮，不读取作者自定义变量。
- 缺少声明、越界、重复模式或图案、未知道具和错误时序在加载时拒绝。热加载失败保留上次有效修订。具体语义见[回合](../game/rules.md)和[房间](../game/runtime.md)。
