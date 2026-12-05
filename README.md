# ATY-Go

**Local-First Antigravity / Codex 桌面 ↔ Android 双向互联与安全手机远控套件**

[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Android](https://img.shields.io/badge/Android-11%2B%20(API%2030%2B)-3DDC84?logo=android&logoColor=white)](android/)
[![Python](https://img.shields.io/badge/Python-3.11%2B-3776AB?logo=python&logoColor=white)](hub/)
[![MCP](https://img.shields.io/badge/MCP-18%20Tools-6366F1)](mcp_server/)

**ATY-Go** 把你电脑上的 **Antigravity** 与 **Codex** 和你的 **Android 手机** 直接连成一体：
- **手机 → 电脑**：在手机上随时浏览桌面双引擎（Antigravity + Codex）会话、实时流式查看正文/思考链/工具调用、新建或续发对话、切换模型、浏览工作区文件并互传图片附件、查看模型配额与上下文消耗仪表盘。
- **电脑 → 手机**：桌面 AI 通过 18 个 **MCP 工具（`aty-go_core`）**，在严格的分 App 安全护栏与悬浮急停开关约束下，通过无障碍 UI 树、Android 13+ 无障碍原生输入法、端侧离线中英文 OCR 与 Android 14+ 后台虚拟屏来安全查看并操控手机。

> **为什么这样设计？** ATY-Go 直接连回你本机桌面端的 Antigravity / Codex，复用你现有的本地环境与桌面订阅，无需额外云端中转服务器，也不做第三方 OAuth 伪装。

---

## 系统架构

```mermaid
flowchart LR
    subgraph Phone["Android 客户端 (Jetpack Compose · API 30+)"]
        UI["会话 / 文件 / 仪表盘 / 操控面板"]
        Ctrl["无障碍服务 · Android 13+ IME · 离线 MLKit OCR"]
        Guard["悬浮急停 · 分 App 护栏 · 三按钮确认弹窗 · 后台虚拟屏"]
    end

    subgraph Desktop["桌面端 Hub (FastAPI + WebSocket · 18795)"]
        Hub["ATY-Go Hub (Bearer + SHA-256 鉴权)"]
        AGY["Antigravity Bridge (Sidecar agentapi)"]
        CDX["Codex Bridge (只读 SQLite/JSONL + App Server)"]
        Meter["Context & Quota Telemetry"]
    end

    subgraph AI["Antigravity MCP Client"]
        MCP["aty-go_core MCP Server (18 Tools)"]
    end

    Phone <-->|"LAN / Tailscale / Tunnel (HTTP + WS)"| Hub
    Hub <--> AGY
    Hub <--> CDX
    Hub <--> Meter
    MCP <-->|"127.0.0.1 + X-ATY-Local-Token"| Hub
```

---

## 核心特性（v3.8.0）

### 1. 手机端 → 电脑双引擎（Antigravity + Codex）
- **双引擎统一接入**：同时浏览并交互本机 **Antigravity**（通过 `aty-go/hub` Sidecar `agentapi`）与 **Codex**（严格只读 `$CODEX_HOME/state_5.sqlite` 与 rollout JSONL，通过官方 App Server 续发会话，绝不篡改原始记忆文件）。
- **流式对话体验**：Jetpack Compose 原生界面，支持思考过程折叠、工具调用进度卡片、代码块语法高亮、交互式提问卡片（`ask_question`）与模型即时切换。
- **跨端文件与附件**：直接浏览电脑项目目录、下载/预览桌面生成图片与文档，或从手机拍照/选图上传作为附件发送给桌面 AI。
- **上下文 & 配额仪表盘**：实时展示模型额度池剩余比例与刷新倒计时、上下文窗口占用及每日使用热力图。

### 2. 电脑端 → 手机安全远程操控（18 个 MCP 工具）
- **Android 13+ 无障碍原生输入法（`AccessibilityService.onCreateInputMethod`）**：向微信、WebView、自绘输入框稳定注入中英文文本并支持直接提交；低版本自动回退 `ACTION_SET_TEXT`。
- **端侧离线中英文 OCR（MLKit Chinese Text Recognition）**：手机端完全离线识别屏幕文字与像素边界框，支持 `aty_phone_ocr_screen` 与 `aty_phone_tap(text="...", use_ocr=True)`，攻克纯图/Canvas/小程序无障碍树不可见难题。
- **后台无打扰虚拟屏（Android 14+ `VirtualDisplay`）**：可将应用投射到后台虚拟屏执行，并配有悬浮侧边预览小窗（`aty_phone_virtual_display`）。
- **多层安全护栏**：
  - **三态悬浮灵动栏**（胶囊 ⇄ 展开卡片 ⇄ 贴边球）+ 屏幕边缘呼吸光效 + **一键急停**（`EMERGENCY_STOPPED`）。
  - **分 App 管控规则**（`aty_phone_app_rules`）：
    - `HANDS_OFF`（禁止碰）：支付宝、云闪付、主流银行与系统支付服务默认硬拦截。
    - `EVERY_STEP`（每步确认）：微信、QQ 等默认每步弹窗确认，支持「拒绝 / 仅本次 / 本轮允许」。
    - `AS_USUAL`（常规放行）：普通工具与系统设置。
  - **高危动作二次确认**：命中支付/密码/银行/验证码等敏感词时仅允许「拒绝」或「仅本次」，30 秒未操作自动拒绝。
  - **可选增强通道**：支持 Shizuku 增强通道（默认关闭，白名单 + 二次确认）及无线调试 Self-ADB NSD 探活。

### 3. 暴露的 18 个 MCP 工具（`aty-go_core`）

| 分类 | 工具列表 |
| :--- | :--- |
| **Hub 管理** | `aty_hub_status`, `aty_pairing_qr`, `aty_hub_set_remote_url`, `aty_hub_revoke_device` |
| **读屏与感知** | `aty_phone_status`, `aty_phone_screen_tree`, `aty_phone_screenshot`, `aty_phone_ocr_screen`, `aty_phone_notifications`, `aty_phone_clipboard`, `aty_phone_apps` |
| **操控执行** | `aty_phone_tap` (支持 `use_ocr`), `aty_phone_swipe`, `aty_phone_input_text`, `aty_phone_key_action` |
| **护栏与通道** | `aty_phone_app_rules`, `aty_phone_virtual_display`, `aty_phone_shizuku_exec` |

---

## 快速开始

### 前置要求
- **桌面端**：Windows 10/11（macOS/Linux 可直接运行 Python Hub 与 MCP），Python **3.11+**
- **手机端**：Android **11+**（API 30+；推荐 Android 13/14+ 以启用无障碍原生输入法与后台虚拟屏），`arm64-v8a`

### 1. 初始化桌面端环境

```powershell
git clone https://github.com/HLX-CPU/ATY-Go.git
cd ATY-Go

# 创建虚拟环境并安装依赖
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\setup-venv.ps1
```

### 2. 安装 Antigravity 插件（推荐）

自动将 `plugin/` 中的 MCP、Sidecar、Skill 与安全规则安装到 `~/.gemini/config/plugins/aty-go`：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\install-plugin.ps1
```

在 Antigravity 插件页启用 `aty-go` 插件与 `aty-go/hub` Sidecar 后，桌面 Hub 会随 Antigravity 自动启动并挂载官方 `agentapi`。

也可以手动独立启动 Hub：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\start-hub.ps1 -OpenAdmin
```

首次局域网连接时，按需在管理员 PowerShell 中放行专用网络 TCP `18795`：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\setup-firewall.ps1
```

### 3. 安装 Android 客户端并扫码配对
1. 从 [GitHub Releases](https://github.com/HLX-CPU/ATY-Go/releases) 下载最新 `ATY-Go-*.apk` 安装到手机（或参考下方自行编译）。
2. 在 Antigravity 中说「生成 ATY-Go 配对二维码」（调用 `aty_pairing_qr`），或在本地控制台打开 `/admin?token=<local_ipc_token>` 获取 5 分钟有效的一次性二维码。
3. 打开手机 **ATY-Go** → 右上角扫码配对。
4. 如需让桌面 AI 操控手机，进入「操控」页按引导开启**无障碍服务**（必选）、**悬浮窗权限**（推荐）与**通知读取**（可选）。

### 4. 手机流量跨网连接（可选）
完成以下任一内网穿透后，在桌面调用 `aty_hub_set_remote_url` 并在手机「连接 → 跨网穿透地址」填入即可无缝切换：
- **Tailscale（最推荐）**：电脑和手机同装 Tailscale，填入 `http://<Tailscale-IP>:18795` 或 `https://<host>.ts.net`
- **Cloudflare Tunnel**：`cloudflared tunnel --url http://127.0.0.1:18795`（或使用 `scripts/start-tunnel.ps1 -Mode cloudflare`）
- **自有 VPS / frp / NATAPP**：反向代理至 `127.0.0.1:18795` 并启用 HTTPS

---

## 从源码编译 Android APK

要求 JDK 17/21、Android SDK（`compileSdk 36`）与 Gradle 9.x：

```powershell
# 1. 在 android/local.properties 中指定 sdk.dir
#    （可选）设置环境变量 ATY_KEYSTORE_PATH / ATY_KEYSTORE_PASS / ATY_KEY_ALIAS / ATY_KEY_PASS 以使用 Release 密钥签名；
#    未设置时将自动回退 debug 签名以便本地开发构建。

# 2. 运行 Android 单元测试并构建 Release APK
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\build-apk.ps1
```

## 运行测试

```powershell
# Python Hub & MCP 单元测试
.\.venv\Scripts\python.exe -m pytest tests/test_hub_and_mcp.py -v
```

---

## 目录结构

```text
ATY-Go/
├── hub/                # FastAPI + WebSocket 桌面网关（Antigravity/Codex 桥接、鉴权、配额遥测）
├── mcp_server/         # stdio MCP Server（向 AI 暴露 18 个手机控制与网关管理工具）
├── android/            # 原生 Android 客户端（Kotlin + Jetpack Compose + MLKit OCR + A11y）
├── plugin/             # Antigravity 插件模板（MCP / Sidecar / Skill / 安全规则）
├── protocol/           # 通信协议与安全错误码规范（schema.md）
├── scripts/            # 环境初始化、Hub 启动、插件安装、防火墙与 APK 构建脚本
└── tests/              # Hub / Bridge / MCP 自动化测试
```

---

## 环境变量说明（可选）

| 变量名 | 默认值 | 说明 |
| :--- | :--- | :--- |
| `ATY_GO_ROOT` | 仓库根目录 | 覆盖运行时数据根目录（`runtime/` 位于其下） |
| `ATY_GO_PORT` | `18795` | 桌面 Hub 监听端口 |
| `ATY_GO_HOST` | `0.0.0.0` | 桌面 Hub 监听地址 |
| `CODEX_HOME` | `~/.codex` | Codex 本地数据目录（只读读取会话与配置） |
| `ATY_CODEX_EXTRA_ROOTS` | 空 | 额外的 Codex 允许访问目录（按系统路径分隔符分隔） |
| `ATY_EXTRA_ATTACHMENT_ROOTS` | 空 | 额外允许预览/读取附件的本地目录 |

---

## 安全与免责声明

请务必阅读 [SECURITY.md](SECURITY.md) 与 [plugin/rules/AGENTS.md](plugin/rules/AGENTS.md)。手机远程操控能力仅供本人授权设备自用，请勿将未经认证的端口直接暴露于公网。

## License

[MIT License](LICENSE) © 2026 HLX-CPU
