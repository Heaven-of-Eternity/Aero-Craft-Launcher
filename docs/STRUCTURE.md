# 仓库结构

```
.
├── src/main/java/com/mclauncher/      启动器源码
│   ├── core/        启动流程、参数拼装、Java 检测、GPU 偏好
│   ├── auth/        微软 / 离线 / 皮肤站认证，皮肤与披风接口
│   ├── config/      配置与账号存储（令牌加密）
│   ├── download/    下载中心、Modrinth / CurseForge API
│   ├── version/     版本扫描、加载器安装、实例管理、备份
│   ├── ui/          JavaFX 界面（页面、对话框、控件）
│   ├── world/       存档读取与备份
│   └── crash/       崩溃采集与分析
├── src/main/resources/
│   ├── styles/theme.css    全局样式（唯一入口）
│   └── images/             图标与加载器图标
├── src/test/java/          单元测试
├── tools/
│   ├── build-portable.bat  本地打便携包：ACL.exe + app jars + install.bat
│   ├── launcher/           AclLauncher.cs（原生启动壳）与图标、签名证书
│   ├── installer/Installer.cs  单文件安装器源码（CI 打包用）
│   ├── installer/install.bat   便携包安装脚本
│   └── sign-launcher.ps1   本机自签名脚本
├── docs/                   流程、结构与文档（含 update.json 示例）
├── .github/workflows/      release：推送 v* tag 自动构建并上传资产
├── update.json             稳定版更新清单
├── update-beta.json        预览版更新清单
├── build.gradle            版本号、依赖、打包任务
└── README.md
```

## 构建产物

| 产物 | 位置 |
|---|---|
| 可运行目录 | `build/install/MinecraftLauncher/` |
| 便携包 | `build/ACL-<版本>-portable.zip` |
| 安装器 | `build/ACL-<版本>-Setup.exe`（CI 构建） |
| 核心 jar | `build/install/MinecraftLauncher/lib/ACL-<版本>.jar` |

## 约定

- 版本号只改 `build.gradle` 的默认值，构建时可用 `-PaclVersion=` 覆盖；
- 发布 = 打 `v<版本>` tag 并推送，CI 负责编译安装器与上传；
- `ACL-data/`、`build/`、本地日志与截图不入库；
- 账号令牌、日志脱敏由 `TokenCipher` 与 `AuditLog` 处理，提交前跑 `gradlew verifyNoPersonalData`。
