# 分支、工作树与集成

首次导入保留 codex/0.1-foundation 的开发历史。后续从最新确认的 main 提交创建任务分支。正式任务使用 类型/Issue编号-简短英文描述，例如 feature/12-region-event、fix/13-player-recovery、gamepack/14-parkour、api/15-checkpoint、perf/16-arena-generation、docs/17-gamepack-guide。编号仅为示例，实际以 [Issue](ISSUE_POLICY.md) 为准。

## 如何选择

- **独立 ZIP**　本地试做可同目录新开对话。正式提 PR 时按任务分支隔离，限定各自的 gamepacks/游戏ID/ 路径。共享工作树会立即看见别人的改动。不要切分支、暂存其他目录、清理共享构建输出或使用 git add .。
- **修改核心、并行编译或改同一包的两个方案**　从已确认的同一提交创建各自的分支和独立工作树。两种方案在隔离测试服分别验证，不能把相同 ID 一起放进一个目录。
- **只读审查**　明确目标提交与对比基线，未提交的文件列出绝对路径。只读检查不必创建分支。

## 核心旁路示例

在仓库根目录执行前四条进行只读核对。下面建树命令只是示例，先明确任务及基线。未提交文件不会随工作树复制。

```powershell
git status -sb
git log -5 --oneline
git worktree list
git remote -v

$base = git rev-parse --verify 'main^{commit}'
if ($LASTEXITCODE -ne 0) { throw '无法确定基线' }
$dir = Join-Path $HOME '.codex/worktrees/sg-api-15/SmallGame-2'
git worktree add -b api/15-checkpoint $dir $base
git -C $dir status -sb
```

把新目录作为旁路工作目录，核对 HEAD 和分配记录一致。新工作树有单独的 .local 和 build，未跟踪产物、测试服和缓存不会自动复制。仅比较同一已确认基线上的提交。

## 审查与回退

1. 交付前检查 git status --short、git diff 和新增文件。只暂存任务路径，核对 git diff --cached --stat、git diff --cached --check 与完整差异。按单一目的提交。
2. 交回基线与分支头 SHA。集成人使用 `git diff --stat <基线>...<分支头>` 和完整差异审查。核对调用方、文档、测试、权限以及目标分支新增变更。冲突先确定归属，禁止直接覆盖他人工作。
3. 获得对应集成授权后，在集成分支合入，重新验证合并结果。实现与其依赖要按顺序集成。共享主线合并、远推、发布和打标签分别遵守 [开发约定](AGENTS.md)。
4. 已集成代码通过可追踪的回退提交恢复。ZIP 走 [同名备份恢复](GAMEPACK_GUIDE.md#验收与回退)。工作树保留到验收完成并核对未跟踪文件后再决定清理。不要强删或硬重置。
