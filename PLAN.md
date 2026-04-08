
  # Android Studio LeakCanary 联动插件 v1 方案

  ## Summary

  基于当前调研，市场上没有找到一个主流、成熟、明确以“LeakCanary 调试工作流”为
  核心的 Android Studio 插件；现有接近方案主要是 Android Studio 自带 Memory
  Profiler / heap dump 能力，以及一些通用内存分析工具，而不是把 LeakCanary 的
  发现结果直接带回 IDE。
  因此 v1 目标定义为：面向已接入 LeakCanary 的 Android app，开发一个 Android
  Studio 插件，通过 adb + Logcat + 设备文件拉取 自动发现 LeakCanary 结果，在
  IDE Tool Window 中完成泄漏列表展示、详情浏览、源码跳转，不要求业务 app 除官
  方 LeakCanary 接入外做额外改动。

  ## Key Changes

  ### 1. 插件基础与兼容策略

  - 使用 IntelliJ Platform Gradle Plugin 2.x，目标产品设为 Android Studio。
  - plugin.xml 声明依赖 com.intellij.modules.platform、org.jetbrains.android，
    不依赖 Android Studio 专有 API 时不声明
    com.intellij.modules.androidstudio；若后续需要直接调用 Android Studio 专有
    能力，再补充。
  - 首版只兼容当前稳定版 Android Studio，不承诺 Canary 和历史旧版兼容。

  ### 2. 核心数据流

  - 插件启动后监听 Android 项目打开、设备连接、Run/Debug 会话变化。
  - 通过 adb logcat 过滤 LeakCanary 相关日志，识别：
      - LeakCanary 已安装
      - 新的 leak analysis 完成
      - heap dump 或分析文件路径线索
  - 通过 adb shell run-as <applicationId> 访问 app 私有目录，按 LeakCanary 默
    认目录约定扫描 leakcanary/ 下最新结果。
  - 将检测到的结果文件拉取到 IDE 本地缓存目录，建立本地索引。
  - 解析结果后填充 Tool Window：设备 -> 应用进程 -> 泄漏记录 -> 泄漏详情。
  - 从 leak trace 中提取类名、字段链、可疑引用路径，映射到项目源码并支持跳转。

  ### 3. v1 功能边界

  - 支持的输入前提：
      - Android app 已接入
        debugImplementation("com.squareup.leakcanary:leakcanary-android:...")
      - 设备可通过 adb 访问
      - Debug 构建可运行，且目标包名可识别
  - v1 包含：
      - Tool Window 结果面板
      - 设备/应用选择
      - 自动刷新与手动刷新
      - 新泄漏通知
      - 泄漏详情查看
      - 类/字段源码跳转
      - 本地历史缓存浏览
  - v1 不包含：
      - 从 IDE 主动触发 heap dump
      - 修改 LeakCanary 配置
      - 无 LeakCanary SDK 的通用 hprof 分析
      - 发布版接入
      - 多进程深度联动策略以外的复杂控制台能力

  ### 4. 插件内部模块设计

  - AdbBridge
      - 封装设备枚举、run-as、目录扫描、文件拉取、logcat 订阅
      - 统一处理 adb 超时、设备离线、权限失败
  - LeakcanaryDiscoveryService
      - 根据日志和目录扫描结果发现“新的分析产物”
      - 负责去重、节流、状态同步
  - ArtifactRepository
      - 管理本地缓存、索引、最近一次同步状态
  - LeakReportParser
      - v1 优先解析 LeakCanary 现有可稳定获取的文本/元数据产物
      - 输出统一 DTO：LeakSession、LeakRecord、LeakTraceNode、SourceHint
      - 若原始产物不足以结构化全部信息，则保底保留原文展示
  - SourceNavigator
      - 将类名、包名、字段名映射到 PSI / 源码文件
      - 支持从详情面板跳到类定义；字段级精确跳转做“尽力而为”
  - LeakToolWindow
      - 左侧列表：设备、应用、记录
      - 右侧详情：摘要、leak trace、metadata、源码跳转入口、原始文本

  ### 5. 结果解析策略

  - 首选解析 LeakCanary 的分析文本与元数据，而不是直接在插件内重跑 Shark 分
    析。
  - 如果能稳定拉取 heap dump 文件，仅把它作为“附加原始资产”缓存，不在 v1 内做
    完整 hprof 深分析。
  - 解析失败时不丢结果，回退为原始文本视图，并提示“结构化信息不完整”。

  ## Public APIs / Interfaces / Types

  - 对用户可见入口
      - LeakCanary Tool Window
      - Refresh Leak Reports Action
      - Open Source / Reveal Raw Artifact Action
  - 插件内部核心类型
      - DeviceTarget(deviceId, serial, apiLevel, model)
      - AppTarget(applicationId, processName, variant?)
      - LeakSession(sessionId, device, app, timestamp, artifacts[])
      - LeakRecord(id, title, retainedHeap?, status, signature, sourceHints[])
      - LeakTraceNode(className, fieldName?, labels[], suspectLevel)
      - SourceHint(fqcn, filePath?, memberName?, confidence)
  - 不定义对外二次开发 API；首版只做终端用户插件。

  ## Test Plan

  - 单元测试
      - logcat 行解析：安装日志、分析完成日志、异常日志、噪声日志
      - LeakCanary 结果解析：标准结果、缺字段结果、多 leak 结果、格式变化容错
      - 去重与索引：同一结果重复发现、跨设备缓存隔离、缓存重启恢复
      - 源码跳转：类名唯一、重名类、多 module 项目、找不到源码
  - 集成测试
      - 模拟 adb 返回，验证目录扫描、文件拉取、失败重试、设备断开
      - 打开 Android 项目后 Tool Window 生命周期和刷新行为
  - 手工验收场景
      - 已接入 LeakCanary 的 demo app 跑出泄漏后，IDE 自动出现新记录
      - 点击记录能看到 leak trace、metadata、原始结果
      - 能从详情跳到项目中的泄漏类
      - 设备离线、run-as 失败、无结果文件、应用未安装时有清晰提示
      - 多设备同时连接时不会串包或串结果

  ## Assumptions

  - 默认以 LeakCanary 联动插件 作为 MVP，不做“独立内存分析器”。
  - 默认以 Tool Window 作为主要交互入口，不以 Logcat UI 增强为主。
  - 默认 只消费结果，不从 IDE 主动触发 dump。
  - 默认 业务 app 零额外改动，除官方 LeakCanary 接入外不要求 companion SDK 或
    桥接代码。
  - 默认插件只支持 debug 场景，并依赖 adb 可访问目标设备。
  - 如果某些 LeakCanary 版本的产物格式差异较大，v1 以“原始结果可见 + 尽量结构
    化”为兜底策略，而不是阻塞整个插件。