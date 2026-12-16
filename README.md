# Weave Packs · 多版本工程

一份源码树，同时构建多个 Minecraft 版本的 Weave Packs。每个版本产出自己的 jar。

当前支持：**1.19.2 / 1.20.1 / 1.21.1 / 1.21.4 / 1.21.8 / 1.21.10 / 1.21.11 / 26.1.2 / 26.2 / 26.3 / 26.4**（Fabric）

## 构建

```bash
./gradlew build            # 全部版本
./gradlew :26.1.2:build    # 单独一个版本
```

产物：`versions/<版本>/build/libs/weavepacks-1.0.0.jar`

需要 JDK 25（Java 17/21 的版本通过 `--release` 编译），Gradle 9.9（wrapper 自带）。

## 目录

```
src/                         共享源码（49 个文件：core 全部、测试、assets、以及 14 个客户端文件）
versions/<mc>/               每个版本一个子工程
  build.gradle               由模板生成，版本间差异只在 plugin/java 版本等少数行
  gradle.properties          minecraft / loader / loom / fabric-api 版本
  src/                       该版本相对共享源码的覆盖文件（逐文件整体覆盖）
```

所有版本共用的文件放在 `src/`；某个版本只要有一个字节不同，该文件就整体放进
`versions/<mc>/src/`，构建时用 Sync 任务把 `src/` 和 `versions/<mc>/src/` 叠加到
`build/generated/overlaid`，再交给 Loom。

- 共享：49 个文件（46 个 Java 源文件 + 3 个资源/许可文件）
- 覆盖：每个版本 13–20 个文件（约 12 个渲染层文件 + 各版本独有的 mixin / 访问拓宽器 / 元数据）
- 1.19.2 连 4 个共享文件也整体覆盖（`PackSelectionModelAccessor`、`ScreenWidgetsAccessor`、`PackToolbar`、`ProfileService`），因此它的 `overlaySources` 设置了 `duplicatesStrategy = INCLUDE`，让版本覆盖文件后写胜出；其它版本的覆盖文件与共享文件不重名，无需该设置

## 新增一个版本

1. 复制最接近的版本目录为 `versions/<new>/`（通常只需要它的 `src/` 覆盖文件）；
2. 改 `versions/<new>/gradle.properties` 里的四个版本号；
3. 在根 `settings.gradle` 的版本列表里加上它；
4. 在 `versions/<new>/build.gradle` 里按需要调整 plugin id / Java 版本；
5. 跑 `./gradlew :<new>:build`，按编译错误改覆盖文件。

25w4x 之后 Minecraft jar 不再混淆，ledger 版本用 `net.fabricmc.fabric-loom`（no-remap）+ `implementation`，
更早的用 `net.fabricmc.fabric-loom-remap` + `modImplementation`；26.1.x 走 no-remap。

## 为什么不是「一个 jar 通吃」

Fabric 编译期把类/方法重映射成 intermediary（`class_xxxx.method_xxxx`），这些编号每个版本重新分配，
所以二进制不通用。保持每版本一个 jar，但源码只维护一份。

## 版本历史

每个单版本分支（`1.20.1Fabric`、`1.21.11Fabric` 等）保留原样；
移植逐条记录见 `FABRIC-PORTING-NOTES.md`。本分支合并所有版本的源码，并在合并后新增 26.1.2、26.3、1.21.10、1.21.8，最后补上 1.19.2（PoseStack 时代）。
