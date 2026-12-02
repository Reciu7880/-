# 密信 CipherLink

对标 Signal 安全架构的端到端加密实时通讯 Android 应用，支持局域网自动发现与点对点直连、一键切换自建 VPS WebSocket 中转、双向撤回、阅后即焚、加密附件、60 位安全码校验、应用锁与防截屏，采用开启 WAL 模式的本地 SQLite（Room）数据库优化高并发读写性能。

完整功能说明请查阅 [RELEASE_NOTES.md](./RELEASE_NOTES.md)。

## GitHub 推送自动构建与发布 APK

本项目已配置 GitHub Actions 工作流（`.github/workflows/release-apk.yml`）：

1. **推送即部署**：向 `main` / `master` 分支推送代码，或推送 `v*` 标签（如 `git tag v1.0.0 && git push origin v1.0.0`），将自动运行单元测试、编译 APK、生成 `.sha256` 校验文件，并自动创建/发布包含完整功能介绍的 **GitHub Release**。
2. **默认零配置可用**：未配置正式签名密钥时，流水线会自动还原调试签名密钥构建可直接安装的 APK 并发布至 Releases。
3. **可选正式版签名发布**：如需发布正式签名 Release APK，在 GitHub 仓库的 **Settings → Secrets and variables → Actions** 中添加以下 3 个 Secret，流水线将自动切换为正式签名构建：
   - `RELEASE_KEYSTORE_BASE64`：正式 `.jks` 签名文件的 Base64 编码字符串
   - `STORE_PASSWORD`：Keystore 密码
   - `KEY_PASSWORD`：Key Alias（`upload`）密码
