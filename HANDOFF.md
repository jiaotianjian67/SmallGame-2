# 0.1.0-rc.19 · 2026-12-16

#52 基于 #51 cde9a54。运行 JAR SHA-256 为 5ba0d54101fc9b25d4189cad36eacc5c0e657d67e4e712e5ef977a9825941aec。增强端准备参数固定五项，右侧半行滚动，自绘按钮。关闭面板后使用现有 HUD 帧同步与原版一致的六项准备信息。协议编码及原四包不变，增强端同步换版。

- 首次离线 clean build paths 在 compileClientJava 退出 1，自绘控件中重复声明字体变量，移除后复测退出 0。25 项 verify、目录与替换检查、rc.18 原四包、103 组准备矩阵和侧栏帧及 RelayCheck 通过。
- 从 rc.18 升级前确认无人无编辑、保存停服并完整备份，回退恢复原双端核心，保留原世界和包。部署状态见本地记录。待双端实测按钮与键盘、缩放、半行滚动、关闭重开、成员准备同步和开赛离房清理。

# 0.1.0-rc.18 · 2026-12-16

#50 基于 #49 44f3afd。运行 JAR SHA-256 为 0f5c2e68ca9a5e7d1dc6913dab597508e713ff0b9b5f7d1fc011c6aa20257a03。双端子页返回仅切换面板。原版左下角第 1 格返回、第 2–4 格切换模式。增强端房间行按钮与上下滚动，超过 32 间在线房间时按需加载重叠区段。沿用原协议编码和四包，增强端同步换版。

- 首次离线 clean build paths 在 compileClientJava 退出 1，返回按钮多传高度，修正后复测退出 0。25 项 verify、目录与替换检查、rc.17 原四包和 103 组准备矩阵、RelayCheck 均通过。离线断言覆盖 1–256 条列表、滚动边界、行操作与面板父级。
- 从 rc.17 升级前确认无人无编辑、保存停服并完整备份，回退恢复原核心和增强端，保留原世界和包。部署状态见本地记录。未验双端实际点击、滚轮、拖动、缩放及返回时的位置与席位。

# 0.1.0-rc.17 · 2026-12-16

#48 基于 #47 8700aae。运行 JAR SHA-256 为 fdaf5d6a89875254d3a3fa99c3ca7a264aa37c465e4b3bfeb7107ff2b6eaccba。固定服和增强端已部署 rc.16，rc.17 未部署。原版准备菜单精简规则并重排成员，准备和取消不再改变菜单操作列表，避免因重新打开容器导致鼠标归中。

- 离线 clean build paths、25 项 verify、目录和替换检查均退出 0。交付 JAR 验证 rc.16 原四包与 103 组人数及模式组合。覆盖原版成员槽位、准备切换按钮一致性与增强端帧，RelayCheck 四模式 2–16 人通过。协议和包格式不变。
- 待验收：原版鼠标偏离中心点击底栏第 5 格，重复准备、取消及倒计时中断，检查鼠标、成员颜色、规则和换行。混合客户端确认增强端操作。升级前无人无编辑、保存停服备份，回退恢复 rc.16 核心并保留原包及编辑。

# 0.1.0-rc.16 · 2026-12-16

#46 基于 #45 e251319，核心 SHA-256 为 95d7ed22c36a94ce91dbeb350cd128ad3c5a914aad8de1a0e3d168348e144964。固定服运行 rc.15，rc.16 尚未部署。原版准备区入房保留侧栏，主动打开房间控制面板。原版背包与菜单底栏按当前投影处理点击，禁止移动真实物品。增强端入房自动进房间页，指南针、G 和 /sg 主动进入首页，点击当前房间进二级页。

- 离线 clean build paths、25 项 verify、目录和替换检查退出 0。LobbyCheck 覆盖背包和菜单底栏位置、点击类型、按钮、面板路由。交付 JAR 验证 rc.15 原四包、准备帧 103 组、RelayCheck 四模式 2–16 人通过。协议与包格式不变。
- 待固定服双端验收。复核真实点击回包、关闭重开、准备和取消、离房传送、物品恢复及比赛 HUD。授权升级后无人无编辑再备份换核，增强端同步换版重连。回退使用原 rc.15 核心与原四包。

# 0.1.0-rc.15 · 2026-12-16

#44 基于 #43 e94eb95。运行 JAR SHA-256 为 d2ef77821c344c5672985be4c34593b20d1aa00ab608604f3c99e9f5145594ee。固定服已部署 rc.14 四包，本候选未部署。正常离房和结算返回同维度公共大厅，淘汰先旁观。游戏大厅与房间共用首次快照，主动返回主城时恢复。四包沿用 rc.14 原始 ZIP。

- 离线 clean build paths 首次退出 1，Gradle 本地连接失败，沿用上版短临时目录。第二次退出 1，PlatformCheck 检出指令树不同步，更新后复测退出 0，25 项 verify、目录及替换检查通过。交付 JAR 离线验证四包、103 组人数与模式的准备状态帧，以及烫手山芋四模式 2–16 人。
- 待验收：固定服无人且无编辑后保存停服备份，复核 (0,166,-40) 公共大厅空间。原版及增强端验证 1/5/9、准备和取消、缩放与头像、旁观离开、正常结算、重复选房、跨维度、断线与主城背包恢复。只记录断言与脱敏事件。回退恢复 rc.14 核心及原配置，保留四包与新增编辑。

# 0.1.0-rc.14 · 2026-12-15

核心 f3a5243af09874b99ceefc026b0a9f32f94b256d。运行 JAR SHA-256 为 662CD48309A07DB47FF0326B1491F3CA85A57964F77F30B771D4EFCB6B97CCD8。

- 首次 clean build paths 在 verifyRelayCheck 退出 1。测试误读无变化帧，已改为断言无增量时返回 null，另触发心跳检查。重新执行 gradlew.bat --offline clean build paths 退出 0，25 个 verify 任务。目录验证 VerifyGamepacks 和 node scripts/CheckGamepackCI.mjs 均退出 0。
- 交付 JAR 优先加载，RelayCheck 使用四包目录。三个原包与烫手山芋 candidate-01 同时加载，后者四模式逐人数 2–16 离线检查通过。覆盖即时判胜、隐藏帧、移速修饰符。场地离线采样 518400 次。未部署、未做双端 F2、真实网络抓包、多人手感或故障恢复验收。
- 下一步由 #22 / #28 旁路在原分支复核候选，按[验收矩阵](docs/testing/acceptance.md)协调固定服。原服保留 rc.13 与三包。升级需停服备份及重连，回退移除依赖新接口的包并恢复旧核心、旧包与备份。

# 0.1.0-rc.13 · 2026-12-15

本地 fix/rc13-opening-camera，开场 1dae95d，采集 0adbbc2，双人局及最终核心 a8545c8ffa7b3aa6069578167edf57634581e3c6。运行 JAR SHA-256 为 B0F4D7D1A38D55FF88FC8B59D39B2594D825F04836CE05430F0349097C2D47D0。

原服 127.0.0.1:25585，控制文件 .local/playrc13c.cmds。保留 TNT Run 1.0.2、色盲派对 1.0.2 candidate-03 和雪球大战 1.2.0。恢复 rc.12 要先恢复雪球大战 1.1.1，再换核心，备份 .local/backups/before-rc13。不要覆盖世界或线上编辑。

原准备倒计时后独立镜头环绕 120 tick，按出生脚位升高 8.5 格，悬停 60 tick 后开赛。双人胜者可在终局前确定，旁路测试应分别检查 winner() 和 done()。干净构建 20 项通过，三款经典模式完成原服双端验证。详见 dist/0.1.0-rc.13/功能图解.md 与 验证记录.md。未逐派对模式和高延迟验收。#29 仍需自然鼠标边走边转及丢帧条件复测，确认不漏挖、松手即停。未推送、合并、发布。

# 0.1.0-rc.12 · 2026-12-15

核心 7f57704f2ff68636e554da785a08da5b55ece2c0，分支 fix/rc12-spectator。运行 JAR SHA-256 为 9764F4D0C847E8545CE08113EA6E03236D8266D5507AC2DB44F65EEDE7B8D8A7。原服 127.0.0.1:25585 已保留雪球大战 1.1.1、色盲派对 1.0.2 candidate-03、TNT Run 1.0.2。控制文件 .local/playrc12b.cmds，rc.11 备份 .local/backups/before-rc12。

原版倒计时最后 6 秒逐 tick 更新进度。两端在本房定镜结算，提前出局 60 tick 后自由飞行，终局全员重新定镜 60 tick 后恢复。旧 ZIP 无需改动。干净构建 20 项检查通过，三款游戏在原服各跑一局经典模式，最后空房、零席位、无隔离。证据在 dist/0.1.0-rc.12/功能图解.md 和 验证记录.md。尚未逐模式覆盖、做高延迟体验测试或断线压力测试。后续重点核对多人同时离场后的快照和观战边界。未推送或发布。

# 0.1.0-rc.11 · 2026-12-15 · #19 #20 #21

本地 fix/rc11-cover-and-items，核心 435f851b66cede4e3b2ba5e6725fd9186d4418f0，JAR 6E9BD8C42FA059A11B4073A2F4A4CD433E67EAA7C22BE2D760D9A4C5E9547F4C。原服 127.0.0.1:25585，控制文件 .local/playrc11.cmds，备份 .local/backups/before-rc11。保留雪球大战 1.1.0、色盲派对 1.0.2 candidate-03 和 TNT Run 1.0.2。不要用示例覆盖。回退先换回兼容包再恢复旧核心。

21 组检查、四组 ZIP 加载、双端实机通过已列路径。平地位移 3.007 倍，分段 9/10/16 次挖穿，色盲三局 102 轮有 7 轮距离降级。证据及限制见 dist/0.1.0-rc.11/验证记录.md、功能图解.md 和 SHA256SUMS.txt。未做满员压测、主观试听、所有跨房或旁观者对抗边界。#22 / PR #28 仍等待 #23–27，未包含在本版。未推送核心、合并或发布。以下是历史记录。

# 0.1.0-rc.10 · 2026-12-15 · 手持物品显示

固定服已升级 5d7bd7ce1e9ccc76d775c3798cd3819cebe958c4。控制文件 .local/playrc10.cmds，备份 .local/backups/before-rc10-hands。三包保持原样。21 组检查及五模式双端互看通过。dist/0.1.0-rc.10/ 含运行 JAR、三包、图解、验证记录及回退说明。未测满员带宽与断线压力。#19、#20 为独立需求，本次未改击退或挖掘。未推送或发布。以下为历史记录。

# 0.1.0-rc.9 · 2026-12-15 · #14 #15 #16

本地 fix/14-rc9-layout-tools，核心 96d8f2056036de6b6e07b17624956e471e91c8d9，JAR SHA-256 C396EE7A00715B07B4DAC1D695A049382A757FF27E96837743D72A91682A1C47。dist/0.1.0-rc.9/验证记录.md 含只读验证命令和未测项。[字段契约](docs/packs/format.md#rc9-人数半径表与分层采集)。20 组离线检查通过，已部署固定服，未合并或发布。

固定服 127.0.0.1:25585 保留 rc.9，控制文件 .local/playrc9.cmds，备份 .local/backups/before-rc9-2103。色盲派对 1.0.2 candidate-02、TNT Run 1.0.2 和雪球大战 1.0.0（#17 c1b9df1）双端试玩路径通过。勿用示例覆盖。实测上至 9 个连接，12 人上限不变，16 人仅离线。未重测羽毛二段跳、色盲经典、跨房与满载。详见本地 dist/0.1.0-rc.9/实机验收/ 下验证记录.md、功能图解.md 和 SHA256SUMS.txt。

# 0.1.0-rc.8 · 2026-12-15 · #4 / #8、#6 / #7

本地 fix/4-rc8-layout-coverage，核心 b162fcab54d15cd52174f228c37298de0eab70e9。固定服 127.0.0.1:25585 在原世界运行最终 JAR，SHA-256 为 326775AEBBFF07CA2DD73DED5A2AD83B1E29A21DB028E4BEC56E1EB5C7714A5F。控制文件 .local/playrc8final.cmds，日志 .local/playrc8final.log。rc.7 备份在 .local/backups/before-rc8。20:15 复核两个 1.0.1 原包和零席位。

- dist/0.1.0-rc.8/ 含验证记录、28 张 F2 图解、逐轮证据和校验表。17 组检查、16 个 ZIP 输入。公共布局规则见 [rules](docs/game/rules.md)。双端实机 ColorParty candidate-02 经典和派对各 32 轮均无固定点，TNT Run 1.0.2 原包跨格与定时道具复验。未改游戏包。
- 15×15 最少 9 格与 25×25 最少 25 格的 √13 距离仅做离线校验。远程 CI、压力测试未运行。后续集成须复核实际合并 SHA、旁路 PR 与 main 协作文档，避免提交本地线程信息。当前未推送、合并或发布，停留在 0.1.0。

# 0.1.0-rc.7 · 2026-12-15 · #9 #10 #11 #12

本地 fix/9-rc7-match-framework，代码 0eddf8ae2b41155d5378b1171f212144d8d4ced6。固定服 127.0.0.1:25585，原 .local/server/world，控制文件 .local/playrc7.cmds，日志 .local/playrc7.log。停服备份 .local/backups/before-rc7-1918。运行 JAR SHA-256 为 C782957F61E69BBD0268D436C0F78B070C2317707D9D568FB20514D441E4F7E9。已恢复两个 1.0.1 包，测试角色全部退出，无房间或隔离。

- [验收范围](docs/testing/acceptance.md#rc7-固定服--9–12) 和 dist/0.1.0-rc.7/功能图解.md。17 组检查通过，38 张 F2 图。沿用 rc.6 大厅，未进入 0.2.0，未推送、合并、发布或关闭 Issue。
- #6 / PR #7 原包 083ff7935758e885bf771023b91142a9c51bd7c6 的 #9 阻塞在本候选已解除。旁路可继续审查，建议下一次改包时使用形状中性文案。平台须先集成。#10 [契约](docs/packs/format.md#rc7-方形与圆形场地转换) 已实现，取代前文档池的提案状态。
- #4 / PR #8 的 candidate-02 尚无固定服记录。此次色盲派对回归仅针对 1.0.1。未运行远程 CI 和满员压测，后续按独立包修订协调验收。

---

# 0.1.0-rc.6 · 大厅单入口 · 2026-12-15

固定服已更新，原 world、端口、两个 1.0.1 包及指令树不变。备份 .local/backups/before-rc6-1900。运行 JAR SHA-256 为 CAD0C34558E7CEC64B27D0ED96C35EFBE9143F58B630A900926A680E82C258F2。测试角色已退出。

用户确认增强端大厅保持本版外观，以本机 dist/0.1.0-rc.6/screenshots/home-SGEnhanced.png 为回归基准。目录内有双端图解和验证记录。13 组本地检查、两端五页、两款游戏入口、跨游戏同号房和一局结算已核对。未实测跨页满载、重连清空及旧增强端，未运行远端 CI。仅本地候选，未推送。#7 卡边仍阻塞，方圆切换未实现。

# 0.1.0-rc.5 · #3 回合扩展 · 2026-12-15

## 2026-12-15 · TNT Run 1.0.2 固定服验收

[PR #7](https://github.com/jiaotianjian67/SmallGame-2/pull/7) 候选 083ff7935758e885bf771023b91142a9c51bd7c6 暂缓合入。双端实测发现通用踩踏只看中心格，玩家可卡在已消失格旁持续领道具。[复现与复测门槛](docs/testing/acceptance.md#tntrun-102-固定服) 供核心处理，旁路保留原 ZIP。方圆切换仅为 [接口草案](API_REQUESTS.md#方圆切换草案--待确认尚无可执行指令)，尚未实现。

固定服已同名回退并复核两个 1.0.1 包，空房无隔离。图解、验收记录、录音和哈希清单在本机 `dist/tntrun-1.0.2-rc.5/`。本次未改核心或游戏包。

## rc.5 原交接

基线 5c883e9，本地 api/3-round-options。核心 2907f499aa0cf2b2e9d33e281f44d04630470455，含 CI 的提交 5a2b79debc8b135a46b57323dbdfa941cdf004c8。未推送、合并或发布。未修改任何游戏包，未进入 0.2.0。[字段与候选迁移](docs/packs/format.md#rc5-回合扩展)。

- 固定服 .local/server/world，127.0.0.1:25585。控制文件 .local/playrc5.cmds，日志 .local/playrc5.log。备份 .local/backups/before-rc5-1830。临时夹具已撤下，恢复原 arena_3 和绑定，两个 1.0.1 ZIP 未变。运行 JAR SHA-256 为 CC3DC7E3865E6777BF02C686F3EECDE272DEEE5F996C1A78E2AFA6FCC089810F。
- dist/0.1.0-rc.5 内含接口交接、20 张双端截图、验收记录与摘要。12 组检查、三种目录组合、五项 CI 回归、#8 原候选 32 轮旧语义、独立夹具双端 31 轮通过。未运行远程 CI，未部署 #8 或验收实际玩法。故障记录和复测见验证记录。
- #4 原旁路在 #8 保留 candidate-01 并新建 candidate-02，按交接更新两个 choose、modes 和 requires、测试及预览。阶段 21/26/31 和 36/24/16 仅作示例。平台先合入，旁路继续独立开发。主对话收到新候选后协调原服同名更新、实机跑图、两模式隔离、联机道具、退出恢复和回退验证。

---

# 0.1.0-rc.4 · 公共接口 #5 交接 · 2026-12-15

[申请 #5](https://github.com/jiaotianjian67/SmallGame-2/issues/5) 已在本地 api/5-timed-grants 实现，基线 c531fad，核心 c03cc1805be7e04c76ef221b1037e6a007b7441f，包含 #3。未推送、未合并或关闭任何 Issue。未进入 0.2.0。首个支持版本 0.1.0-rc.4，格式 1、L1 和协议 1.0 保持。详见[规范与命令](docs/packs/format.md#rc4-圆形场地与定时道具)。

- 原服 127.0.0.1:25585 使用 .local/server/world。当前控制文件 .local/playrc4.cmds，日志 .local/playrc4.log，替代下文旧文件。升级前正常停服备份 .local/backups/before-api5-1814。临时 course_sample 及其 .bak 已撤下，专用 arena_3 从备份恢复，原两项绑定、启动参数、配置值与两份 ZIP 一致。JAR SHA-256 为 5B99F68FDBD42D2F54519B333C6A34EBC1FCD4D0449E0AB4504E32E7594DED33。
- dist/0.1.0-rc.4 内含旁路交接、16 张双端实拍、验证记录、摘要和回退说明。干净构建 11 组检查、三版原包回归、最大场地双端实服、音效探针与同房重租已验证。发放按开局 tick 而非轮次。未用道具替换，定时模式掉线不补。旧增强端完整倒计时需更新。未实测旧增强端、音频听感、高并发或故障注入。
- 原旁路在 #6 / Draft PR #7 的 gamepack/6-timed-floor-delay 继续制作 tntrun 1.0.2，仅改 gamepacks/tntrun/。平台先集成。主对话收到包后对照原件，协调固定服同名更新、旧房锁定、新房双端、退出恢复和同名回退，验收前不标记玩法完成。ColorParty 旁路沿用 #3。不要推送核心或覆盖共享主线。

---

# 0.1.0-rc.3 · 公共接口 #3 交接 · 2026-12-15

已审查并实现 [#3](https://github.com/jiaotianjian67/SmallGame-2/issues/3)。本地分支 api/3-rounds-modes，代码提交 d2e2b5c，基线 778e98b。未推送、未关闭 Issue、未开始 0.2.0。游戏包由旁路接续，未修改 examples。首个支持版本为 0.1.0-rc.3，格式及双端帧版本不变。[接口片段](docs/packs/format.md#rc3-回合与房间能力)及[规则语义](docs/game/rules.md)。

- 固定服沿用原 world 和 127.0.0.1:25585，当前控制文件 .local/playrc3.cmds，日志 .local/playrc3.log。升级前备份 .local/backups/before-api3-20261215-175846。测试专用 tiles_sample 已撤下，arena_3 恢复备份，两个原有绑定及 1.0.1 ZIP 不变。新控制文件替代下文历史文件，启动前先核对进程。服务器 JAR SHA-256 为 1D32C8FFDB5A26954EE8406C07AB39B21A142E924C82135BAAC0DBA8F09FEF70。
- dist/0.1.0-rc.3 下有《旁路交接.txt》《功能图解.md》《验证记录.md》和运行文件。七组检查、原 ZIP 回归、双端投掷及两房隔离有分层证据。交叉审查发现跨维度预测序号沿用，已修正，最终构建在原服验证进退房重置与重放拒绝。未再跑完整双端局，未做真实跨房攻击或高并发压测。
- 旁路只读本分支的 API_REGISTRY.md 和格式规范，在自己的独立分支改包，不夹带核心提交。先核对当前包和 rc.2 的哈希。合入顺序为平台后游戏包。旁路开发完成前不能把测试夹具当作新版玩法。回退时先撤下依赖新能力的包，恢复配套旧核心和 ZIP。保持测试服回环绑定和正常保存停服。

---

# 0.1.0-rc.2 交接 · 2026-12-15

本次为本地修复，暂停 0.2.0。分支 fix/rc2-playtest，基线 ebee7aa，含文档 PR #2 的模板内容，未合入 main。成果在 dist/0.1.0-rc.2，查看《功能图解.md》《验证记录.md》和 SHA256SUMS.txt。JAR SHA-256 为 9F12609BE949DB8065ACFA01B3E6B19ED914766D5AFFC4BD02A00B13B1A82A5E。

## 固定测试环境

- 只复用 127.0.0.1:25585，.local/server/world，Java 25、MC 26.1.2、Loader 0.19.3、Fabric API 0.154.0+26.1.2。离线认证只允许回环。不得更换端口、创建另一个服、清档或杀进程。停机前确认无在玩用户，并保存备份。
- 升级前备份在 .local/backups/before-rc2-20261215-171957，含 world、mods、启动参数和配置。保留维度映射和原世界。服务器已启动，当前控制文件 .local/playrc2.cmds，日志 .local/playrc2.log。先检查端口、进程和日志，再用 Add-Content 向控制文件逐行追加 list 或 sg status 等指令，不重复启动。旧 play.cmds 不再生效。控制进程离线时，在 .local/server 使用 Java 25 和原 @launch.args 启动，不覆盖配置。不得恢复 rc.1 后继续使用新版 ZIP。
- 下次交付继续附每项功能入口、原版及增强端实际 F2 截图和证据。只在分配给自己的测试角色操作。协议探针不能代替实机。复用下方构建命令，验收矩阵新增跨版本原包校验。
- 初次构建因指令树变化退出 1，更新根指令树后通过。实机发现原版首次菜单同步抹掉指南针和准备区跨区块明暗分界，已修正并复拍。51 项包断言、平台、网络检查及上一版原包构造验证通过。未完成全部缩放、重连、拒收资源包、压力及故障恢复测试。须补齐才考虑正式版，禁止把旧版测试结果直接算作本版通过。

---

# 0.1.0-rc.1 交接 · 2026-12-15

分支 codex/0.1-foundation，需求原文 5889922，运行代码 9650b49，测试脚本 556bf0b。用户已确认 Q1–13，后续文档提交以 git log 为准。根目录 [开发入口](START_HERE.md) 和 [模块索引](docs/INDEX.md)。开发阶段未发布。用户随后授权首次推送至 [私有仓库](https://github.com/jiaotianjian67/SmallGame-2)，保留开发分支并将完整基线导入 main。未打标签或进入 0.2.0。

## 构建与结果

本机 Windows、JDK 25.0.1、Gradle Wrapper 9.5.1、Loom 1.16.3，游戏依赖见 [安装说明](README.md)。默认 Java 17 不适用。在本机有完整 Gradle 缓存时使用下列 PowerShell 命令。新环境去掉 --offline。临时目录用于规避本机 JDK 使用 Windows 短路径时的 UnixDomainSockets connect 异常。

```powershell
$env:JAVA_HOME="$env:APPDATA\.minecraft\runtime\java-runtime-epsilon"
New-Item -ItemType Directory -Force "$HOME\sg-temp" | Out-Null
$env:JAVA_TOOL_OPTIONS="-Djdk.net.unixdomain.tmpdir=$HOME\sg-temp"
.\gradlew.bat --offline --max-workers=2 clean build paths
```

- 首次 test 因未发现 JUnit 测试失败。已将三个带断言的 Java 主程序绑定到 test 和 check，任务失败会阻断构建。候选干净构建与最终重建均退出 0，JAR、两个 ZIP 和指令树逐字节一致，PacksCheck 36、PlatformCheck、WireCheck 通过。重新生成的指令树与根文件一致。
- 本机专服 scripts/Server.ps1 使用 127.0.0.1:25585 和独立 .local/server，客户端 scripts/Clients.ps1 可经 scripts/Traffic.mjs 的 25586 计量。测试进程已结束。用户同意此隔离测试的 EULA。严禁对外开放离线测试端口。已将故障注入世界归档为 .local/server/rc1-fault-injection-world，复测使用新测试世界。
- 候选专服和三个协议探针进程正常退出，退出码 0。真实客户端使用临时身份，正常停服后结束测试进程。离线身份触发 Realms、用户属性和密钥请求失败，未阻止回环入服。计量进程采集完成后主动结束。原始工作记录在 .local/rc-build.log、s3.log、p3.log、p5.log、traffic.log 和 clients 下两个 1447 开头时间批次，交付只含筛选证据。
- 交付目录 dist/0.1.0-rc.1，JAR SHA-256 为 6D559D820F20B2D0955F030E54D76A8634D7F1967FDDE0285324BE55C73D5C5B。其余文件见 SHA256SUMS.txt。按 [README](README.md) 部署及回退。示例包可从 [examples](examples) 重建。

## 未完全验收

候选版可用于本机试玩。详见 [验收矩阵](docs/testing/acceptance.md) 和 [性能记录](docs/testing/performance.md)。截图捕获返回其他前台应用，未向前台注入鼠标和按键。真实双端以专服命令驱动，真实鼠标点击、缩放后排版、拒绝外部资源包、真实客户端重连、命令补全下拉显示待人工或专用前台环境复核。已用协议模拟点击、重连、旧操作及回退。先复测这些项目并保留截图或真实客户端日志，再决定是否冻结正式 0.1.0。优先处理同步建场耗时尖峰。内存快照无法承受进程崩溃，禁止生产部署。
