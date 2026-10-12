# AE 网页逐页复核记录

2026-10-12。依次打开每页独立设计图，修改对应页面，再查看浏览器实装截图；没有拼接设计图或实装截图进行检查。

截图使用 1536×1024 的浏览器视口，完整页面可能更高。图片来自本地模拟服务，物品、网络、任务及订单均为测试数据，不代表真实服务器已经验收。

| 页面 | 独立设计图 | 独立实装截图 |
| --- | --- | --- |
| 登录 | [login.png](../../output/imagegen/ae-web-v2/login.png) | [login.jpg](../../output/web-ui-review/login.jpg) |
| 网络库存 | [inventory.png](../../output/imagegen/ae-web-v2/inventory.png) | [inventory.jpg](../../output/web-ui-review/inventory.jpg) |
| 接口终端 | [interfaces.png](../../output/imagegen/ae-web-v2/interfaces.png) | [interfaces.jpg](../../output/web-ui-review/interfaces.jpg) |
| 样板终端 | [patterns.png](../../output/imagegen/ae-web-v2/patterns.png) | [patterns.jpg](../../output/web-ui-review/patterns.jpg) |
| 增广样板终端 | [expanded.png](../../output/imagegen/ae-web-v2/expanded.png) | [expanded.jpg](../../output/web-ui-review/expanded.jpg) |
| 合成进度 | [crafting.png](../../output/imagegen/ae-web-v2/crafting.png) | [crafting.jpg](../../output/web-ui-review/crafting.jpg) |
| 合成链 | [chain.png](../../output/imagegen/ae-web-v2/chain.png) | [chain.jpg](../../output/web-ui-review/chain.jpg) |

本轮调整了框架、字体、导航图标、页面分区、槽位、物品卡片、详情栏、材料检查及合成链。增广终端保留 AE 实际支持的 32/8 槽位与反转模式，底部每页 14 个候选材料；常规终端每页 16 个候选材料。截图中的常规终端展示加工模式，工作台模式共享四块工作区，产物由服务端验证工作台配方后返回。

合成链里的接口位置只说明当前已加载接口中存在对应样板，不将它当作任务执行时的历史机器。多处存在相同样板时显示位置数，定位取第一处匹配；选中原材料没有上游样板时不冒用其下游样板作为来源。

登录页只裁取已批准设计图中的 ME 插画作为装饰资源。表单、按钮、导航和工作区均为 HTML/CSS，生产包中的图片通过同端口网页服务提供。

## 验证

- Java 25、离线全量构建通过：`scripts/build.ps1 -Tasks @('build','testPortProbe','portProbeJar','--offline')`。
- 主 mod 492 项测试、更新服务 45 项测试通过。
- 登录插画 GET/HEAD、PNG 类型和长度由实际 HTTPS 服务测试覆盖；AE 测试覆盖玩家 CPU 限制、订单持久化失败、任务和材料筛选。
- 浏览器模拟走通“选择物品 → 合成预览 → 选择可用玩家 CPU → 确认下单 → 合成进度”，新任务显示的“逻辑处理器 ×64”与预览一致。[独立下单预览截图](../../output/web-ui-review/order-preview.jpg)。忙碌、仅机器可用及容量不足的 CPU 被排除；没有可选 CPU、缺料或方案错误时禁用确认按钮。
- 390×844 窄屏检查修正了顶部网络选择框的横向溢出与增广页标题折行；库存、接口、常规样板、增广样板和进度页面保持内容容器宽度。

真实服务器还需要验证完整的 AE 合成、取料、产物回存、暂停/取消，以及接口样板的编码和覆盖。页面模拟不能代替这些游戏内操作的验收。
