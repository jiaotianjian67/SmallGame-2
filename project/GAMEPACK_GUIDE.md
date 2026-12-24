# 在旁路对话开发和迭代小游戏 ZIP

先从目标工作区 HANDOFF.md 和实际交付物核对平台版本。下文以 timed_floor 为示范 ID，不代表已有游戏或已分配任务。

## 在哪里开对话

1. 在 Codex 的 SmallGame-2 项目中新建一个对话，或从当前对话分叉。确认工作目录属于 SmallGame-2 仓库。本地试做可共用目录。正式提交先关联 [Issue](ISSUE_POLICY.md)，按 [分支规范](BRANCH_POLICY.md) 分开工作树，交付时遵守 [PR 规范](PR_POLICY.md)。若选择独立工作树，先看 [分支说明](BRANCH_POLICY.md)，新工作树不会自动带上未提交文件。
2. 每款游戏用一个固定 ID 和一个专属目录。建议先在主对话报备游戏名、ID、目录和目标，检查 [任务表](PARALLEL_TASKS.md)。不同游戏可以并行，同一款游戏的不同改版由同一个对话依次处理最简单。
3. 新建时复制下方第一段。已有包优先回原旁路对话继续，也可以开新对话贴第二段和文件路径。用自己的需求替换示范内容。
4. 由旁路按[直接交接流程](../CONTRIBUTING.md#旁路直接同步主对话)先查重建单，只发一次合并请求。主对话修好并回传一次后，旁路验证通过再发一次接入申请。共享目录里的文件可直接核查，独立工作树还要提供目录与提交。聊天记录、已部署包与任务状态不会自动同步。

两段开发提示词都可独立使用。发送前替换游戏 ID、分支描述、版本和玩法。额外的 GitHub 操作按你发出的授权执行。仅本地试做时，把授权及交接段替换为“仅本地试做，不创建 Issue、分支或 PR，不提交、不推送、不部署、不发布，交回本地路径和测试结果”。

## 新建游戏

下面以限时生存游戏为例。

```text
在当前 SmallGame-2 项目中，只开发一款独立 L1 小游戏 ZIP，兼容主对话指定的目标平台版本。
读 AGENTS.md、AI_CONTEXT.md、当前 HANDOFF.md。按需定位接口注册表、包格式和规则对应段落。
游戏名「限时地板」，id 和 alias 为 timed_floor，玩法版本 1.0.0。
2～8 人，单层，踩过 12 tick 后方块消失。最后一人存活即获胜。
60 秒时仍有多人存活则无人获胜。原版和增强端都要显示目标、人数、时间。
先检查同名文件、ID 和能力缺口。若目标目录已有内容，保留现场并说明。
只写 gamepacks/timed_floor/。源文件放 src/，版本交付放 releases/1.0.0/。
交付 timed_floor.zip、SHA-256、玩法说明、安装回退步骤、实测与未测清单。
按指南验证 ZIP 根目录并使用现有加载器复核。若缺少能力，按 API_REQUESTS.md
给出申请，不发明字段，不自行改核心、示例或共享文档，不覆盖已部署文件。
不升级平台。

以目标版本的 API_REGISTRY.md、docs/packs/format.md 和实际加载器为准。若 origin/main 仍为旧版，
只在独立分支提交本包，使用本地主工程的目标版本只读校验，PR 写明依赖，禁止夹带核心提交。
测试统一协调原服 127.0.0.1:25585，不另开服、不自行部署。不截图、不分析图片、不制作图文报告。
只交回变更、摘要、断言、脱敏结果及未测项。缺实测时列复测步骤。

我明确授权你在 jiaotianjian67/SmallGame-2 查重并创建本任务的 GitHub Issue，已有同一任务则复用。
我明确授权 SmallGame 项目主对话与各旁路对话双向同步，接口开发完成后直接通知对应旁路继续开发，旁路完成后直接通知主对话验收，以后不用我手动转发或逐次确认。
请把本任务的建议、接口缺口和阻塞先查重建单，再按 CONTRIBUTING.md 直接发送给主对话。
上报时附本对话地址和待续做事项，仅用于本地回传。每项任务只请求一次，收到修复就绪回传后继续原 PR，验证通过只发一次接入申请。不要自动催办、回执或报告中间进度。
交付时也直接发送以下摘要，并向我回报发送结果，不要让我复制转发。
按 BRANCH_POLICY.md 从确认过的 origin/main 创建独立工作树和 gamepack/<Issue编号>-timed-floor 分支。
仅提交本游戏目录的变更，推送该独立分支到 origin，并按 PR_POLICY.md 创建指向 main 的 PR，
正文用 Refs #编号 关联 Issue。不得推送 main、强推、合并、打标签、发布或操作正式服。
交回 Issue 和 PR 链接、工作树路径、基线与提交 SHA、验证结果和阻塞项。
```

## 迭代已有游戏

保证提供**当前实际使用的 ZIP 或其确切路径**。若服主用 /sg edit 保存过，服内 ZIP 可能比仓库源文件新。先对比 SHA-256 和四个 JSON，存在分歧时列出差异，确认采用哪一份。换文件名不能让相同 ID 的两个版本同时加载。

```text
继续维护 SmallGame 游戏 timed_floor。仅允许写 gamepacks/timed_floor/。
先读 AGENTS.md、AI_CONTEXT.md 和当前 HANDOFF.md，按需查相关接口与原包差异。
平台版本以主对话指定的交付物为准，当前实际运行包为
gamepacks/timed_floor/releases/1.0.0/timed_floor.zip。
先核对旧包哈希、源文件和现有验收记录。保留旧包，不覆盖任何历史交付。
目标玩法版本 1.0.1。只将踩踏消失延迟从 12 tick 改成 10 tick，
同步说明和 manifest.version。保持 id、alias、人数、限时和胜负逻辑不变。
若基线不符，先列出差异。若当前能力不够，按 API_REQUESTS.md 提出需求。
更新 src/，新产物写入 releases/1.0.1/timed_floor.zip。
列出四个 JSON 的实际差异、新旧 SHA-256、验证证据和同名回退步骤。
检查新旧房修订隔离。没做的测试标明未测。不要改核心或其他游戏，不升级平台。

以目标版本的 API_REGISTRY.md、docs/packs/format.md 和实际加载器为准。若 origin/main 仍为旧版，
只在独立分支提交本包，使用本地主工程的目标版本只读校验，PR 写明依赖，禁止夹带核心提交。
测试统一协调原服 127.0.0.1:25585，不另开服、不自行部署。不截图、不分析图片、不制作图文报告。
只交回变更、摘要、断言、脱敏结果及未测项。缺实测时列复测步骤。

我明确授权你在 jiaotianjian67/SmallGame-2 查重并创建本任务的 GitHub Issue，已有同一任务则复用。
我明确授权 SmallGame 项目主对话与各旁路对话双向同步，接口开发完成后直接通知对应旁路继续开发，旁路完成后直接通知主对话验收，以后不用我手动转发或逐次确认。
请把本任务的建议、接口缺口和阻塞先查重建单，再按 CONTRIBUTING.md 直接发送给主对话。
上报时附本对话地址和待续做事项，仅用于本地回传。每项任务只请求一次，收到修复就绪回传后继续原 PR，验证通过只发一次接入申请。不要自动催办、回执或报告中间进度。
交付时也直接发送以下摘要，并向我回报发送结果，不要让我复制转发。
按 BRANCH_POLICY.md 从确认过的 origin/main 创建独立工作树和 gamepack/<Issue编号>-timed-floor-delay 分支。
仅提交本游戏目录的变更，推送该独立分支到 origin，并按 PR_POLICY.md 创建指向 main 的 PR，
正文用 Refs #编号 关联 Issue。不得推送 main、强推、合并、打标签、发布或操作正式服。
交回 Issue 和 PR 链接、工作树路径、基线与提交 SHA、验证结果和阻塞项。
```

**只有一个现成 ZIP 时**，把它的绝对路径发给旁路对话，并补充“先只读核对四个 JSON，保留原 ZIP 和哈希，在新目录建立源文件，再做本次修改”。改内置示例时同样先复制到专属目录。要和原版示例共存，必须另取 id、alias 和文件名。

## 文件布局与打包

```text
gamepacks/timed_floor/
  src/
    manifest.json
    arena.json
    rules.json
    views.json
  releases/
    1.0.0/
      timed_floor.zip
      SHA256SUMS.txt
      NOTES.md
```

当前 [Gradle 任务](../build.gradle) 和 [打包脚本](../scripts/Build-Packs.ps1) 只遍历两个内置示例。新包可以直接使用以下 PowerShell 7 命令。它从清单读取 ID 和版本，不改构建文件。输出目录必须是新版本目录。

```powershell
$ErrorActionPreference = 'Stop'
$game = 'timed_floor'
if ($game -cnotmatch '^[a-z][a-z0-9_]{0,23}$') { throw '非法游戏 ID' }
$base = Join-Path 'gamepacks' $game
$source = Join-Path $base 'src'
$names = 'manifest.json','arena.json','rules.json','views.json'
$files = @(Get-ChildItem -LiteralPath $source -Force)
if ($files.Count -ne 4 -or (Compare-Object $names $files.Name -CaseSensitive)) { throw '源目录只允许四个指定文件' }
foreach ($file in $files) {
    $null = Get-Content -LiteralPath $file.FullName -Raw -Encoding utf8 | ConvertFrom-Json
}
$m = Get-Content -LiteralPath (Join-Path $source 'manifest.json') -Raw -Encoding utf8 | ConvertFrom-Json
if ($m.id -cne $game -or $m.version -notmatch '^\d+\.\d+\.\d+$') { throw '请核对 ID 和版本' }
$dest = Join-Path $base "releases/$($m.version)"
if (Test-Path -LiteralPath $dest) { throw '版本目录已存在，请先核对历史交付' }
$null = New-Item -ItemType Directory -Path $dest
$zip = Join-Path $dest "$game.zip"
[IO.Compression.ZipFile]::CreateFromDirectory((Resolve-Path $source).Path, [IO.Path]::GetFullPath($zip, (Get-Location).Path))
$archive = [IO.Compression.ZipFile]::OpenRead((Resolve-Path $zip).Path)
try {
    if ($archive.Entries.Count -ne 4 -or (Compare-Object $names $archive.Entries.FullName -CaseSensitive)) { throw 'ZIP 根目录错误' }
} finally { $archive.Dispose() }
$hash = (Get-FileHash -LiteralPath $zip -Algorithm SHA256).Hash
"$hash  $game.zip" | Set-Content -LiteralPath (Join-Path $dest 'SHA256SUMS.txt') -Encoding utf8NoBOM
Get-Item -LiteralPath $zip
```

这一步只检查目录、JSON 可解析性和摘要。加载器还要检查 [声明格式](../docs/packs/format.md)、[规则与动作](../docs/game/rules.md)、[归档预算](../docs/packs/loader.md)。不把 NOTES.md、备份、上级目录或额外资源装进 ZIP。Git 不自动追踪本地未提交文件。

## 验收与回退

1. 由主对话在固定测试服安排时段，使用独立测试角色。记录当前核心 JAR、游戏包版本和 SHA-256，旧包移至加载目录外保存副本。已有服内编辑草稿时先与编辑者协调。
2. 将新 ZIP 放入测试世界 smallgame/packs/，升级时同名替换。首次启用预设场地执行 `/sg init`。执行 `/sg reload` 等回复。核对 `/sg status`、`/sg help`、世界目录 smallgame/指令树.md 及 `/sg game timed_floor`。加载成功仍需确认可用维度。
3. 两名玩家执行 `/sg join timed_floor:1`、`/sg ready`。检查原版与增强 HUD、关键数值、退出、结算、位置和背包。示范玩法验证踩踏延迟、最后一人胜出和超时无人获胜。
4. 迭代时先让旧房占座，再替换和重载。另开 2 号房用新规则。核对服务端日志中两个修订的 SHA-256，验证旧局不变、新局生效。单独记录未测项目。
5. 回退时用已核验的旧 ZIP 覆盖同名文件，重载并在新房确认。已占座的房间仍锁原修订。坏包回退只保证当前进程保留上次成功加载的内容，重启前修复磁盘文件。

## 交回主对话

以下为旁路直接发送的审查请求模板。仅在无法直发时交给用户代转。

```text
请只读审查旁路交付。游戏 ID、版本、目录、基线提交为 <填写>。
Issue 和 PR 链接、工作树路径、分支及提交 SHA 为 <填写>。
本次改动为 <填写>，新旧 ZIP 路径和哈希为 <填写>。
已通过 <填写>，未验证 <填写>，需要公共接口 <无或需求编号>。
请核查兼容性、回退路径和遗漏，先不要合并、推送或发布。
```

## 同 ID 迭代与 rc.5 接口

[字段、声明和指令](../docs/packs/format.md#rc4-圆形场地与定时道具)。已有底包的迭代仍放 gamepacks/<id>/src。[回合扩展](../docs/packs/format.md#rc5-回合扩展)。VerifyGamepacks 首先完整加载内置包，再在全新目录按内部 ID 替换同名示例、保留未被替换的示例，并联合校验所有独立源。REPLACE 标出来源，VERIFIED 代表目录 ID 和临时 ZIP 哈希匹配。独立发布包仍须另验哈希和四文件。服务器目录仍禁止同 ID 两包并存，部署时保留原文件名。旁路分支若早于平台支持提交，使用主工作区的编译产物和验证脚本，从分支只读复制源到临时校验目录，勿把核心改动带入玩法 PR。
