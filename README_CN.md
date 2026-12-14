# StarFlow 1.8.9

StarFlow 是以 MCP919 反编译源码为基础的 Minecraft 1.8.9 客户端项目。当前仓库包含 Minecraft 源码与资源、Gradle 构建配置，以及 StarFlow 自有的 LWJGL 平台适配和音频代码。项目仍处于开发阶段。

## 当前状态

- 游戏使用 GLFW/LWJGL 3 窗口、键盘和鼠标适配；仓库仍保留部分 LWJGL 2 API 和依赖，迁移尚未完成。
- 原版 `SoundHandler` 已连接 StarFlow 的 `SoundManager` / OpenAL 音频实现。源码存在资源加载、播放、流式音频和调度组件；性能和兼容性仍需运行时验证。
- Mixin 依赖和配置文件存在，但当前配置未声明任何 mixin，不能据此认为功能已经通过 Mixin 注入。
- 仓库未配置 `src/test` 自动化测试源集。
- `.agents/ERROR.md` 保存了一份历史运行日志；日志不等同于当前构建结果。

## 构建与运行

开发 JDK 使用 25，Java 编译目标为 Java 8（`options.release = 8`）。Gradle Wrapper 版本为 9.9.3，构建脚本配置 LWJGL 3.4.3、Mixin 0.8.7 和 Shadow 插件 9.6.1。

```bash
./gradlew compileJava
./gradlew RunClient
./gradlew shadowJar
```

Windows 可使用 `gradlew.bat`。`RunClient` 在仓库的 `run/` 目录启动开发客户端；打包输出位于 `build/libs/`。原生 LWJGL 依赖根据操作系统选择。

## 目录

```text
StarFlow-1.8.9/
├── .agents/                 仓库级 Agent 指令、技能和本地诊断记录
├── .agents/                 开发指令、项目说明和本地诊断记录
├── tools/                   开发辅助脚本
├── src/main/java/
│   ├── io/starflow/         StarFlow 平台及音频实现
│   └── net/minecraft/       Minecraft 1.8.9 源码
├── src/main/resources/      游戏资源、OptiFine 文档及 Mixin 配置
├── build.gradle.kts         Gradle 构建配置
└── gradle/                  Gradle Wrapper 配置
```

## 文档与辅助工具

- [音频开发记录](.agents/audio-development.md)：当前实现边界和待验证事项。
- [开发脚本说明](.agents/developer-tools.md)：目录树、目录比较、旧资源键清理工具的用法。
- Minecraft/OptiFine 自带的格式说明位于 `src/main/resources/doc/`，随资源保留。

## 开发约束

- 保持 Java 8 字节码兼容，使用项目配置的 Java 25 工具链构建。
- 保持 OpenGL 渲染路径；LWJGL 2 到 LWJGL 3 的迁移需逐项处理，不假定已完成。
- 保持 Minecraft 原有行为；不要引入 Forge/FML 依赖或修改遗留 Forge 代码。
- 代码能够编译不代表运行时行为已验证。窗口、输入、音频及原生库变更应尽可能进行实际运行验证。

## 许可证与来源

项目许可证见 [LICENSE](LICENSE)。源码基础来自 [MCP919](https://github.com/Marcelektro/MCP-919)，构建与 LWJGL 3 集成参考 [MCP919-LWJGL3-Gradle](https://github.com/RATMC/MCP919-LWJGL3-Gradle)。分发时应遵守适用的许可证和 Minecraft 条款，不要捆绑分发完整游戏文件。
