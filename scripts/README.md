# 低消耗开发与交付

## 跨版本组件

使用 PowerShell 7。缓存目录放入 [ViaFabric 0.4.22+207-26.x](https://modrinth.com/mod/viafabric/version/8NaOQVJH) 和 [ViaBackwards 5.13.2](https://modrinth.com/plugin/viabackwards/version/nNseUa6j) 原始 JAR。ViaFabric 为 Alpha，已内嵌 ViaVersion。

```powershell
./scripts/CrossVersion.ps1 -Cache .local/via-cache -Output .local/via-out
./scripts/CrossVersion.ps1 -CheckServer .local/server
```

前者离线校验 SHA-256 后生成新目录，拒绝覆盖。后者只读检查 mods 顶层 Fabric ID、重复组件和摘要，无法检查代理或其他模组内嵌的转换器。变更锁定版本后需复测不同版本同房、准备、结算和离场。

## 每次任务

1. 先读 AGENTS、AI_CONTEXT 和当前 HANDOFF。运行 `node scripts/Context.mjs brief` 看分支、脏文件、磁盘包对照、待办及上次检查。默认只列最新交接首节，超过 650 字提示读原文。历史待验行用 brief --history，按主题查原记录用 rg 关键词 HANDOFF.md。测试和旁路验证只回传修订、结果、失败项与日志位置，完整输出保留在本地。结果不能证明运行服状态。需要详情用 `status`、`changed`。专题查对应功能页，历史查 HANDOFF_HISTORY、CHANGELOG，原始验证留 .local。不得以摘要覆盖原记录。
   - #111 复测方法是在同一 HEAD、工作树和 latest.json 下分别将 brief --history 与 brief 输出重定向到 .local，用同一分词表比较两份命令输出。rc.18 e1d3a1a 开发工作区，o200k_base 估算 5320 → 197，约减少 96%。这是单项测量，不含模型输出、系统消息和测试运行消耗。
2. 用 `node scripts/GitCheck.mjs begin 唯一任务号` 留下基线。先列失败例。下列子命令接在 `node scripts/Context.mjs` 后，旁路可从主工作区调用并追加 `--repo "已登记工作树路径"`，缓存只写主工作区。
   - `find 词`、`refs 词 --full`、`callers 词`、`impact 词`、`symbol 方法`。文本命中是线索，仍查注入、注册与真实调用点。
   - `method 唯一类名.方法名 任务号` 用 JDK 25 解析，不猜重载。歧义或超过 80 行用 `read 类名 1-40 任务号`。同任务跳过已读行，文件内容改变则重读。新对话换任务号，丢失上下文用 `--force`。
3. 提交前执行 `node scripts/GitCheck.mjs check 任务号 路径1 目录/`，核对范围、暂存统计、空白和实际差异，人工检查调用方及测试。另用 `node scripts/MemoryCheck.mjs` 比较 HEAD 的有序历史，人工确认决策和未测项。提交推送后用 `remote` 对照 SHA，`pr 基线分支 Issue号` 生成提示，另查平台 Draft 状态。工具不替人提交、合并或发布。
4. `node scripts/Handoff.mjs draft Issue号 状态 契约引用 验证入口 下一步` 只生成增量。按授权直接发给原对话，确认送达后用相同参数将 draft 改成 sent 留档。

## 验证

`node scripts/Workflow.mjs` 后接下列入口。失败查 .local/checks 下对应日志，记录命令、退出码、复现、处理与复测，分享前脱敏。状态不明时停在人工核对，保留[验收矩阵](../docs/testing/acceptance.md)的要求。

- `doctor` 核对 JDK 25 和回环。避免误用 Java 17。Windows Selector 回环失败时只给当前进程加 `-Djdk.net.unixdomain.tmpdir=./no-uds-on-windows` 并复测。脚本 UTF-8 无 BOM。
- `T0` 静态检查，`T1 ReportCheck` 指定检查，T2 加构建，`T3` 干净构建、全套检查、目录和替换验证。
- `compat [附加目录...]` 校验上版原始交付摘要、固定服磁盘包及附加包，复制到临时目录离线验证。开发时可显式加 `--reuse`，环境、依赖、工具、JAR 和 ZIP 决定复用。交付重新执行。用 `node --test scripts/WorkflowCheck.mjs` 验证脚本，需本机交付和构建产物。
- `pwsh -NoProfile -File scripts/LiveTest.ps1 -Game 游戏ID -Scene Opening` 默认只显示计划。Opening、Match 可加 `-Replay 日志路径` 离线复核。只有排定固定服时段后才用 `-Run`。客户端场景 Lobby 检查进房，Opening 增加运镜、悬停和开局，Match 增加结算。可指定 -Mode 和 -Timeout。双端 Opening 或 Match 可用 -TargetProfile cat 选择并确认房主预设，-ExpectedEntity cat 独立检查开局时附近 80 格内的实体类型（cat、fox、wolf）。省略预设可检查默认实体。此断言不验证寻路或客户端外观。协议场景 Recovery 复连、HotReload 同包重载、Network 增强端延后处理 250 ms、MultiRoom 双房四席、ConstructionLoad 默认四房八席并发建场及开场时钟（-LoadSeats 8 或 12，-LoadRooms 1 或 4，先查服务器及游戏容量，满员期间占用全部连接）、Compatibility 混合接入及同步。协议角色不验证渲染。另验真实操作、具体玩法、线路与恢复。

完整远端包必须含已校验的原始雪城、冰面出生和默认 32 维度。增量包不写容量和主城标记。对用户提供完整包、更新说明及含摘要的验收清单。

## 接口复用统计

开工先用 `rg -F '接口名或游戏 ID' API_REGISTRY.md`，再核对契约和 Issue。候选交付和单独打包都经 Deliver.ps1 校验交付输入后，自动更新[登记表](../API_REGISTRY.md)的 usage 区，保留历史段落。统计不进远程包。缺少能力登记、重复游戏 ID 或未知依赖会阻止后续打包与部署。

- `pwsh -NoProfile -File scripts/Interfaces.ps1` 只核对当前版本，有差异时非零退出。加 `-Write` 仅重生成登记表。需要当前版本的 dist 和源码，无需联网、启动服务或调用交付脚本。
- [Interfaces.csv](Interfaces.csv) 每行一项。Key 为 Schema 白名单键，First 填首次支持的 rc 序号。未接入项用 #单号和开发中或待开发，接入时替换为真实键并移除已完成的需求行。Function 为简述，Planned 以空格分隔游戏 ID，已声明的游戏自动从计划栏隐藏。Compare 相同的两项以上进入查重列表。
- 首版、需求进度、候选复用关系和相近用途由维护者核对登记，不从首次使用时间或 Issue 开关状态推断。统计覆盖显式能力，公共房间、PvP、表现等无需声明的行为仍查功能文档。

## 候选交付

主工作区运行 `pwsh -NoProfile -File scripts/ReleaseCandidate.ps1` 只看计划。保持源码与构建元数据干净并登记 CHANGELOG 版本。

- `-Prepare` 离线执行 T3、兼容、交付核验和远程更新包生成。新版本另传 `-PackSource` 核准的独立平铺 ZIP 目录和 `-Evidence` 目录，内含安装与回退.md、验证记录.md、指令树.md。已有版本只复核，禁止同号替换。单独打包用 Deliver.ps1 -PackageOnly，省略该开关会更新本机。
- `-Apply -Game 游戏ID -Scene Opening` 另执行本机升级和指定实测。仅主对话按[授权流程](../CONTRIBUTING.md#本机升级与远程更新包)执行。sg status 不列全部编辑草稿，须先独立确认无服内编辑。仅用固定原服及已登记控制器。占用、状态不明、摘要冲突均停止。空闲保存复查、正常停服、校验完整备份再换核。异常按原流程确认空闲后从已核备份回退，禁止覆盖新编辑。客户端只换 SmallGame。远程包由用户上传。

## #111 实测口径

rc.39 用 Python、tiktoken 0.14.0、Node、rg 运行 `python scripts/Measure.py`。按 o200k_base 分命令计数，统一 LF 并去末尾换行。基线为按路径排序的 rg 完整匹配和旧版逐行编号。核对路径、行号、原文以及跨段可还原性，含新工具返回提示。

| 样本 | 原输入 | 新输入 | 节省 |
|---|---:|---:|---:|
| 三个具体词 | 1174 | 581 | 593 |
| 宽泛词 Game | 7783 | 3645 | 4138 |
| 五段交叠读取 | 2647 | 1981 | 666 |
| 去掉宽泛词后 | 3821 | 2562 | 32.95% |
| 全部九次 | 11604 | 6207 | 46.51% |

只计这组工具返回文本，不代表整个会话、账单或未来固定节省率。rc.39 已离线复验，首次新版本落盘、在线换核和新场景驱动仍待实际验证。

## 大型投影的离线预建

使用 Java 25，在项目根目录运行 `gradlew.bat classes paths` 取得当前编译结果和依赖。以下 PowerShell 示例从独立素材目录读取原有 maps、templates，输出目录必须尚不存在。不得直接向运行世界生成。原件、区域和预建包只做本地交付。

```powershell
$cp = (Get-Content .local/server.cp -Raw).Trim()
New-Item -ItemType Directory -Force .local/plot-tools | Out-Null
javac -proc:none -encoding UTF-8 -cp "$cp" -d .local/plot-tools scripts/PrebuildMaps.java scripts/CheckPrebuilt.java
java -Xmx2G -cp ".local/plot-tools;$cp" io.github.jiaotianjian67.smallgame.PrebuildMaps .local/input/world/smallgame .local/plot-out example 11 1:map_a 2:map_b
java -Xmx2G -cp ".local/plot-tools;$cp" io.github.jiaotianjian67.smallgame.CheckPrebuilt .local/input/world/smallgame .local/plot-out example 11
```

把 example、11 换为游戏 ID 和 world/smallgame-arenas.properties 中该游戏已绑定的序号。编号与地图 ID 按 `plot:map_id` 传入，新增只分配空闲编号。每图输出 4 间房共 16 个 mca 与一个索引。检查逐区块重读所有非空气格，需每图出现 verified x4。停服备份并核实 region、entities、poi 均无重名或占用后，才把输出按 world 相对路径新增到原存档，同时保留点表、水面与投影。跨服不得强改原有维度绑定。

### 远程增量交付

1. 默认仅发 `-update.zip`，包含唯一运行 JAR、全部核准游戏 ZIP 和中文说明。地图没变时输入目录只放游戏 ZIP。旧式含主城安装包需显式指定 Deliver.ps1 的 -FullInstall。
2. 地图变化时，核准目录还需包含完整 map-assets.txt 和列出的原件。ReleaseCandidate.ps1 或 Deliver.ps1 接受 `-MapBaseline 0.3.0-rc.15 -ChangedMaps map_a,map_b`，基线取本地最近一版完整资源清单。仅将摘要新增或变化的资源放入 -resources.zip。人工核对差异与所列 ID、共享投影及点表一致。删除、改名和编号迁移另列人工方案，不自动删除。
3. 预建区变化时加 `-PrebuiltSource .local/plot-out`，只用上节 verified x4 的离线输出，ChangedMaps 仅列重建的 ID，逐图取索引及对应 16 个区域生成 -prebuilt.zip。仅更新预建区时可不带资源。地图变动与预建范围不一致时分两次运行 Deliver.ps1 -PackageOnly，按各自范围独立核对清单。不得传入运行存档。由主线核实用户提供的新增投影或改动路径。私人地图包仅限本地。
4. 变更说明写明服务器基线、受影响地图、维度、编号、冲突处理、安装与回退。停服前核实无人且无编辑，保存并完整备份，已有同名文件或区域必须先比对来源和编辑记录。禁止直接覆盖存档、绑定和服内修改。失败后停服恢复同一时点完整备份。
