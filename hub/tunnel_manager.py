"""LAN IP discovery, optional remote endpoint helpers, and QR generation."""
from __future__ import annotations

import ipaddress
import json
import shutil
import socket
import subprocess
from pathlib import Path
from typing import Any

import qrcode


def _is_preferred_lan_ip(ip_str: str) -> bool:
    try:
        ip = ipaddress.ip_address(ip_str)
    except ValueError:
        return False
    if ip.version != 4 or ip.is_loopback or ip.is_link_local:
        return False
    # Exclude Clash fake-IP benchmark range 198.18.0.0/15
    if ip in ipaddress.ip_network("198.18.0.0/15"):
        return False
    # Exclude Tailscale CGNAT 100.64.0.0/10 from LAN detection (handled separately)
    if ip in ipaddress.ip_network("100.64.0.0/10"):
        return False
    return ip.is_private


def detect_lan_ip() -> str:
    # 1. Try outbound UDP socket trick (no packet sent)
    candidates: list[str] = []
    for target in ("192.168.0.1", "192.168.1.1", "10.0.0.1", "8.8.8.8"):
        try:
            with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
                s.connect((target, 80))
                ip = s.getsockname()[0]
                if _is_preferred_lan_ip(ip):
                    return ip
                candidates.append(ip)
        except OSError:
            continue

    # 2. Fallback: hostname resolution
    try:
        for info in socket.getaddrinfo(socket.gethostname(), None, socket.AF_INET):
            ip = info[4][0]
            if _is_preferred_lan_ip(ip):
                return ip
    except OSError:
        pass

    return candidates[0] if candidates else "127.0.0.1"


def detect_network_capabilities() -> dict[str, Any]:
    tailscale_bin = shutil.which("tailscale") or (
        r"C:\Program Files\Tailscale\tailscale.exe"
        if Path(r"C:\Program Files\Tailscale\tailscale.exe").exists()
        else None
    )
    tailscale_ip = ""
    if tailscale_bin:
        try:
            proc = subprocess.run(
                [tailscale_bin, "ip", "-4"],
                capture_output=True,
                text=True,
                timeout=3,
            )
            if proc.returncode == 0:
                lines = [ln.strip() for ln in proc.stdout.splitlines() if ln.strip()]
                if lines:
                    tailscale_ip = lines[0]
        except Exception:
            pass

    return {
        "lan_ip": detect_lan_ip(),
        "tailscale_installed": bool(tailscale_bin),
        "tailscale_ip": tailscale_ip,
        "cloudflared_installed": bool(shutil.which("cloudflared")),
    }


def build_pairing_payload(
    hub_id: str,
    hub_name: str,
    lan_url: str,
    remote_url: str,
    pair_code: str,
    pair_token: str,
) -> dict[str, Any]:
    return {
        "v": 1,
        "name": hub_name,
        "lan_url": lan_url,
        "remote_url": remote_url,
        "pair_code": pair_code,
        "pair_token": pair_token,
        "fingerprint": hub_id,
    }


def generate_pairing_qr(payload: dict[str, Any], out_path: Path) -> str:
    raw = json.dumps(payload, ensure_ascii=False, separators=(",", ":"))
    out_path.parent.mkdir(parents=True, exist_ok=True)
    img = qrcode.make(raw)
    img.save(str(out_path))
    return raw
