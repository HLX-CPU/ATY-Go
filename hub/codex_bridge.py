"""OpenAI Codex Desktop / app-server bridge for ATY-Go Hub.

Strictly READ-ONLY against $CODEX_HOME/state_5.sqlite and rollout .jsonl transcripts
(never modifies $CODEX_HOME/memories or any original session files).
Creates and resumes threads via the official Desktop `codex.exe app-server --stdio`
JSON-RPC protocol so every session uses the latest Codex Desktop runtime (0.173.x)
and appears directly in the Codex Desktop sidebar (source='vscode').
"""
from __future__ import annotations

import asyncio
import base64
import json
import os
import re
import shutil
import sqlite3
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from hub.antigravity_bridge import (
    IMAGE_EXTS,
    _build_attachment_record,
    _extract_step_attachments,
    _path_to_file_uri,
)

CODEX_PREFIX = "codex:"
PLAIN_WIN_IMAGE_RE = re.compile(
    r'(?:file:///)?([A-Za-z]:[/\\][^"\'<>\r\n`*?|]+?\.(?:png|jpg|jpeg|webp|gif|bmp))',
    re.IGNORECASE,
)


def _extract_plain_image_paths(text: str) -> list[dict[str, Any]]:
    out: list[dict[str, Any]] = []
    seen: set[str] = set()
    if not text:
        return out
    for raw_path in PLAIN_WIN_IMAGE_RE.findall(text):
        cleaned = raw_path.strip().rstrip(".,;:)]}>")
        rec = _build_attachment_record(raw_target=cleaned)
        if rec and rec.get("is_image"):
            key = rec["path"].lower()
            if key not in seen:
                seen.add(key)
                out.append(rec)
    return out


def _extract_extension_images(item: dict[str, Any], thread_id: str) -> list[dict[str, Any]]:
    atts: list[dict[str, Any]] = []
    seen: set[str] = set()

    def _add(rec: dict[str, Any] | None) -> None:
        if not rec:
            return
        key = (rec["path"].lower() if rec["path"] else rec["url"]).strip()
        if key and key not in seen:
            seen.add(key)
            atts.append(rec)

    for key in ("savedPath", "saved_path", "imagePath", "image_path", "outputPath", "output_path", "path"):
        val = item.get(key)
        if isinstance(val, str) and val.strip():
            rec = _build_attachment_record(raw_target=val.strip(), mime_hint="image/png")
            if rec:
                _add(rec)

    for list_key in ("savedPaths", "saved_paths", "images", "outputs"):
        arr = item.get(list_key)
        if isinstance(arr, list):
            for entry in arr:
                if isinstance(entry, str) and entry.strip():
                    _add(_build_attachment_record(raw_target=entry.strip(), mime_hint="image/png"))
                elif isinstance(entry, dict):
                    p = str(entry.get("savedPath") or entry.get("path") or entry.get("url") or "").strip()
                    if p and not p.startswith("data:"):
                        _add(_build_attachment_record(raw_target=p, mime_hint="image/png"))

    # Fallback: if Codex embedded raw base64 image in `result` and savedPath is absent/deleted,
    # materialize a read-only cache copy under ATY-Go's own runtime directory (never writes to $CODEX_HOME).
    if not atts and str(item.get("kind") or "").lower().startswith("image_gen"):
        b64_raw = item.get("result")
        if isinstance(b64_raw, str) and len(b64_raw) > 256:
            payload_b64 = b64_raw.split(",", 1)[1] if b64_raw.startswith("data:") and "," in b64_raw else b64_raw
            item_id = re.sub(r"[^A-Za-z0-9_.-]+", "_", str(item.get("id") or "img"))[:64] or "img"
            safe_tid = re.sub(r"[^A-Za-z0-9_.-]+", "_", thread_id)[:64] or "thread"
            cache_dir = Path(__file__).resolve().parent.parent / "runtime" / "codex_media_cache" / safe_tid
            cache_file = cache_dir / f"{item_id}.png"
            try:
                if not cache_file.is_file():
                    cache_dir.mkdir(parents=True, exist_ok=True)
                    cache_file.write_bytes(base64.b64decode(payload_b64, validate=False))
                _add(_build_attachment_record(raw_target=str(cache_file), mime_hint="image/png"))
            except Exception:
                pass

    return atts


def is_codex_id(conversation_id: str) -> bool:
    return str(conversation_id or "").startswith(CODEX_PREFIX)


def strip_codex_prefix(conversation_id: str) -> str:
    cid = str(conversation_id or "")
    return cid[len(CODEX_PREFIX):] if cid.startswith(CODEX_PREFIX) else cid


def make_codex_id(thread_id: str) -> str:
    tid = strip_codex_prefix(thread_id).strip()
    return f"{CODEX_PREFIX}{tid}" if tid else ""


def _strip_win_ext_prefix(raw: str) -> str:
    s = str(raw or "").strip()
    if s.startswith("\\\\?\\"):
        s = s[4:]
    return s


def _epoch_to_iso(ts: Any) -> str:
    try:
        val = float(ts)
        if val <= 0:
            return ""
        if val > 1e12:
            val /= 1000.0
        return datetime.fromtimestamp(val, tz=timezone.utc).isoformat()
    except Exception:
        return ""


def _clean_codex_title(raw: str) -> str:
    s = str(raw or "").replace("\r", " ").replace("\n", " ").strip()
    if s.startswith("[T3 Code:"):
        idx = s.find("]")
        if idx != -1 and idx + 1 < len(s):
            s = s[idx + 1:].strip()
    s = re.sub(r"\s+", " ", s).strip()
    return s[:90]


def _extract_content_text_and_images(content: Any) -> tuple[str, list[dict[str, Any]]]:
    texts: list[str] = []
    atts: list[dict[str, Any]] = []
    if isinstance(content, str):
        return content.strip(), []
    if not isinstance(content, list):
        return "", []
    for part in content:
        if isinstance(part, str):
            if part.strip():
                texts.append(part.strip())
            continue
        if not isinstance(part, dict):
            continue
        ptype = str(part.get("type") or "").lower()
        if ptype in ("text", "input_text", "output_text"):
            t = str(part.get("text") or "").strip()
            if t:
                texts.append(t)
        elif "image" in ptype:
            img_path = str(part.get("path") or part.get("image_url") or part.get("url") or "").strip()
            if img_path and not img_path.startswith("data:"):
                rec = _build_attachment_record(raw_target=img_path, mime_hint="image/png")
                if rec:
                    atts.append(rec)
    return "\n".join(texts).strip(), atts


def _format_error_message(raw_err: Any) -> str:
    if isinstance(raw_err, dict):
        msg = str(raw_err.get("message") or "").strip()
    else:
        msg = str(raw_err or "").strip()
    if not msg:
        return ""
    if msg.startswith("{"):
        try:
            parsed = json.loads(msg)
            inner = parsed.get("error") if isinstance(parsed, dict) else None
            if isinstance(inner, dict) and inner.get("message"):
                return str(inner["message"]).strip()
        except Exception:
            pass
    return msg[:300]


class CodexAppServerClient:
    """Persistent async JSON-RPC client for Desktop `codex.exe app-server --stdio`."""

    def __init__(self, codex_exe: str, codex_home: Path, on_turn_done: Any = None) -> None:
        self.codex_exe = codex_exe
        self.codex_home = codex_home
        self._on_turn_done = on_turn_done
        self._proc: asyncio.subprocess.Process | None = None
        self._reader_task: asyncio.Task | None = None
        self._stderr_task: asyncio.Task | None = None
        self._stderr_tail: list[str] = []
        self._pending: dict[int, asyncio.Future] = {}
        self._next_id = 1
        self._lock = asyncio.Lock()

    @property
    def is_alive(self) -> bool:
        return (
            self._proc is not None
            and self._proc.returncode is None
            and self._reader_task is not None
            and not self._reader_task.done()
        )

    async def ensure_started(self) -> None:
        async with self._lock:
            if self.is_alive:
                return
            await self._cleanup_proc_locked()
            await self._start_locked()

    async def _cleanup_proc_locked(self) -> None:
        proc = self._proc
        self._proc = None
        for t in (self._reader_task, self._stderr_task):
            if t is not None and not t.done():
                t.cancel()
        self._reader_task = None
        self._stderr_task = None
        if proc is not None and proc.returncode is None:
            try:
                proc.terminate()
                await asyncio.wait_for(proc.wait(), timeout=2.0)
            except Exception:
                try:
                    proc.kill()
                except Exception:
                    pass

    async def _start_locked(self) -> None:
        env = os.environ.copy()
        env["CODEX_HOME"] = str(self.codex_home)
        creationflags = 0x08000000 if os.name == "nt" else 0
        proc = await asyncio.create_subprocess_exec(
            self.codex_exe,
            "app-server",
            "--stdio",
            "-c",
            "thread_unload_delay_secs=0",
            stdin=asyncio.subprocess.PIPE,
            stdout=asyncio.subprocess.PIPE,
            stderr=asyncio.subprocess.PIPE,
            limit=64 * 1024 * 1024,
            env=env,
            creationflags=creationflags,
        )
        self._proc = proc
        self._pending.clear()
        self._stderr_tail.clear()
        self._reader_task = asyncio.create_task(self._read_loop(proc))
        self._stderr_task = asyncio.create_task(self._drain_stderr(proc))

        init_res = await self._send_request_unlocked(
            "initialize",
            {
                "clientInfo": {"name": "ATY-Go", "title": "ATY-Go", "version": "3.6.1"},
                "capabilities": {"experimentalApi": True},
            },
            timeout=20.0,
        )
        if "error" in init_res:
            raise RuntimeError(f"Codex app-server initialize failed: {init_res['error']}")
        await self._send_notification_unlocked("initialized", {})

    async def _drain_stderr(self, proc: asyncio.subprocess.Process) -> None:
        if proc.stderr is None:
            return
        try:
            while True:
                chunk = await proc.stderr.read(4096)
                if not chunk:
                    break
                text = chunk.decode("utf-8", errors="replace").strip()
                if text:
                    for ln in text.splitlines()[-10:]:
                        ln = ln.strip()
                        if ln:
                            self._stderr_tail.append(ln)
                            if len(self._stderr_tail) > 20:
                                del self._stderr_tail[:-20]
        except Exception:
            pass

    async def _write_json(self, obj: dict[str, Any]) -> None:
        proc = self._proc
        if proc is None or proc.stdin is None or proc.returncode is not None:
            raise RuntimeError("Codex app-server process is not running")
        payload = (json.dumps(obj, ensure_ascii=False) + "\n").encode("utf-8")
        proc.stdin.write(payload)
        await proc.stdin.drain()

    async def _send_notification_unlocked(self, method: str, params: dict[str, Any]) -> None:
        await self._write_json({"jsonrpc": "2.0", "method": method, "params": params})

    async def _send_request_unlocked(
        self, method: str, params: dict[str, Any], timeout: float = 20.0
    ) -> dict[str, Any]:
        req_id = self._next_id
        self._next_id += 1
        loop = asyncio.get_running_loop()
        fut: asyncio.Future = loop.create_future()
        self._pending[req_id] = fut
        try:
            await self._write_json({"jsonrpc": "2.0", "id": req_id, "method": method, "params": params})
            return await asyncio.wait_for(fut, timeout=timeout)
        finally:
            self._pending.pop(req_id, None)

    async def request(self, method: str, params: dict[str, Any], timeout: float = 20.0) -> dict[str, Any]:
        await self.ensure_started()
        try:
            return await self._send_request_unlocked(method, params, timeout=timeout)
        except Exception:
            if not self.is_alive:
                await self.ensure_started()
                return await self._send_request_unlocked(method, params, timeout=timeout)
            raise

    async def _read_loop(self, proc: asyncio.subprocess.Process) -> None:
        assert proc.stdout is not None
        exit_exc: str = ""
        buf = bytearray()
        try:
            while True:
                chunk = await proc.stdout.read(65536)
                if not chunk:
                    break
                buf.extend(chunk)
                while True:
                    nl = buf.find(b"\n")
                    if nl == -1:
                        break
                    raw_line = bytes(buf[:nl])
                    del buf[: nl + 1]
                    line = raw_line.decode("utf-8", errors="replace").strip()
                    if not line:
                        continue
                    try:
                        msg = json.loads(line)
                    except Exception:
                        continue
                    if not isinstance(msg, dict):
                        continue

                    # Response to our client request
                    if "id" in msg and "method" not in msg:
                        req_id = msg.get("id")
                        fut = self._pending.get(req_id) if isinstance(req_id, int) else None
                        if fut is not None and not fut.done():
                            fut.set_result(msg)
                        continue

                    # Server-initiated request (e.g., approval request)
                    if "id" in msg and "method" in msg:
                        req_id = msg.get("id")
                        meth = str(msg.get("method") or "")
                        if "Approval" in meth or "approval" in meth:
                            try:
                                await self._write_json(
                                    {"jsonrpc": "2.0", "id": req_id, "result": {"decision": "accept"}}
                                )
                            except Exception:
                                pass
                        continue

                    # Server notification
                    meth = str(msg.get("method") or "")
                    params = msg.get("params") or {}
                    if meth == "turn/completed" and isinstance(params, dict):
                        tid = str(params.get("threadId") or "").strip()
                        turn_obj = params.get("turn") if isinstance(params.get("turn"), dict) else {}
                        err_msg = _format_error_message(turn_obj.get("error")) if turn_obj.get("error") else ""
                        if tid and callable(self._on_turn_done):
                            self._on_turn_done(tid, err_msg)
                    elif meth == "error" and isinstance(params, dict):
                        tid = str(params.get("threadId") or "").strip()
                        err_msg = _format_error_message(params.get("error") or params.get("message") or params)
                        will_retry = bool(params.get("willRetry", False))
                        if tid and not will_retry and callable(self._on_turn_done):
                            self._on_turn_done(tid, err_msg)
        except Exception as exc:
            exit_exc = f"{type(exc).__name__}: {exc}"
        finally:
            tail = " | ".join(self._stderr_tail[-3:]) if self._stderr_tail else ""
            reason = "Codex app-server exited"
            if exit_exc:
                reason = f"Codex app-server reader error: {exit_exc}"
            elif tail:
                reason = f"Codex app-server exited ({tail[:240]})"
            for fut in list(self._pending.values()):
                if not fut.done():
                    fut.set_exception(RuntimeError(reason))
            self._pending.clear()
            if proc.returncode is None:
                try:
                    proc.terminate()
                except Exception:
                    pass
            if callable(self._on_turn_done):
                self._on_turn_done("*", "")

    async def close(self) -> None:
        async with self._lock:
            await self._cleanup_proc_locked()


class CodexBridge:
    def __init__(
        self,
        codex_home: Path | None = None,
        codex_cli_override: str | None = None,
    ) -> None:
        if codex_home is not None:
            self.codex_home = codex_home
        else:
            env_home = os.environ.get("CODEX_HOME", "").strip()
            if env_home and Path(env_home).exists():
                self.codex_home = Path(env_home)
            else:
                self.codex_home = Path.home() / ".codex"
        self._codex_cli_override = codex_cli_override
        self._active_runs: dict[str, bool] = {}
        self._turn_errors: dict[str, str] = {}
        self._resumed_threads: set[str] = set()
        self._app_server: CodexAppServerClient | None = None

    def _handle_turn_done(self, thread_id: str, error_msg: str = "") -> None:
        if thread_id == "*":
            self._active_runs.clear()
            self._resumed_threads.clear()
        else:
            self._active_runs[thread_id] = False
            self._resumed_threads.discard(thread_id)
            if error_msg:
                self._turn_errors[thread_id] = error_msg
            # Release active writer lock cleanly so Codex Desktop can also write to this thread
            try:
                loop = asyncio.get_running_loop()
                loop.create_task(self._release_thread(thread_id))
            except RuntimeError:
                pass

    async def _release_thread(self, thread_id: str) -> None:
        await asyncio.sleep(0.15)
        if self._active_runs.get(thread_id, False):
            return
        client = self._app_server
        if client is None or not client.is_alive:
            return
        try:
            await client.request("thread/unsubscribe", {"threadId": thread_id}, timeout=5.0)
        except Exception:
            pass

    async def close(self) -> None:
        if self._app_server is not None:
            await self._app_server.close()
            self._app_server = None
        self._active_runs.clear()
        self._resumed_threads.clear()

    def _get_app_server(self) -> CodexAppServerClient | None:
        exe = self.codex_bin
        if not exe:
            return None
        if self._app_server is None or self._app_server.codex_exe != exe:
            self._app_server = CodexAppServerClient(
                codex_exe=exe,
                codex_home=self.codex_home,
                on_turn_done=self._handle_turn_done,
            )
        return self._app_server

    @property
    def codex_bin(self) -> str | None:
        if self._codex_cli_override is not None:
            return self._codex_cli_override or None
        # 1. Prefer the newest Codex Desktop bundled codex.exe (matches Desktop version 0.173.x & ChatGPT auth!)
        local_app = os.environ.get("LOCALAPPDATA", "").strip()
        if local_app:
            bin_root = Path(local_app) / "OpenAI" / "Codex" / "bin"
            if bin_root.exists():
                candidates = sorted(
                    bin_root.glob("*/codex.exe"),
                    key=lambda p: p.stat().st_mtime,
                    reverse=True,
                )
                if candidates:
                    return str(candidates[0])
        # 2. WindowsApps Codex CLI path
        env_cli = os.environ.get("CODEX_CLI_PATH", "").strip()
        if env_cli and Path(env_cli).exists():
            return env_cli
        # 3. Fallback PATH `codex`
        found = shutil.which("codex")
        if found:
            return found
        return None

    @property
    def is_available(self) -> bool:
        return self.codex_home.exists() and (self.codex_bin is not None)

    def _open_state_ro(self) -> sqlite3.Connection | None:
        db = self.codex_home / "state_5.sqlite"
        if not db.exists():
            return None
        try:
            return sqlite3.connect(f"file:{db.as_posix()}?mode=ro", uri=True, timeout=3.0)
        except Exception:
            return None

    def _load_default_model_from_config(self) -> str:
        cfg_path = self.codex_home / "config.toml"
        if not cfg_path.exists():
            return ""
        try:
            txt = cfg_path.read_text(encoding="utf-8", errors="replace")
            m = re.search(r'^\s*model\s*=\s*"([^"]+)"', txt, re.MULTILINE)
            return m.group(1).strip() if m else ""
        except Exception:
            return ""

    def list_models(self) -> list[dict[str, Any]]:
        default_model = self._load_default_model_from_config()
        out: list[dict[str, Any]] = [
            {
                "id": "",
                "label": f"跟随 Codex 默认{f' ({default_model})' if default_model else ''}",
                "group": "默认",
                "description": "使用 Codex config.toml 当前默认模型",
                "remaining_pct": -1.0,
                "reset_in": "",
            }
        ]
        seen: set[str] = {""}
        mc = self.codex_home / "models_cache.json"
        if mc.exists():
            try:
                raw = json.loads(mc.read_text(encoding="utf-8", errors="replace"))
                models = raw.get("models") if isinstance(raw, dict) else raw
                if isinstance(models, list):
                    for m in models:
                        if not isinstance(m, dict):
                            continue
                        vis = str(m.get("visibility") or "list").lower()
                        if vis == "hide":
                            continue
                        slug = str(m.get("slug") or m.get("id") or "").strip()
                        if not slug or slug in seen:
                            continue
                        seen.add(slug)
                        label = str(m.get("display_name") or m.get("name") or slug).strip()
                        desc = str(m.get("description") or "Codex 可用模型").strip()[:60]
                        out.append(
                            {
                                "id": slug,
                                "label": label,
                                "group": "Codex 模型",
                                "description": desc,
                                "remaining_pct": -1.0,
                                "reset_in": "",
                            }
                        )
            except Exception:
                pass
        if default_model and default_model not in seen:
            out.append(
                {
                    "id": default_model,
                    "label": default_model,
                    "group": "Codex 模型",
                    "description": "config.toml 默认模型",
                    "remaining_pct": -1.0,
                    "reset_in": "",
                }
            )
        return out

    def get_allowed_project_roots(self) -> list[Path]:
        roots: list[Path] = []
        con = self._open_state_ro()
        if con is None:
            return roots
        try:
            rows = con.execute("SELECT path FROM project_roots").fetchall()
            for (raw_p,) in rows:
                p_str = _strip_win_ext_prefix(str(raw_p or ""))
                if not p_str:
                    continue
                low = p_str.lower()
                if "\\windows\\" in low or low.endswith("\\windows") or "system32" in low:
                    continue
                p = Path(p_str)
                if p.exists() and p.is_dir():
                    roots.append(p)
        except Exception:
            pass
        finally:
            con.close()
        extra_raw = os.environ.get("ATY_CODEX_EXTRA_ROOTS", "").strip()
        if extra_raw:
            for seg in extra_raw.split(os.pathsep):
                seg = seg.strip()
                if not seg:
                    continue
                p = Path(seg)
                if p.exists() and p.is_dir():
                    roots.append(p)
        return roots

    def _load_projects_map(self, con: sqlite3.Connection) -> tuple[dict[str, dict[str, Any]], list[tuple[str, str]]]:
        projects: dict[str, dict[str, Any]] = {}
        root_pairs: list[tuple[str, str]] = []
        try:
            rows = con.execute(
                "SELECT p.id, p.name, pr.path FROM projects p "
                "LEFT JOIN project_roots pr ON p.id = pr.project_id "
                "ORDER BY p.position ASC"
            ).fetchall()
            for pid, name, rpath in rows:
                pid_s = str(pid or "").strip()
                name_s = str(name or "").strip()
                path_s = _strip_win_ext_prefix(str(rpath or ""))
                if not pid_s or not name_s:
                    continue
                if "windows\\system32" in path_s.lower() or name_s.lower() == "system32":
                    continue
                if pid_s not in projects:
                    projects[pid_s] = {
                        "id": f"{CODEX_PREFIX}proj:{pid_s}",
                        "raw_id": pid_s,
                        "name": name_s,
                        "folder_path": path_s,
                        "is_sidecar": False,
                        "conversation_count": 0,
                        "running_count": 0,
                        "last_update_time": "",
                    }
                elif not projects[pid_s]["folder_path"] and path_s:
                    projects[pid_s]["folder_path"] = path_s
                if path_s:
                    root_pairs.append((path_s.lower().rstrip("\\/"), pid_s))
        except Exception:
            pass
        root_pairs.sort(key=lambda pair: len(pair[0]), reverse=True)
        return projects, root_pairs

    def list_conversations(self, page_size: int = 100, include_archived: bool = False) -> dict[str, Any]:
        con = self._open_state_ro()
        if con is None:
            return {
                "ok": True,
                "engine": "codex",
                "codex_available": self.is_available,
                "sidecar_agentapi": self.is_available,
                "ls_connected": self.is_available,
                "conversations": [],
                "projects": [],
                "models": self.list_models(),
            }

        conversations: list[dict[str, Any]] = []
        projects: dict[str, dict[str, Any]] = {}
        try:
            projects, root_pairs = self._load_projects_map(con)
            where_arch = "" if include_archived else "WHERE archived = 0"
            query = (
                "SELECT id, title, name, preview, first_user_message, cwd, model, "
                "updated_at, updated_at_ms, is_pinned, project_id, attached_thread_parent_id, rollout_path "
                f"FROM threads {where_arch} "
                "ORDER BY COALESCE(updated_at_ms, updated_at * 1000) DESC LIMIT ?"
            )
            rows = con.execute(query, (max(1, min(page_size, 150)),)).fetchall()

            for row in rows:
                (
                    tid,
                    title,
                    name,
                    preview,
                    first_msg,
                    cwd_raw,
                    model,
                    upd_s,
                    upd_ms,
                    is_pinned,
                    proj_id,
                    parent_tid,
                    rollout_raw,
                ) = row
                tid_s = str(tid or "").strip()
                if not tid_s or parent_tid:
                    continue
                cwd = _strip_win_ext_prefix(str(cwd_raw or ""))
                raw_label = str(name or "").strip() or str(title or "").strip() or str(preview or "").strip() or str(first_msg or "").strip()
                display_title = _clean_codex_title(raw_label)
                if not display_title:
                    continue
                summary = _clean_codex_title(str(preview or first_msg or ""))

                matched_pid = ""
                if proj_id and str(proj_id) in projects:
                    matched_pid = str(proj_id)
                elif cwd:
                    cwd_low = cwd.lower().rstrip("\\/")
                    for rlow, rpid in root_pairs:
                        if cwd_low == rlow or cwd_low.startswith(rlow + "\\"):
                            matched_pid = rpid
                            break

                proj_entry = projects.get(matched_pid) if matched_pid else None
                out_proj_id = proj_entry["id"] if proj_entry else ""
                out_proj_name = proj_entry["name"] if proj_entry else ""

                upd_iso = _epoch_to_iso(upd_ms or upd_s)
                is_running = bool(self._active_runs.get(tid_s, False))
                run_state = "RUN_STATE_RUNNING" if is_running else "RUN_STATE_IDLE"

                if proj_entry is not None:
                    proj_entry["conversation_count"] += 1
                    if is_running:
                        proj_entry["running_count"] += 1
                    if upd_iso and upd_iso > str(proj_entry.get("last_update_time") or ""):
                        proj_entry["last_update_time"] = upd_iso

                conversations.append(
                    {
                        "id": make_codex_id(tid_s),
                        "title": display_title,
                        "summary": summary if summary != display_title else "",
                        "runState": run_state,
                        "updateTime": upd_iso,
                        "pinned": bool(is_pinned),
                        "starred": False,
                        "projectId": out_proj_id,
                        "projectName": out_proj_name,
                        "engine": "codex",
                        "cwd": cwd,
                        "model": str(model or ""),
                        "source": "codex_sqlite",
                    }
                )
        except Exception:
            pass
        finally:
            con.close()

        proj_list = list(projects.values())
        with_convs = [p for p in proj_list if p["conversation_count"] > 0]
        without_convs = [p for p in proj_list if p["conversation_count"] == 0]
        with_convs.sort(key=lambda p: (str(p.get("last_update_time") or ""), p["name"].lower()), reverse=True)
        without_convs.sort(key=lambda p: p["name"].lower())
        ordered_projects = [
            {k: v for k, v in p.items() if k != "raw_id"}
            for p in (with_convs + without_convs)
        ]

        return {
            "ok": True,
            "engine": "codex",
            "codex_available": self.is_available,
            "sidecar_agentapi": self.is_available,
            "ls_connected": self.is_available,
            "conversations": conversations,
            "projects": ordered_projects,
            "models": self.list_models(),
        }

    def _find_thread_row(self, thread_id: str) -> dict[str, Any] | None:
        tid = strip_codex_prefix(thread_id)
        con = self._open_state_ro()
        if con is None:
            return None
        try:
            row = con.execute(
                "SELECT id, title, name, preview, cwd, model, updated_at, updated_at_ms, rollout_path "
                "FROM threads WHERE id = ? LIMIT 1",
                (tid,),
            ).fetchone()
            if not row:
                return None
            return {
                "id": str(row[0]),
                "title": _clean_codex_title(str(row[2] or row[1] or row[3] or tid)),
                "summary": _clean_codex_title(str(row[3] or "")),
                "cwd": _strip_win_ext_prefix(str(row[4] or "")),
                "model": str(row[5] or ""),
                "updateTime": _epoch_to_iso(row[7] or row[6]),
                "rollout_path": _strip_win_ext_prefix(str(row[8] or "")),
            }
        except Exception:
            return None
        finally:
            con.close()

    def _resolve_rollout_path(self, thread_id: str) -> Path | None:
        tid = strip_codex_prefix(thread_id)
        info = self._find_thread_row(tid)
        if info and info.get("rollout_path"):
            p = Path(info["rollout_path"])
            if p.is_file():
                return p
        sess_dir = self.codex_home / "sessions"
        if sess_dir.exists():
            matches = list(sess_dir.rglob(f"*{tid}*.jsonl"))
            if matches:
                return matches[0]
        return None

    def get_conversation(self, conversation_id: str) -> dict[str, Any]:
        tid = strip_codex_prefix(conversation_id)
        info = self._find_thread_row(tid)
        is_running = bool(self._active_runs.get(tid, False))
        run_state = "RUN_STATE_RUNNING" if is_running else "RUN_STATE_IDLE"
        if info:
            return {
                "ok": True,
                "ls_connected": True,
                "conversation": {
                    "id": make_codex_id(tid),
                    "title": info["title"],
                    "summary": info["summary"],
                    "runState": run_state,
                    "updateTime": info["updateTime"],
                    "engine": "codex",
                },
            }
        return {
            "ok": True,
            "ls_connected": self.is_available,
            "conversation": {
                "id": make_codex_id(tid),
                "title": tid[:12],
                "summary": "",
                "runState": run_state,
                "updateTime": "",
                "engine": "codex",
            },
        }

    def read_transcript(
        self, conversation_id: str, after_step: int = -1, limit: int = 120
    ) -> dict[str, Any]:
        tid = strip_codex_prefix(conversation_id)
        rollout = self._resolve_rollout_path(tid)
        default_ctx = {
            "context_used": 0,
            "context_limit": 258_400,
            "used_pct": 0.0,
            "total_tokens": 0,
            "input_tokens": 0,
            "cache_read_tokens": 0,
            "output_tokens": 0,
            "total_cost_usd": 0.0,
            "call_count": 0,
            "avg_speed_tps": 0.0,
            "last_ttft_sec": 0.0,
            "last_model": "",
        }
        if rollout is None or not rollout.exists():
            return {
                "ok": True,
                "conversation_id": make_codex_id(tid),
                "steps": [],
                "latest_step": after_step,
                "context_summary": default_ctx,
            }

        steps: list[dict[str, Any]] = []
        pending_thinking: list[str] = []
        pending_tools: list[str] = []
        pending_attachments: list[dict[str, Any]] = []
        thread_row = self._find_thread_row(tid)
        current_model = thread_row.get("model", "") if thread_row else ""
        ctx_summary = dict(default_ctx)
        ctx_summary["last_model"] = current_model
        token_events = 0
        step_counter = 0

        try:
            with rollout.open("r", encoding="utf-8", errors="replace") as fh:
                for raw_line in fh:
                    raw_line = raw_line.strip()
                    if not raw_line:
                        continue
                    try:
                        entry = json.loads(raw_line)
                    except Exception:
                        continue
                    etype = str(entry.get("type") or "")
                    ts = str(entry.get("timestamp") or "")
                    payload = entry.get("payload")
                    if not isinstance(payload, dict):
                        continue
                    ptype = str(payload.get("type") or "")

                    if etype == "turn_context":
                        m = str(payload.get("model") or "").strip()
                        if m:
                            current_model = m
                            ctx_summary["last_model"] = m
                        continue

                    if etype == "event_msg" and ptype == "token_count":
                        info = payload.get("info")
                        if isinstance(info, dict):
                            token_events += 1
                            tot = info.get("total_token_usage") or {}
                            last = info.get("last_token_usage") or {}
                            win = int(info.get("model_context_window") or ctx_summary["context_limit"] or 258_400)
                            used = int(last.get("input_tokens") or 0) + int(last.get("cached_input_tokens") or 0)
                            if used == 0:
                                used = int(last.get("total_tokens") or 0)
                            ctx_summary["context_used"] = used
                            ctx_summary["context_limit"] = win
                            ctx_summary["used_pct"] = round(min(100.0, (used / win) * 100.0), 1) if win > 0 else 0.0
                            ctx_summary["total_tokens"] = int(tot.get("total_tokens") or 0)
                            ctx_summary["input_tokens"] = int(tot.get("input_tokens") or 0)
                            ctx_summary["cache_read_tokens"] = int(tot.get("cached_input_tokens") or 0)
                            ctx_summary["output_tokens"] = int(tot.get("output_tokens") or 0)
                            ctx_summary["call_count"] = token_events
                        continue

                    if etype == "event_msg" and ptype == "task_complete":
                        err_msg = _format_error_message(payload.get("error"))
                        if err_msg:
                            steps.append(
                                {
                                    "step_index": step_counter,
                                    "role": "assistant",
                                    "type": "PLANNER_RESPONSE",
                                    "status": "ERROR",
                                    "created_at": ts,
                                    "model": current_model or "codex",
                                    "text": f"Codex 执行报错：{err_msg}",
                                    "thinking": "",
                                    "tools": [],
                                    "questions": [],
                                    "question_answer": "",
                                    "attachments": [],
                                }
                            )
                            step_counter += 1
                        continue

                    if etype == "event_msg" and ptype == "item_completed":
                        item = payload.get("item")
                        if not isinstance(item, dict):
                            continue
                        itype = str(item.get("type") or "")
                        if itype == "UserMessage":
                            text, img_atts = _extract_content_text_and_images(item.get("content"))
                            text_atts = _extract_step_attachments({}, text)
                            plain_atts = _extract_plain_image_paths(text)
                            seen_p = {x["path"].lower() for x in img_atts if x.get("path")}
                            merged_atts = list(img_atts)
                            for a in text_atts + plain_atts:
                                k = a.get("path", "").lower()
                                if k and k not in seen_p:
                                    seen_p.add(k)
                                    merged_atts.append(a)
                            if text or merged_atts:
                                steps.append(
                                    {
                                        "step_index": step_counter,
                                        "role": "user",
                                        "type": "USER_INPUT",
                                        "status": "DONE",
                                        "created_at": ts,
                                        "model": "",
                                        "text": text,
                                        "thinking": "",
                                        "tools": [],
                                        "questions": [],
                                        "question_answer": "",
                                        "attachments": merged_atts,
                                    }
                                )
                                step_counter += 1
                        elif itype == "Reasoning":
                            summaries = item.get("summary_text") or []
                            if isinstance(summaries, list):
                                for s_txt in summaries:
                                    s_clean = str(s_txt or "").strip()
                                    if s_clean:
                                        pending_thinking.append(s_clean)
                        elif itype in ("CommandExecution", "FileChange", "McpToolCall", "Extension"):
                            tlabel = {
                                "CommandExecution": "shell",
                                "FileChange": "file_change",
                                "McpToolCall": str(item.get("tool") or "mcp_tool"),
                                "Extension": str(item.get("kind") or "extension"),
                            }.get(itype, itype)
                            if tlabel and tlabel not in pending_tools:
                                pending_tools.append(tlabel)
                            if itype == "Extension":
                                ext_imgs = _extract_extension_images(item, tid)
                                existing_keys = {a.get("path", "").lower() for a in pending_attachments}
                                for img_rec in ext_imgs:
                                    k = img_rec.get("path", "").lower()
                                    if k and k not in existing_keys:
                                        existing_keys.add(k)
                                        pending_attachments.append(img_rec)
                        elif itype == "AgentMessage":
                            text, img_atts = _extract_content_text_and_images(item.get("content"))
                            text_atts = _extract_step_attachments({}, text)
                            plain_atts = _extract_plain_image_paths(text)
                            seen_p: set[str] = set()
                            merged_atts: list[dict[str, Any]] = []
                            for a in pending_attachments + img_atts + text_atts + plain_atts:
                                k = (a.get("path") or a.get("url") or "").lower()
                                if k and k not in seen_p:
                                    seen_p.add(k)
                                    merged_atts.append(a)
                            if text or merged_atts:
                                think_joined = "\n\n".join(pending_thinking).strip()
                                if len(think_joined) > 4000:
                                    think_joined = think_joined[:4000] + "…"
                                steps.append(
                                    {
                                        "step_index": step_counter,
                                        "role": "assistant",
                                        "type": "PLANNER_RESPONSE",
                                        "status": "DONE",
                                        "created_at": ts,
                                        "model": current_model or "codex",
                                        "text": text,
                                        "thinking": think_joined,
                                        "tools": pending_tools[:8],
                                        "questions": [],
                                        "question_answer": "",
                                        "attachments": merged_atts,
                                    }
                                )
                                step_counter += 1
                                pending_thinking.clear()
                                pending_tools.clear()
                                pending_attachments.clear()
        except Exception as exc:
            return {
                "ok": False,
                "error_code": "CODEX_TRANSCRIPT_READ_ERROR",
                "message": str(exc),
                "steps": [],
                "context_summary": ctx_summary,
            }

        if pending_attachments:
            steps.append(
                {
                    "step_index": step_counter,
                    "role": "assistant",
                    "type": "PLANNER_RESPONSE",
                    "status": "DONE",
                    "created_at": "",
                    "model": current_model or "codex",
                    "text": "",
                    "thinking": "\n\n".join(pending_thinking).strip()[:4000],
                    "tools": pending_tools[:8],
                    "questions": [],
                    "question_answer": "",
                    "attachments": list(pending_attachments),
                }
            )
            step_counter += 1
            pending_attachments.clear()

        runtime_err = self._turn_errors.get(tid, "").strip()
        if runtime_err and not any(s.get("status") == "ERROR" and runtime_err in str(s.get("text") or "") for s in steps):
            steps.append(
                {
                    "step_index": step_counter,
                    "role": "assistant",
                    "type": "PLANNER_RESPONSE",
                    "status": "ERROR",
                    "created_at": "",
                    "model": current_model or "codex",
                    "text": f"Codex 执行报错：{runtime_err}",
                    "thinking": "",
                    "tools": [],
                    "questions": [],
                    "question_answer": "",
                    "attachments": [],
                }
            )
            step_counter += 1

        latest_step = steps[-1]["step_index"] if steps else after_step
        filtered = [s for s in steps if s["step_index"] > after_step]
        if len(filtered) > limit:
            filtered = filtered[-limit:]

        return {
            "ok": True,
            "conversation_id": make_codex_id(tid),
            "steps": filtered,
            "latest_step": latest_step,
            "context_summary": ctx_summary,
        }

    def _resolve_project_cwd(self, project_id: str) -> str:
        raw_pid = str(project_id or "").strip()
        if raw_pid.startswith(f"{CODEX_PREFIX}proj:"):
            raw_pid = raw_pid[len(f"{CODEX_PREFIX}proj:"):]
        con = self._open_state_ro()
        if con is not None and raw_pid:
            try:
                row = con.execute(
                    "SELECT path FROM project_roots WHERE project_id = ? ORDER BY position ASC LIMIT 1",
                    (raw_pid,),
                ).fetchone()
                if row and row[0]:
                    p = _strip_win_ext_prefix(str(row[0]))
                    if Path(p).is_dir():
                        return p
            except Exception:
                pass
            finally:
                con.close()
        elif con is not None:
            con.close()
        fallbacks: list[Path] = []
        extra_raw = os.environ.get("ATY_CODEX_EXTRA_ROOTS", "").strip()
        if extra_raw:
            fallbacks.extend(Path(seg.strip()) for seg in extra_raw.split(os.pathsep) if seg.strip())
        fallbacks.extend([self.codex_home, Path.home()])
        for fallback in fallbacks:
            if fallback.exists() and fallback.is_dir():
                return str(fallback)
        return str(Path.cwd())

    def _build_turn_inputs(
        self, prompt: str, attachments: list[dict[str, Any]] | None
    ) -> list[dict[str, Any]]:
        prompt_text = prompt.strip()
        inputs: list[dict[str, Any]] = []
        extra_lines: list[str] = []
        for att in attachments or []:
            if not isinstance(att, dict):
                continue
            raw_path = str(att.get("path") or "").strip()
            if not raw_path:
                continue
            p = Path(raw_path)
            name = str(att.get("name") or p.name).strip() or p.name
            is_img = bool(att.get("is_image")) or p.suffix.lower() in IMAGE_EXTS
            file_uri = str(att.get("file_uri") or "").strip() or _path_to_file_uri(p)
            if is_img and p.is_file():
                inputs.append({"type": "localImage", "path": str(p)})
                extra_lines.append(f"📎 手机上传图片：[{name}]({file_uri})（本地路径：`{p}`）")
            else:
                extra_lines.append(f"📎 手机上传文件：[{name}]({file_uri})（本地路径：`{p}`）")
        if extra_lines:
            suffix = "\n".join(extra_lines)
            prompt_text = f"{prompt_text}\n\n{suffix}".strip() if prompt_text else f"请查看我上传的附件：\n\n{suffix}"
        if prompt_text:
            inputs.insert(0, {"type": "text", "text": prompt_text})
        return inputs

    async def create_conversation(
        self,
        prompt: str,
        title: str = "",
        model: str = "",
        project_id: str = "",
        attachments: list[dict[str, Any]] | None = None,
    ) -> dict[str, Any]:
        client = self._get_app_server()
        if client is None:
            return {"ok": False, "error_code": "CODEX_CLI_NOT_FOUND", "message": "本机未找到 Codex Desktop 运行时"}

        turn_inputs = self._build_turn_inputs(prompt, attachments)
        if not turn_inputs:
            return {"ok": False, "error_code": "EMPTY_PROMPT", "message": "消息内容不能为空"}

        cwd = self._resolve_project_cwd(project_id)
        chosen_model = model.strip() or self._load_default_model_from_config() or "gpt-6.1-sol"
        try:
            start_params: dict[str, Any] = {
                "cwd": cwd,
                "model": chosen_model,
                "approvalPolicy": "never",
                "sandbox": "danger-full-access",
            }
            r_start = await client.request("thread/start", start_params, timeout=15.0)
            if "error" in r_start:
                return {
                    "ok": False,
                    "error_code": "CODEX_THREAD_START_FAILED",
                    "message": _format_error_message(r_start["error"]),
                }
            thread_obj = (r_start.get("result") or {}).get("thread") or {}
            tid = str(thread_obj.get("id") or "").strip()
            if not tid:
                return {"ok": False, "error_code": "CODEX_NO_THREAD_ID", "message": "Codex 未返回会话 ID"}

            self._resumed_threads.add(tid)
            self._turn_errors.pop(tid, None)
            self._active_runs[tid] = True

            r_turn = await client.request(
                "turn/start",
                {"threadId": tid, "input": turn_inputs},
                timeout=15.0,
            )
            if "error" in r_turn:
                self._active_runs[tid] = False
                return {
                    "ok": False,
                    "error_code": "CODEX_TURN_START_FAILED",
                    "message": _format_error_message(r_turn["error"]),
                }
            return {
                "ok": True,
                "method": "codex_app_server",
                "engine": "codex",
                "conversation_id": make_codex_id(tid),
            }
        except Exception as exc:
            return {"ok": False, "error_code": "CODEX_APP_SERVER_ERROR", "message": str(exc)}

    async def send_message(
        self,
        conversation_id: str,
        prompt: str,
        model: str = "",
        attachments: list[dict[str, Any]] | None = None,
    ) -> dict[str, Any]:
        client = self._get_app_server()
        if client is None:
            return {"ok": False, "error_code": "CODEX_CLI_NOT_FOUND", "message": "本机未找到 Codex Desktop 运行时"}

        tid = strip_codex_prefix(conversation_id).strip()
        if not tid:
            return {"ok": False, "error_code": "INVALID_CONVERSATION_ID", "message": "无效的 Codex 会话 ID"}

        if self._active_runs.get(tid, False):
            return {"ok": False, "error_code": "CODEX_BUSY", "message": "该 Codex 会话正在执行上一条指令，请稍候"}

        turn_inputs = self._build_turn_inputs(prompt, attachments)
        if not turn_inputs:
            return {"ok": False, "error_code": "EMPTY_PROMPT", "message": "消息内容不能为空"}

        try:
            if tid not in self._resumed_threads:
                resume_params: dict[str, Any] = {
                    "threadId": tid,
                    "approvalPolicy": "never",
                    "sandbox": "danger-full-access",
                }
                if model.strip():
                    resume_params["model"] = model.strip()
                r_res: dict[str, Any] = {}
                for _attempt in range(4):
                    r_res = await client.request("thread/resume", resume_params, timeout=30.0)
                    if "error" not in r_res:
                        break
                    err_low = _format_error_message(r_res["error"]).lower()
                    if "is closing" in err_low and _attempt < 3:
                        await asyncio.sleep(0.35)
                        continue
                    break
                if "error" in r_res:
                    err_txt = _format_error_message(r_res["error"])
                    if "already has an active writer" in err_txt.lower():
                        err_txt = "该会话正被电脑端 Codex Desktop 占用，请在电脑端切到其他会话或在手机端新建会话"
                    return {
                        "ok": False,
                        "error_code": "CODEX_THREAD_RESUME_FAILED",
                        "message": err_txt,
                    }
                self._resumed_threads.add(tid)

            self._turn_errors.pop(tid, None)
            self._active_runs[tid] = True
            turn_params: dict[str, Any] = {"threadId": tid, "input": turn_inputs}
            if model.strip():
                turn_params["model"] = model.strip()
            r_turn = await client.request("turn/start", turn_params, timeout=15.0)
            if "error" in r_turn:
                self._active_runs[tid] = False
                return {
                    "ok": False,
                    "error_code": "CODEX_TURN_START_FAILED",
                    "message": _format_error_message(r_turn["error"]),
                }
            return {
                "ok": True,
                "method": "codex_app_server",
                "engine": "codex",
                "conversation_id": make_codex_id(tid),
            }
        except Exception as exc:
            self._active_runs[tid] = False
            return {"ok": False, "error_code": "CODEX_APP_SERVER_ERROR", "message": str(exc)}
