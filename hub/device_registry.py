"""Live WebSocket connection registry, Phone RPC dispatcher, and transcript streamer."""
from __future__ import annotations

import asyncio
import time
import uuid
from dataclasses import dataclass, field
from typing import Any

from fastapi import WebSocket


@dataclass
class ConnectedDevice:
    device_id: str
    name: str
    websocket: WebSocket
    connected_at: float = field(default_factory=time.time)
    last_seen_at: float = field(default_factory=time.time)
    state: dict[str, Any] = field(default_factory=dict)
    subscribed_conversation: str | None = None
    last_sent_step: int = -1
    last_run_state: str = ""


class DeviceRegistry:
    def __init__(self) -> None:
        self._devices: dict[str, ConnectedDevice] = {}
        self._pending_rpcs: dict[str, asyncio.Future[dict[str, Any]]] = {}
        self._lock = asyncio.Lock()

    async def register(self, device_id: str, name: str, ws: WebSocket) -> ConnectedDevice:
        async with self._lock:
            old = self._devices.get(device_id)
            if old is not None and old.websocket is not ws:
                try:
                    await old.websocket.close(code=4001, reason="Replaced by newer session")
                except Exception:
                    pass
            conn = ConnectedDevice(device_id=device_id, name=name, websocket=ws)
            self._devices[device_id] = conn
            return conn

    async def unregister(self, device_id: str, ws: WebSocket) -> None:
        async with self._lock:
            cur = self._devices.get(device_id)
            if cur is not None and cur.websocket is ws:
                self._devices.pop(device_id, None)

    async def disconnect_revoked(self, device_id: str) -> None:
        async with self._lock:
            cur = self._devices.pop(device_id, None)
        if cur is not None:
            try:
                await cur.websocket.send_json({"type": "hub.revoked", "reason": "Revoked by desktop host"})
            except Exception:
                pass
            try:
                await cur.websocket.close(code=4003, reason="Device revoked")
            except Exception:
                pass

    def update_state(self, device_id: str, payload: dict[str, Any]) -> None:
        cur = self._devices.get(device_id)
        if cur is None:
            return
        cur.last_seen_at = time.time()
        cur.state.update(payload)

    def set_subscription(self, device_id: str, conversation_id: str | None, after_step: int = -1) -> None:
        cur = self._devices.get(device_id)
        if cur is None:
            return
        cur.subscribed_conversation = conversation_id
        cur.last_sent_step = after_step
        cur.last_run_state = ""

    def list_online(self) -> list[dict[str, Any]]:
        return [
            {
                "device_id": d.device_id,
                "name": d.name,
                "online": True,
                "connected_at": d.connected_at,
                "last_seen_at": d.last_seen_at,
                "state": d.state,
                "subscribed_conversation": d.subscribed_conversation,
            }
            for d in self._devices.values()
        ]

    def get_online_device(self, device_id: str | None = None) -> tuple[ConnectedDevice | None, str | None]:
        if device_id:
            dev = self._devices.get(device_id)
            if dev is None:
                return None, "DEVICE_OFFLINE"
            return dev, None

        if not self._devices:
            return None, "NO_DEVICE_ONLINE"

        if len(self._devices) == 1:
            return next(iter(self._devices.values())), None

        # Pick most recently active when multiple devices are connected
        latest = max(self._devices.values(), key=lambda d: d.last_seen_at)
        return latest, None

    async def call_phone_rpc(
        self,
        action: str,
        params: dict[str, Any] | None = None,
        device_id: str | None = None,
        timeout_sec: float = 25.0,
    ) -> dict[str, Any]:
        dev, err = self.get_online_device(device_id)
        if dev is None:
            return {
                "ok": False,
                "error_code": err or "NO_DEVICE_ONLINE",
                "error_message": "当前没有在线的 ATY-Go 手机端，请先在手机打开 ATY-Go 并完成配对连接。",
            }

        request_id = f"rpc_{uuid.uuid4().hex[:12]}"
        loop = asyncio.get_running_loop()
        fut: asyncio.Future[dict[str, Any]] = loop.create_future()
        self._pending_rpcs[request_id] = fut

        envelope = {
            "type": "phone.rpc",
            "request_id": request_id,
            "action": action,
            "params": params or {},
            "timeout_ms": int(timeout_sec * 1000),
        }

        try:
            await dev.websocket.send_json(envelope)
            result = await asyncio.wait_for(fut, timeout=timeout_sec)
            result.setdefault("device_id", dev.device_id)
            return result
        except asyncio.TimeoutError:
            return {
                "ok": False,
                "device_id": dev.device_id,
                "error_code": "TIMEOUT",
                "error_message": f"手机执行 {action} 超时（>{timeout_sec:.0f}s）",
            }
        except Exception as exc:
            return {
                "ok": False,
                "device_id": dev.device_id,
                "error_code": "RPC_TRANSPORT_ERROR",
                "error_message": str(exc),
            }
        finally:
            self._pending_rpcs.pop(request_id, None)

    def resolve_rpc(self, request_id: str, payload: dict[str, Any]) -> bool:
        fut = self._pending_rpcs.get(request_id)
        if fut is not None and not fut.done():
            fut.set_result(payload)
            return True
        return False

    def iter_subscribers(self) -> list[ConnectedDevice]:
        return [d for d in list(self._devices.values()) if d.subscribed_conversation]
