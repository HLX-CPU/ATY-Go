"""Official Antigravity desktop bridge using ConversationService, transcript.jsonl, and Sidecar agentapi."""
from __future__ import annotations

import asyncio
import json
import mimetypes
import os
import re
import shutil
import tempfile
from datetime import datetime, timezone
from pathlib import Path
from typing import Any
from urllib.parse import quote, unquote

import httpx

USER_REQUEST_RE = re.compile(r"<USER_REQUEST>\s*(.*?)\s*</USER_REQUEST>", re.DOTALL)
MD_IMAGE_RE = re.compile(r"!\[([^\]]*)\]\(([^)\s]+(?:\s+[^)]*)?)\)")
MD_FILE_LINK_RE = re.compile(r"(?<!!)\[([^\]]+)\]\((file://[^)]+)\)")
IMAGE_EXTS = {".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp", ".heic", ".avif"}

CURATED_MODEL_LABELS: dict[str, tuple[str, str]] = {
    "gemini-4-neon-high": ("Gemini 4 Neon (High)", "深度推理 · 高精度"),
    "gemini-4-neon-medium": ("Gemini 4 Neon (Medium)", "均衡推理 · 默认主力"),
    "gemini-4-hydrogen-tiered-high": ("Gemini 4 Hydrogen (High)", "强推理 · 复杂任务"),
    "gemini-4-hydrogen-medium": ("Gemini 4 Hydrogen (Medium)", "高效均衡"),
    "gemini-4-carbon-high": ("Gemini 4 Carbon (High)", "高质量代码与分析"),
    "gemini-4-carbon-medium": ("Gemini 4 Carbon (Medium)", "轻量快速"),
    "claude-opus-5-5-medium": ("Claude Opus 5.5 (Medium)", "强编程与写作"),
}

TIER_MODELS: list[dict[str, str]] = [
    {"id": "pro", "label": "Pro 档位", "group": "模型档位", "description": "官方高质量档位（自动映射当前最强模型）"},
    {"id": "flash", "label": "Flash 档位", "group": "模型档位", "description": "官方均衡快速档位"},
    {"id": "flash_lite", "label": "Flash Lite 档位", "group": "模型档位", "description": "官方极速轻量档位"},
]


def _normalize_local_file_path(raw: str) -> str:
    s = str(raw or "").strip().strip("<>\"'")
    if not s:
        return ""
    if s.startswith(("http://", "https://")):
        return ""
    # Strip markdown line anchor like #L10-L20
    if "#" in s:
        s = s.split("#", 1)[0]
    s = unquote(s)
    if s.lower().startswith("file:///"):
        s = s[8:]
    elif s.lower().startswith("file://"):
        s = s[7:]
    if len(s) >= 2 and s[1] == ":" and s[0].isalpha():
        s = s[0].upper() + s[1:].replace("/", "\\")
    return s.strip()


def _path_to_file_uri(path: Path) -> str:
    posix = path.resolve().as_posix()
    # Keep drive colon unencoded for clean Antigravity markdown links: file:///C:/Users/...
    parts = posix.split("/")
    encoded = [parts[0] if (len(parts[0]) == 2 and parts[0][1] == ":") else quote(parts[0], safe="")]
    encoded.extend(quote(seg, safe="-_.~() ") for seg in parts[1:])
    return "file:///" + "/".join(encoded).replace(" ", "%20")


def _build_attachment_record(
    *,
    raw_target: str,
    label: str = "",
    mime_hint: str = "",
) -> dict[str, Any] | None:
    target = str(raw_target or "").strip().strip("<>\"'")
    if not target:
        return None
    if target.startswith(("http://", "https://")):
        ext = Path(target.split("?", 1)[0]).suffix.lower()
        is_img = (mime_hint.lower().startswith("image/")) or (ext in IMAGE_EXTS)
        if not is_img:
            return None
        name = label.strip() or Path(unquote(target.split("?", 1)[0])).name or "image"
        return {
            "name": name,
            "path": "",
            "url": target,
            "mime_type": mime_hint or mimetypes.guess_type(name)[0] or "image/png",
            "is_image": True,
            "size_bytes": 0,
            "exists": True,
        }

    local_str = _normalize_local_file_path(target)
    if not local_str:
        return None
    try:
        p = Path(local_str)
        exists = p.is_file()
        size_bytes = p.stat().st_size if exists else 0
    except Exception:
        return None
    if not exists:
        return None

    ext = p.suffix.lower()
    guessed = mime_hint or mimetypes.guess_type(p.name)[0] or "application/octet-stream"
    is_img = guessed.lower().startswith("image/") or ext in IMAGE_EXTS
    display_name = label.strip() if label.strip() and "/" not in label and "\\" not in label else p.name
    if "." not in display_name and p.name:
        display_name = p.name
    return {
        "name": display_name,
        "path": str(p),
        "url": "",
        "mime_type": guessed,
        "is_image": is_img,
        "size_bytes": int(size_bytes),
        "exists": True,
    }


def _extract_step_attachments(item: dict[str, Any], text: str) -> list[dict[str, Any]]:
    out: list[dict[str, Any]] = []
    seen: set[str] = set()

    def _add(rec: dict[str, Any] | None) -> None:
        if not rec:
            return
        key = (rec["path"].lower() if rec["path"] else rec["url"]).strip()
        if key and key not in seen:
            seen.add(key)
            out.append(rec)

    media_list = item.get("media")
    if isinstance(media_list, list):
        for m in media_list:
            if not isinstance(m, dict):
                continue
            uri = str(m.get("uri") or m.get("path") or "").strip()
            mime = str(m.get("mime_type") or m.get("mimeType") or "").strip()
            if uri:
                _add(_build_attachment_record(raw_target=uri, mime_hint=mime))

    if text:
        for alt, target in MD_IMAGE_RE.findall(text):
            _add(_build_attachment_record(raw_target=target, label=alt))
        for label, target in MD_FILE_LINK_RE.findall(text):
            _add(_build_attachment_record(raw_target=target, label=label))

    return out[:24]


def _format_attachments_for_prompt(attachments: list[dict[str, Any]] | None) -> str:
    if not attachments:
        return ""
    lines: list[str] = []
    for att in attachments:
        if not isinstance(att, dict):
            continue
        raw_path = str(att.get("path") or "").strip()
        if not raw_path:
            continue
        p = Path(raw_path)
        name = str(att.get("name") or p.name).strip() or p.name
        is_img = bool(att.get("is_image")) or p.suffix.lower() in IMAGE_EXTS
        file_uri = str(att.get("file_uri") or "").strip() or _path_to_file_uri(p)
        if is_img:
            lines.append(f"![{name}]({file_uri})")
            lines.append(f"📎 手机上传图片：[{name}]({file_uri})（本机路径：`{p}`，请使用 read_file 查看）")
        else:
            lines.append(f"📎 手机上传文件：[{name}]({file_uri})（本机路径：`{p}`）")
    return "\n".join(lines)


def _format_model_display(model_id: str) -> tuple[str, str]:
    mid = model_id.strip()
    if mid in CURATED_MODEL_LABELS:
        return CURATED_MODEL_LABELS[mid]
    low = mid.lower()
    if low == "pro":
        return "Pro 档位", "官方高质量档位"
    if low == "flash":
        return "Flash 档位", "官方均衡快速档位"
    if low == "flash_lite":
        return "Flash Lite 档位", "官方极速轻量档位"
    pretty = " ".join(part.capitalize() for part in mid.replace("_", "-").split("-") if part)
    return pretty or mid, "桌面已使用模型"


def _clean_user_text(raw: str) -> str:
    m = USER_REQUEST_RE.search(raw)
    if m:
        return m.group(1).strip()
    cleaned = raw.strip()
    if cleaned.startswith("<CONTEXT_SUMMARY>") or cleaned.startswith("<SYSTEM_MESSAGE>"):
        return ""
    return cleaned


def _extract_ask_questions(tool_calls: Any) -> list[dict[str, Any]]:
    if not isinstance(tool_calls, list):
        return []
    out: list[dict[str, Any]] = []
    for tc in tool_calls:
        if not isinstance(tc, dict) or str(tc.get("name", "")) != "ask_question":
            continue
        args = tc.get("args") or {}
        raw_q = args.get("questions") if isinstance(args, dict) else None
        parsed_q: Any = None
        if isinstance(raw_q, str):
            try:
                parsed_q = json.loads(raw_q)
            except Exception:
                parsed_q = None
        elif isinstance(raw_q, list):
            parsed_q = raw_q
        if isinstance(parsed_q, list):
            for q in parsed_q:
                if not isinstance(q, dict):
                    continue
                q_text = str(q.get("question", "")).strip()
                opts = [str(o).strip() for o in (q.get("options") or []) if str(o).strip()]
                if q_text:
                    out.append(
                        {
                            "question": q_text,
                            "options": opts,
                            "is_multi_select": bool(q.get("is_multi_select", False)),
                        }
                    )
    return out


def _extract_question_answer(raw_line: str) -> str:
    try:
        item = json.loads(raw_line)
    except Exception:
        return ""
    if str(item.get("type", "")) != "GENERIC" or str(item.get("status", "")) != "DONE":
        return ""
    content = str(item.get("content", ""))
    answers = re.findall(r"^A\d+:\s*(.+)$", content, re.MULTILINE)
    return "\n".join(a.strip() for a in answers if a.strip())


def _parse_transcript_line(
    line: str,
    line_num: int,
    full_path: Path | None,
    *,
    allow_live_tool_hint: bool = False,
) -> dict[str, Any] | None:
    line = line.strip()
    if not line:
        return None
    try:
        item = json.loads(line)
    except json.JSONDecodeError:
        return None

    step_type = str(item.get("type", ""))
    # Only surface real human <-> assistant chat turns (drop 300+ raw GENERIC tool stdout / SYSTEM_MESSAGE / CHECKPOINT logs)
    if step_type not in ("USER_INPUT", "PLANNER_RESPONSE", "NOTIFY_USER"):
        return None

    # Resolve truncated content from transcript_full.jsonl for user/assistant steps when available
    if item.get("truncated_fields") and full_path and full_path.exists():
        try:
            with full_path.open("r", encoding="utf-8", errors="replace") as fh:
                for idx, fline in enumerate(fh):
                    if idx == line_num:
                        full_item = json.loads(fline)
                        item = full_item
                        break
        except Exception:
            pass

    step_index = item.get("step_index", line_num)
    status = str(item.get("status", ""))
    created_at = str(item.get("created_at", ""))
    model = str(item.get("model", ""))
    tools: list[str] = []
    questions: list[dict[str, Any]] = []

    if step_type == "USER_INPUT":
        role = "user"
        text = _clean_user_text(str(item.get("content", "")))
        thinking = ""
        attachments = _extract_step_attachments(item, text)
        if not text and not attachments:
            return None
    else:
        role = "assistant"
        text = str(item.get("response", "") or item.get("content", "") or "").strip()
        thinking = str(item.get("thinking", "") or "").strip()
        if len(thinking) > 4000:
            thinking = thinking[:4000] + "…"
        tool_calls = item.get("tool_calls") or []
        questions = _extract_ask_questions(tool_calls)
        if isinstance(tool_calls, list):
            seen: set[str] = set()
            for tc in tool_calls:
                if isinstance(tc, dict):
                    name = str(tc.get("name", "")).strip()
                    if name and name != "ask_question" and name not in seen:
                        seen.add(name)
                        tools.append(name)
        attachments = _extract_step_attachments(item, text)
        if not text and not questions and not attachments:
            if allow_live_tool_hint and tools:
                text = f"正在调用工具：{', '.join(tools[:4])}"
            elif allow_live_tool_hint and thinking:
                text = ""
            else:
                return None

    return {
        "step_index": int(step_index) if isinstance(step_index, int) else line_num,
        "role": role,
        "type": step_type,
        "status": status,
        "created_at": created_at,
        "model": model,
        "text": text,
        "thinking": thinking,
        "tools": tools[:8],
        "questions": questions,
        "question_answer": "",
        "attachments": attachments,
    }


class AntigravityBridge:
    def __init__(
        self,
        agy_data_dir: Path,
        ls_address: str | None = None,
        csrf_token: str | None = None,
        project_id: str | None = None,
        agentapi_bin_override: str | None = None,
    ) -> None:
        self.agy_data_dir = agy_data_dir
        self.ls_address = (
            os.environ.get("ANTIGRAVITY_LS_ADDRESS", "").strip()
            if ls_address is None
            else ls_address.strip()
        )
        self.csrf_token = (
            os.environ.get("ANTIGRAVITY_CSRF_TOKEN", "").strip()
            if csrf_token is None
            else csrf_token.strip()
        )
        self.project_id = (
            os.environ.get("ANTIGRAVITY_PROJECT_ID", "").strip()
            if project_id is None
            else project_id.strip()
        )
        self._agentapi_bin_override = agentapi_bin_override

    @property
    def agentapi_bin(self) -> str | None:
        if self._agentapi_bin_override is not None:
            return self._agentapi_bin_override or None
        found = shutil.which("agentapi")
        if found:
            return found
        candidate = self.agy_data_dir / "bin" / "agentapi.bat"
        if candidate.exists():
            return str(candidate)
        return None

    def _resolve_agentapi_cmd(self) -> list[str] | None:
        """Resolve agentapi executable directly (bypassing .bat cmd.exe quoting/newline issues on Windows)."""
        bin_path = self.agentapi_bin
        if not bin_path:
            return None
        p = Path(bin_path)
        if p.suffix.lower() in (".bat", ".cmd") and p.exists():
            try:
                content = p.read_text(encoding="utf-8", errors="replace")
                m = re.search(r'"([^"]+language_server\.exe)"\s+agentapi', content, re.IGNORECASE)
                if m and Path(m.group(1)).exists():
                    return [m.group(1), "agentapi"]
            except Exception:
                pass
        return [bin_path]

    @property
    def has_sidecar_agentapi(self) -> bool:
        return self.agentapi_bin is not None

    @property
    def has_ls_connection(self) -> bool:
        return bool(self.ls_address and self.csrf_token)

    def _ls_headers(self) -> dict[str, str]:
        return {
            "Content-Type": "application/json",
            "Connect-Protocol-Version": "1",
            "x-antigravity-csrf-token": self.csrf_token,
        }

    async def _call_conversation_service(
        self, method: str, body: dict[str, Any], timeout: float = 8.0
    ) -> tuple[dict[str, Any] | None, str | None]:
        if not self.has_ls_connection:
            return None, "LS_ENV_MISSING"
        url = f"http://{self.ls_address}/product.v1.ConversationService/{method}"
        try:
            async with httpx.AsyncClient(timeout=timeout, trust_env=False) as client:
                resp = await client.post(url, headers=self._ls_headers(), json=body)
                if resp.status_code != 200:
                    return None, f"HTTP_{resp.status_code}: {resp.text[:200]}"
                return resp.json(), None
        except Exception as exc:
            return None, str(exc)

    def _projects_dir(self) -> Path:
        return self.agy_data_dir.parent / "config" / "projects"

    @staticmethod
    def _decode_folder_uri(uri: str) -> str:
        raw = unquote(str(uri or "").strip())
        if raw.lower().startswith("file:///"):
            raw = raw[8:]
        elif raw.lower().startswith("file://"):
            raw = raw[7:]
        if len(raw) >= 2 and raw[1] == ":" and raw[0].isalpha():
            raw = raw[0].upper() + raw[1:].replace("/", "\\")
        return raw

    def _load_local_projects(self) -> dict[str, dict[str, Any]]:
        pdir = self._projects_dir()
        if not pdir.exists():
            return {}
        projects: dict[str, dict[str, Any]] = {}
        for fpath in pdir.glob("*.json"):
            try:
                data = json.loads(fpath.read_text(encoding="utf-8", errors="replace"))
                if not isinstance(data, dict):
                    continue
                pid = str(data.get("id") or fpath.stem).strip()
                name = str(data.get("name") or pid).strip()
                if not pid or not name:
                    continue
                resources = (data.get("projectResources") or {}).get("resources") or []
                folder_path = ""
                if isinstance(resources, list):
                    for r in resources:
                        if isinstance(r, dict) and r.get("folderUri"):
                            folder_path = self._decode_folder_uri(str(r["folderUri"]))
                            break
                is_sidecar = isinstance(data.get("sidecar"), dict) and bool(data["sidecar"])
                projects[pid] = {
                    "id": pid,
                    "name": name,
                    "folder_path": folder_path,
                    "is_sidecar": is_sidecar,
                    "conversation_count": 0,
                    "running_count": 0,
                    "last_update_time": "",
                }
            except Exception:
                continue
        return projects

    def _assemble_projects(
        self,
        local_projects: dict[str, dict[str, Any]],
        conversations: list[dict[str, Any]],
    ) -> list[dict[str, Any]]:
        projects: dict[str, dict[str, Any]] = {
            pid: dict(info) for pid, info in local_projects.items()
        }
        for conv in conversations:
            pid = str(conv.get("projectId") or "").strip()
            if not pid or pid == "outside-of-project":
                continue
            if pid not in projects:
                projects[pid] = {
                    "id": pid,
                    "name": str(conv.get("projectName") or pid[:8]),
                    "folder_path": "",
                    "is_sidecar": False,
                    "conversation_count": 0,
                    "running_count": 0,
                    "last_update_time": "",
                }
            entry = projects[pid]
            entry["conversation_count"] += 1
            if "RUNNING" in str(conv.get("runState") or "").upper():
                entry["running_count"] += 1
            ut = str(conv.get("updateTime") or "")
            if ut and ut > str(entry.get("last_update_time") or ""):
                entry["last_update_time"] = ut

        visible: list[dict[str, Any]] = []
        for pid, entry in projects.items():
            # Hide empty internal CLI/sidecar projects to match desktop Antigravity sidebar
            if entry["conversation_count"] == 0 and (
                entry["is_sidecar"] or pid == "default-cli-project"
            ):
                continue
            visible.append(entry)

        with_convs = [p for p in visible if p["conversation_count"] > 0]
        without_convs = [p for p in visible if p["conversation_count"] == 0]
        with_convs.sort(
            key=lambda p: (str(p.get("last_update_time") or ""), p["name"].lower()),
            reverse=True,
        )
        without_convs.sort(key=lambda p: p["name"].lower())
        return with_convs + without_convs

    def _scan_local_conversations(self, limit: int = 30) -> list[dict[str, Any]]:
        brain_dir = self.agy_data_dir / "brain"
        if not brain_dir.exists():
            return []

        items: list[tuple[float, dict[str, Any]]] = []
        for entry in brain_dir.iterdir():
            if not entry.is_dir():
                continue
            tpath = entry / ".system_generated" / "logs" / "transcript.jsonl"
            if not tpath.exists():
                continue
            try:
                mtime = tpath.stat().st_mtime
                summary = entry.name
                with tpath.open("r", encoding="utf-8", errors="replace") as fh:
                    for line in fh:
                        parsed = _parse_transcript_line(line, 0, None)
                        if parsed and parsed["role"] == "user" and parsed["text"]:
                            summary = parsed["text"].replace("\n", " ")[:120]
                            break
                items.append(
                    (
                        mtime,
                        {
                            "id": entry.name,
                            "title": "",
                            "summary": summary,
                            "runState": "RUN_STATE_IDLE",
                            "updateTime": datetime.fromtimestamp(mtime, tz=timezone.utc).isoformat(),
                            "pinned": False,
                            "starred": False,
                            "projectId": "",
                            "projectName": "",
                            "source": "local_disk",
                        },
                    )
                )
            except Exception:
                continue

        items.sort(key=lambda pair: pair[0], reverse=True)
        return [item for _, item in items[:limit]]

    async def list_conversations(
        self, page_size: int = 100, include_archived: bool = False
    ) -> dict[str, Any]:
        local_projects = self._load_local_projects()
        req_page_size = max(1, min(page_size, 100))
        data, err = await self._call_conversation_service(
            "ListConversations",
            {"pageSize": req_page_size, "includeArchived": include_archived},
        )
        if data is not None:
            raw_convs = list(data.get("conversations", []))
            next_token = str(data.get("nextPageToken") or "").strip()
            if next_token and len(raw_convs) < 150 and req_page_size >= 50:
                page2, _ = await self._call_conversation_service(
                    "ListConversations",
                    {
                        "pageSize": min(100, 150 - len(raw_convs)),
                        "pageToken": next_token,
                        "includeArchived": include_archived,
                    },
                )
                if page2 is not None:
                    raw_convs.extend(page2.get("conversations", []))

            normalized = []
            for conv in raw_convs:
                ann = conv.get("annotations") or {}
                state = conv.get("state") or {}
                meta = conv.get("metadata") or {}
                raw_pid = str(meta.get("projectId") or "").strip()
                norm_pid = "" if raw_pid in ("", "outside-of-project") else raw_pid
                proj_info = local_projects.get(norm_pid) if norm_pid else None
                proj_name = str(proj_info["name"]) if proj_info else ""
                raw_title = str(ann.get("title", "") or "").strip()
                raw_summary = str(state.get("summary", "") or "").replace("\n", " ").strip()
                if raw_title and raw_summary and raw_summary[:18] not in raw_title and raw_title[:18] not in raw_summary:
                    display_title = f"{raw_title} · {raw_summary[:30]}"
                else:
                    display_title = raw_title or raw_summary[:60] or conv.get("id", "")[:8]
                normalized.append(
                    {
                        "id": conv.get("id", ""),
                        "title": display_title,
                        "summary": raw_summary,
                        "runState": state.get("runState", "RUN_STATE_IDLE"),
                        "updateTime": state.get("updateTime", meta.get("createTime", "")),
                        "pinned": bool(ann.get("pinned", False)),
                        "starred": bool(ann.get("starred", False)),
                        "projectId": norm_pid,
                        "projectName": proj_name,
                        "tags": ann.get("tags") or meta.get("tags") or [],
                        "source": "conversation_service",
                    }
                )
            normalized.sort(
                key=lambda item: (1 if item.get("pinned") else 0, str(item.get("updateTime", ""))),
                reverse=True,
            )
            projects = self._assemble_projects(local_projects, normalized)
            return {
                "ok": True,
                "ls_connected": True,
                "sidecar_agentapi": self.has_sidecar_agentapi,
                "conversations": normalized,
                "projects": projects,
                "models": self.list_models(),
            }

        # Graceful local transcript fallback when LS env isn't attached
        local_list = self._scan_local_conversations(limit=page_size)
        projects = self._assemble_projects(local_projects, local_list)
        return {
            "ok": True,
            "ls_connected": False,
            "ls_error": err,
            "sidecar_agentapi": self.has_sidecar_agentapi,
            "conversations": local_list,
            "projects": projects,
            "models": self.list_models(),
        }

    def list_models(self) -> list[dict[str, str]]:
        """Discover available desktop model IDs from recent transcripts + curated presets + official tiers."""
        discovered_counts: dict[str, int] = {}
        brain_dir = self.agy_data_dir / "brain"
        if brain_dir.exists():
            try:
                transcripts = sorted(
                    brain_dir.glob("*/.system_generated/logs/transcript.jsonl"),
                    key=lambda p: p.stat().st_mtime,
                    reverse=True,
                )[:40]
                for tpath in transcripts:
                    try:
                        with tpath.open("r", encoding="utf-8", errors="replace") as fh:
                            for line in fh:
                                if '"model"' not in line:
                                    continue
                                obj = json.loads(line)
                                mid = str(obj.get("model") or "").strip()
                                if mid and not mid.lower().startswith("model_placeholder"):
                                    discovered_counts[mid] = discovered_counts.get(mid, 0) + 1
                    except Exception:
                        continue
            except Exception:
                pass

        result: list[dict[str, str]] = [
            {
                "id": "",
                "label": "跟随桌面默认",
                "group": "默认",
                "description": "使用电脑端当前会话或全局默认模型",
            }
        ]
        seen_ids: set[str] = {""}

        # First: models actually seen on this machine (most used first)
        for mid, _cnt in sorted(discovered_counts.items(), key=lambda kv: (-kv[1], kv[0])):
            if mid in seen_ids:
                continue
            seen_ids.add(mid)
            label, desc = _format_model_display(mid)
            result.append(
                {
                    "id": mid,
                    "label": label,
                    "group": "桌面模型",
                    "description": desc,
                }
            )

        # Second: curated Antigravity models not yet seen in recent 40 transcripts
        for mid, (label, desc) in CURATED_MODEL_LABELS.items():
            if mid in seen_ids:
                continue
            seen_ids.add(mid)
            result.append(
                {
                    "id": mid,
                    "label": label,
                    "group": "桌面模型",
                    "description": desc,
                }
            )

        # Third: official fallback tiers
        for tier in TIER_MODELS:
            if tier["id"] not in seen_ids:
                seen_ids.add(tier["id"])
                result.append(dict(tier))

        return result

    def is_allowed_desktop_file(self, raw_path: str, extra_roots: list[Path] | None = None) -> Path | None:
        """Validate that a requested desktop file is safe to serve to an authenticated paired phone."""
        norm = _normalize_local_file_path(raw_path)
        if not norm:
            return None
        try:
            target = Path(norm).resolve()
        except Exception:
            return None
        if not target.is_file():
            return None

        # Always deny sensitive OS / credential paths
        lower_parts = [part.lower() for part in target.parts]
        denied_tokens = {
            "windows",
            "system32",
            ".ssh",
            ".gnupg",
            ".aws",
            "credentials",
            "login data",
            "web data",
        }
        if any(tok in lower_parts for tok in denied_tokens):
            return None
        target_low = str(target).lower()
        if "google\\chrome\\user data" in target_low or "microsoft\\edge\\user data" in target_low:
            return None

        allowed_roots: list[Path] = [
            self.agy_data_dir / "brain",
            self.agy_data_dir / "scratch",
        ]
        if extra_roots:
            allowed_roots.extend(extra_roots)
        for pinfo in self._load_local_projects().values():
            fp = str(pinfo.get("folder_path") or "").strip()
            if fp:
                try:
                    allowed_roots.append(Path(fp))
                except Exception:
                    pass

        for root in allowed_roots:
            try:
                resolved_root = root.resolve()
                if target == resolved_root or resolved_root in target.parents:
                    return target
            except Exception:
                continue

        # Allow Codex Desktop pasted clipboard images in user Temp directory (strict prefix + image ext)
        try:
            temp_dir = Path(tempfile.gettempdir()).resolve()
            if (
                target.parent == temp_dir
                and target.name.lower().startswith("codex-clipboard-")
                and target.suffix.lower() in IMAGE_EXTS
            ):
                return target
        except Exception:
            pass

        # Also allow any file explicitly linked in a recent conversation transcript
        brain_dir = self.agy_data_dir / "brain"
        if brain_dir.exists():
            needle_name = target.name.lower()
            try:
                transcripts = sorted(
                    brain_dir.glob("*/.system_generated/logs/transcript.jsonl"),
                    key=lambda p: p.stat().st_mtime,
                    reverse=True,
                )[:30]
                for tpath in transcripts:
                    try:
                        txt = tpath.read_text(encoding="utf-8", errors="replace")
                        if needle_name not in txt.lower():
                            continue
                        for _, link_target in MD_FILE_LINK_RE.findall(txt):
                            if Path(_normalize_local_file_path(link_target)).resolve() == target:
                                return target
                        for _, img_target in MD_IMAGE_RE.findall(txt):
                            cand = _normalize_local_file_path(img_target)
                            if cand and Path(cand).resolve() == target:
                                return target
                    except Exception:
                        continue
            except Exception:
                pass

        return None

    def is_allowed_desktop_dir(self, raw_path: str, extra_roots: list[Path] | None = None) -> Path | None:
        """Validate that a requested directory is inside an allowed workspace/ATY-Go root."""
        norm = _normalize_local_file_path(raw_path)
        if not norm:
            return None
        try:
            target = Path(norm).resolve()
        except Exception:
            return None
        if not target.is_dir():
            return None

        allowed_roots: list[Path] = [
            self.agy_data_dir / "brain",
            self.agy_data_dir / "scratch",
        ]
        if extra_roots:
            allowed_roots.extend(extra_roots)
        for pinfo in self._load_local_projects().values():
            fp = str(pinfo.get("folder_path") or "").strip()
            if fp:
                try:
                    allowed_roots.append(Path(fp))
                except Exception:
                    pass

        for root in allowed_roots:
            try:
                resolved_root = root.resolve()
                if target == resolved_root or resolved_root in target.parents:
                    return target
            except Exception:
                continue

        # Allow Codex Desktop pasted clipboard images in user Temp directory (strict prefix + image ext)
        try:
            temp_dir = Path(tempfile.gettempdir()).resolve()
            if (
                target.parent == temp_dir
                and target.name.lower().startswith("codex-clipboard-")
                and target.suffix.lower() in IMAGE_EXTS
            ):
                return target
        except Exception:
            pass
        return None

    async def list_projects(self, include_archived: bool = False) -> dict[str, Any]:
        res = await self.list_conversations(page_size=100, include_archived=include_archived)
        return {
            "ok": True,
            "ls_connected": res.get("ls_connected", False),
            "projects": res.get("projects", []),
        }

    async def get_conversation(self, conversation_id: str) -> dict[str, Any]:
        data, err = await self._call_conversation_service(
            "GetConversation", {"conversationId": conversation_id}
        )
        if data is not None:
            conv = data.get("conversation", data)
            ann = conv.get("annotations") or {}
            state = conv.get("state") or {}
            return {
                "ok": True,
                "ls_connected": True,
                "conversation": {
                    "id": conv.get("id", conversation_id),
                    "title": ann.get("title", ""),
                    "summary": state.get("summary", ""),
                    "runState": state.get("runState", "RUN_STATE_IDLE"),
                    "updateTime": state.get("updateTime", ""),
                },
            }

        return {
            "ok": True,
            "ls_connected": False,
            "ls_error": err,
            "conversation": {
                "id": conversation_id,
                "title": "",
                "summary": conversation_id,
                "runState": "RUN_STATE_UNKNOWN",
                "updateTime": "",
            },
        }

    def read_transcript(
        self, conversation_id: str, after_step: int = -1, limit: int = 120
    ) -> dict[str, Any]:
        # Guard against path traversal
        safe_id = Path(conversation_id).name
        if safe_id != conversation_id or not safe_id:
            return {"ok": False, "error_code": "INVALID_CONVERSATION_ID", "steps": []}

        log_dir = self.agy_data_dir / "brain" / safe_id / ".system_generated" / "logs"
        compact_path = log_dir / "transcript.jsonl"
        full_path = log_dir / "transcript_full.jsonl"

        if not compact_path.exists():
            return {"ok": True, "conversation_id": safe_id, "steps": [], "latest_step": after_step}

        steps: list[dict[str, Any]] = []
        latest_step = after_step
        try:
            with compact_path.open("r", encoding="utf-8", errors="replace") as fh:
                raw_lines = fh.readlines()
            for line_num, line in enumerate(raw_lines):
                parsed = _parse_transcript_line(line, line_num, full_path)
                if not parsed:
                    continue
                if parsed.get("questions") and line_num + 1 < len(raw_lines):
                    ans = _extract_question_answer(raw_lines[line_num + 1])
                    if ans:
                        parsed["question_answer"] = ans
                sidx = parsed["step_index"]
                if sidx > latest_step:
                    latest_step = sidx
                if sidx > after_step:
                    steps.append(parsed)
        except Exception as exc:
            return {
                "ok": False,
                "error_code": "TRANSCRIPT_READ_ERROR",
                "message": str(exc),
                "steps": [],
            }

        if steps:
            deduped: dict[int, dict[str, Any]] = {}
            for st in steps:
                deduped[int(st["step_index"])] = st
            steps = [deduped[k] for k in sorted(deduped.keys())]

        if len(steps) > limit:
            steps = steps[-limit:]

        return {
            "ok": True,
            "conversation_id": safe_id,
            "steps": steps,
            "latest_step": latest_step,
        }

    async def create_conversation(
        self,
        prompt: str,
        title: str = "",
        model: str = "flash",
        tags: list[str] | None = None,
        project_id: str | None = None,
        attachments: list[dict[str, Any]] | None = None,
    ) -> dict[str, Any]:
        prompt = prompt.strip()
        att_block = _format_attachments_for_prompt(attachments)
        combined_prompt = "\n\n".join(part for part in (prompt, att_block) if part).strip()
        if not combined_prompt:
            return {"ok": False, "error_code": "EMPTY_PROMPT", "message": "消息内容不能为空"}

        # 1. Prefer official ConversationService/CreateConversation when connected
        if self.has_ls_connection:
            payload: dict[str, Any] = {
                "model": model or "flash",
                "tags": tags or ["aty-go"],
                "prompt": [{"text": combined_prompt}],
            }
            if title.strip():
                payload["title"] = title.strip()
            if project_id is not None:
                pid = project_id.strip()
                if pid and pid != "outside-of-project":
                    payload["projectId"] = pid
            elif self.project_id:
                payload["projectId"] = self.project_id
            data, err = await self._call_conversation_service("CreateConversation", payload, timeout=15.0)
            if data is not None:
                conv = data.get("conversation", data)
                return {
                    "ok": True,
                    "method": "conversation_service",
                    "conversation_id": conv.get("id", ""),
                    "conversation": conv,
                }
            # Fall through to agentapi if LS returned an error
            ls_err = err
        else:
            ls_err = "LS_ENV_MISSING"

        # 2. Official Sidecar agentapi new-conversation fallback
        cmd_prefix = self._resolve_agentapi_cmd()
        if cmd_prefix:
            cmd = [*cmd_prefix, "new-conversation"]
            if model.strip():
                cmd.append(f"--model={model.strip()}")
            if title.strip():
                cmd.append(f"--title={title.strip()}")
            cmd.append(combined_prompt)
            proc = await asyncio.create_subprocess_exec(
                *cmd,
                stdout=asyncio.subprocess.PIPE,
                stderr=asyncio.subprocess.PIPE,
            )
            stdout, stderr = await asyncio.wait_for(proc.communicate(), timeout=20.0)
            if proc.returncode == 0:
                return {
                    "ok": True,
                    "method": "agentapi",
                    "conversation_id": stdout.decode("utf-8", errors="replace").strip(),
                }
            return {
                "ok": False,
                "error_code": "AGENTAPI_FAILED",
                "message": stderr.decode("utf-8", errors="replace").strip() or f"exit={proc.returncode}",
            }

        return {
            "ok": False,
            "error_code": "ANTIGRAVITY_NOT_ATTACHED",
            "message": f"桌面 Hub 尚未挂载到 Antigravity Sidecar（{ls_err}），请在 Antigravity 插件页启用 aty-go/hub Sidecar。",
        }

    async def send_message(
        self,
        conversation_id: str,
        prompt: str,
        model: str = "",
        attachments: list[dict[str, Any]] | None = None,
    ) -> dict[str, Any]:
        prompt = prompt.strip()
        att_block = _format_attachments_for_prompt(attachments)
        combined_prompt = "\n\n".join(part for part in (prompt, att_block) if part).strip()
        if not combined_prompt:
            return {"ok": False, "error_code": "EMPTY_PROMPT", "message": "消息内容不能为空"}

        safe_id = Path(conversation_id).name
        if safe_id != conversation_id or not safe_id:
            return {"ok": False, "error_code": "INVALID_CONVERSATION_ID", "message": "无效的会话 ID"}

        cmd_prefix = self._resolve_agentapi_cmd()
        if not cmd_prefix:
            return {
                "ok": False,
                "error_code": "SIDECAR_REQUIRED",
                "message": "向已有桌面会话续发消息需要在 Antigravity 设置中启用 aty-go/hub Sidecar（已启用时会自动提供官方 agentapi）；当前仍可查看会话和新建对话。",
            }

        try:
            # Always pass --as-user so the message is recorded as USER_INPUT and visible on BOTH PC and phone.
            cmd = [*cmd_prefix, "send-message", "--as-user"]
            if model.strip():
                cmd.append(f"--model={model.strip()}")
            cmd.extend([safe_id, combined_prompt])
            proc = await asyncio.create_subprocess_exec(
                *cmd,
                stdout=asyncio.subprocess.PIPE,
                stderr=asyncio.subprocess.PIPE,
            )
            stdout, stderr = await asyncio.wait_for(proc.communicate(), timeout=20.0)
            if proc.returncode == 0:
                return {
                    "ok": True,
                    "method": "agentapi",
                    "conversation_id": safe_id,
                    "output": stdout.decode("utf-8", errors="replace").strip(),
                }
            return {
                "ok": False,
                "error_code": "AGENTAPI_SEND_FAILED",
                "message": stderr.decode("utf-8", errors="replace").strip() or f"exit={proc.returncode}",
            }
        except asyncio.TimeoutError:
            return {"ok": False, "error_code": "AGENTAPI_TIMEOUT", "message": "发送消息超时"}
        except Exception as exc:
            return {"ok": False, "error_code": "AGENTAPI_ERROR", "message": str(exc)}
