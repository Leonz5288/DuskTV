# 暮色 DuskTV

为海信 JUOS 设计的离线电视主页。第一阶段是普通 Android 应用，只注册 LAUNCHER 和 LEANBACK_LAUNCHER。没有 HOME、开机广播、网络请求权限或系统设置写权限。

## 遥控器操作

- 左右移动，确认打开，长按确认管理收藏、排序、图标、名称和隐藏。可在全部应用中恢复隐藏项目。
- 首页保留三个收藏位，另有壁纸图库、全部应用和设置。设置中可重置收藏及隐藏状态。
- 30 秒无操作进入沉浸模式，首次按键唤醒。返回从面板退回首页，再按返回退出应用。
- 图库支持本地静态图片。导入文件复制到应用私有目录。原图保留，主页为节省内存按最长边 1920 解码。暂不提供视频壁纸及联网搜索。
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
