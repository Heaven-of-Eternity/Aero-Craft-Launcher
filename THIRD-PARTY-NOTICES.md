# 第三方组件与许可证

本文件列出 Aero Craft Launcher（ACL）使用、调用或参考的第三方项目。
各项目版权归其作者所有。

| 组件 | 用途 | 许可证 |
|---|---|---|
| JavaFX / OpenJDK | 界面框架与运行时 | GPL v2 + Classpath Exception |
| Gson | JSON 解析 | Apache-2.0 |
| Jackson Databind | 版本规则解析 | Apache-2.0 |
| TwelveMonkeys ImageIO | WebP 解码 | BSD-3-Clause |
| JCodec | 内置 H.264 解码 | BSD-2-Clause |
| Terracotta（陶瓦联机） | 联机（运行时下载官方 Release，独立进程 + HTTP API） | AGPL-3.0-or-later（含例外条款） |
| EasyTier | P2P 组网（由 Terracotta 使用） | LGPL-3.0 |
| BMCLAPI | 版本/资源下载镜像 | 由 bangbang93 提供 |
| MCIM | Modrinth / CurseForge 镜像 | 按其服务条款 |
| MC 百科 | 模组中文名称与简介 | 按其服务条款 |

## Terracotta 许可说明

Terracotta 的 AGPL 例外条款允许：

1. 以打包方式包含**未修改**的二进制，且不静态/动态链接；或
2. 通过其**进程间通信接口（HTTP API）**与未修改的程序交互，并在界面明显处标注版权信息。

ACL 采用第 2 种方式：ACL 只负责下载官方 Release、启动独立进程并调用其本地 HTTP API；
ACL 源码不包含、也不链接 Terracotta 源码。界面「关于 → 特别感谢」已标注作者 burningtnt。

## 参考项目（未复制源代码）

- HMCL（整合包导出/安装流程、CurseForge Key 优先级）
- PCL2（交互范式）
- BlockHelm-Launcher（外置登录、实例锁思路）
- Axolotl / 美西螈（内容管理与设计参考）
