"""Configuration and runtime state management for ATY-Go Hub."""
from __future__ import annotations

import json
import os
import secrets
import socket
import uuid
from dataclasses import dataclass, asdict
from datetime import datetime, timezone
from pathlib import Path
from typing import Any


def _default_project_root() -> Path:
    env_root = os.environ.get("ATY_GO_ROOT", "").strip()
    if env_root:
        return Path(env_root)
    return Path(__file__).resolve().parent.parent


def _default_agy_data_dir() -> Path:
    raw = os.environ.get("ANTIGRAVITY_APP_DATA_DIR")
    if raw:
        return Path(raw)
    return Path.home() / ".gemini" / "antigravity"


@dataclass
class HubSettings:
    project_root: Path
    runtime_dir: Path
    db_path: Path
    state_path: Path
    config_path: Path
    qr_path: Path
    agy_data_dir: Path
    host: str
    port: int
    hub_id: str
    hub_name: str
    local_ipc_token: str
    remote_url: str
    ls_address: str
    csrf_token: str
    project_id: str

    @classmethod
    def load(
        cls,
        project_root: Path | None = None,
        port: int | None = None,
        host: str | None = None,
    ) -> "HubSettings":
        root = project_root or _default_project_root()
        runtime_dir = root / "runtime"
        runtime_dir.mkdir(parents=True, exist_ok=True)

        config_path = runtime_dir / "hub-config.json"
        saved: dict[str, Any] = {}
        if config_path.exists():
            try:
                saved = json.loads(config_path.read_text(encoding="utf-8"))
            except Exception:
                saved = {}

        changed = False
        hub_id = saved.get("hub_id")
        if not hub_id:
            hub_id = uuid.uuid4().hex[:16]
            saved["hub_id"] = hub_id
            changed = True

        hub_name = saved.get("hub_name") or f"{socket.gethostname()}-Antigravity"
        if "hub_name" not in saved:
            saved["hub_name"] = hub_name
            changed = True

        local_ipc_token = saved.get("local_ipc_token")
        if not local_ipc_token:
            local_ipc_token = secrets.token_urlsafe(32)
            saved["local_ipc_token"] = local_ipc_token
            changed = True

        remote_url = str(saved.get("remote_url", "") or "").strip()
        resolved_port = port if port is not None else int(
            os.environ.get("ATY_GO_PORT", str(saved.get("port", 18795)))
        )
        resolved_host = host if host is not None else os.environ.get(
            "ATY_GO_HOST", str(saved.get("host", "0.0.0.0"))
        )

        if changed or not config_path.exists():
            saved.setdefault("port", resolved_port)
            saved.setdefault("host", resolved_host)
            saved.setdefault("remote_url", remote_url)
            config_path.write_text(
                json.dumps(saved, ensure_ascii=False, indent=2),
                encoding="utf-8",
            )

        return cls(
            project_root=root,
            runtime_dir=runtime_dir,
            db_path=runtime_dir / "aty_go.db",
            state_path=runtime_dir / "hub-state.json",
            config_path=config_path,
            qr_path=runtime_dir / "pairing-qr.png",
            agy_data_dir=_default_agy_data_dir(),
            host=resolved_host,
            port=resolved_port,
            hub_id=hub_id,
            hub_name=hub_name,
            local_ipc_token=local_ipc_token,
            remote_url=remote_url,
            ls_address=os.environ.get("ANTIGRAVITY_LS_ADDRESS", "").strip(),
            csrf_token=os.environ.get("ANTIGRAVITY_CSRF_TOKEN", "").strip(),
            project_id=os.environ.get("ANTIGRAVITY_PROJECT_ID", "").strip(),
        )

    def save_remote_url(self, remote_url: str) -> None:
        self.remote_url = remote_url.strip().rstrip("/")
        data: dict[str, Any] = {}
        if self.config_path.exists():
            try:
                data = json.loads(self.config_path.read_text(encoding="utf-8"))
            except Exception:
                data = {}
        data["remote_url"] = self.remote_url
        data["hub_id"] = self.hub_id
        data["hub_name"] = self.hub_name
        data["local_ipc_token"] = self.local_ipc_token
        data["port"] = self.port
        data["host"] = self.host
        self.config_path.write_text(
            json.dumps(data, ensure_ascii=False, indent=2),
            encoding="utf-8",
        )

    def write_runtime_state(self, lan_url: str, sidecar_agentapi: bool) -> dict[str, Any]:
        payload = {
            "pid": os.getpid(),
            "hub_id": self.hub_id,
            "hub_name": self.hub_name,
            "host": self.host,
            "port": self.port,
            "local_url": f"http://127.0.0.1:{self.port}",
            "lan_url": lan_url,
            "remote_url": self.remote_url,
            "local_ipc_token": self.local_ipc_token,
            "sidecar_agentapi": sidecar_agentapi,
            "ls_address": self.ls_address,
            "started_at": datetime.now(timezone.utc).isoformat(),
        }
        self.state_path.write_text(
            json.dumps(payload, ensure_ascii=False, indent=2),
            encoding="utf-8",
        )
        return payload

    def to_public_dict(self) -> dict[str, Any]:
        d = asdict(self)
        d.pop("local_ipc_token", None)
        d.pop("csrf_token", None)
        for k, v in list(d.items()):
            if isinstance(v, Path):
                d[k] = str(v)
        return d
