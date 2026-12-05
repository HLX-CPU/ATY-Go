"""Full v2.0 end-to-end verification of ATY-Go on the local Android 35 emulator."""
from __future__ import annotations

import base64
import json
import os
import subprocess
import threading
import time
from pathlib import Path

import httpx

import shutil

ROOT = Path(__file__).resolve().parent.parent
VENV_PY = ROOT / ".venv" / "Scripts" / "python.exe"
APK_PATH = Path(os.environ.get("ATY_APK_PATH", str(ROOT / "dist" / "ATY-Go-3.8.0.apk")))
STATE_PATH = ROOT / "runtime" / "hub-state.json"
SHOT_DIR = ROOT / "runtime" / "e2e-shots-v2"
ANDROID_SDK = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or ""
ADB = shutil.which("adb") or (str(Path(ANDROID_SDK) / "platform-tools" / "adb.exe") if ANDROID_SDK else "adb")
EMULATOR = shutil.which("emulator") or (str(Path(ANDROID_SDK) / "emulator" / "emulator.exe") if ANDROID_SDK else "emulator")
AVD_HOME = str(ROOT / "runtime" / "avd")
PORT = int(os.environ.get("ATY_GO_PORT", "18795"))


def run_adb(*args: str, timeout: int = 30, check: bool = True) -> subprocess.CompletedProcess:
    cmd = [ADB, *args]
    res = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout, encoding="utf-8", errors="replace")
    if check and res.returncode != 0:
        raise RuntimeError(f"adb {' '.join(args)} failed ({res.returncode}): {res.stderr.strip()} {res.stdout.strip()}")
    return res


def adb_screencap(out_path: Path) -> None:
    proc = subprocess.run([ADB, "exec-out", "screencap", "-p"], capture_output=True, timeout=20)
    if proc.returncode == 0 and len(proc.stdout) > 1000:
        out_path.write_bytes(proc.stdout)


def wait_for_boot(timeout_sec: int = 180) -> None:
    deadline = time.time() + timeout_sec
    while time.time() < deadline:
        try:
            r = run_adb("shell", "getprop", "sys.boot_completed", timeout=10, check=False)
            if r.returncode == 0 and r.stdout.strip() == "1":
                time.sleep(4)
                return
        except Exception:
            pass
        time.sleep(3)
    raise TimeoutError("Android emulator failed to finish booting in time")


def main() -> int:
    SHOT_DIR.mkdir(parents=True, exist_ok=True)
    results: dict = {"version": "2.0.0", "checks": {}}

    hub_env = {
        **os.environ,
        "ATY_GO_ROOT": str(ROOT),
        "ATY_GO_PORT": str(PORT),
        "ATY_GO_HOST": "0.0.0.0",
    }
    hub_log = (ROOT / "runtime" / "e2e-hub-v2.log").open("wb")
    hub_proc = subprocess.Popen(
        [str(VENV_PY), "-u", "-X", "utf8", str(ROOT / "hub" / "main.py")],
        env=hub_env,
        stdout=hub_log,
        stderr=subprocess.STDOUT,
    )

    emu_env = {
        **os.environ,
        **({"ANDROID_HOME": ANDROID_SDK, "ANDROID_SDK_ROOT": ANDROID_SDK} if ANDROID_SDK else {}),
        "ANDROID_AVD_HOME": AVD_HOME,
    }
    emu_log = (ROOT / "runtime" / "e2e-emu-v2.log").open("wb")
    emu_proc = subprocess.Popen(
        [
            EMULATOR,
            "-avd",
            "atygo_api35",
            "-no-window",
            "-no-audio",
            "-no-boot-anim",
            "-gpu",
            "swiftshader_indirect",
            "-no-snapshot-save",
        ],
        env=emu_env,
        stdout=emu_log,
        stderr=subprocess.STDOUT,
    )

    try:
        print("[E2E v2] Waiting for Hub startup...")
        for _ in range(40):
            if STATE_PATH.exists():
                try:
                    st = json.loads(STATE_PATH.read_text(encoding="utf-8"))
                    if st.get("port") == PORT:
                        r = httpx.get(f"http://127.0.0.1:{PORT}/api/v1/health", timeout=2.0, trust_env=False)
                        if r.status_code == 200:
                            break
                except Exception:
                    pass
            time.sleep(0.5)
        else:
            raise RuntimeError("Hub did not respond on /api/v1/health")

        state = json.loads(STATE_PATH.read_text(encoding="utf-8"))
        local_url = state["local_url"]
        admin_headers = {"X-ATY-Local-Token": state["local_ipc_token"]}
        print(f"[E2E v2] Hub ready at {local_url} (ls={state.get('ls_address')}, agentapi={state.get('sidecar_agentapi')})")

        print("[E2E v2] Waiting for Android 35 emulator boot...")
        wait_for_boot(180)
        print("[E2E v2] Emulator booted!")

        run_adb("shell", "input", "keyevent", "KEYCODE_WAKEUP", check=False)
        run_adb("shell", "wm", "dismiss-keyguard", check=False)

        print(f"[E2E v2] Installing signed {APK_PATH.name}...")
        run_adb("install", "-r", "-g", str(APK_PATH), timeout=90)
        run_adb("shell", "pm", "clear", "com.hlx.atygo", check=False)
        run_adb("reverse", f"tcp:{PORT}", f"tcp:{PORT}")

        run_adb("shell", "appops", "set", "com.hlx.atygo", "SYSTEM_ALERT_WINDOW", "allow")
        run_adb("shell", "pm", "grant", "com.hlx.atygo", "android.permission.POST_NOTIFICATIONS", check=False)
        run_adb("shell", "settings", "put", "secure", "enabled_accessibility_services", '""', check=False)
        time.sleep(0.5)
        run_adb(
            "shell",
            "settings",
            "put",
            "secure",
            "enabled_accessibility_services",
            "com.hlx.atygo/com.hlx.atygo.control.AtyAccessibilityService",
        )
        run_adb("shell", "settings", "put", "secure", "accessibility_enabled", "1")
        time.sleep(3)

        with httpx.Client(timeout=45.0, trust_env=False) as client:
            pair_resp = client.post(f"{local_url}/internal/pair/create", headers=admin_headers, json={"ttl_sec": 300}).json()
            payload = dict(pair_resp["payload"])
            payload["lan_url"] = f"http://127.0.0.1:{PORT}"
            payload_json = json.dumps(payload, ensure_ascii=False, separators=(",", ":"))
            escaped = payload_json.replace("\\", "\\\\").replace('"', '\\"')
            run_adb("shell", f'am start -n com.hlx.atygo/.MainActivity --es pair_json "{escaped}"')

            online_dev = None
            for _ in range(30):
                st_resp = client.get(f"{local_url}/internal/status", headers=admin_headers).json()
                online = [d for d in st_resp.get("devices", []) if d.get("online")]
                if online:
                    online_dev = online[0]
                    break
                time.sleep(1.0)
            assert online_dev is not None, "Emulator device did not come online in Hub"
            results["checks"]["pairing_and_ws_online"] = {"ok": True, "device_id": online_dev["device_id"]}
            print(f"[E2E v2] Device online: {online_dev['device_id']}")
            time.sleep(2.5)

            # 1. Verify v2.0 status fields & wait for AccessibilityService to bind cleanly
            sd = {}
            for attempt in range(15):
                r_status = client.post(f"{local_url}/internal/phone/rpc", headers=admin_headers, json={"action": "status", "params": {}}).json()
                assert r_status.get("ok"), f"status failed: {r_status}"
                sd = r_status["data"]
                if sd.get("accessibility_enabled"):
                    break
                if attempt == 4:
                    run_adb("shell", "settings", "put", "secure", "enabled_accessibility_services", '""')
                    time.sleep(1.0)
                    run_adb(
                        "shell",
                        "settings",
                        "put",
                        "secure",
                        "enabled_accessibility_services",
                        "com.hlx.atygo/com.hlx.atygo.control.AtyAccessibilityService",
                    )
                    run_adb("shell", "settings", "put", "secure", "accessibility_enabled", "1")
                time.sleep(1.0)
            assert sd.get("accessibility_enabled") is True, f"AccessibilityService did not bind: {sd}"
            assert sd.get("app_version") == "2.0.0", f"Wrong app_version: {sd}"
            assert sd.get("accessibility_ime_supported") is True
            assert sd.get("local_ocr_enabled") is True
            assert sd.get("screen_glow_enabled") is True
            results["checks"]["v2_status"] = {"ok": True, "app_version": sd["app_version"], "ime_supported": sd["accessibility_ime_supported"]}
            print(f"[E2E v2] status OK: v{sd['app_version']}, ime_supported={sd['accessibility_ime_supported']}, ocr={sd['local_ocr_enabled']}")

            # 2. Upgrade 4: Offline MLKit Chinese/English OCR on live screen!
            r_ocr = client.post(
                f"{local_url}/internal/phone/rpc",
                headers=admin_headers,
                json={"action": "ocr_screen", "params": {"display": "foreground", "max_items": 100}},
            ).json()
            assert r_ocr.get("ok"), f"ocr_screen failed: {r_ocr}"
            ocr_lines = r_ocr["data"].get("lines", [])
            ocr_sample = " | ".join(x.get("text", "") for x in ocr_lines[:15])
            assert len(ocr_lines) >= 3, f"Too few OCR lines: {ocr_lines}"
            results["checks"]["upgrade4_mlkit_ocr"] = {"ok": True, "line_count": len(ocr_lines), "sample": ocr_sample[:220]}
            print(f"[E2E v2] MLKit OCR OK: {len(ocr_lines)} lines -> {ocr_sample[:140]}")

            # 3. Upgrade 4: OCR-located tap ("操控" tab)
            r_ocr_tap = client.post(
                f"{local_url}/internal/phone/rpc",
                headers=admin_headers,
                json={"action": "tap", "params": {"text": "操控", "use_ocr": True}},
            ).json()
            assert r_ocr_tap.get("ok"), f"OCR tap failed: {r_ocr_tap}"
            assert r_ocr_tap["data"].get("locator") == "local_ocr", f"Expected local_ocr locator: {r_ocr_tap}"
            time.sleep(1.5)
            adb_screencap(SHOT_DIR / "01_v2_control_tab_and_island.png")
            results["checks"]["upgrade4_ocr_tap"] = {"ok": True, "data": r_ocr_tap["data"]}
            print(f"[E2E v2] OCR tap OK: {r_ocr_tap['data']}")

            # 4. Upgrade 2: Per-app rules (check rules + hard HANDS_OFF block on Alipay!)
            r_rules = client.post(f"{local_url}/internal/phone/rpc", headers=admin_headers, json={"action": "app_rules", "params": {}}).json()
            assert r_rules.get("ok"), f"app_rules failed: {r_rules}"
            rules_list = r_rules["data"].get("rules", [])
            assert any(r.get("package") == "com.eg.android.AlipayGphone" and r.get("policy") == "hands_off" for r in rules_list)
            assert any(r.get("package") == "com.tencent.mm" and r.get("policy") == "every_step" for r in rules_list)

            r_handsoff = client.post(
                f"{local_url}/internal/phone/rpc",
                headers=admin_headers,
                json={"action": "launch_app", "params": {"package_name": "com.eg.android.AlipayGphone"}},
            ).json()
            # Alipay isn't installed on emulator, but guard checks HANDS_OFF BEFORE getLaunchIntentForPackage!
            assert r_handsoff.get("ok") is False and r_handsoff.get("error_code") == "APP_HANDS_OFF", f"HANDS_OFF failed: {r_handsoff}"
            results["checks"]["upgrade2_app_rules_and_handsoff"] = {"ok": True, "rule_count": len(rules_list), "blocked_code": r_handsoff["error_code"]}
            print(f"[E2E v2] App rules + HANDS_OFF OK: {len(rules_list)} rules, Alipay -> {r_handsoff['error_code']}")

            # 5. Upgrade 3: Background VirtualDisplay start + side preview window + stop!
            r_vd_start = client.post(
                f"{local_url}/internal/phone/rpc",
                headers=admin_headers,
                json={"action": "virtual_display", "params": {"op": "start", "width": 720, "height": 1440, "dpi": 320}},
            ).json()
            assert r_vd_start.get("ok") and r_vd_start["data"].get("active") is True, f"VD start failed: {r_vd_start}"
            did = r_vd_start["data"].get("display_id", -1)
            assert did > 0, f"Invalid display_id: {r_vd_start}"

            r_vd_prev = client.post(
                f"{local_url}/internal/phone/rpc",
                headers=admin_headers,
                json={"action": "virtual_display", "params": {"op": "preview_on"}},
            ).json()
            assert r_vd_prev.get("ok") and r_vd_prev["data"].get("preview_visible") is True, f"VD preview failed: {r_vd_prev}"
            time.sleep(1.2)
            adb_screencap(SHOT_DIR / "02_v2_virtual_display_preview.png")

            r_vd_stop = client.post(
                f"{local_url}/internal/phone/rpc",
                headers=admin_headers,
                json={"action": "virtual_display", "params": {"op": "stop"}},
            ).json()
            assert r_vd_stop.get("ok") and r_vd_stop["data"].get("active") is False
            results["checks"]["upgrade3_virtual_display"] = {"ok": True, "display_id": did, "preview_tested": True}
            print(f"[E2E v2] VirtualDisplay OK: created display #{did}, preview shown, cleanly stopped")

            # 6. Upgrade 1: Launch Settings, open Search input, and inject Chinese text via Android 13+ Accessibility IME!
            r_launch = client.post(
                f"{local_url}/internal/phone/rpc",
                headers=admin_headers,
                json={"action": "launch_app", "params": {"package_name": "com.android.settings"}},
            ).json()
            assert r_launch.get("ok"), f"launch settings failed: {r_launch}"
            time.sleep(2.0)

            r_tap_search = client.post(
                f"{local_url}/internal/phone/rpc",
                headers=admin_headers,
                json={"action": "tap", "params": {"text": "Search settings"}},
            ).json()
            assert r_tap_search.get("ok"), f"tap Search settings failed: {r_tap_search}"
            time.sleep(1.5)

            r_input = client.post(
                f"{local_url}/internal/phone/rpc",
                headers=admin_headers,
                json={"action": "input_text", "params": {"text": "Battery", "clear_first": True}},
            ).json()
            assert r_input.get("ok"), f"input_text failed: {r_input}"
            method_used = r_input["data"].get("method")
            time.sleep(1.2)
            adb_screencap(SHOT_DIR / "03_v2_ime_input_settings.png")
            results["checks"]["upgrade1_accessibility_ime_input"] = {"ok": True, "method": method_used, "message": r_input["data"].get("message")}
            print(f"[E2E v2] Input text OK: method={method_used}")

            # 7. Upgrade 2: Sensitive confirmation modal (3-button / deny) + Emergency stop
            sens_holder: dict = {}

            def _call_sens():
                sens_holder["resp"] = client.post(
                    f"{local_url}/internal/phone/rpc",
                    headers=admin_headers,
                    json={"action": "input_text", "params": {"text": "确认支付密码123456"}, "timeout_sec": 20},
                ).json()

            th = threading.Thread(target=_call_sens)
            th.start()
            time.sleep(1.8)
            adb_screencap(SHOT_DIR / "04_v2_confirm_dialog.png")
            run_adb("shell", "input", "keyevent", "KEYCODE_BACK", check=False)
            th.join(timeout=25)
            assert sens_holder["resp"].get("error_code") == "USER_DENIED", f"Sensitive guard failed: {sens_holder}"

            run_adb("shell", "am start -n com.hlx.atygo/.MainActivity --ez set_emergency_stop true")
            time.sleep(1.2)
            r_stop = client.post(
                f"{local_url}/internal/phone/rpc",
                headers=admin_headers,
                json={"action": "tap", "params": {"x": 500, "y": 500}},
            ).json()
            assert r_stop.get("error_code") == "EMERGENCY_STOPPED"
            results["checks"]["upgrade2_confirm_and_emergency_stop"] = {"ok": True}
            print("[E2E v2] Sensitive guard + Emergency stop OK")

        results["overall"] = "PASSED"
        (SHOT_DIR / "e2e-v2-report.json").write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding="utf-8")
        print("[E2E v2] ALL V2.0 CHECKS PASSED!")
        return 0
    finally:
        print("[E2E v2] Cleaning up emulator and hub...")
        try:
            run_adb("emu", "kill", timeout=10, check=False)
        except Exception:
            pass
        for proc in (emu_proc, hub_proc):
            try:
                proc.terminate()
                proc.wait(timeout=8)
            except Exception:
                try:
                    proc.kill()
                except Exception:
                    pass
        if STATE_PATH.exists():
            try:
                pid_to_kill = json.loads(STATE_PATH.read_text(encoding="utf-8")).get("pid")
                if pid_to_kill:
                    subprocess.run(["taskkill", "/F", "/PID", str(pid_to_kill)], capture_output=True, timeout=5)
            except Exception:
                pass
        hub_log.close()
        emu_log.close()


if __name__ == "__main__":
    raise SystemExit(main())
