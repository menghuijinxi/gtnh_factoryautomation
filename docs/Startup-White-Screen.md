# 加载结束后的白屏 / 黑屏

## 2026-10-08 定位

测试实例为 `modTest`，Factory Automation `0.5.0-dev`，Java 25.0.1；渲染组件为 Angelica 2.2.19、GTNHLib 0.11.51、lwjgl3ify 3.0.35，整合包仍为 GTNH 2.9.0-RC-1。

游戏日志已完成加载，三个 AE late mixin 均成功应用；主线程持续执行渲染和帧率等待，没有卡在初始化或死锁。只读运行时检查确认 `currentScreen` 已是 Custom Main Menu 的 `GuiCustom`，世界为空，升级预览未初始化。

故障时 Angelica 的逻辑着色程序为 `8`，FFP 仿真启用但不处于活动状态。读取 GPU 缓冲区发现主菜单文字已写入 Minecraft framebuffer，背景图片缺失，而窗口输出为单色。调整窗口大小只使白屏变成黑屏。通过客户端游戏线程调用 `GLStateManager.glUseProgram(0)` 后，FFP 立即恢复活动，现有窗口中的完整背景、图标和菜单立即显示，未重启游戏或修改存档。

这验证了本次白屏的直接原因是显式着色程序遗留，阻止了正常渲染模式。仍未确定具体哪个加载阶段调用留下程序 `8`；不能仅凭新版本出现白屏认定 AE 注入或 Java 版本导致问题。诊断材料保存在忽略的 `build/diagnostics/ae-card-white-screen/`，临时诊断 agent 不包含在发行 JAR 中。

## 0.5.1-dev 修复

在 `ClientProxy` 的 `RenderTickEvent.START` 中，仅在首次原版或 GTNH 自定义主菜单、且没有世界时调用 Minecraft 的 `OpenGlHelper.func_153161_d(0)`，恢复普通渲染。Minecraft 的入口可被既有渲染兼容层正确处理，从而同步其着色程序缓存。此步骤完成后不再执行，避免每帧干扰游戏和光影渲染；加载阶段仍不创建升级预览、GUI 或渲染器。

修复包为 `factoryautomation-0.5.1-dev.jar`，SHA256：`E59D572EEA97C3257600B6DA357AFD16118B6BB471A99DD82CBB7BA7604FE598`。已安装到测试实例 `.minecraft/mods/`，旧 `0.5.0-dev` 保存于 `.minecraft/factoryautomation-mod-backups/white-screen-20261008-051/`。

Java 25 构建、格式、Checkstyle 与 112 项既有测试通过，发行包的 68 个类均为 Java 8 字节码。

替换后通过 Prism 重新启动 modTest：16:14:06 加载画面释放上下文，随后日志记录 `Restored default shader program before first main-menu render`，整个启动只出现一次。16:14:23 游戏随后进入用户的单人存档，加载界面纹理正常显示，16:14:37 玩家完成进入世界；没有发现 Factory Automation 或 AE 注入异常。自动界面操作仅退出此前停在主菜单的进程；未点击进入存档或执行世界编辑。

对应版本渲染实现：[Angelica 的程序切换](https://github.com/GTNewHorizons/Angelica/blob/2.2.19/glsm/src/main/java/com/gtnewhorizons/angelica/glsm/GLStateManager.java)、[主 framebuffer 输出](https://github.com/GTNewHorizons/Angelica/blob/2.2.19/src/mixin/java/com/gtnewhorizons/angelica/mixins/early/angelica/vbo/MixinFramebuffer.java)。
