# 用户指定实例验证记录

验证日期：2026-11-01，Asia/Shanghai。

## 测试基准

用户指定 `D:/mc/GT_New_Horizons_2.9.0_Java21` 为本次测试基准。实际读取实例配置并执行 `java -version` 后，确认使用 Microsoft OpenJDK **25.0.1**；目录名称中的 Java21 不代表实际运行版本。

| 组件 | 本次实例版本 |
| --- | --- |
| Minecraft / Forge | 1.7.10 / 10.13.4.1614 |
| GregTech | 5.09.54.264 |
| Applied Energistics 2 | rv3-beta-1095-GTNH |
| AE2 Fluid Craft | 1.5.116-gtnh |
| StructureLib | 1.4.47 |
| GTNHLib | 0.11.54 |
| ModularUI / ModularUI2 | 1.3.4 / 2.3.94-1.7.10 |
| lwjgl3ify / LWJGL | 3.0.42 / 3.4.3 |
| Angelica / Hodgepodge | 2.2.42 / 2.7.221 |

复制模组、配置、启动资源到 `build/verification/gtnh-2.9.0-local/.minecraft`，替换副本中的 Factory Automation，加入一次性测试探针。测试新建临时世界；显示距离设为 6，使用窗口模式并关闭失去焦点时暂停。原实例的配置和已安装 `factoryautomation-0.9.76-blueprint-vertical.1-openrange.jar` 的 SHA-256 在测试前后相同。

## 发现并修复的问题

原始构建在 Forge 依赖检查时被拒绝加载。`@Mod.dependencies` 使用 `[版本]`，要求四个依赖精确等于旧实例版本。

将运行时声明改为以下闭区间，以包含原开发基准和本次用户实例；开发依赖继续固定原 API 版本。

| 依赖 | 接受范围 |
| --- | --- |
| gregtech | [5.09.54.183, 5.09.54.264] |
| structurelib | [1.4.45, 1.4.47] |
| appliedenergistics2 | [rv3-beta-1073-GTNH, rv3-beta-1095-GTNH] |
| ae2fc | [1.5.110-gtnh, 1.5.116-gtnh] |

修改位置：`src/main/java/dev/gtnh/factoryautomation/FactoryAutomation.java`。

## 验证结果

- 重新编译和 `reobfJar` 成功，生成正式安装 JAR。
- 完整实例完成模组初始化并进入临时世界。
- GregTech 升级索引成功建立：1639 个变体、182 个系列、60 个玻璃替代项。
- 工具包探针 **25 项检查通过**，覆盖真实客户端/服务端选取消息、跨维度往返、客户端及服务端玩家替换、重生、客户端快照缺失恢复、消耗数量、工具耐久、自定义 NBT、归还收纳和重复物品检查。
- 探针完成后客户端执行关闭，日志记录保存玩家和世界。
- `git diff --check` 通过。

探针复用 `scripts/research/toolbag-game/ToolBagDimensionGameProbe.java`，在本地测试副本中移除了旧实例专用的 MCLib 接管逻辑。R 键测试通过注入键盘状态调用实际轮盘处理和网络路径。

本次验证覆盖上述启动及工具包场景。其他功能、独立服务端和已有存档迁移未在本轮验收；先前 Gradle 单元测试因 Thaumcraft 开发依赖下载失败仍未完成。游戏日志包含其他模组及更新检查的告警，25 项通过不表示全部日志无错误。

## 交付制品与证据

- 正式 JAR：`build/libs/factoryautomation-0.9.76-blueprint-vertical.1.jar`
- SHA-256：`e823ea1d04cafa54a6accb9a48f7915bef38c4d0b83eb25d7d2b80102d2d4d8d`
- 检查结果：`build/verification/gtnh-2.9.0-local/complete.txt`
- 游戏日志：同目录的 `stdout.log`、`stderr.log`。
- 实例快照：同目录的 `baseline.json`、`baseline-core-mods.json` 和 `original-mods.json`。
- 修复前的制品和拒绝加载日志：同目录的 `initial-build/`。
- 本机测试入口：`D:/mc gongcheng/tools/test-github-baseline.ps1`。
