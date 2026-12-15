# Issue 管理规范

[新建 Issue](https://github.com/jiaotianjian67/SmallGame-2/issues/new/choose) · [任务列表](https://github.com/jiaotianjian67/SmallGame-2/issues) · [里程碑](https://github.com/jiaotianjian67/SmallGame-2/milestones)

## 哪些工作要登记

正式新增或迭代游戏包、核心修复、功能、公共接口、重构和性能工作先查重，再开 Issue，按 [PR 规范](PR_POLICY.md) 交付。临时参数试玩可留在本地。拼写和链接修复可直接提文档 PR。首次空仓库导入保留本地历史，无须追溯补建任务。

GitHub Issue 负责目标、范围、优先级、负责人、进度和验收结论。一个 Issue 对应一个可验收结果。跨游戏公共能力单独立项，调用方以 `Depends on #编号` 记录依赖。聊天和本地表格用来起草或协调文件占用，避免维护两套状态。

## 标题和分类

标题采用 `[类型] 可观察的行为或结果`。例如 `[Bug] 玩家退出后侧栏未恢复`、`[GamePack] 限时地板 1.0.1 调整踩踏延迟`。模板自动提供初始分类，分派时补齐下列标签。

|维度|取值及用法|
|---|---|
|类型|bug 缺陷、feature 新功能、enhancement 改进、api 接口、gamepack 游戏包、architecture 架构、performance 性能、documentation 文档、testing 测试、refactor 重构|
|模块|按影响添加 module:packs、module:server、module:game、module:player、module:network、module:client、module:testing，可多选|
|优先级|P0 为存档损坏、权限失控等需立即止损的问题，P1 为核心流程阻塞，P2 为一般改进，P3 为可延后项。每项选一个|
|状态|status:triage 待评估 → status:ready 可分派 → status:doing 开发 → status:review 审查 → status:verify 验收 → 关闭。阻塞时改用 status:blocked 并注明解除条件，恢复后替换状态标签|
|版本|用 Milestone 归入已确认的平台版本。独立 ZIP 在标题和正文记录自己的版本。未排期先留空|

## 分派与关闭

1. 报告人写明基线、最小复现或使用场景、预期、非目标、可验证结果及脱敏证据。接口需求参照 [接口申请表](API_REQUESTS.md)。涉及正式数据的问题先停止有风险的操作，禁止上传世界、凭据和原始玩家日志。
2. 主对话核对现有能力、依赖与写入范围。重大架构、体验或版本变化交用户决定，未确认前仅评估。分派时写明负责人、旁路名称、基线 SHA、分支、允许改动的文件和验收人。
3. 旁路在交接中回报提交、测试和阻塞。只有得到对应外部操作授权才在 GitHub 创建、评论或更新。未获得授权时交回可直接粘贴的草稿。
4. 复核验收证据后关闭。尚缺实机验证时保持打开，列出剩余步骤。重复项链接原 Issue，拒绝或延期记录理由，回归时附上重现版本并重新打开或关联新缺陷。
