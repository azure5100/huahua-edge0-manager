<div align="center">

<img src="images/hero.png" alt="huahua 管理器" width="100%">

# huahua 管理器

**在 Android 手机上本地运行 35B MoE 大模型。**

> **v1.0.0 · APK 61.4 MB · 需要 arm64 设备**

一键启停 · 参数调优 · 模型库切换 · OpenAI 兼容 API · 数据不出机

[![Platform](https://img.shields.io/badge/platform-Android%209%2B-3DDC84?logo=android&logoColor=white)](#)
[![Version](https://img.shields.io/badge/version-1.0.0-0A84FF)](#)
[![License](https://img.shields.io/badge/license-MIT-black)](LICENSE)

</div>

---

## 这是什么

`huahua 管理器` 是一个 Android 应用，用来**管理跑在手机上的本地大模型服务**：

它把 `edge0-infer` 作为子进程拉起（`serve`），对外提供 **OpenAI 兼容接口**，
再用一个原生界面控制启停、参数、模型与日志。模型完全运行在手机 CPU 上，**不联网、不上传**。

> 当前适配模型：**Edge0 35B MoE**（约 20 GB，Edge0 专用格式）
> 测试设备：iQOO 15（骁龙 8 Elite Gen 5 / 16 GB / Android 17）

## 截图

| 首页 | 运行中 | 模型库 |
|---|---|---|
| <img src="images/screenshot-1-home.png" width="260"> | <img src="images/screenshot-2-running.png" width="260"> | <img src="images/screenshot-3-models.png" width="260"> |

| 资产与日志 | 导入模型 |
|---|---|
| <img src="images/screenshot-4-assets.png" width="260"> | <img src="images/screenshot-5-import.png" width="260"> |

## 功能

- **一键启停**：启动 / 停止 / 重启，状态卡实时显示运行状态与 PID
- **前台服务**：常驻通知，划掉任务后服务仍在（受 ROM 策略影响，见「已知限制」）
- **参数调优**：端口、Max Tokens、Context、Expert Slots、思考开关，**改一次永久生效**
- **模型库**：从系统文件选择器导入模型目录 → 自动校验 → 复制到私有空间 → 切换
- **局域网 API**：`POST /v1/chat/completions`（Bearer 鉴权），可直接接第三方客户端
- **对话测试**：App 内直接提问，验证服务是否正常
- **资产与日志**：模型文件清单、serve 实时输出

## 快速开始

1. **安装**：下载 Release 里的 `huahua-edge0-manager-1.0.0.apk` 并安装（需允许未知来源）
   > 大小 61.4 MB · sha256 `6429a72f70f229be0e209ca712664c64fa7242bd91746724d4be2f467b2c46e3`
2. **准备模型**：把 Edge0 35B 模型目录放到手机存储（目录内需含下列文件）
3. **导入**：打开 App → 「管理模型」→「从文件选择器导入」→ 选中该目录 → 等待校验与复制
4. **启动**：返回首页点「启动服务」，首次加载约 6 秒
5. **调用**：

```bash
curl http://<手机IP>:18080/v1/chat/completions \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer dsh-edge0-key-2026" \
  -d '{"model":"edge0_35b","messages":[{"role":"user","content":"你好"}],"max_tokens":256}'
```

> API Key 可在 App「工具」区修改；端口默认 18080。

## 模型要求

Edge0 只认自家格式，目录里必须包含：

| 文件 | 必需 | 说明 |
|---|---|---|
| `model.json` | ✅ | `{"architecture":"edge0_35b"}` |
| `base.gguf` | ✅ | 主权重（约 20.3 GB） |
| `tokenizer.json` / `assets.tsv` / `chat_template.jinja` | ✅ | 分词与模板 |
| `prerouter.gguf` / `lora.gguf` / `generation_config.json` | ⚪ | 建议保留 |

**标准 GGUF（Qwen / Llama 等）不能直接用** —— 需要 llama.cpp 系引擎，本 App 不支持。

## 参数建议

实测（iQOO 15，纯 CPU）：首字 ~5 s，解码 ~11.7 tok/s，内存峰值 ~3.1 GB。

| 参数 | 推荐 | 理由 |
|---|---|---|
| Max Tokens | **256**（日常）/ 512（长答） | 0 = 不限，容易等 90 秒以上 |
| Context | **8192** | 默认 16384 的首字代价太大（1000 token 输入 ≈ 25 秒） |
| Expert Slots | 4 | MoE 专家缓存，可自行 A/B |
| 关闭思考 | 开 | 模型默认 thinking=false，开思考慢 2–3 倍 |

## 构建

```bash
# 环境：JDK 21 · Gradle 9.8.2 · AGP 9.5.0 · compileSdk 37
gradle -p . assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

- 源码中已包含 `app/src/main/jniLibs/arm64-v8a/libedge0infer.so`（94.7 MB，Edge0 上游构建产物）
- 工程路径含中文时需 `android.overridePathCheck=true`（已在 gradle.properties 中设置）
- 国内构建建议使用 Maven 镜像（已在 settings.gradle.kts 配置）

## 已知限制

| 限制 | 说明 |
|---|---|
| **vivo / iQOO 后台冻结** | 切后台约 8 秒后进程被 ROM 冻结，API 无响应；需手动加白名单（自启动 + 后台高耗电 + 锁定任务） |
| 仅 Edge0 格式 | 不支持标准 GGUF |
| 仅 arm64 | 未适配 32 位 / x86 |
| 模型体积 | 20 GB，导入会占用等量空间 |

## 目录结构

```
app/src/main/java/com/dsh/edge0mgr/
├─ MainActivity.kt         界面主体（Compose / iOS 风格）
├─ ModelPickerActivity.kt  模型库（导入 / 切换 / 删除）
├─ ModelStore.kt           模型校验与 SAF 导入
├─ Edge0Service.kt         前台服务 + 运行时状态
├─ ServerManager.kt        进程生命周期 / API 调用
├─ Components.kt           通用组件（分组卡 / 胶囊按钮 / 步进器）
├─ Theme.kt                设计 token
└─ Prefs.kt                参数持久化
```

## 许可

[MIT](LICENSE) © huahua

> 本项目不包含模型权重。Edge0 及其模型资产版权归上游所有，请遵守其许可条款。
