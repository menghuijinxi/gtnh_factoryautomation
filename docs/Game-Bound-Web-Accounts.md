# 游戏绑定网页账号

本版由两个现有 mod 提供，不新增 mod，不需要微软应用、审核或回调地址。

## 安装与使用

1. 服务器更新 `singleport-http-probe-0.5.1.jar` 和 `factoryautomation-0.8.12-dev.jar`，移除同 mod 的旧 JAR。
2. 客户端只更新 `factoryautomation-0.8.12-dev.jar`。服务器更新 mod 仍仅装在服务器；可继续用现有更新 EXE 同步 Factory Automation。
3. 网页地址默认自动识别，不需要上传账号配置文件，也没有客户端 URL 配置。服务器会自动生成 `config/singleporthttpprobe-auth.cfg`，`accounts.enabled=true` 启用账号，`accounts.publicUrl` 默认留空。旧版 `accounts.origin` 已忽略，不会将其他服务器指向本服。
4. 保留现有 TLS 配置与私钥，重启服务器和客户端。启动日志应出现 `Game-bound web accounts enabled`。
5. 打开背包，点击 ServerUtilities 侧栏“网页账号”。首次注册填写账号与两次密码；保存成功后自动刷新账号信息，再点“打开网页”。浏览器接受当前证书后用网页账号登录。

账号为 3～32 位 ASCII 字母、数字、下划线、点或横线，不区分大小写。密码为 8～128 个字符。服务器绑定当前游戏连接的玩家 UUID，不接受客户端指定身份。玩家离线后仍可网页登录；本版页面显示绑定身份，AE 设备后续接入。

忘记网页密码时，使用自己的游戏身份进入服务器，再打开“网页账号”，填写两次新密码并点击“设置新密码”，无需旧网页密码或管理员删档。服务端只允许当前连接的玩家 UUID 修改自己绑定的账号，不能借助提交账号名或 UUID 修改其他玩家的密码。每次改密生成新账号盐，并撤销该玩家全部网页会话和未完成的登录挑战；账号名、绑定 UUID 和存档盐保留。浏览器只提供登录与登出，没有网页注册、改绑或密码重置接口。

没有 ServerUtilities 的整合包可在 Minecraft 控制设置中为“打开网页账号”绑定按键，默认未绑定。目标整合包直接使用侧栏，无需交互方块。

## 自动识别网页入口

游戏中的“打开网页”使用当前服务器列表/直连输入的域名或 IP，以及当前 TCP 连接的实际端口。例如输入 `vat-n68.mutong1.com:21134` 得到 `https://vat-n68.mutong1.com:21134`；切换到另一服务器后自动使用新地址，不保存全局网址，也不从其他服务器沿用配置。读取实际端口可以覆盖 Minecraft SRV 改变端口的情况；无需重新查 DNS，也不阻塞游戏线程。没有可用列表地址的 LAN 连接使用当前远端 IP；单机内存连接没有网页按钮。

浏览器手动输入域名或 IP 也能登录，接口都通过当前页面的相对路径请求。服务端从 HTTPS 请求的 `Host` 取得实际访问地址，POST 的 `Origin` 必须与其协议、主机和端口一致；缺失、无效、重复或跨站来源被拒绝，HTTPS 要求、Cookie 与 CSRF 校验保留。不采信任意转发头来改变访问来源。

仅当游戏入口与网页入口确实不同，例如使用游戏专用代理，或 SRV 目标的域名/IP 与输入域名不能共用网页入口时，服主可设置 `accounts.publicUrl=https://实际网页入口:端口`。这是当前服务器向游戏客户端提供的打开网页地址，不改变监听端口，也不把浏览器登录限制到这个域名。默认情况保持留空。

## 存档与协议

数据位于 `<存档>/data/singleport-web-accounts.json`，包含存档公开盐、每账号随机盐、UUID、名称、SCRAM StoredKey / ServerKey 和修订号。不保存原始密码、本服派生密码或 ClientKey。账号文件随存档备份，不能公开或加入更新清单。重启不重新生成盐；复制整个存档会保留同一个账号域。文件损坏会禁用账号服务，不自动覆盖旧数据。

算法版本 `world-scram-sha256-v1`：密码 NFKC 规范化后，用 PBKDF2-HMAC-SHA-256 与存档随机 32 字节盐派生本服凭据（100000 次、32 字节、Base64）；再使用每账号随机 32 字节盐参与 SCRAM-SHA-256（600000 次）。参数固定并校验。游戏内计算在后台线程执行；网页在 Worker 中计算，优先 WebCrypto，不可用时使用内置 SJCL 1.0.8。所有脚本本地提供，无 CDN。

登录挑战含双方随机数，两分钟有效、一次使用，绑定浏览器临时 Cookie 和来源地址。双方分别验证客户端证明和服务器证明。会话是内存随机令牌、24 小时有效，Cookie 使用 `__Host-` 前缀、Secure、HttpOnly、SameSite=Strict；重启、登出、改密撤销会话。POST 检查当前 HTTPS 请求的同源关系，登出额外检查 CSRF。账号、来源与游戏请求均有限速和队列上限。

存档盐隔离跨服派生凭据，SCRAM 防止录制登录证明后重放。原始密码泄露后仍可被撞库；冒充网站并修改 JavaScript 仍可读取输入密码。它们不替代可信 HTTPS。游戏内重置密码信任服务器确认的玩家身份；离线服务器须用自己的游戏登录认证防止冒名，否则冒名玩家也能重置被冒用身份的网页密码。正版更名保留 UUID；离线更名或切换正版验证须管理员迁移，不能按名称自动合并。

## 验证

`scripts/build.ps1` 构建两个制品。`test` 覆盖多服务器切换、域名/IP/IPv6、实际端口、可选覆盖和无效地址拒绝。`testPortProbe` 覆盖 RFC 7677 公开向量、盐持久化、UUID 绑定、跨存档隔离、重放、错误密码、超时、账号抢占、无需旧密码的游戏内重置、重置后旧密码失效/会话撤销/新密码跨重启登录，以及真实回环同端口 HTTPS 的域名和 IP 登录、跨站来源拒绝。`node scripts/test-web-account-crypto.cjs` 对照发布的 WebCrypto 和 SJCL 路径，包含中文密码。

完整整合包侧栏、游戏注册和托管服务器公网登录仍需游戏内验收；回环测试不能替代公网验收。

依据：[RFC 5802](https://www.rfc-editor.org/rfc/rfc5802)、[RFC 7677](https://www.rfc-editor.org/rfc/rfc7677)、[ServerUtilities 2.4.13](https://github.com/GTNewHorizons/ServerUtilities/tree/2.4.13)。SJCL 许可证随 JAR 保存于 `webaccount/SJCL-LICENSE.txt`。
