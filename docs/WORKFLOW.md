# 开发流程

1. 在本地改源码。
2. 本地构建并运行验证（必要时把新 jar 覆盖到已安装目录实测）。
3. 确认可用后再提交、推送。
4. 发布（打 tag / GitHub Release）必须由维护者明确确认后才执行。

## 常用命令

```bat
rem 运行（需要 JDK 21，JAVA_HOME 指向它）
gradlew run

rem 构建可运行目录
gradlew installDist -PaclVersion=1.4.x

rem 打便携包（自动编译 ACL.exe）
tools\build-portable.bat 1.4.x

rem 提交前检查：确认仓库里没有个人数据
gradlew verifyNoPersonalData
```

## 发布

```bat
git tag v1.4.x
git push origin main
git push origin v1.4.x
```

发布前给清单签名（私钥 `%USERPROFILE%\.acl-update-signing.pk8`，公钥固定在 `Updater.UPDATE_PUBLIC_KEY`）：

```
java -cp "build\install\MinecraftLauncher\lib\*" tools/SignManifest.java update.json
```

签名载荷由 `com.mclauncher.update.ManifestPayload` 生成，签发端与客户端共用同一实现。
字段长度按 Java `String.length()`（UTF-16 code unit）计算，不是字节数——用其它语言
手工签名时必须按这个口径，否则含中文的 `notes` 会导致签名对不上。

推送 tag 后 `.github/workflows/release.yml` 会先执行 `gradlew test`，再构建 `ACL-<版本>-Setup.exe`、`ACL-<版本>-portable.zip`、`ACL-<版本>.jar` 并上传到 Release。

发布后更新 `update.json`：

```json
{
  "version": "1.4.x",
  "jar": "https://github.com/.../releases/download/v1.4.x/ACL-1.4.x.jar",
  "jarsha1": "<下载后算出的 SHA-1>",
  "jarsha256": "<下载后算出的 SHA-256，优先校验>"
}
```

## 约定

- 目录结构见 [STRUCTURE.md](STRUCTURE.md)；
- 不在仓库里放构建产物、日志、截图、账号数据；
- 安装器源码只有 `tools/installer/Installer.cs` 一份，旧脚本已删除；
- `tools/launcher/ACL.exe` 由脚本或 CI 现场编译，不入库。
