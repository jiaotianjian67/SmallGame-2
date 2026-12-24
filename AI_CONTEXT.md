# SmallGame 快速接手

## 当前协作方式

仅使用 [main 与 dev](project/BRANCH_POLICY.md)。日常提交进 dev，通过验证且用户要求同步主干时快进 main。旧旁路继续使用本地工作树，禁止自动重新推送归档分支。仅在要求审查时创建或更新 dev 到 main 的 PR。下文与此冲突的旧分支和自动建 PR 流程停止使用。

先看 AGENTS.md、本页、[当前交接](HANDOFF.md)。当次用户指令优先。以下命令在项目根目录执行，工具使用 Node 22.14+，构建用 Java 25。旧工作树缺少本页时从指定集成基线只读查阅，勿把核心改入包分支。

## 找到基线与代码

- `node scripts/Context.mjs brief` 获取工作区、磁盘对照、待办和上次验证。完整状态用 `status`，精准读取用 `method 类.方法 任务号`，检索用 `refs 词`、`impact 词`。见[脚本用法](scripts/README.md)。交接写明候选、运行服及待验收项。切换工作树时重核，不把 main、开发分支和已部署版本混用。
- 候选版本以 build.gradle 与 HANDOFF 首段为准。当前开发线 0.4.0，固定服版本需核对运行日志与实际 JAR 摘要。对用户只交付含雪城的完整远端 ZIP、中文更新说明、记录与验收清单，摘要放入清单。其余独立产物继续本地归档。
- `node scripts/Context.mjs find Ownership` 首次建立 Java 声明索引，随后按文件元数据增量更新。结果最多 24 条。索引只做定位，重名用完整相对路径，多行声明、调用方、未收录项用 `rg -n -F '目标' src`。元数据可能失真时用 `find Ownership --force`。
- `node scripts/Context.mjs read Ownership 5-24 taskA` 每次最多 80 行。为当前对话任务选独有代号，只有相同代号、路径、行区间和内容才跳过输出。每次读取会在本机核算片段摘要。省略代号、追加 `--force` 或换新代号可重读。上下文压缩后若缺原文请重读。缓存仅存于 .local/context，索引不保存源码正文。
- 先搜入口与测试，再看变更行、调用者和断言。修改后优先 `git diff -U3 -- 文件`，同时核对暂存和新文件。不要循环打印整份源码、历史对话、日志或重复读相同契约。

|任务|首次定位|按需查阅|
|---|---|---|
|包加载、校验、接口申请|Packs、Schema、Api、CapabilitiesCheck|[注册表](API_REGISTRY.md)、[格式](docs/packs/format.md)、[申请](project/API_REQUESTS.md)|
|比赛、场地、道具|Game、Room、Arenas、RoundLayouts、Cover、Loadout|[规则](docs/game/rules.md)、同名 Check|
|归属、交接、边界|Ownership、Contact、HolderDisplay、RelayCheck、InsetCheck|[公共契约](project/CONTRACTS.md)|
|原版、增强端、网络|SmallGame、Vanilla、Pages、Frames、Wire、ClientMod|[模块索引](docs/INDEX.md)、WireCheck|
|ZIP 旁路、交付|仅写指定游戏目录，保留旧包|[模板](project/GAMEPACK_GUIDE.md)、[交接与授权](CONTRIBUTING.md)|

## 按风险选择验证

改前列失败场景。下表命令均加前缀 `node scripts/Workflow.mjs`。高层包含静态检查，不逐层重跑。开发中按影响选择，候选交付统一执行 T3。成功只看摘要，失败先查 .local/checks 对应日志中的错误及附近行。

|级别或命令|适用范围和额外验证|
|---|---|
|doctor|检查 Java 25、Gradle 入口与回环，已知错误才重试 TCP。|
|compat|当前构建对照上版原包、在用包、可选附加目录，离线矩阵。|
|jdk|检查 JDK 25，先看 JAVA_HOME，再查本机 Minecraft 自带 JDK。仅切换当前脚本进程|
|T0|文档、入口路径、版本、7/21 计数和 Git 差异。工具改动另测实际行为|
|T1 OwnershipCheck|局部算法，按实际类名替换，可并列多个 Check|
|T2 ContactCheck RelayCheck|公共接口或界面，定向测试、组装、包目录和替换检查。另验受影响旧包、双端真实交互|
|T3|架构或候选，干净构建、全部 Gradle 检查和包检查。另按[矩阵](docs/testing/acceptance.md)验各游戏、兼容、恢复及混合客户端|
|server|只读核对固定服磁盘配置及核心、包摘要。升级前由获授权主对话独立核对无人、编辑、保存停服、备份与回退，不自动部署|
|audit|核对 dist 当前版本 SHA256SUMS、单 JAR 及 ZIP。人工复核证据和范围后按[候选交付](CONTRIBUTING.md#候选版自动交付)执行 Git 流程|

主对话完整候选交付按[脚本用法](scripts/README.md)运行 ReleaseCandidate.ps1。构建和验收已完成时可单独运行 `pwsh -NoProfile -File scripts/Deliver.ps1`，见[本机升级与远程更新包](CONTRIBUTING.md#本机升级与远程更新包)。只打包追加 `-PackageOnly`。回复附远程包、独立 JAR、游戏包与中文说明。

同一输入、构建和环境的有效结果可复用，变更后重验受影响部分。禁止截图、分析截图或制作图文报告。记录测试类型、版本摘要、预期、结果、退出码、脱敏事件和未测项。日志不能证明视觉、声音与手感，缺实测就标未验。

## 控制上下文

默认单人处理。复杂任务在有授权时只拆 1–2 个互斥范围，传递任务、契约和路径，由集成人统一构建及原服验收，保留独立复核。可选推理强度按风险设置，文档和参数低，普通修复中，架构、兼容与故障高。把相关修复集中到同一候选，避免逐小改重复交付。

每 3–5 个候选或阶段结束，更新本页和交接，再决定是否新开主对话。旧对话留档，旧交接按版本追加至 [历史](HANDOFF_HISTORY.md)。交接待办、证据、工作树和未决授权，核实新主对话与旁路的实际联系目标后再切换，避免两个主对话同时写入。私有标识不入库。
