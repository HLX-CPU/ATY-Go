"""Automated tests for ATY-Go Hub, Auth, WebSocket RPC, AntigravityBridge, and stdio MCP server."""
from __future__ import annotations

import asyncio
import base64
import json
import os
import sys
import threading
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

ROOT = Path(__file__).resolve().parent.parent
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from hub.antigravity_bridge import AntigravityBridge
from hub.config import HubSettings
from hub.main import create_app


@pytest.fixture()
def isolated_app(tmp_path: Path):
    agy_data = tmp_path / "agy_data"
    conv_id = "conv-demo-001"
    log_dir = agy_data / "brain" / conv_id / ".system_generated" / "logs"
    log_dir.mkdir(parents=True, exist_ok=True)

    compact_lines = [
        json.dumps(
            {
                "step_index": 0,
                "source": "USER_EXPLICIT",
                "type": "USER_INPUT",
                "status": "DONE",
                "created_at": "2026-12-03T12:00:00Z",
                "content": "<USER_REQUEST>\n帮我打开手机设置\n</USER_REQUEST>",
            },
            ensure_ascii=False,
        ),
        json.dumps(
            {
                "step_index": 1,
                "source": "MODEL",
                "type": "PLANNER_RESPONSE",
                "status": "DONE",
                "created_at": "2026-12-03T12:00:02Z",
                "model": "gemini-4",
                "thinking": "Checking phone screen first",
                "response": "截断占位",
                "truncated_fields": ["response"],
            },
            ensure_ascii=False,
        ),
    ]
    full_lines = [
        compact_lines[0],
        json.dumps(
            {
                "step_index": 1,
                "source": "MODEL",
                "type": "PLANNER_RESPONSE",
                "status": "DONE",
                "created_at": "2026-12-03T12:00:02Z",
                "model": "gemini-4",
                "thinking": "Checking phone screen first",
                "response": "已经帮你打开了手机设置页面。",
            },
            ensure_ascii=False,
        ),
    ]
    (log_dir / "transcript.jsonl").write_text("\n".join(compact_lines) + "\n", encoding="utf-8")
    (log_dir / "transcript_full.jsonl").write_text("\n".join(full_lines) + "\n", encoding="utf-8")

    cfg = HubSettings.load(project_root=tmp_path / "aty_root", port=18799, host="127.0.0.1")
    cfg.agy_data_dir = agy_data
    cfg.ls_address = ""
    cfg.csrf_token = ""
    bridge = AntigravityBridge(
        agy_data_dir=agy_data,
        ls_address="",
        csrf_token="",
        agentapi_bin_override="",
    )
    app = create_app(settings=cfg, bridge=bridge)
    return app, cfg, conv_id


def test_pairing_auth_and_rate_limit(isolated_app):
    app, cfg, _ = isolated_app
    admin_headers = {"X-ATY-Local-Token": cfg.local_ipc_token}

    with TestClient(app) as client:
        # Unauthorized internal call rejected
        r0 = client.get("/internal/status")
        assert r0.status_code == 401

        # Create pairing QR
        r1 = client.post("/internal/pair/create", headers=admin_headers, json={"ttl_sec": 300})
        assert r1.status_code == 200
        d1 = r1.json()
        assert d1["ok"] is True
        assert Path(d1["qr_path"]).exists()
        assert Path(d1["qr_path"]).stat().st_size > 100
        pair_code = d1["payload"]["pair_code"]
        pair_token = d1["payload"]["pair_token"]

        # Exchange pairing succeeds once
        r2 = client.post(
            "/api/v1/pair/exchange",
            json={
                "pair_code": pair_code,
                "pair_token": pair_token,
                "device_name": "Pixel Test",
                "model": "Pixel 9",
                "android_version": "15",
            },
        )
        assert r2.status_code == 200
        d2 = r2.json()
        assert d2["ok"] is True
        device_token = d2["device_token"]
        device_id = d2["device_id"]

        # Reusing the same pair code fails
        r3 = client.post(
            "/api/v1/pair/exchange",
            json={"pair_code": pair_code, "pair_token": pair_token, "device_name": "Replay"},
        )
        assert r3.status_code == 400
        assert r3.json()["detail"] == "PAIR_CODE_ALREADY_USED"

        # Rate limit triggers after 5 failed attempts
        for _ in range(4):
            client.post("/api/v1/pair/exchange", json={"pair_code": "000000", "pair_token": "wrongtoken123"})
        r_rl = client.post("/api/v1/pair/exchange", json={"pair_code": "000000", "pair_token": "wrongtoken123"})
        assert r_rl.status_code == 429

        # Authenticated desktop conversation list works (disk fallback)
        r4 = client.get(
            "/api/v1/desktop/conversations",
            headers={"Authorization": f"Bearer {device_token}"},
        )
        assert r4.status_code == 200
        convs = r4.json()["conversations"]
        assert len(convs) == 1
        assert "帮我打开手机设置" in convs[0]["summary"]

        # Revoke device invalidates token immediately
        r5 = client.post(f"/internal/devices/{device_id}/revoke", headers=admin_headers)
        assert r5.status_code == 200
        assert r5.json()["ok"] is True

        r6 = client.get(
            "/api/v1/desktop/conversations",
            headers={"Authorization": f"Bearer {device_token}"},
        )
        assert r6.status_code == 401


def test_transcript_full_resolution_and_sidecar_honesty(isolated_app):
    app, cfg, conv_id = isolated_app
    admin_headers = {"X-ATY-Local-Token": cfg.local_ipc_token}

    with TestClient(app) as client:
        pair = client.post("/internal/pair/create", headers=admin_headers, json={}).json()["payload"]
        ex = client.post(
            "/api/v1/pair/exchange",
            json={"pair_code": pair["pair_code"], "pair_token": pair["pair_token"], "device_name": "Test"},
        ).json()
        dev_headers = {"Authorization": f"Bearer {ex['device_token']}"}

        # Transcript should resolve truncated_fields from transcript_full.jsonl
        tr = client.get(f"/api/v1/desktop/conversations/{conv_id}/transcript", headers=dev_headers).json()
        assert tr["ok"] is True
        assert len(tr["steps"]) == 2
        assert tr["steps"][0]["role"] == "user"
        assert tr["steps"][0]["text"] == "帮我打开手机设置"
        assert tr["steps"][1]["role"] == "assistant"
        assert tr["steps"][1]["text"] == "已经帮你打开了手机设置页面。"

        # Without Sidecar agentapi, send_message must honestly report SIDECAR_REQUIRED
        msg_resp = client.post(
            f"/api/v1/desktop/conversations/{conv_id}/messages",
            headers=dev_headers,
            json={"prompt": "继续检查电量"},
        ).json()
        assert msg_resp["ok"] is False
        assert msg_resp["error_code"] == "SIDECAR_REQUIRED"


def test_websocket_bidirectional_phone_rpc_and_remote_url(isolated_app):
    app, cfg, conv_id = isolated_app
    admin_headers = {"X-ATY-Local-Token": cfg.local_ipc_token}

    with TestClient(app) as client:
        # Remote URL config validation
        bad = client.post("/internal/config/remote-url", headers=admin_headers, json={"remote_url": "ftp://bad"})
        assert bad.status_code == 400
        good = client.post(
            "/internal/config/remote-url",
            headers=admin_headers,
            json={"remote_url": "https://demo.trycloudflare.com/"},
        )
        assert good.status_code == 200
        assert good.json()["remote_url"] == "https://demo.trycloudflare.com"

        # Pair a phone
        pair = client.post("/internal/pair/create", headers=admin_headers, json={}).json()["payload"]
        assert pair["remote_url"] == "https://demo.trycloudflare.com"
        ex = client.post(
            "/api/v1/pair/exchange",
            json={"pair_code": pair["pair_code"], "pair_token": pair["pair_token"], "device_name": "Phone1"},
        ).json()
        token = ex["device_token"]

        with client.websocket_connect("/ws/v1/device", headers={"Authorization": f"Bearer {token}"}) as ws:
            welcome = ws.receive_json()
            assert welcome["type"] == "hub.welcome"
            assert welcome["remote_url"] == "https://demo.trycloudflare.com"

            ws.send_json({"type": "device.hello", "state": {"battery": 88, "accessibility_enabled": True}})
            ws.send_json({"type": "desktop.subscribe", "conversation_id": conv_id, "after_step": -1})
            delta = ws.receive_json()
            assert delta["type"] == "desktop.transcript_delta"
            assert len(delta["steps"]) == 2

            # Dispatch phone RPC from a worker thread while WS handles it
            rpc_holder: dict = {}

            def call_rpc():
                r = client.post(
                    "/internal/phone/rpc",
                    headers=admin_headers,
                    json={"action": "screen_tree", "params": {"max_nodes": 50}, "timeout_sec": 5},
                )
                rpc_holder["resp"] = r.json()

            t = threading.Thread(target=call_rpc)
            t.start()

            req = ws.receive_json()
            assert req["type"] == "phone.rpc"
            assert req["action"] == "screen_tree"
            ws.send_json(
                {
                    "type": "phone.rpc_result",
                    "request_id": req["request_id"],
                    "ok": True,
                    "data": {"package": "com.android.settings", "nodes": [{"node_id": "n1", "text": "WLAN"}]},
                }
            )
            t.join(timeout=5)
            assert rpc_holder["resp"]["ok"] is True
            assert rpc_holder["resp"]["data"]["package"] == "com.android.settings"


@pytest.mark.asyncio
async def test_mcp_stdio_lists_all_tools():
    from mcp import ClientSession, StdioServerParameters
    from mcp.client.stdio import stdio_client

    venv_py = ROOT / ".venv" / "Scripts" / "python.exe"
    server_script = ROOT / "mcp_server" / "server.py"
    params = StdioServerParameters(
        command=str(venv_py),
        args=["-u", "-X", "utf8", str(server_script)],
        env={**os.environ, "ATY_GO_ROOT": str(ROOT)},
    )
    async with stdio_client(params) as (read, write):
        async with ClientSession(read, write) as session:
            await session.initialize()
            tools_res = await session.list_tools()
            names = {t.name for t in tools_res.tools}
            expected = {
                "aty_hub_status",
                "aty_pairing_qr",
                "aty_hub_set_remote_url",
                "aty_hub_revoke_device",
                "aty_phone_status",
                "aty_phone_screen_tree",
                "aty_phone_screenshot",
                "aty_phone_ocr_screen",
                "aty_phone_tap",
                "aty_phone_swipe",
                "aty_phone_input_text",
                "aty_phone_key_action",
                "aty_phone_apps",
                "aty_phone_app_rules",
                "aty_phone_virtual_display",
                "aty_phone_notifications",
                "aty_phone_clipboard",
                "aty_phone_shizuku_exec",
            }
            assert expected.issubset(names), f"Missing MCP tools: {expected - names}"


@pytest.mark.asyncio
async def test_send_message_uses_as_user_and_preserves_thinking(tmp_path, monkeypatch):
    from hub.antigravity_bridge import AntigravityBridge, _parse_transcript_line

    # Verify thinking + tools are preserved in parsed assistant steps
    raw_line = json.dumps(
        {
            "step_index": 3,
            "type": "PLANNER_RESPONSE",
            "status": "DONE",
            "created_at": "2026-12-04T07:18:10Z",
            "model": "gemini-4-hydrogen-tiered-high",
            "thinking": "用户反馈用着顺手，礼貌回复即可。",
            "content": "哈哈，用着顺手就好！",
            "tool_calls": [{"name": "read_file"}, {"name": "read_file"}, {"name": "run_command"}],
        },
        ensure_ascii=False,
    )
    parsed = _parse_transcript_line(raw_line, 3, None)
    assert parsed is not None
    assert parsed["thinking"] == "用户反馈用着顺手，礼貌回复即可。"
    assert parsed["tools"] == ["read_file", "run_command"]

    # Verify send_message passes --as-user without stray "--"
    captured_cmds: list[tuple] = []

    class FakeProc:
        returncode = 0

        async def communicate(self):
            return b"ok", b""

    async def fake_exec(*args, **kwargs):
        captured_cmds.append(args)
        return FakeProc()

    monkeypatch.setattr("asyncio.create_subprocess_exec", fake_exec)
    bridge = AntigravityBridge(
        agy_data_dir=tmp_path,
        ls_address="",
        csrf_token="",
        agentapi_bin_override="C:/fake/agentapi.exe",
    )
    res = await bridge.send_message("conv-123", "第二条测试消息", model="pro")
    assert res["ok"] is True
    assert captured_cmds == [
        ("C:/fake/agentapi.exe", "send-message", "--as-user", "--model=pro", "conv-123", "第二条测试消息")
    ]

    # Verify ask_question step without text is NOT dropped and links its answer from next GENERIC step
    cid = "conv-ask-q"
    log_dir = tmp_path / "brain" / cid / ".system_generated" / "logs"
    log_dir.mkdir(parents=True)
    q_payload = json.dumps(
        [{"question": "选哪一个方案？", "options": ["(Recommended) 方案A", "方案B"], "is_multi_select": False}],
        ensure_ascii=False,
    )
    (log_dir / "transcript.jsonl").write_text(
        "\n".join(
            [
                json.dumps(
                    {
                        "step_index": 10,
                        "type": "PLANNER_RESPONSE",
                        "status": "DONE",
                        "model": "gemini-4-neon-medium",
                        "tool_calls": [{"name": "ask_question", "args": {"questions": q_payload}}],
                    },
                    ensure_ascii=False,
                ),
                json.dumps(
                    {
                        "step_index": 11,
                        "type": "GENERIC",
                        "status": "DONE",
                        "content": "Created At: 2026-12-04\nA1: 方案B",
                    },
                    ensure_ascii=False,
                ),
            ]
        )
        + "\n",
        encoding="utf-8",
    )
    tr = bridge.read_transcript(cid)
    assert tr["ok"] is True
    assert len(tr["steps"]) == 1
    assert tr["steps"][0]["questions"][0]["question"] == "选哪一个方案？"
    assert tr["steps"][0]["question_answer"] == "方案B"


@pytest.mark.asyncio
async def test_projects_discovery_and_grouping(tmp_path, monkeypatch):
    agy_data = tmp_path / "antigravity"
    agy_data.mkdir(parents=True)
    proj_dir = tmp_path / "config" / "projects"
    proj_dir.mkdir(parents=True)
    (proj_dir / "proj-a.json").write_text(
        json.dumps(
            {
                "id": "proj-a",
                "name": "中文工作区-1536",
                "projectResources": {
                    "resources": [
                        {"folderUri": "file:///e%3A/%E4%B8%AD%E6%96%87%E5%B7%A5%E4%BD%9C%E5%8C%BA-1536"}
                    ]
                },
            },
            ensure_ascii=False,
        ),
        encoding="utf-8",
    )
    (proj_dir / "proj-sidecar.json").write_text(
        json.dumps(
            {
                "id": "proj-sidecar",
                "name": "aty-go/hub",
                "projectResources": {},
                "sidecar": {"sidecarId": "aty-go/hub"},
            },
            ensure_ascii=False,
        ),
        encoding="utf-8",
    )
    (proj_dir / "proj-empty-sidecar.json").write_text(
        json.dumps(
            {
                "id": "proj-empty-sidecar",
                "name": "swarm/swarm_board",
                "projectResources": {},
                "sidecar": {"sidecarId": "swarm/swarm_board"},
            },
            ensure_ascii=False,
        ),
        encoding="utf-8",
    )

    bridge = AntigravityBridge(
        agy_data_dir=agy_data,
        ls_address="127.0.0.1:1",
        csrf_token="tok",
        project_id="proj-sidecar",
    )

    captured_create: list[dict] = []

    async def fake_call(method: str, body: dict, timeout: float = 8.0):
        if method == "ListConversations":
            return (
                {
                    "conversations": [
                        {
                            "id": "c1",
                            "metadata": {"projectId": "proj-sidecar"},
                            "annotations": {"title": "测试"},
                            "state": {"summary": "测试", "runState": "RUN_STATE_IDLE", "updateTime": "2026-12-04T10:00:00Z"},
                        },
                        {
                            "id": "c2",
                            "metadata": {"projectId": "outside-of-project"},
                            "annotations": {"title": "独立会话"},
                            "state": {"summary": "独立会话", "runState": "RUN_STATE_IDLE", "updateTime": "2026-12-04T11:00:00Z"},
                        },
                    ]
                },
                None,
            )
        if method == "CreateConversation":
            captured_create.append(body)
            return ({"conversation": {"id": "c-new"}}, None)
        return None, "UNEXPECTED"

    monkeypatch.setattr(bridge, "_call_conversation_service", fake_call)
    res = await bridge.list_conversations()
    assert res["ok"] is True
    convs = {c["id"]: c for c in res["conversations"]}
    assert convs["c1"]["projectId"] == "proj-sidecar"
    assert convs["c1"]["projectName"] == "aty-go/hub"
    assert convs["c2"]["projectId"] == ""
    assert convs["c2"]["projectName"] == ""

    projects = res["projects"]
    names = [p["name"] for p in projects]
    assert "aty-go/hub" in names
    assert "中文工作区-1536" in names
    assert "swarm/swarm_board" not in names  # empty internal sidecar hidden
    assert projects[0]["name"] == "aty-go/hub"  # active project sorted first
    proj_a = next(p for p in projects if p["id"] == "proj-a")
    assert proj_a["folder_path"] == r"E:\中文工作区-1536"

    # Creating inside explicit project vs independent conversation
    await bridge.create_conversation(prompt="整理发票", project_id="proj-a")
    await bridge.create_conversation(prompt="随便聊聊", project_id="")
    assert captured_create[0]["projectId"] == "proj-a"
    assert "projectId" not in captured_create[1]


def test_models_upload_download_and_attachments(isolated_app):
    from PIL import Image
    import io

    app, cfg, conv_id = isolated_app
    admin_headers = {"X-ATY-Local-Token": cfg.local_ipc_token}

    with TestClient(app) as client:
        pair = client.post("/internal/pair/create", headers=admin_headers, json={}).json()["payload"]
        ex = client.post(
            "/api/v1/pair/exchange",
            json={"pair_code": pair["pair_code"], "pair_token": pair["pair_token"], "device_name": "Phone"},
        ).json()
        dev_headers = {"Authorization": f"Bearer {ex['device_token']}"}

        # 1. Models endpoint returns default + desktop models + tiers
        rm = client.get("/api/v1/desktop/models", headers=dev_headers)
        assert rm.status_code == 200
        models = rm.json()["models"]
        model_ids = [m["id"] for m in models]
        assert "" in model_ids
        assert "gemini-4-neon-high" in model_ids
        assert "pro" in model_ids

        # 2. Upload an image from phone -> saved to both .user_uploaded and runtime/uploads
        buf = io.BytesIO()
        Image.new("RGB", (600, 400), color=(40, 120, 220)).save(buf, format="PNG")
        png_bytes = buf.getvalue()

        ru = client.post(
            "/api/v1/desktop/files/upload",
            headers=dev_headers,
            data={"conversation_id": conv_id},
            files={"file": ("测试截图.png", png_bytes, "image/png")},
        )
        assert ru.status_code == 200
        up = ru.json()
        assert up["ok"] is True
        assert up["is_image"] is True
        assert Path(up["path"]).exists()
        assert Path(up["mirror_path"]).exists()
        assert ".user_uploaded" in up["path"]

        # 3. Preview image with max_width and full download
        r_prev = client.get(
            "/api/v1/desktop/files",
            headers=dev_headers,
            params={"path": up["path"], "max_width": 200},
        )
        assert r_prev.status_code == 200
        assert r_prev.headers["content-type"].startswith("image/")
        with Image.open(io.BytesIO(r_prev.content)) as resized:
            assert resized.width <= 200

        r_dl = client.get(
            "/api/v1/desktop/files",
            headers=dev_headers,
            params={"path": up["path"], "download": "true"},
        )
        assert r_dl.status_code == 200
        assert r_dl.content == png_bytes

        # 4. Transcript preserves image-only user turn and file links on assistant turn
        doc_path = cfg.runtime_dir / "uploads" / "demo_report.txt"
        doc_path.parent.mkdir(parents=True, exist_ok=True)
        doc_path.write_text("hello report", encoding="utf-8")
        log_file = cfg.agy_data_dir / "brain" / conv_id / ".system_generated" / "logs" / "transcript.jsonl"
        extra_lines = [
            json.dumps(
                {
                    "step_index": 2,
                    "type": "USER_INPUT",
                    "status": "DONE",
                    "content": "<USER_REQUEST>\n\n</USER_REQUEST>",
                    "media": [{"mime_type": "image/png", "uri": up["path"]}],
                },
                ensure_ascii=False,
            ),
            json.dumps(
                {
                    "step_index": 3,
                    "type": "PLANNER_RESPONSE",
                    "status": "DONE",
                    "model": "gemini-4-neon-high",
                    "content": f"已生成报告：[demo_report.txt](file:///{doc_path.as_posix()})",
                },
                ensure_ascii=False,
            ),
        ]
        log_file.write_text(log_file.read_text(encoding="utf-8") + "\n".join(extra_lines) + "\n", encoding="utf-8")
        tr = client.get(f"/api/v1/desktop/conversations/{conv_id}/transcript", headers=dev_headers).json()
        step2 = next(s for s in tr["steps"] if s["step_index"] == 2)
        step3 = next(s for s in tr["steps"] if s["step_index"] == 3)
        assert len(step2["attachments"]) == 1
        assert step2["attachments"][0]["is_image"] is True
        assert len(step3["attachments"]) == 1
        assert step3["attachments"][0]["name"] == "demo_report.txt"
        assert step3["attachments"][0]["is_image"] is False

        # 5. Unauthorized system path blocked
        r_deny = client.get(
            "/api/v1/desktop/files",
            headers=dev_headers,
            params={"path": r"C:\Windows\win.ini"},
        )
        assert r_deny.status_code == 404

        # 6. Telemetry dashboard + transcript per-step metrics from pricing_ledger_v1.json
        from datetime import datetime
        today_str = datetime.now().date().isoformat()
        (cfg.agy_data_dir / "pricing_ledger_v1.json").write_text(
            json.dumps(
                {
                    "version": "1.0.0",
                    "calls": {
                        "c1": {
                            "cascadeId": conv_id,
                            "stepIndex": 1,
                            "modelLabel": "Gemini 4 Neon (High)",
                            "inputTokens": 4000,
                            "cacheReadTokens": 120000,
                            "outputTokens": 1200,
                            "totalTokens": 125200,
                            "ttftSec": 1.8,
                            "streamingSec": 6.0,
                            "durationSec": 7.8,
                            "costUSD": 0.042,
                            "date": today_str,
                            "timestamp": 1796390000000,
                            "created_at": f"{today_str}T12:00:00Z",
                        }
                    },
                },
                ensure_ascii=False,
            ),
            encoding="utf-8",
        )
        rt = client.get("/api/v1/desktop/telemetry", headers=dev_headers)
        assert rt.status_code == 200
        td = rt.json()
        assert td["ok"] is True
        assert td["windows"]["today"]["total_tokens"] == 125200
        assert td["model_breakdown"][0]["model_label"] == "Gemini 4 Neon (High)"
        assert len(td["heatmap"]) == 35

        tr2 = client.get(f"/api/v1/desktop/conversations/{conv_id}/transcript", headers=dev_headers).json()
        assert tr2["context_summary"]["context_used"] == 124000
        assert tr2["context_summary"]["call_count"] == 1
        step1 = next(s for s in tr2["steps"] if s["step_index"] == 1)
        assert step1["metrics"]["output_tokens"] == 1200
        assert step1["metrics"]["tokens_per_sec"] == 200.0


@pytest.mark.asyncio
async def test_codex_bridge_sessions_transcript_and_resume(tmp_path, monkeypatch):
    import sqlite3
    from hub.codex_bridge import CodexBridge, make_codex_id

    codex_home = tmp_path / "codex_home"
    proj_dir = tmp_path / "demo_project"
    proj_dir.mkdir(parents=True)
    sess_dir = codex_home / "sessions" / "2026" / "12" / "05"
    sess_dir.mkdir(parents=True)

    tid = "01a24000-1111-7222-8333-444455556666"
    rollout = sess_dir / f"rollout-2026-12-05T01-00-00-{tid}.jsonl"
    rollout.write_text(
        "\n".join(
            [
                json.dumps({"type": "turn_context", "payload": {"model": "gpt-6.1-sol"}}),
                json.dumps(
                    {
                        "type": "event_msg",
                        "timestamp": "2026-12-05T01:00:01Z",
                        "payload": {
                            "type": "item_completed",
                            "item": {"type": "UserMessage", "content": [{"type": "text", "text": "帮我检查一下代码"}]},
                        },
                    },
                    ensure_ascii=False,
                ),
                json.dumps(
                    {
                        "type": "event_msg",
                        "timestamp": "2026-12-05T01:00:02Z",
                        "payload": {"type": "item_completed", "item": {"type": "CommandExecution", "command": ["pytest"]}},
                    },
                    ensure_ascii=False,
                ),
                json.dumps(
                    {
                        "type": "event_msg",
                        "timestamp": "2026-12-05T01:00:03Z",
                        "payload": {
                            "type": "item_completed",
                            "item": {"type": "AgentMessage", "content": [{"type": "Text", "text": "已经全部检查完毕，没有报错。"}]},
                        },
                    },
                    ensure_ascii=False,
                ),
                json.dumps(
                    {
                        "type": "event_msg",
                        "payload": {
                            "type": "token_count",
                            "info": {
                                "total_token_usage": {"input_tokens": 5000, "cached_input_tokens": 12000, "output_tokens": 300, "total_tokens": 17300},
                                "last_token_usage": {"input_tokens": 5000, "cached_input_tokens": 12000, "output_tokens": 300, "total_tokens": 17300},
                                "model_context_window": 258400,
                            },
                        },
                    }
                ),
            ]
        )
        + "\n",
        encoding="utf-8",
    )

    con = sqlite3.connect(codex_home / "state_5.sqlite")
    con.execute("CREATE TABLE projects (id TEXT, name TEXT, metadata TEXT, position INTEGER)")
    con.execute("CREATE TABLE project_roots (project_id TEXT, position INTEGER, path TEXT)")
    con.execute(
        "CREATE TABLE threads (id TEXT, title TEXT, name TEXT, preview TEXT, first_user_message TEXT, "
        "cwd TEXT, model TEXT, updated_at INTEGER, updated_at_ms INTEGER, is_pinned INTEGER, "
        "project_id TEXT, attached_thread_parent_id TEXT, rollout_path TEXT, archived INTEGER)"
    )
    con.execute("INSERT INTO projects VALUES ('p1', 'DemoProj', '{}', 0)")
    con.execute("INSERT INTO project_roots VALUES ('p1', 0, ?)", (str(proj_dir),))
    con.execute(
        "INSERT INTO threads VALUES (?, '检查代码', '', '帮我检查一下代码', '帮我检查一下代码', ?, 'gpt-6.1-sol', 1796393000, 1796393000000, 0, 'p1', NULL, ?, 0)",
        (tid, str(proj_dir), str(rollout)),
    )
    con.commit()
    con.close()

    (codex_home / "models_cache.json").write_text(
        json.dumps({"models": [{"slug": "gpt-6.2-sol", "display_name": "GPT-6.2-Sol", "visibility": "list"}]}),
        encoding="utf-8",
    )

    cb = CodexBridge(codex_home=codex_home, codex_cli_override="C:/fake/codex.exe")
    listed = cb.list_conversations()
    assert listed["ok"] is True
    assert len(listed["conversations"]) == 1
    assert listed["conversations"][0]["id"] == make_codex_id(tid)
    assert listed["conversations"][0]["projectName"] == "DemoProj"
    assert listed["projects"][0]["name"] == "DemoProj"
    assert any(m["id"] == "gpt-6.2-sol" for m in listed["models"])

    tr = cb.read_transcript(make_codex_id(tid))
    assert tr["ok"] is True
    assert len(tr["steps"]) == 2
    assert tr["steps"][0]["role"] == "user"
    assert tr["steps"][1]["role"] == "assistant"
    assert tr["steps"][1]["tools"] == ["shell"]
    assert tr["context_summary"]["context_used"] == 17000

    # task_complete error surfacing + image_gen.generation Extension savedPath
    gen_img = codex_home / "generated_images" / tid / "gen_demo.png"
    gen_img.parent.mkdir(parents=True, exist_ok=True)
    gen_img.write_bytes(b"\x89PNG\r\n\x1a\n" + b"\x00" * 32)
    with rollout.open("a", encoding="utf-8") as fh:
        fh.write(
            json.dumps(
                {
                    "type": "event_msg",
                    "timestamp": "2026-12-05T01:00:04Z",
                    "payload": {
                        "type": "item_completed",
                        "item": {
                            "type": "Extension",
                            "kind": "image_gen.generation",
                            "id": "exec-gen-1",
                            "status": "completed",
                            "savedPath": str(gen_img),
                        },
                    },
                }
            )
            + "\n"
            + json.dumps(
                {
                    "type": "event_msg",
                    "timestamp": "2026-12-05T01:00:04.5Z",
                    "payload": {
                        "type": "item_completed",
                        "item": {"type": "AgentMessage", "content": [{"type": "Text", "text": "《雨后的老街》"}]},
                    },
                },
                ensure_ascii=False,
            )
            + "\n"
            + json.dumps(
                {
                    "type": "event_msg",
                    "timestamp": "2026-12-05T01:00:05Z",
                    "payload": {"type": "task_complete", "error": {"message": "rate_limit_exceeded"}},
                }
            )
            + "\n"
        )
    tr_err = cb.read_transcript(make_codex_id(tid))
    assert len(tr_err["steps"]) == 4
    assert len(tr_err["steps"][2]["attachments"]) == 1
    assert tr_err["steps"][2]["attachments"][0]["is_image"] is True
    assert Path(tr_err["steps"][2]["attachments"][0]["path"]).name == "gen_demo.png"
    assert tr_err["steps"][3]["status"] == "ERROR"
    assert "rate_limit_exceeded" in tr_err["steps"][3]["text"]

    # app-server create_conversation + send_message flow
    rpc_calls: list[tuple[str, dict]] = []

    class _FakeAppServer:
        codex_exe = "C:/fake/codex.exe"

        async def request(self, method: str, params: dict, timeout: float = 20.0):
            rpc_calls.append((method, params))
            if method == "thread/start":
                return {"result": {"thread": {"id": "01a24000-aaaa-bbbb-cccc-ddddeeeeffff"}}}
            if method == "thread/resume":
                return {"result": {"thread": {"id": params["threadId"]}}}
            if method == "turn/start":
                return {"result": {"turn": {"id": "t1"}}}
            return {"error": {"message": f"unexpected {method}"}}

        async def close(self):
            pass

    cb._app_server = _FakeAppServer()  # type: ignore[assignment]
    res_new = await cb.create_conversation(prompt="你好 Codex", model="gpt-6.1-sol", project_id="codex:proj:p1")
    assert res_new["ok"] is True
    assert res_new["method"] == "codex_app_server"
    assert res_new["conversation_id"] == "codex:01a24000-aaaa-bbbb-cccc-ddddeeeeffff"
    assert rpc_calls[0][0] == "thread/start"
    assert rpc_calls[0][1]["cwd"] == str(proj_dir)
    assert rpc_calls[1][0] == "turn/start"

    # Finish turn and test resuming an existing thread
    cb._handle_turn_done("01a24000-aaaa-bbbb-cccc-ddddeeeeffff")
    res_resume = await cb.send_message(make_codex_id(tid), prompt="继续检查")
    assert res_resume["ok"] is True
    assert rpc_calls[2][0] == "thread/resume"
    assert rpc_calls[2][1]["threadId"] == tid
    assert rpc_calls[3][0] == "turn/start"
    await cb.close()





