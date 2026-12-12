# Weave Packs 移植注意事项（1.12.2 → 26.3）

> 适用对象：把 Weave Packs（资源包界面增强 + 配置档 + 单文件备份）从当前基线 1.21.1 往其他版本移植。
> 记号：✅ 已核实（wiki 版本页 / 本地 jar / 实测）；⚠️ 未核实，动手前用 mappings 确认。
> 本文只写「这个模组会撞到的东西」：资源包界面、资源包数据模型、渲染 API、加载器与工具链。

---

## 一、断点总表

```
版本区间          RP格式  环境                    关键断点
1.12.2            3      Forge / Java 8           无 Fabric，GuiScreen 体系
1.13–1.13.2       4      Forge 25.x               注册表扁平化，pack.mcmeta 改 JSON
1.14–1.14.4       4      Forge 28.x               Screen / Widget 重构
1.15–1.16.1       5      Forge 31–32              PoseStack 进入渲染签名
1.16.2–1.16.5     6      Forge 33–36              —
1.17–1.17.1       7      Forge 37 / Fabric 起步   RenderSystem 重写
1.18–1.18.2       8      Forge 38–40              —
1.19–1.19.2       9      Forge 41                 —
1.19.3            12     Forge 44                 —
1.19.4            13     Forge 45                 —
1.20–1.20.1       15     Forge 46–47 / Fabric     GuiGraphics 取代 PoseStack
1.20.2            18     NeoForge 分叉            —
1.20.3–1.20.4     22     NeoForge 20.4            —
1.20.5–1.20.6     32     Fabric / NeoForge        资源包系统重写，ResourceLocation 改工厂
1.21–1.21.1       34     当前基线                 —
1.21.2–1.21.3     42     —                        —
1.21.4            46     —                        blitSprite 重载变化
1.21.5            55     —                        模型系统重写
1.21.6–1.21.8     63/64  —                        —
1.21.9–1.21.10    69     Fabric                   ResourceLocation → Identifier
                                                   pack.mcmeta 改 min_format / max_format
1.21.11           75     —                        —
26.1              84     Java 25                  —
26.2              88     —                        —
26.3              97.1   —                        （26.4 已发布，本文止于 26.3）
```
RP 格式号来源：对应版本的 wiki 版本页 infobox 中的 Resource pack format 字段，已逐条核对。

**结论先说**：1.13、1.14、1.17、1.20、1.20.5、1.21.9 这六个断点必须动代码；其余版本大多是格式号变化加 mappings 改名，靠编译错误就能扫出来。1.12.2 不属于「移植」，是另写一个 Forge 版。

---

## 二、逐个断点

### 2.1 1.12.2（Forge，等于重写）

没有 Fabric。注入层、配置档、备份逻辑都要落到 Forge 的事件与 GUI 体系里。

- **界面**：GuiScreenResourcePacks 加 ResourcePackListEntry（1.12 的列表项基类，另有 ResourcePackListEntryFound、ResourcePackListEntryDefault、ResourcePackListEntryServer）。⚠️ 具体内部类名以 1.12.2 mappings 为准。
- **渲染**：没有 GuiGraphics，只有 GlStateManager 与 RenderHelper，绘制靠 drawTexturedModalRect、drawRect。手柄点、选中条、工具栏按钮要全部重画。
- **资源包模型**：ResourcePackRepository 加 ResourcePack，pack.mcmeta 是 pack_format: 3。
- **拖拽排序**：1.12 没有现成的 drag-and-drop，要在 GuiScreen 里自己处理 mouseClicked、mouseClickMove、mouseReleased 与滚动条位置。
- **配置目录**：没有 FabricLoader.getConfigDir()，用 Minecraft.getMinecraft().mcDataDir。
- **备份**：JDK 8 环境，Files.readString、Path.of 不可用，得换 new String(Files.readAllBytes(...), UTF_8)。

代价判断：1.12.2 版与 1.13+ 版共用不到三成代码（真正能复用的只有哈希与匹配算法，且要兼容 JDK 8）。建议作为独立分支长期维护，不要试图一套源码兼容。

### 2.2 1.13（扁平化，资源包模型换代）

- **资源包格式 4**。pack.mcmeta 变成 JSON：{"pack":{"pack_format":4,"description":"..."}}，描述从 pack.txt 迁移过来。本模组解析 pack.mcmeta 的代码从这里开始存在。
- **目录扁平化**：textures/blocks/ 变 textures/block/，textures/items/ 变 textures/item/。做结构指纹时，路径规范化规则必须按版本区分，否则跨版本匹配会全军覆没。
- **界面**：GuiScreen 仍是主类，但资源包界面已拆成独立 Screen。⚠️ 类名以 mappings 为准。
- **注册表**：ResourceLocation 全面取代字符串 ID，命名空间处理从这里开始用 ResourceLocation。

### 2.3 1.14（GUI 重构）

- **GuiScreen 变 Screen**，GuiButton 变 AbstractWidget / Button，GuiSlot 体系被 AbstractSelectionList 取代。资源包界面成为 PackSelectionScreen，列表项是内部类 PackEntry。
- **Minecraft.getMinecraft() 变 Minecraft.getInstance()**。
- 本模组的注入点从这一代开始稳定：init（布局）、Screen#render（工具栏）、PackEntry#render（手柄）。

### 2.4 1.15–1.16.2（PoseStack 进场）

- 1.15 起渲染方法多一个 PoseStack 参数：render(PoseStack, int, int, float)。
- 1.16.2 资源包格式 6，无结构性变化，主要是 mappings 改名。
- 本模组：所有绘制要手动压栈出栈，否则工具栏会漂移。

### 2.5 1.17（渲染重写，最容易翻车的一代）

- RenderSystem 大改：enableBlend、disableBlend、color4f 等被 setShaderColor、setShader 系列替换。
- 资源包格式 7。
- 本模组：手柄点、选中条这类直接 fill 矩形的绘制全部要重写；fill 此时还在 Screen 上，不在 GuiGraphics 上。
- 这一代 Fabric 与 Forge 并行，Fabric 侧 mappings 有 Yarn 与 Mojmap 两套，**换 mappings 会让所有类名变一遍**，mixin 目标字符串要跟着改。

### 2.6 1.18–1.19.4（平缓期）

- 格式 8 / 9 / 12 / 13，无结构性变化。
- 1.19.3 起 ResourceLocation 只接受合法字符，且 new ResourceLocation(String) 被移除，只能 new ResourceLocation(ns, path) 或 tryParse。
- 本模组：备份里的 PackRef 存的是字符串，读回来要用 tryParse，否则旧备份里的非法 ID 会直接抛异常。

### 2.7 1.20（GuiGraphics 进场）

- **GuiGraphics 取代 PoseStack 作为渲染入口**：render(GuiGraphics, int, int, float)，fill、blit、drawString、blitSprite 都挂在它上面。
- 资源包格式 15；1.20.2 起 18。
- 本模组：PackEntryMixin 的注入方法签名从 (PoseStack, ...) 变 (GuiGraphics, ...)，@Redirect 的目标描述符整条要改。
- 1.20.2 开始 Screen#init 会先 clearWidgets()，工具栏按钮必须在 init 末尾重建，不能只建一次。

### 2.8 1.20.5（资源包系统重写，断点最大的一代）

- **格式 32**。ResourceLocation 构造全面工厂化：parse、fromNamespaceAndPath；new ResourceLocation(...) 编译期就报错。
- **TransferableSelectionList 出现**：资源包界面变成「可用 / 已选」两个可互相拖拽的列表，注入点从 PackEntry 变成 TransferableSelectionList$PackEntry（intermediary 下是 class_521$class_4271）。
- **ResourcePack 接口重组**：Pack、PackRepository、PackLocationInfo、Pack.Metadata 引入，取包名与描述不再走 pack.mcmeta 字符串，而是 metadata.title() 与 description()。
- 组件化（数据组件）同期落地，与资源包无关，但会让整个项目的 mappings 变一遍。
- 本模组影响：**备份里的包名来源变了**。1.20.5 之前从 pack.mcmeta 解析，之后从 Pack.Metadata 读；两套都要写，否则 SAME_NAME 匹配档失效。

### 2.9 1.21–1.21.1（当前基线）

- 格式 34；ResourceLocation 仍旧工厂构造；GuiGraphics.blitSprite(ResourceLocation, int, int, int, int) 存在。
- **踩过的坑**：对 blitSprite 用 @Redirect 时，at 写成数组形式会被 MixinExtras 0.5.4 的 FactoryRedirectWrapperMixinTransformer 当成 AnnotationNode 而崩溃（ClassCastException: ArrayList cannot be cast to AnnotationNode）。改用 @WrapOperation 即可；0.5.5 已修，但旧加载器仍会带 0.5.4。
- **教训**：凡是 @Redirect，一律优先考虑 @WrapOperation，它在不同 MixinExtras 版本上的兼容面更大。

### 2.10 1.21.2–1.21.4

- 格式 42 / 46。
- **1.21.4 的 blitSprite 有多个重载**（带颜色、带九宫格切片），@WrapOperation 的 target 必须写精确描述符，否则会匹配到另一个重载或直接找不到方法。
- 1.21.2 起 Screen#renderBackground 的处理顺序有调整（先背景再列表），工具栏绘制若插在 renderBackground 之前会被盖住。⚠️ 以 mappings 为准。

### 2.11 1.21.5

- 格式 55。**模型系统重写**（item model 改为 items/*.json 定义）。不影响功能，但影响结构指纹的稳定性：同一份材质在新版本里路径变了，指纹相似度会掉。跨大版本还原配置档时，STRUCTURE 档的 0.85 阈值要单独调，否则会卡掉正常匹配。
- 同期 GuiGraphics 的部分方法迁移，编译错误能扫出来。

### 2.12 1.21.6–1.21.8

- 格式 63 / 64 / 64。
- 本模组无功能性改动，主要是 mappings 改名与依赖版本。
- ⚠️ 这三个版本的 GUI 与渲染签名变化未核实，移植时以编译错误加 javap 为准。

### 2.13 1.21.9–1.21.11（第二个大断点）

- 格式 69 / 69 / 75。
- **ResourceLocation 改名为 Identifier**（包名不变，仍是 net.minecraft.resources）。本模组里出现 ResourceLocation 的地方全部要改，包括 mixin target 字符串里的 Lnet/minecraft/resources/ResourceLocation;。
- **pack.mcmeta 改字段**：从 pack_format 改为 min_format 与 max_format（自 25w31a 起）。**这是本模组最痛的一处**，解析代码必须同时认三种写法：
  - 只有 pack_format
  - 只有 min_format 与 max_format
  - 两者都有（过渡期资源包）
- 版本兼容判断要从「一个数字的相等比较」改成「区间比较」，否则 1.21.9 之后所有旧备份都会被判为不兼容。

### 2.14 26.1–26.3（年号版本制）

- 格式 84 / 88 / 97.1。
- **26.1 起最低 Java 25**（已核实：26.1 版本页 Java SE 25）。构建 JVM 与运行环境都要跟着升，fabric.mod.json 里的 java 依赖要按分支拆开。
- 版本号从 1.21.x 变成 26.x：fabric.mod.json 的 minecraft 依赖、gradle.properties 的 minecraft_version、发布页的版本表全部要改；**多版本分发时不要再假设版本号带 1.21 前缀**。
- ⚠️ 26.x 在 GUI 与资源包 API 上的具体变化未核实。可核对的锚点：资源包格式号（见总表）、Java 版本、min_format 机制是否延续。

---

## 三、附录

### A. 类名与方法名对照

```
概念          1.12.2                   1.14–1.16             1.20+                1.20.5+                              1.21.9+
界面基类      GuiScreen                Screen                Screen               Screen                               Screen
资源包界面    GuiScreenResourcePacks   PackSelectionScreen   PackSelectionScreen  PackSelectionScreen                  PackSelectionScreen
列表项        ResourcePackListEntry    PackEntry             PackEntry            TransferableSelectionList$PackEntry  同左
渲染入口      GlStateManager           PoseStack             GuiGraphics          GuiGraphics                          GuiGraphics
贴图绘制      drawTexturedModalRect    blit                  GuiGraphics.blit     GuiGraphics.blitSprite               GuiGraphics.blitSprite
资源标识      String                   ResourceLocation      ResourceLocation     ResourceLocation                     Identifier
资源包仓库    ResourcePackRepository   PackRepository        PackRepository       PackRepository                       PackRepository
```
### B. 备份格式与 MC 版本的关系

.db 里存的是配置档元数据，加上每个包的 PackRef（文件名、内容哈希、启用状态、顺序）。**哈希是对文件字节算的，与 MC 版本无关**，这一点跨版本安全；但有三处要留意：

1. 资源包为适配新格式被重新打包后，字节变了，哈希对不上，会落到文件名、名称、结构指纹三档。
2. 结构指纹基于路径集合。1.13（扁平化）与 1.21.5（模型重写）会大改路径，这两处的相似度阈值要么下调，要么加一层「文件名前缀」兜底。
3. 备份里不要把 pack_format 的绝对值当硬校验条件，否则 1.21.9 之后旧备份全被判死。

### C. Mixin 注入点清单（每次移植逐个核对）

```
注入点                                用途            易碎点
PackSelectionScreen#init              工具栏布局      1.20.2 起 clearWidgets
PackSelectionScreen#render            工具栏绘制      1.20 起签名换 GuiGraphics
PackSelectionScreen#renderBackground  背景            1.21.2 起顺序变化
PackEntry#render                      手柄、选中条    1.20.5 起内部类换名
GuiGraphics#blitSprite                隐藏原版移动箭头  重载多，必须写精确描述符
鼠标事件                              拖拽、多选      1.19.4 起事件签名有调整
```
三条原则：

1. 优先 @WrapOperation，其次 @Inject(cancellable)，尽量不用 @Redirect（见 2.9 的崩溃）。
2. target 一律写完整描述符，不用简写，避免重载误匹配。
3. 每个注入点加一行开发环境日志断言，版本升级后能第一时间发现「注入成功但没效果」。

### D. 多版本维护策略

```
方案              适用                        代价
单分支加预处理    1.20.5 之后的小版本跳跃      需要 stonecutter 之类的工具
每版本一分支      1.12.2 与 1.13 这种断代      合并成本高，但最稳
单 jar 多版本     不支持                      MC 版本之间二进制不兼容
```
建议：1.20.5 之前与之后各留一条主线，1.12.2 独立。核心算法（哈希、匹配、SQLite 读写）已经抽在 core 包里，不依赖 net.minecraft，这部分可以一份代码通吃。

### E. 移植验证清单

每移植一个版本，按顺序跑：

1. 进 选项 → 资源包，界面不崩、工具栏出现。
2. 有滚动条时手柄不被遮挡（GRIP_INSET = 8 是否仍够）。
3. 未启用的包不显示手柄；内置包（原版 / 模组 / 服务器）不显示手柄。
4. 拖拽单行、Ctrl 与 Shift 多选、多选拖拽、置顶置底。
5. 保存配置档，切换，恢复顺序与启用状态。
6. 导出 .db（不勾本体），导入，匹配结果正确。
7. 导出（勾本体），删除本地包，导入并还原，文件哈希校验通过。
8. 双语语言文件键一致（LangFilesTest）。
9. 用该版本的最低 Java 跑一次构建（26.1 起是 Java 25）。

### F. 未核实项（移植前先查）

- 1.21.6 / 1.21.7 / 1.21.8 的 GUI 与渲染签名变化。
- 26.x 系列在 Screen、GuiGraphics、PackRepository 上的接口变化。
- 1.21.9 之后 Identifier 改名是否波及 ResourceKey 与 PackLocationInfo。
- 各版本可用的 Fabric Loader 与 Fabric API 版本（以 fabricmc.net 的 version 列表为准）。

核对方法：./gradlew genSources 之后在 IDE 里反查；或用 javap -p 看目标类签名；资源包格式号在游戏内按 F3 + V 直接看。
