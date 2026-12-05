# ATY-Go 通信协议与安全规范 (v1)

## 1. 配对二维码 JSON 格式

由桌面 Hub 生成，有效期 5 分钟，单次使用后即刻作废：

```json
{
  "v": 1,
  "name": "My-Desktop-Antigravity",
  "lan_url": "http://192.168.1.100:18795",
  "remote_url": "",
  "pair_code": "482913",
  "pair_token": "<base64url-32B>",
  "fingerprint": "<hub-id>"
}
```

## 2. 鉴权模型

- 外部客户端接口（`/api/v1/*`, `/ws/v1/device`）：除 `/api/v1/health` 与 `/api/v1/pair/exchange` 外，均强制校验 `Authorization: Bearer <device_token>`（WebSocket 亦支持 header 携带）。
- 桌面端 SQLite 仅持久化 `device_token` 的 SHA-256 摘要，不存明文；吊销设备时立即更新数据库状态并关闭活跃 WebSocket。
- 本地控制面接口（`/internal/*`）：仅允许 `127.0.0.1` / `::1` 来源且必须携带 `X-ATY-Local-Token`（存放于 `runtime/hub-state.json`）。

## 3. WebSocket 双向信封 (`/ws/v1/device`)

所有消息均为 UTF-8 JSON，包含 `type` 字段：

### 手机 → 桌面
- `ping`: `{ "type": "ping", "ts": 1700000000 }`
- `device.hello`: 上报机型、系统版本、App 版本、权限快照（accessibility, notifications, overlay, shizuku）、急停状态、前台应用包名、电量
- `device.state`: 运行期增量状态更新（急停切换、权限变更、电量）
- `phone.rpc_result`: `{ "type": "phone.rpc_result", "request_id": "...", "ok": true, "data": {...}, "error_code": null, "error_message": null }`
- `desktop.subscribe`: `{ "type": "desktop.subscribe", "conversation_id": "..." }`
- `desktop.unsubscribe`: `{ "type": "desktop.unsubscribe", "conversation_id": "..." }`

### 桌面 → 手机
- `pong`: `{ "type": "pong", "ts": 1700000000 }`
- `hub.welcome`: `{ "type": "hub.welcome", "hub_name": "...", "sidecar_agentapi": true, "lan_url": "...", "remote_url": "..." }`
- `phone.rpc`: `{ "type": "phone.rpc", "request_id": "...", "action": "screen_tree|screenshot|tap|long_press|swipe|input_text|key_action|list_apps|launch_app|notifications|clipboard_get|clipboard_set|status|shizuku_exec", "params": {...}, "timeout_ms": 20000 }`
- `desktop.transcript_delta`: `{ "type": "desktop.transcript_delta", "conversation_id": "...", "steps": [...], "run_state": "..." }`
- `hub.revoked`: 设备已被桌面吊销，手机端应清除凭据并停止重连

## 4. 手机操控安全错误码
- `EMERGENCY_STOPPED`: 用户在手机端触发悬浮急停开关，拒绝所有非只读操控
- `REMOTE_CONTROL_DISABLED`: 手机端关闭了“允许 AI 操控本机”总开关
- `ACCESSIBILITY_NOT_ENABLED`: 未授予无障碍服务权限
- `USER_DENIED`: 命中敏感操作确认弹窗，用户拒绝或 30 秒超时
- `SHIZUKU_DISABLED`: 手机端未开启 Shizuku 增强开关或未授权
- `TIMEOUT`: 操控指令超时
