---
name: aty-go
description: 通过 ATY-Go 插件与安卓客户端实现双向互联：生成手机配对二维码、管理跨网地址与已配对设备，以及远程查看并安全操控用户的安卓手机。当用户提到“ATY-Go”“连手机”“控制手机”“看我手机屏幕”“生成手机配对码”时调用本技能。
---

# ATY-Go 使用与操控流程

## 1. 状态检查与配对
1. 先调用 `aty_hub_status` 检查桌面 Hub 是否运行、Sidecar `agentapi` 是否就绪以及是否有在线手机。
2. 若未运行，可提示用户在 Antigravity 插件页开启 `aty-go/hub` Sidecar，或运行项目目录下的 `scripts/start-hub.ps1` 启动本地 Hub。
3. 需要新设备配对时，调用 `aty_pairing_qr` 生成一次性配对码与二维码图片（位于 `runtime/pairing-qr.png`），告知用户用手机 ATY-Go 扫码或在 App 内粘贴配对串。
4. 需要手机流量跨网连接时，调用 `aty_hub_set_remote_url` 配置 Tailscale / Cloudflare Tunnel / 自有 HTTPS 地址后重新生成二维码或在手机端填入备用端点。

## 2. 安全操控安卓手机标准步骤
1. 调用 `aty_phone_status` 确认手机在线、`accessibility_enabled == true`、`remote_control_enabled == true` 且 `emergency_stopped == false`；如需了解应用限制，可调用 `aty_phone_app_rules`。
2. 优先调用 `aty_phone_screen_tree` 获取当前屏幕结构化 UI 树；若界面为纯图/Canvas/自绘按钮，调用 `aty_phone_ocr_screen`（端侧离线中英文 MLKit OCR）获取文字与精确像素坐标，必要时再调用 `aty_phone_screenshot` 视觉确认。
3. 按需调用：
   - `aty_phone_apps`（搜索或打开指定应用，支持 `background=True` 投射到后台虚拟屏）
   - `aty_phone_tap`（支持 `node_id`、无障碍/OCR `text` + `use_ocr=True` 或精确 `x, y`，可选 `long_press=True`）
   - `aty_phone_swipe`（上下滚动/翻页）
   - `aty_phone_input_text`（Android 13+ 优先走无障碍原生输入法，自动兜底 `ACTION_SET_TEXT`，支持中英文、清空与提交）
   - `aty_phone_virtual_display`（`status` / `start` / `stop` / `preview_on` / `preview_off` 管理后台无打扰虚拟屏）
   - `aty_phone_key_action` / `aty_phone_notifications` / `aty_phone_clipboard`
4. 每次写操作后重新获取 `aty_phone_screen_tree` 或 `aty_phone_ocr_screen` 验证结果；遇到 `USER_DENIED`、`APP_HANDS_OFF` 或 `EMERGENCY_STOPPED` 立即停手汇报。
