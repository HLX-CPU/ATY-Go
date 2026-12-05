"""ATY-Go Desktop Hub FastAPI + WebSocket server."""
from __future__ import annotations

import asyncio
import hmac
import html
import io
import mimetypes
import os
import re
import shutil
import sys
import time
from contextlib import asynccontextmanager
from datetime import datetime
from pathlib import Path
from typing import Any
from urllib.parse import quote

import uvicorn
from fastapi import FastAPI, File, Form, Header, HTTPException, Query, Request, UploadFile, WebSocket, WebSocketDisconnect
from fastapi.responses import FileResponse, HTMLResponse, Response
from pydantic import BaseModel, Field

# Ensure project root is importable when invoked as script
_PROJECT_ROOT = Path(__file__).resolve().parent.parent
if str(_PROJECT_ROOT) not in sys.path:
    sys.path.insert(0, str(_PROJECT_ROOT))

from hub import __version__
from hub.antigravity_bridge import IMAGE_EXTS, AntigravityBridge, _path_to_file_uri
from hub.auth import AuthStore
from hub.codex_bridge import CodexBridge, is_codex_id
from hub.config import HubSettings
from hub.context_meter import ContextMeterService
from hub.device_registry import DeviceRegistry
from hub.tunnel_manager import (
    build_pairing_payload,
    detect_lan_ip,
    detect_network_capabilities,
    generate_pairing_qr,
)


class PairExchangeRequest(BaseModel):
    pair_code: str = Field(..., min_length=4, max_length=16)
    pair_token: str = Field(..., min_length=8, max_length=128)
    device_name: str = Field(default="Android Phone", max_length=80)
    model: str = Field(default="", max_length=80)
    android_version: str = Field(default="", max_length=32)
    app_version: str = Field(default="1.0.0", max_length=32)


class CreateConversationRequest(BaseModel):
    prompt: str = Field(default="")
    title: str = Field(default="")
    model: str = Field(default="flash")
    project_id: str | None = Field(default=None)
    engine: str = Field(default="antigravity")
    attachments: list[dict[str, Any]] = Field(default_factory=list)


class SendMessageRequest(BaseModel):
    prompt: str = Field(default="")
    model: str = Field(default="")
    attachments: list[dict[str, Any]] = Field(default_factory=list)


class PhoneRpcRequest(BaseModel):
    action: str = Field(..., min_length=1, max_length=64)
    params: dict[str, Any] = Field(default_factory=dict)
    device_id: str | None = None
    timeout_sec: float = Field(default=25.0, ge=1.0, le=120.0)


class RemoteUrlRequest(BaseModel):
    remote_url: str = Field(default="", max_length=512)


class PairingCreateRequest(BaseModel):
    ttl_sec: int = Field(default=300, ge=30, le=1800)


def create_app(
    settings: HubSettings | None = None,
    bridge: AntigravityBridge | None = None,
    codex_bridge: CodexBridge | None = None,
) -> FastAPI:
    cfg = settings or HubSettings.load()
    auth = AuthStore(cfg.db_path)
    registry = DeviceRegistry()
    agy = bridge or AntigravityBridge(
        agy_data_dir=cfg.agy_data_dir,
        ls_address=cfg.ls_address,
        csrf_token=cfg.csrf_token,
        project_id=cfg.project_id,
    )
    codex = codex_bridge or CodexBridge()
    meter = ContextMeterService(
        agy_data_dir=cfg.agy_data_dir,
        ls_address=agy.ls_address,
        csrf_token=agy.csrf_token,
    )

    def _all_extra_file_roots() -> list[Path]:
        roots = [
            cfg.runtime_dir / "uploads",
            cfg.runtime_dir / "codex_media_cache",
            cfg.project_root / "dist",
            cfg.project_root,
        ]
        if codex.codex_home.exists():
            for sub in ("attachments", "generated_images", "visualizations", "plans", "worktrees", "tmp"):
                p = codex.codex_home / sub
                if p.exists():
                    roots.append(p)
        extra_atts = os.environ.get("ATY_EXTRA_ATTACHMENT_ROOTS", "").strip()
        if extra_atts:
            for seg in extra_atts.split(os.pathsep):
                seg = seg.strip()
                if not seg:
                    continue
                p = Path(seg)
                if p.exists():
                    roots.append(p)
        roots.extend(codex.get_allowed_project_roots())
        return roots

    def _enrich_models_with_quota(models: list[dict[str, Any]], quota_data: dict[str, Any]) -> list[dict[str, Any]]:
        enriched = []
        for m in models:
            item = dict(m)
            q = meter.lookup_model_quota(str(item.get("id") or ""), str(item.get("label") or ""), quota_data)
            if q is not None:
                item["remaining_pct"] = q.get("remaining_pct", -1.0)
                item["reset_in"] = q.get("reset_in", "")
            else:
                item["remaining_pct"] = -1.0
                item["reset_in"] = ""
            enriched.append(item)
        return enriched

    def _lan_url() -> str:
        return f"http://{detect_lan_ip()}:{cfg.port}"

    async def _transcript_broadcaster() -> None:
        while True:
            try:
                for dev in registry.iter_subscribers():
                    cid = dev.subscribed_conversation
                    if not cid:
                        continue
                    if is_codex_id(cid):
                        conv_info = codex.get_conversation(cid)
                        run_state = (conv_info.get("conversation") or {}).get("runState", "")
                        is_running = "RUNNING" in run_state
                        query_after = max(-1, dev.last_sent_step - 1) if is_running else dev.last_sent_step
                        tr = codex.read_transcript(cid, after_step=query_after, limit=50)
                    else:
                        conv_info = await agy.get_conversation(cid)
                        run_state = (conv_info.get("conversation") or {}).get("runState", "")
                        is_running = "RUNNING" in run_state
                        query_after = max(-1, dev.last_sent_step - 1) if is_running else dev.last_sent_step
                        tr = agy.read_transcript(cid, after_step=query_after, limit=50)
                    steps = tr.get("steps") or []
                    latest = int(tr.get("latest_step", dev.last_sent_step))
                    if steps or (run_state and run_state != dev.last_run_state):
                        dev.last_sent_step = max(dev.last_sent_step, latest)
                        dev.last_run_state = run_state
                        try:
                            await dev.websocket.send_json(
                                {
                                    "type": "desktop.transcript_delta",
                                    "conversation_id": cid,
                                    "steps": steps,
                                    "latest_step": dev.last_sent_step,
                                    "run_state": run_state,
                                }
                            )
                        except Exception:
                            pass
            except Exception:
                pass
            await asyncio.sleep(0.6)

    async def _terminate_stale_natapp(exe: Path, keep_pid: int | None = None) -> None:
        """Stop orphaned aty-natapp.exe instances targeting the same executable to prevent already_registered."""
        if sys.platform != "win32":
            return
        exe_escaped = str(exe.resolve()).replace("'", "''")
        keep_expr = f"$_.ProcessId -ne {int(keep_pid)} -and " if keep_pid is not None else ""
        ps_cmd = (
            f"Get-CimInstance Win32_Process -Filter \"Name='{exe.name}'\" | "
            f"Where-Object {{ {keep_expr}$_.ExecutablePath -eq '{exe_escaped}' }} | "
            "ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }"
        )
        try:
            cleanup = await asyncio.create_subprocess_exec(
                "powershell.exe",
                "-NoProfile",
                "-NonInteractive",
                "-Command",
                ps_cmd,
                stdout=asyncio.subprocess.DEVNULL,
                stderr=asyncio.subprocess.DEVNULL,
                creationflags=0x08000000,
            )
            await asyncio.wait_for(cleanup.wait(), timeout=5.0)
        except Exception:
            pass

    async def _natapp_supervisor() -> None:
        """Keep NATAPP tunnel alive whenever configured for cross-network access."""
        exe = _PROJECT_ROOT / "runtime" / "bin" / "aty-natapp.exe"
        ini = _PROJECT_ROOT / "runtime" / "natapp-config.ini"
        if not (exe.exists() and ini.exists()):
            return
        proc: asyncio.subprocess.Process | None = None
        try:
            while True:
                if "nat100.top" not in (cfg.remote_url or "") and "natapp" not in (cfg.remote_url or ""):
                    await asyncio.sleep(15.0)
                    continue
                if proc is None or proc.returncode is not None:
                    await _terminate_stale_natapp(exe)
                    try:
                        creationflags = 0x08000000 if sys.platform == "win32" else 0  # CREATE_NO_WINDOW
                        proc = await asyncio.create_subprocess_exec(
                            str(exe),
                            f"-config={ini}",
                            stdout=asyncio.subprocess.DEVNULL,
                            stderr=asyncio.subprocess.DEVNULL,
                            creationflags=creationflags,
                        )
                    except Exception:
                        proc = None
                        await asyncio.sleep(10.0)
                        continue
                await asyncio.sleep(5.0)
        except asyncio.CancelledError:
            if proc is not None and proc.returncode is None:
                try:
                    proc.terminate()
                    await asyncio.wait_for(proc.wait(), timeout=3.0)
                except Exception:
                    try:
                        proc.kill()
                    except Exception:
                        pass
            raise

    @asynccontextmanager
    async def lifespan(_app: FastAPI):
        cfg.write_runtime_state(lan_url=_lan_url(), sidecar_agentapi=agy.has_sidecar_agentapi)
        task = asyncio.create_task(_transcript_broadcaster())
        tunnel_task = asyncio.create_task(_natapp_supervisor())
        try:
            yield
        finally:
            task.cancel()
            tunnel_task.cancel()
            for t in (task, tunnel_task):
                try:
                    await t
                except asyncio.CancelledError:
                    pass
            try:
                await codex.close()
            except Exception:
                pass

    app = FastAPI(title="ATY-Go Desktop Hub", version=__version__, lifespan=lifespan)
    app.state.settings = cfg
    app.state.auth = auth
    app.state.registry = registry
    app.state.bridge = agy

    # Optional local proxy extension (gitignored; absent in clean open-source checkouts).
    try:
        from hub.hlc_pc_proxy import install_hlc_pc
        install_hlc_pc(app)
    except ImportError:
        pass

    def _require_local_admin(request: Request, token_header: str | None, token_query: str | None = None) -> None:
        client_host = request.client.host if request.client else ""
        if client_host not in ("127.0.0.1", "::1", "localhost", "testclient"):
            raise HTTPException(status_code=403, detail="Localhost access only")
        provided = (token_header or token_query or "").strip()
        if not provided or not hmac.compare_digest(provided, cfg.local_ipc_token):
            raise HTTPException(status_code=401, detail="Invalid local IPC token")

    def _require_device(authorization: str | None) -> dict[str, Any]:
        if not authorization or not authorization.lower().startswith("bearer "):
            raise HTTPException(status_code=401, detail="Missing Bearer device token")
        token = authorization[7:].strip()
        device = auth.verify_device_token(token)
        if device is None:
            raise HTTPException(status_code=401, detail="Invalid or revoked device token")
        return device

    # ---------------- Public / Mobile API ----------------

    @app.get("/api/v1/health")
    async def health() -> dict[str, Any]:
        return {
            "ok": True,
            "service": "aty-go-hub",
            "version": __version__,
            "hub_name": cfg.hub_name,
            "sidecar_agentapi": agy.has_sidecar_agentapi,
            "ls_connected": agy.has_ls_connection,
            "codex_available": codex.is_available,
        }

    @app.post("/api/v1/pair/exchange")
    async def pair_exchange(body: PairExchangeRequest, request: Request) -> dict[str, Any]:
        client_ip = request.client.host if request.client else "unknown"
        device, err = auth.exchange_pairing(
            pair_code=body.pair_code,
            pair_token=body.pair_token,
            device_name=body.device_name,
            model=body.model,
            android_version=body.android_version,
            app_version=body.app_version,
            client_ip=client_ip,
        )
        if err or device is None:
            auth.record_audit(None, "mobile->desktop", "pair_exchange", "failed", f"{client_ip}: {err}")
            code = 429 if err == "RATE_LIMITED" else 400
            raise HTTPException(status_code=code, detail=err or "PAIR_FAILED")

        auth.record_audit(device["device_id"], "mobile->desktop", "pair_exchange", "ok", device["name"])
        return {
            "ok": True,
            "hub_id": cfg.hub_id,
            "hub_name": cfg.hub_name,
            "lan_url": _lan_url(),
            "remote_url": cfg.remote_url,
            "sidecar_agentapi": agy.has_sidecar_agentapi,
            **device,
        }

    @app.get("/api/v1/desktop/conversations")
    async def list_desktop_conversations(
        page_size: int = Query(default=100, ge=1, le=100),
        include_archived: bool = Query(default=False),
        engine: str = Query(default="antigravity"),
        authorization: str | None = Header(default=None),
    ) -> dict[str, Any]:
        dev = _require_device(authorization)
        if engine.strip().lower() == "codex":
            res = codex.list_conversations(page_size=page_size, include_archived=include_archived)
            auth.record_audit(
                dev["device_id"],
                "mobile->desktop",
                "list_codex_conversations",
                "ok",
                f"count={len(res.get('conversations', []))}, projects={len(res.get('projects', []))}",
            )
            return res

        res = await agy.list_conversations(page_size=page_size, include_archived=include_archived)
        quota_data = await meter.fetch_live_quota(force_refresh=False)
        if res.get("models"):
            res["models"] = _enrich_models_with_quota(res["models"], quota_data)
        res["quota"] = quota_data
        res["engine"] = "antigravity"
        res["codex_available"] = codex.is_available
        auth.record_audit(
            dev["device_id"],
            "mobile->desktop",
            "list_conversations",
            "ok",
            f"count={len(res.get('conversations', []))}, projects={len(res.get('projects', []))}",
        )
        return res

    @app.get("/api/v1/desktop/projects")
    async def list_desktop_projects(
        include_archived: bool = Query(default=False),
        engine: str = Query(default="antigravity"),
        authorization: str | None = Header(default=None),
    ) -> dict[str, Any]:
        dev = _require_device(authorization)
        if engine.strip().lower() == "codex":
            res = codex.list_conversations(page_size=100, include_archived=include_archived)
            return {"ok": True, "engine": "codex", "projects": res.get("projects", [])}
        res = await agy.list_projects(include_archived=include_archived)
        auth.record_audit(
            dev["device_id"],
            "mobile->desktop",
            "list_projects",
            "ok",
            f"count={len(res.get('projects', []))}",
        )
        return res

    @app.get("/api/v1/desktop/models")
    async def list_desktop_models(
        force_refresh: bool = Query(default=False),
        engine: str = Query(default="antigravity"),
        authorization: str | None = Header(default=None),
    ) -> dict[str, Any]:
        _require_device(authorization)
        if engine.strip().lower() == "codex":
            return {
                "ok": True,
                "engine": "codex",
                "models": codex.list_models(),
                "quota": {"ok": False},
            }
        quota_data = await meter.fetch_live_quota(force_refresh=force_refresh)
        models = _enrich_models_with_quota(agy.list_models(), quota_data)
        return {
            "ok": True,
            "engine": "antigravity",
            "models": models,
            "quota": quota_data,
        }

    @app.get("/api/v1/desktop/telemetry")
    async def get_desktop_telemetry(
        force_refresh: bool = Query(default=False),
        authorization: str | None = Header(default=None),
    ) -> dict[str, Any]:
        _require_device(authorization)
        return await meter.get_dashboard(force_refresh=force_refresh)

    @app.get("/api/v1/desktop/fs/list")
    async def list_desktop_dir(
        path: str = Query(..., min_length=1),
        authorization: str | None = Header(default=None),
    ) -> dict[str, Any]:
        _require_device(authorization)
        extra_roots = _all_extra_file_roots()
        target = agy.is_allowed_desktop_dir(path, extra_roots=extra_roots)
        if target is None:
            raise HTTPException(status_code=404, detail="目录不存在或无权访问")

        text_exts = {
            ".kt", ".java", ".py", ".js", ".ts", ".tsx", ".jsx", ".mjs", ".cjs",
            ".json", ".md", ".txt", ".yml", ".yaml", ".toml", ".xml", ".html",
            ".css", ".scss", ".sh", ".ps1", ".bat", ".cmd", ".sql", ".rs", ".go",
            ".c", ".cpp", ".h", ".hpp", ".gradle", ".kts", ".ini", ".cfg", ".csv", ".log",
        }
        items: list[dict[str, Any]] = []
        try:
            entries = list(target.iterdir())
        except Exception as exc:
            raise HTTPException(status_code=500, detail=str(exc))

        entries.sort(key=lambda p: (0 if p.is_dir() else 1, p.name.startswith("."), p.name.lower()))
        for entry in entries[:250]:
            try:
                is_dir = entry.is_dir()
                ext = entry.suffix.lower() if not is_dir else ""
                size_bytes = entry.stat().st_size if not is_dir else 0
                is_img = (not is_dir) and (ext in IMAGE_EXTS)
                is_txt = (not is_dir) and (ext in text_exts or entry.name.lower() in ("dockerfile", "makefile", "license", ".gitignore"))
                items.append(
                    {
                        "name": entry.name,
                        "path": str(entry),
                        "is_dir": is_dir,
                        "size_bytes": int(size_bytes),
                        "is_image": is_img,
                        "is_text": is_txt,
                        "ext": ext.lstrip("."),
                    }
                )
            except Exception:
                continue

        parent_path = target.parent
        can_go_up = parent_path != target and agy.is_allowed_desktop_dir(str(parent_path), extra_roots=extra_roots) is not None
        return {
            "ok": True,
            "path": str(target),
            "parent": str(parent_path) if can_go_up else "",
            "is_root": not can_go_up,
            "items": items,
        }

    @app.post("/api/v1/desktop/files/upload")
    async def upload_desktop_file(
        file: UploadFile = File(...),
        conversation_id: str = Form(default=""),
        target_dir: str = Form(default=""),
        authorization: str | None = Header(default=None),
    ) -> dict[str, Any]:
        dev = _require_device(authorization)
        max_bytes = 50 * 1024 * 1024
        raw = await file.read()
        if not raw:
            raise HTTPException(status_code=400, detail="上传文件为空")
        if len(raw) > max_bytes:
            raise HTTPException(status_code=413, detail="单文件大小超过 50MB 限制")

        orig_name = Path(file.filename or "upload.bin").name
        safe_name = re.sub(r'[<>:"/\\|?*\x00-\x1f]+', "_", orig_name).strip(". ") or "upload.bin"
        if len(safe_name) > 120:
            stem = Path(safe_name).stem[:90]
            ext = Path(safe_name).suffix[:20]
            safe_name = f"{stem}{ext}"

        ts_ms = int(time.time() * 1000)
        date_folder = datetime.now().strftime("%Y-%m-%d")
        uploads_dir = cfg.runtime_dir / "uploads" / date_folder
        uploads_dir.mkdir(parents=True, exist_ok=True)
        mirror_path = uploads_dir / f"{ts_ms}_{safe_name}"
        mirror_path.write_bytes(raw)

        canonical_path = mirror_path
        extra_roots = _all_extra_file_roots()
        if target_dir.strip():
            allowed_dir = agy.is_allowed_desktop_dir(target_dir.strip(), extra_roots=extra_roots)
            if allowed_dir is not None:
                dest = allowed_dir / safe_name
                if dest.exists():
                    dest = allowed_dir / f"{Path(safe_name).stem}_{ts_ms}{Path(safe_name).suffix}"
                shutil.copy2(mirror_path, dest)
                canonical_path = dest
        elif conversation_id.strip() and not is_codex_id(conversation_id.strip()):
            safe_cid = Path(conversation_id.strip()).name
            if safe_cid and safe_cid == conversation_id.strip():
                conv_upload_dir = cfg.agy_data_dir / "brain" / safe_cid / ".user_uploaded"
                try:
                    conv_upload_dir.mkdir(parents=True, exist_ok=True)
                    canonical_path = conv_upload_dir / f"mobile_{ts_ms}_{safe_name}"
                    shutil.copy2(mirror_path, canonical_path)
                except Exception:
                    canonical_path = mirror_path

        guessed_mime = (
            (file.content_type or "").split(";", 1)[0].strip()
            or mimetypes.guess_type(safe_name)[0]
            or "application/octet-stream"
        )
        is_image = guessed_mime.lower().startswith("image/") or Path(safe_name).suffix.lower() in IMAGE_EXTS
        file_uri = _path_to_file_uri(canonical_path)
        auth.record_audit(
            dev["device_id"],
            "mobile->desktop",
            "upload_file",
            "ok",
            f"{safe_name} ({len(raw)} bytes)",
        )
        return {
            "ok": True,
            "name": safe_name,
            "path": str(canonical_path),
            "mirror_path": str(mirror_path),
            "file_uri": file_uri,
            "mime_type": guessed_mime,
            "is_image": is_image,
            "size_bytes": len(raw),
        }

    @app.get("/api/v1/desktop/files")
    async def get_desktop_file(
        path: str = Query(..., min_length=1),
        max_width: int = Query(default=0, ge=0, le=2400),
        download: bool = Query(default=False),
        authorization: str | None = Header(default=None),
    ):
        _require_device(authorization)
        extra_roots = _all_extra_file_roots()
        resolved = agy.is_allowed_desktop_file(path, extra_roots=extra_roots)
        if resolved is None:
            raise HTTPException(status_code=404, detail="文件不存在或无权访问")

        mime_type = mimetypes.guess_type(resolved.name)[0] or "application/octet-stream"
        is_raster_img = resolved.suffix.lower() in {".png", ".jpg", ".jpeg", ".webp", ".bmp"}

        if max_width > 0 and is_raster_img and not download:
            try:
                from PIL import Image, ImageOps

                with Image.open(resolved) as im:
                    im = ImageOps.exif_transpose(im)
                    if im.width > max_width or im.height > max_width:
                        im.thumbnail((max_width, max_width))
                    buf = io.BytesIO()
                    if im.mode in ("RGBA", "LA", "P") and resolved.suffix.lower() == ".png":
                        im.save(buf, format="PNG", optimize=True)
                        out_mime = "image/png"
                    else:
                        if im.mode != "RGB":
                            im = im.convert("RGB")
                        im.save(buf, format="JPEG", quality=84, optimize=True)
                        out_mime = "image/jpeg"
                    return Response(
                        content=buf.getvalue(),
                        media_type=out_mime,
                        headers={"Cache-Control": "private, max-age=300"},
                    )
            except Exception:
                pass

        encoded_name = quote(resolved.name, safe="")
        disp = "attachment" if download else "inline"
        return FileResponse(
            str(resolved),
            media_type=mime_type,
            headers={
                "Content-Disposition": f"{disp}; filename*=UTF-8''{encoded_name}",
                "Cache-Control": "private, max-age=60",
            },
        )

    @app.get("/api/v1/desktop/conversations/{conversation_id}/transcript")
    async def get_desktop_transcript(
        conversation_id: str,
        after_step: int = Query(default=-1),
        limit: int = Query(default=120, ge=1, le=500),
        authorization: str | None = Header(default=None),
    ) -> dict[str, Any]:
        _require_device(authorization)
        if is_codex_id(conversation_id):
            tr = codex.read_transcript(conversation_id, after_step=after_step, limit=limit)
            conv = codex.get_conversation(conversation_id)
            tr["conversation"] = conv.get("conversation")
            tr["quota"] = {"ok": False}
            tr["sidecar_agentapi"] = codex.is_available
            tr["engine"] = "codex"
            return tr

        tr = agy.read_transcript(conversation_id, after_step=after_step, limit=limit)
        conv = await agy.get_conversation(conversation_id)
        step_metrics, ctx_summary = meter.get_conversation_metrics(conversation_id)
        for st in tr.get("steps") or []:
            sidx = int(st.get("step_index", -1))
            if sidx in step_metrics:
                st["metrics"] = step_metrics[sidx]
        tr["conversation"] = conv.get("conversation")
        tr["context_summary"] = ctx_summary
        tr["quota"] = await meter.fetch_live_quota(force_refresh=False)
        tr["sidecar_agentapi"] = agy.has_sidecar_agentapi
        tr["engine"] = "antigravity"
        return tr

    @app.post("/api/v1/desktop/conversations")
    async def create_desktop_conversation(
        body: CreateConversationRequest,
        authorization: str | None = Header(default=None),
    ) -> dict[str, Any]:
        dev = _require_device(authorization)
        if body.engine.strip().lower() == "codex":
            res = await codex.create_conversation(
                prompt=body.prompt,
                title=body.title,
                model=body.model if body.model not in ("flash", "pro", "flash_lite") else "",
                project_id=body.project_id or "",
                attachments=body.attachments,
            )
            auth.record_audit(
                dev["device_id"],
                "mobile->desktop",
                "create_codex_conversation",
                "ok" if res.get("ok") else res.get("error_code", "failed"),
                (body.prompt or f"[{len(body.attachments)} attachment(s)]")[:80],
            )
            return res

        res = await agy.create_conversation(
            prompt=body.prompt,
            title=body.title,
            model=body.model,
            project_id=body.project_id,
            attachments=body.attachments,
        )
        auth.record_audit(
            dev["device_id"],
            "mobile->desktop",
            "create_conversation",
            "ok" if res.get("ok") else "failed",
            (body.prompt or f"[{len(body.attachments)} attachment(s)]")[:80],
        )
        return res

    @app.post("/api/v1/desktop/conversations/{conversation_id}/messages")
    async def send_desktop_message(
        conversation_id: str,
        body: SendMessageRequest,
        authorization: str | None = Header(default=None),
    ) -> dict[str, Any]:
        dev = _require_device(authorization)
        if is_codex_id(conversation_id):
            res = await codex.send_message(
                conversation_id=conversation_id,
                prompt=body.prompt,
                model=body.model if body.model not in ("flash", "pro", "flash_lite") else "",
                attachments=body.attachments,
            )
            auth.record_audit(
                dev["device_id"],
                "mobile->desktop",
                "send_codex_message",
                "ok" if res.get("ok") else res.get("error_code", "failed"),
                f"{conversation_id}: {(body.prompt or f'[{len(body.attachments)} attachment(s)]')[:80]}",
            )
            return res

        res = await agy.send_message(
            conversation_id=conversation_id,
            prompt=body.prompt,
            model=body.model,
            attachments=body.attachments,
        )
        auth.record_audit(
            dev["device_id"],
            "mobile->desktop",
            "send_message",
            "ok" if res.get("ok") else res.get("error_code", "failed"),
            f"{conversation_id}: {(body.prompt or f'[{len(body.attachments)} attachment(s)]')[:80]}",
        )
        return res

    # ---------------- Bidirectional Device WebSocket ----------------

    @app.websocket("/ws/v1/device")
    async def ws_device(websocket: WebSocket) -> None:
        auth_header = websocket.headers.get("authorization", "")
        token = auth_header[7:].strip() if auth_header.lower().startswith("bearer ") else websocket.query_params.get("token", "").strip()
        device = auth.verify_device_token(token)
        if device is None:
            await websocket.close(code=4001, reason="Unauthorized")
            return

        await websocket.accept()
        device_id = device["device_id"]
        await registry.register(device_id, device["name"], websocket)
        auth.record_audit(device_id, "mobile->desktop", "ws_connect", "ok", device["name"])

        try:
            await websocket.send_json(
                {
                    "type": "hub.welcome",
                    "hub_id": cfg.hub_id,
                    "hub_name": cfg.hub_name,
                    "device_id": device_id,
                    "lan_url": _lan_url(),
                    "remote_url": cfg.remote_url,
                    "sidecar_agentapi": agy.has_sidecar_agentapi,
                    "ls_connected": agy.has_ls_connection,
                }
            )
            while True:
                msg = await websocket.receive_json()
                mtype = str(msg.get("type", ""))
                if mtype == "ping":
                    registry.update_state(device_id, {})
                    await websocket.send_json({"type": "pong", "ts": time.time()})
                elif mtype in ("device.hello", "device.state"):
                    state_data = msg.get("state") if isinstance(msg.get("state"), dict) else {
                        k: v for k, v in msg.items() if k != "type"
                    }
                    registry.update_state(device_id, state_data)
                elif mtype == "phone.rpc_result":
                    req_id = str(msg.get("request_id", ""))
                    if req_id:
                        registry.resolve_rpc(req_id, msg)
                elif mtype == "desktop.subscribe":
                    cid = str(msg.get("conversation_id", "")).strip()
                    after_step = int(msg.get("after_step", -1))
                    if cid:
                        registry.set_subscription(device_id, cid, after_step)
                        if is_codex_id(cid):
                            tr = codex.read_transcript(cid, after_step=after_step, limit=120)
                            conv = codex.get_conversation(cid)
                        else:
                            tr = agy.read_transcript(cid, after_step=after_step, limit=120)
                            conv = await agy.get_conversation(cid)
                        run_state = (conv.get("conversation") or {}).get("runState", "")
                        cur = registry._devices.get(device_id)
                        if cur:
                            cur.last_sent_step = int(tr.get("latest_step", after_step))
                            cur.last_run_state = run_state
                        await websocket.send_json(
                            {
                                "type": "desktop.transcript_delta",
                                "conversation_id": cid,
                                "steps": tr.get("steps") or [],
                                "latest_step": int(tr.get("latest_step", after_step)),
                                "run_state": run_state,
                            }
                        )
                elif mtype == "desktop.unsubscribe":
                    registry.set_subscription(device_id, None, -1)
        except WebSocketDisconnect:
            pass
        finally:
            await registry.unregister(device_id, websocket)
            auth.record_audit(device_id, "mobile->desktop", "ws_disconnect", "ok", device["name"])

    # ---------------- Localhost Internal Admin / MCP API ----------------

    @app.get("/internal/status")
    async def internal_status(
        request: Request,
        x_aty_local_token: str | None = Header(default=None),
    ) -> dict[str, Any]:
        _require_local_admin(request, x_aty_local_token)
        net = detect_network_capabilities()
        online_map = {d["device_id"]: d for d in registry.list_online()}
        devices = []
        for d in auth.list_devices(include_revoked=False):
            live = online_map.get(d["device_id"])
            devices.append(
                {
                    **d,
                    "online": live is not None,
                    "state": live["state"] if live else {},
                }
            )
        return {
            "ok": True,
            "version": __version__,
            "hub_id": cfg.hub_id,
            "hub_name": cfg.hub_name,
            "port": cfg.port,
            "lan_url": _lan_url(),
            "remote_url": cfg.remote_url,
            "sidecar_agentapi": agy.has_sidecar_agentapi,
            "ls_connected": agy.has_ls_connection,
            "network": net,
            "devices": devices,
            "online_count": len(online_map),
        }

    @app.post("/internal/pair/create")
    async def internal_pair_create(
        body: PairingCreateRequest,
        request: Request,
        x_aty_local_token: str | None = Header(default=None),
    ) -> dict[str, Any]:
        _require_local_admin(request, x_aty_local_token)
        pair = auth.create_pairing(ttl_sec=body.ttl_sec)
        lan_url = _lan_url()
        payload = build_pairing_payload(
            hub_id=cfg.hub_id,
            hub_name=cfg.hub_name,
            lan_url=lan_url,
            remote_url=cfg.remote_url,
            pair_code=pair["pair_code"],
            pair_token=pair["pair_token"],
        )
        qr_text = generate_pairing_qr(payload, cfg.qr_path)
        auth.record_audit(None, "desktop", "create_pairing", "ok", f"code={pair['pair_code']}")
        return {
            "ok": True,
            "qr_path": str(cfg.qr_path),
            "qr_text": qr_text,
            "payload": payload,
            "ttl_sec": pair["ttl_sec"],
            "expires_at": pair["expires_at"],
        }

    @app.get("/internal/pair/qr.png")
    async def internal_pair_qr_png(
        request: Request,
        x_aty_local_token: str | None = Header(default=None),
        token: str | None = Query(default=None),
    ):
        _require_local_admin(request, x_aty_local_token, token)
        if not cfg.qr_path.exists():
            raise HTTPException(status_code=404, detail="QR image not generated yet")
        return FileResponse(str(cfg.qr_path), media_type="image/png")

    @app.post("/internal/config/remote-url")
    async def internal_set_remote_url(
        body: RemoteUrlRequest,
        request: Request,
        x_aty_local_token: str | None = Header(default=None),
    ) -> dict[str, Any]:
        _require_local_admin(request, x_aty_local_token)
        url = body.remote_url.strip()
        if url and not (url.startswith("http://") or url.startswith("https://")):
            raise HTTPException(status_code=400, detail="remote_url must start with http:// or https://")
        cfg.save_remote_url(url)
        cfg.write_runtime_state(lan_url=_lan_url(), sidecar_agentapi=agy.has_sidecar_agentapi)
        return {"ok": True, "remote_url": cfg.remote_url}

    @app.post("/internal/devices/{device_id}/revoke")
    async def internal_revoke_device(
        device_id: str,
        request: Request,
        x_aty_local_token: str | None = Header(default=None),
    ) -> dict[str, Any]:
        _require_local_admin(request, x_aty_local_token)
        revoked = auth.revoke_device(device_id)
        await registry.disconnect_revoked(device_id)
        auth.record_audit(device_id, "desktop", "revoke_device", "ok" if revoked else "not_found", device_id)
        return {"ok": revoked, "device_id": device_id}

    @app.post("/internal/phone/rpc")
    async def internal_phone_rpc(
        body: PhoneRpcRequest,
        request: Request,
        x_aty_local_token: str | None = Header(default=None),
    ) -> dict[str, Any]:
        _require_local_admin(request, x_aty_local_token)
        res = await registry.call_phone_rpc(
            action=body.action,
            params=body.params,
            device_id=body.device_id,
            timeout_sec=body.timeout_sec,
        )
        auth.record_audit(
            res.get("device_id") or body.device_id,
            "desktop->mobile",
            body.action,
            "ok" if res.get("ok") else str(res.get("error_code", "error")),
            str(body.params)[:140],
        )
        return res

    @app.get("/internal/audit")
    async def internal_audit(
        request: Request,
        limit: int = Query(default=50, ge=1, le=200),
        x_aty_local_token: str | None = Header(default=None),
    ) -> dict[str, Any]:
        _require_local_admin(request, x_aty_local_token)
        return {"ok": True, "logs": auth.recent_audit(limit=limit)}

    @app.get("/admin", response_class=HTMLResponse)
    async def admin_page(
        request: Request,
        token: str | None = Query(default=None),
        x_aty_local_token: str | None = Header(default=None),
    ) -> HTMLResponse:
        _require_local_admin(request, x_aty_local_token, token)
        tok = html.escape((x_aty_local_token or token or "").strip())
        lan_url = html.escape(_lan_url())
        remote_url = html.escape(cfg.remote_url or "未设置")
        online = registry.list_online()
        devices_html = "".join(
            f"<li><b>{html.escape(d['name'])}</b> ({html.escape(d['device_id'])}) — 在线</li>"
            for d in online
        ) or "<li>当前无在线手机</li>"
        page = f"""<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8"><title>ATY-Go 桌面控制台</title>
<style>body{{font-family:system-ui,sans-serif;max-width:760px;margin:32px auto;padding:0 16px;background:#0f172a;color:#e2e8f0}}
.card{{background:#1e293b;border-radius:12px;padding:18px;margin-bottom:16px}}
button{{background:#3b82f6;color:#fff;border:0;padding:10px 16px;border-radius:8px;cursor:pointer;font-size:14px}}
code{{background:#0b1220;padding:2px 6px;border-radius:4px}}</style></head>
<body>
<h1>ATY-Go 桌面控制台</h1>
<div class="card">
  <p>局域网地址：<code>{lan_url}</code></p>
  <p>跨网端点：<code>{remote_url}</code></p>
  <p>Sidecar agentapi：<b>{"已就绪" if agy.has_sidecar_agentapi else "未挂载（可在 Antigravity 开启 aty-go/hub Sidecar）"}</b></p>
  <p>在线设备：</p><ul>{devices_html}</ul>
</div>
<div class="card">
  <h3>扫码配对手机</h3>
  <button onclick="genQr()">生成一次性配对二维码</button>
  <div id="qrBox" style="margin-top:14px"></div>
</div>
<script>
const TOKEN = "{tok}";
async function genQr() {{
  const r = await fetch('/internal/pair/create', {{
    method: 'POST',
    headers: {{'Content-Type': 'application/json', 'X-ATY-Local-Token': TOKEN}},
    body: JSON.stringify({{ttl_sec: 300}})
  }});
  const d = await r.json();
  document.getElementById('qrBox').innerHTML =
    '<p>一次性配对码：<code>' + d.payload.pair_code + '</code>（5分钟有效）</p>' +
    '<img src="/internal/pair/qr.png?token=' + encodeURIComponent(TOKEN) + '&t=' + Date.now() + '" width="240" style="background:#fff;padding:8px;border-radius:8px">' +
    '<p style="word-break:break-all;font-size:12px;color:#94a3b8">' + d.qr_text + '</p>';
}}
</script></body></html>"""
        return HTMLResponse(page)

    return app


def main() -> None:
    cfg = HubSettings.load()
    app = create_app(cfg)
    uvicorn.run(app, host=cfg.host, port=cfg.port, log_level="info")


if __name__ == "__main__":
    main()
