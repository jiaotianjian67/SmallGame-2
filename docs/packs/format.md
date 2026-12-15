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
