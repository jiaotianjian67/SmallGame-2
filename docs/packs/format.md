# ZIP

[01 游戏包与扩展管理](INDEX.md) · 设计稿，实施状态见 [交接](../../HANDOFF.md)

根清单 manifest.json 拟包含 format、id、version、name、mode、description、icon、minPlayers、maxPlayers、level、requires、optional、commands。arena.json、rules.json、views.json 分别定义相对几何、规则和视图。文件名与 id 独立，原 ZIP 的 SHA-256 为修订键。所有文本 UTF-8。拒绝未知必需字段类型、重复 ID、非法资源名、越界坐标及悬空引用。

L1 为在线内容，L2 需启动期注册，L3 需服务端扩展，L4 新增双端效果且保留原版操作，L5 仅限制对应玩法。首版只执行 L1。依赖按能力名和支持版本判断，缺可选项走降级，必需项不满足时提供诊断并禁止准入。格式不兼容保留旧定义。
