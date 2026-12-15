# 0.1.0 交接

当前分支 codex/0.1-foundation，原文基线 5889922。阶段一设计稿，第一轮决定已记录，待确认框架边界。无远程推送，无可安装产物。原文 SHA-256 为 718B7FD1E83B312C3EDF0377A07D1FC3BCC299946AC6767BD2D7C071F86AF54C。

本机默认 Java 17，候选 JDK 位于 %APPDATA%\.minecraft\runtime\java-runtime-epsilon（25.0.1）。本机 Gradle 9.5.1、Loom 1.16.3、Minecraft 26.1.2、Loader 0.19.3、Fabric API 0.154.0+26.1.2 有缓存。未运行构建或启动游戏。

先读 [入口](START_HERE.md)、[决定](DECISIONS.md) 和 [验收](docs/testing/acceptance.md)。访谈后固定共享类型、测试样例及预算，再实施三个框架。A1–A7 均未执行。没有世界或配置需要回退。仅可使用隔离测试世界。
