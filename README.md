# 暮色 DuskTV

为海信 JUOS 设计的电视主页。普通版关闭 HOME 入口，核心功能离线运行。联网用于壁纸搜索、下载与代理连通性检查，不申请写入系统设置权限。

## 遥控器操作

- 左右移动，确认打开，长按确认管理收藏、排序、图标、名称和隐藏。可在全部应用中恢复隐藏项目。
- 首页保留三个收藏位，另有壁纸图库、全部应用和设置。设置中可重置收藏及隐藏状态。
- 30 秒无操作进入沉浸模式，首次按键唤醒。返回从面板退回首页，再按返回退出应用。
- 图库支持本地静态图片。导入文件复制到应用私有目录。原图保留，主页为节省内存按最长边 1920 解码。可搜索 Wallhaven 的 16:9 4K 安全分级壁纸，预览、收藏、下载原图并应用。创意工坊搜索展示 Steam 公开作品页缩略图，扫码打开原作，页面结构变化可能导致失效。无法下载或运行专有场景。可导入 1 GB 以内兼容本地视频静音循环播放，离开主页暂停。
- PS5 入口请求 JUOS 信号源选择菜单，需手动选择 HDMI 4。厂商服务的可用性随固件而异。
- Spotify 小窗使用系统媒体会话。可选通知使用权允许读取通知，只有在用户主动授权后才能工作。程序仅查询 Spotify 正在播放的媒体信息。撤销授权可在系统通知使用权页面完成。

## 构建和实机

使用 JDK 17 或兼容版本、Android SDK 35 和 Build Tools 35.0.0。将 SDK 路径配置在本地 local.properties 的 sdk.dir 中，或设置 ANDROID_HOME。

```sh
./gradlew :app:assembleDebug
# TV 为已授权的 adb 设备地址，首次记录本机序列号
mkdir -p "$HOME/.config/dusktv"
adb -s "$TV" shell getprop ro.serialno | tr -d '\r' > "$HOME/.config/dusktv/serial"
scripts/tv status
scripts/tv install
scripts/tv start
scripts/tv shot /tmp/dusktv.png
```

scripts/find-tv 优先选择已连接的目标电视，断开时使用 mDNS 寻找同序列号设备，核验序列号和 mt9952 后返回地址。也可用 DUSK_SERIAL 临时指定。调试工具不会重启 ADB 或更改代理。

## 素材

两张内置海岸背景来自 Unsplash，见 [纳帕利海岸](https://unsplash.com/photos/dhsMqSP0o_s) 和 [海岸晨光](https://unsplash.com/photos/w0EGaj7Wl_g)，遵循 [Unsplash License](https://unsplash.com/license)。界面线性图标来自 Lucide，许可见 app/src/main/assets/LUCIDE-LICENSE.txt。PlayStation 5 与 Spotify 标识来自 Simple Icons，各商标归对应权利人所有。

## 0.2 Mac 辅助模式

实机 JUOS 的 HOME 优先级为 50，即使更改角色，普通应用仍被系统降为 0。保留原生默认桌面。scripts/restore-juos 可恢复已备份的普通构建；scripts/test-home 为手动实验工具，会临时变更默认桌面，不能用于日常部署。

mac/install 在本机登录项安装 dev.dusk.tv.bridge，需要已有配对、序列号和安装好的同版本 debug APK。每次更新 APK 后重新执行 mac/install 以更新 SHA-256 校验值。仅用本机 launchd 和 ADB，不开放网络端口。可使用以下命令停止并取消登录启动。

```sh
launchctl bootout "gui/$(id -u)/dev.dusk.tv.bridge"
rm "$HOME/Library/LaunchAgents/dev.dusk.tv.bridge.plist"
```

- 冷启动根据 boot_id 判断，首次仅记录。设备启动 25 到 240 秒内，已解锁可用的 ADB 连接、系统开机完成、电视唤醒且 JUOS 前台时尝试启动一次。不处理普通待机唤醒，不更改 HOME，不自动启用代理。
- 桌面盾牌按钮请求 Mac 执行与 tvon/tvoff 等效的 10913 转发和 HTTP 代理操作。请求超过 12 秒丢弃。代理通表示电视到代理的 CONNECT 探测通过，不代表系统 VPN 连接或所有应用都走代理。探测目标为 www.gstatic.com:443。
- 使用 python3 -B mac/test_bridge.py 验证模拟开关和开机状态。启动助手依赖 Mac 登录、QuickQ 本地监听（代理开关）、调试版 run-as 和 ADB 局域网连接。
