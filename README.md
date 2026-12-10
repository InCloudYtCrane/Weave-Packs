# Weave Packs

在原版「资源包」界面上加一层存档管理：排序增强、多选、配置档保存/切换，以及可选的本地备份与还原。它不改渲染、不改资源加载，只是给原版界面加上你一直缺的那点管理能力。

- Minecraft Java Edition 1.20.1 / Fabric / Java 17
- 1.21.1 版本见分支 [`1.21.1Fabric`](https://github.com/InCloudYtCrane/Weave-Packs/tree/1.21.1Fabric)
- 内容哈希 `sha256-content-v1` 作为匹配键，改名或重新压缩都不会和配置档失联

## 功能

- **排序增强**：拖拽手柄、`Ctrl/Shift` 多选、多选拖拽、批量置顶/置底
- **配置档**：保存左右栏的完整状态（含原版与模组内置资源包），支持保存 / 应用 / 取消 / 删除 / 重命名 / 复制一份
- **导出**：`.db` 备份（可选包含资源包文件本体），写到 `config/weavepacks/exports/`；首次导出有免责声明确认
- **导入**：`.db` 备份先列出里面的几套配置档让人挑；可勾选把备份里的资源包文件还原回 `resourcepacks/`（重新打包成 zip，写完按内容哈希校验）
- **版本无关的匹配**：资源包升级后内容哈希变了，配置档仍然认得它——按内容哈希 → 文件名 → 去版本号的名字 → 结构指纹四档依次匹配，最后两档只搬顺序与启用状态，从不替换文件
- **钉死内置包**：原版 / 模组 / 服务器资源包的加载顺序由游戏决定，不参与排序
- 界面语言：English / 简体中文

## 构建

```bash
./gradlew build
```

产物在 `build/libs/`。

> 构建时运行 Gradle 的 JVM 需要 **JDK 25**（当前 Loom 版本的要求），产物字节码目标仍是 Java 17（1.20.1 的运行时要求）。若 `JAVA_HOME` 指向旧版本会报 `Dependency requires at least JVM runtime version 25`。开发环境说明见 [Fabric 文档](https://docs.fabricmc.net/develop/getting-started/creating-a-project)。

## 免责声明

> Weave Packs 仅提供本地备份功能，不提供分享、上传或下载服务。导出的文件可能包含第三方资源包内容，分发前请自行确认许可证或获得作者授权。

本模组不导出 Minecraft 原版资产，也不导出模组内置资产。

## 许可证

本项目以 [GNU Lesser General Public License v3.0](LICENSE) 发布，GPL-3.0 全文见 [LICENSE.GPL](LICENSE.GPL)。

LGPL-3.0 是本项目自身代码的协议；它**不改变**任何第三方资源包原有的授权状态，也不构成对第三方资源包的再许可。
