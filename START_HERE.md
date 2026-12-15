# 接手顺序

1. 读 [开发约定](AGENTS.md) 和 [交接](HANDOFF.md)，执行 git status -sb、git log -5 --oneline、git remote -v，查明本地基线与未提交修改。
2. 对照 [原始任务书](SmallGame-项目总纲与开发任务书.md)、[产品边界](PROJECT_SPEC.md)、[决策](DECISIONS.md)。用户后续明确决定优先，冲突先记录再确认。
3. 从 [架构](ARCHITECTURE.md) 追到 [模块索引](docs/INDEX.md)，先读 [验收](docs/testing/acceptance.md)，再读本次变更涉及的契约和消费者。
4. 按交接中的实际命令复现基线。核对 [更新记录](CHANGELOG.md) 与交付摘要，文件缺失或摘要不符时重新标为待核验。
