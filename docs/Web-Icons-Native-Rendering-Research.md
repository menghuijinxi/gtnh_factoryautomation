# 网页图标和名称：复用 mod 原生客户端逻辑

调研与实验日期：2026-10-13。基线：Minecraft 1.7.10、Forge 10.13.4.1614、GTNH 2.9.0-RC-1、Java 25。

**后续方向变更**：用户选择由自愿开启功能的在线玩家客户端，按需缓慢提供名称、描述和图标，服务端持久化缓存。以 [玩家客户端提供网页物品资料](Web-Client-Presentation-Upload-Design.md) 最新设计为准：网页先读缓存，优先自己的资料、缺失或未开启时使用他人资料；客户端轮询去重需求，单次连接内每个条目只生成并计算一次，内容哈希相同则复用。重新连接后仅对实际需要的条目重新确认；不维护 mod 失效表、材质包版本选择或手动刷新，同连接内切换材质包暂不考虑。本文件保留原生渲染入口及同机渲染进程的历史调研依据。

## 结论与判断修正

应停止以“每个 mod 补一套纹理路径、染色、模型和翻译规则”作为通用图标方案。此前 ImageIO 实验证明的是 JAR 中的 PNG 可以读取、合成，并未证明可以通用复现各个 mod 的物品显示逻辑。把这个结果扩展为可分发的通用渲染方案，判断不充分。

已有项目通过 **Minecraft 客户端自己的渲染器**生成图标；另有项目在服务器/CI 上自动启动无窗口客户端完成生成。当前 GTNH 的 NEI 本身也包含这个能力，因此有可参考的实现。未找到可以直接安装到 1.7.10 专用服务端、仅依靠服务端 JVM、通用运行任意 mod 原生渲染器的现成组件。这个检索结果不构成此类组件不存在的证明。

建议优先验证的方案：游戏服务器负责数据和缓存，在同一台服务器上运行隔离的客户端渲染进程，加载相同的共同 mod 和注册配置。各 mod 正常完成客户端初始化、纹理注册、语言加载和渲染器注册，再由游戏渲染器输出 PNG 和显示名称。网页仍由更新服务 mod 提供，AE mod 只处理 AE 网络数据。进程间可使用管道或文件队列，不需要增加对外端口，也不需要另一台服务器。

这是有现成技术先例的候选架构，**尚未在完整 GTNH 和当前租用服务器上完成端到端验证**。下面的本地实验仅验证 Forge 的类加载限制；不能当成已经渲染成功的证明。

## 找到的实现

### 1. 当前整合包 NEI：最直接的 1.7.10 参考

已核对目标版本 `2.8.145-GTNH`，不以最新分支替代基线：

- [GuiItemIconDumper](https://github.com/GTNewHorizons/NotEnoughItems/blob/2.8.145-GTNH/src/main/java/codechicken/nei/config/GuiItemIconDumper.java)：遍历当前物品面板，调用 `GuiContainerManager.drawItem`，从 OpenGL framebuffer 读取像素，输出 PNG。
- [GuiContainerManager](https://github.com/GTNewHorizons/NotEnoughItems/blob/2.8.145-GTNH/src/main/java/codechicken/nei/guihook/GuiContainerManager.java)：使用 `RenderItem.renderItemAndEffectIntoGUI`，显示名称取自游戏 tooltip 的第一行；包含渲染异常隔离。
- [ItemPanelDumper](https://github.com/GTNewHorizons/NotEnoughItems/blob/2.8.145-GTNH/src/main/java/codechicken/nei/config/ItemPanelDumper.java)：可输出注册名、metadata、NBT 状态及游戏显示名称，亦支持 PNG 导出。

Forge 的 `RenderItem` 会先调用 `ForgeHooksClient.renderInventoryItem`，让 mod 的自定义 `IItemRenderer` 接管；未接管时使用游戏默认渲染。这正是通用性的来源：我们调用统一入口，纹理、材料颜色、多图层、几何形状由 mod 和游戏决定。

现成 NEI 导出器是人工 GUI 工具，按当前面板物品列表和显示名称输出文件。不能直接用其文件名当网页资源 ID，也不能认为该列表覆盖所有 NBT 变化。应参考它的绘制、读回像素和异常处理，改为按实际 `ItemStack` 请求生成。

### 2. Item Renderer：已有 1.7.10 自定义渲染器调用示例

[Kobata/item-render 的 MC1.7.10 版本](https://github.com/Kobata/item-render/releases/tag/MC1.7.10)包含离屏 framebuffer 生成 PNG 的实现。[绘制入口源码](https://github.com/Kobata/item-render/blob/MC1.7.10/src/main/java/itemrender/client/KeybindRenderInventoryBlock.java)先调用 Forge 渲染 hook，随后使用默认 `RenderItem`。

它依赖已经初始化的游戏客户端，并由按键选择手持物品；适合作为 1.7.10 的技术参考，不是可直接装在专用服务端的图标服务。需要结合当前 LWJGL3ify 和实际 GL 能力核对离屏实现。

### 3. IconExporter 与自动图标生成流水线

[IconExporter](https://github.com/CyclopsMC/IconExporter)是通用客户端图标导出 mod。检索到的版本分支从 1.12 开始，不能把它当成可直接用于 1.7.10 的制品。

[CyclopsMC/infobook-html](https://github.com/CyclopsMC/infobook-html#2-icon-generation)提供自动生成图标的流程：加载 mod、启动客户端、运行 IconExporter，把图片提供给网页。无显示器环境使用 Xvfb。[IconsGenerator 源码](https://github.com/CyclopsMC/infobook-html/blob/master/lib/icon/IconsGenerator.ts)展示了自动启动和复制 mod 的做法；本次读取的当前实现具体使用 NeoForge，不能因为 README 有旧 Forge 示例，就承诺脚本可以直接启动 1.7.10。

此项目证明“在服务器机器上自动复用客户端渲染逻辑”有现成技术先例；没有证明我们的 GTNH 配置与宿主环境已经可以运行。

## 本地实验：服务端到底缺少什么

运行 [NativeRenderSideProbe.java](../scripts/research/NativeRenderSideProbe.java)，直接调用本机正式 Forge JAR 中的 `SideTransformer`，分别设置 SERVER 与 CLIENT，并处理真实已安装 JAR 的字节码。实验不修改 mod，不加载 mod 实例，不启动世界。GTNH 的多版本 JAR 使用 Java 25 实际选择的版本视图，避免把 Java 8 与 Java 17 的同一类统计两次。

| 输入 | 扫描类数 | SERVER 拒绝的类 | SERVER 移除字段 | SERVER 移除方法 |
| --- | ---: | ---: | ---: | ---: |
| IC2 2.2.828 | 903 | 79 | 6 | 188 |
| GregTech 5.09.54.183，含 GT++ 等模块 | 4601 | 45 | 54 | 610 |
| AE2 rv3-beta-1073-GTNH | 2015 | 16 | 33 | 317 |
| 工程的 Forge 补丁 Minecraft 开发 JAR | 2664 | 473 | 131 | 1154 |

这些是全部受端标记影响的成员数量，包含 GUI、声音等内容，不能解释为“丢失图标的物品数量”。这是原始 FML 转换器的结果，未包含整合包其他 coremod 的转换效果。

可直接核对的例子：

- IC2 `ItemIC2.func_94581_a(IIconRegister)`，即图标注册方法，在 SERVER 侧移除。
- GT `MetaGeneratedItem.func_94581_a(IIconRegister)` 在 SERVER 侧移除。
- GT++ `BaseItemComponent.iconBase`、`iconOverlay` 和图标注册/多图层取图方法在 SERVER 侧移除。
- Minecraft `IIconRegister` 整个接口在 SERVER 侧拒绝加载；`Item` 与 `Block` 的多个图标和颜色方法也被移除。
- CLIENT 侧保留上述客户端成员。统计中少量移除的是仅服务端成员，并非实验失败。

因此，在普通专用服务端的现有 `Item` 对象上加反射，不能重新找回已经被删除的方法。官方 [SideTransformer 源码](https://github.com/MinecraftForge/FML/blob/1.7.10/src/main/java/cpw/mods/fml/common/asm/transformers/SideTransformer.java)与实验一致。

只取消方法删除仍不等于可以渲染。mod 的客户端代理、贴图 atlas、事件监听、语言资源和自定义渲染器还需要正常初始化；自定义渲染器可能直接调用 OpenGL、Minecraft 单例、玩家或世界。因此，修改 FML 全局端类型或直接把服务端改为 CLIENT，不是保持服务端正确运行的通用办法。

复现：

```powershell
./scripts/research/ProbeNativeRendering.ps1
```

可通过 `-JarPaths` 检查其他 JAR；默认三组 mod 是实验样本，不是生产适配名单。输出位于 `build/verification/native-render-research/`：`SERVER-summary.csv`、`SERVER-members.csv`、CLIENT 对照文件和输入 SHA-256。实验使用现有缓存中的 ASM 9.10.1 与 LaunchWrapper 1.12。

## 不同方案的取舍

| 方案 | 通用性判断 | 主要条件与限制 |
| --- | --- | --- |
| 继续读 PNG、推测路径与模型 | 无法达到目标 | 每个 mod 可以在 Java 中任意生成外观；没有统一的文件名规则 |
| 服务端反射调用 `registerIcons/getIcon` | 普通服务端行不通 | 方法和字段可能已移除，且还缺客户端初始化 |
| 取消 SideOnly 删除，伪造 IIconRegister，记录路径和颜色 | 可作局部技术实验 | 不能覆盖自定义 GL 渲染器、复杂模型、动态客户端状态；还会带来依赖和代理问题 |
| 同一 JVM 内隔离客户端 ClassLoader 与 GL 环境 | 理论上可研究 | 要处理两套 Minecraft/Forge 静态状态、coremod、类加载边界和原生库；未找到可直接复用的完整实现 |
| 同机隔离客户端进程，正常初始化并真实渲染 | 最有依据的候选 | 额外堆内存、客户端加载时间、GL 运行库，以及宿主允许启动后台进程 |
| 玩家客户端自动渲染并回传，服务器缓存 | 可在受限托管中进一步研究 | 不需要人工导出；首次生成依赖在线客户端，且要选择可信、匹配的资源配置 |

最后一项是部署环境不允许同机客户端时的备选，当前推荐优先研究服务器机器上的隔离进程。两者都执行 mod 自身的显示逻辑，均不以继续增加逐 mod 手写规则为主方案。

## 无 GPU 和无窗口不等于没有渲染器

[Mesa LLVMpipe](https://docs.mesa3d.org/drivers/llvmpipe.html)提供 CPU 软件 OpenGL。Linux 上可用虚拟显示 Xvfb 配合 Mesa，让游戏无需物理显示器和 GPU 仍执行真正的绘制。GL 版本、驱动、LWJGL3ify 兼容性、内存与生成速度需要实际测量；Xvfb 本身不负责执行 OpenGL。

[HeadlessMc](https://headlesshq.github.io/headlessmc/launch/#headless-launch)的 `--headless` 模式会替换 LWJGL 调用，使其不执行绘制。它适合自动逻辑测试，不能直接拿这种模式来生成真实物品 PNG。自动图标生成需要保留真正的 GL 绘制，采用虚拟/隐藏显示或正确的离屏上下文。`-Djava.awt.headless=true` 只控制 Java AWT，也不能代替 GL 上下文。

本机没有可用的 Linux/WSL 发行版，本轮没有安装系统组件，也没有做 Linux LLVMpipe 的实机测试。不能把文档支持的软件渲染能力表述为当前服务商已经可用。

仅有上传 mod JAR 的托管权限时，不能保证可以安装 Mesa/Xvfb、启动子进程、提供客户端运行依赖。当前服务商的这些能力尚未确认。网页同端口方案仍可沿用，这些条件与对外新增端口没有必然关系。

## 候选实现结构

```mermaid
flowchart LR
    A[浏览器] -->|现有 Minecraft TCP 端口| B[更新服务 mod]
    B --> C[图标与名称缓存]
    B -->|注册名、metadata、NBT| D[本机队列或管道]
    D --> E[隔离客户端渲染进程]
    E --> F[mod 自己的资源注册、命名与绘制]
    F -->|名称和 PNG| C
    C --> B
```

1. 更新服务 mod 收集网页真实需要的物品/流体描述，使用注册名、metadata 和完整 NBT 标识。跨进程不依赖数字 ID 相同；AE 大数量与库存数据继续由服务端负责。
2. 渲染进程使用匹配的共同 mod、物品注册配置和资源包。语言选 `zh_CN`，让原版、Forge 与各 mod 自己的语言加载机制执行。名称从游戏显示名称/tooltip 取，处理 IC2 properties 和动态材料名无需另写翻译规则。
3. 图标走 `RenderItem` 与 Forge 自定义渲染 hook；流体走已初始化的 Forge 流体图标、颜色或适用的 NEI 流体显示入口。完整 NBT 用于元件类型、装液容器、染色和其他动态外观。
4. 绘制在客户端渲染线程上排队，输出透明 PNG。可先在较高分辨率渲染再缩小，改善边缘；保留材质像素风格，实际效果需要截图对比。
5. 服务器和浏览器缓存图标。键包含 mod 内容摘要、影响注册/渲染的配置、资源包摘要、语言、渲染版本、注册名、metadata 与 NBT。合成数量和库存数量通常不进静态图标；依赖数量改变外观的物品需保留相应状态。
6. 增删 mod 按 Forge 正常重启加载后刷新环境指纹，旧缓存失效。按需生成、热门物品预热，不强制每次启动完整生成全部物品。渲染进程可以生成完成后退出，再按需要启动，具体驻留策略依实测启动成本决定。
7. 渲染失败按单个物品记录并使用占位图，不能影响游戏服务器。某些渲染器依赖世界或玩家，需通过统一运行上下文处理；仍不能在测试前承诺所有 mod、全部 NBT、所有资源包百分之百覆盖。

原生语言机制使用已有翻译，不会自动创造中文。如果中文来自整合包的资源包或 TextureLoader 配置，渲染环境也需要这些资源；只有英文资源的 mod 仍需补充翻译资源，不能仅切换语言就保证所有名称都有中文。

这是架构建议，未把它接入现有生产 mod，也未把本轮字节码实验当作完整实现。

## 下一阶段必须实际验证的范围

- 使用独立工作目录启动原生客户端渲染进程，验证同一条绘制入口处理原版、IC2、GT++ 材料、GT 导线/机器、AE 流体元件和其他模型物品。
- 核对中文名称由原生语言机制生成，并验证 resource reload 后的动态命名。
- 在无物理显示器、CPU 软件 GL 环境生成 PNG，与游戏内截图逐个对比。
- 验证普通库存物品及 NBT 容器、流体；区分动态外观与静态缓存。
- 测量全包初始化峰值堆内存、启动时间、单图/批量耗时和缓存命中，决定是否适合实际租用环境。
- 保持固定 Minecraft/Forge 集成入口，再更换一组 mod 验证无需新增手写图标规则。环境兼容与 mod 自身错误仍需报告，不能把换环境成功承诺为无限兼容。

在这些验证完成之前，不继续通过添加 IC2、GT++ 等定点规则宣称通用图标问题已经解决。
