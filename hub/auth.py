"""SQLite persistence for pairings, device tokens, revocation, and audit logs."""
from __future__ import annotations

import hashlib
import hmac
import secrets
import sqlite3
import threading
import time
import uuid
from collections import defaultdict
from pathlib import Path
from typing import Any


def _sha256_hex(secret: str) -> str:
    return hashlib.sha256(secret.encode("utf-8")).hexdigest()


class AuthStore:
    def __init__(self, db_path: Path) -> None:
        self.db_path = db_path
        self._lock = threading.Lock()
        self._failed_attempts: dict[str, list[float]] = defaultdict(list)
        self._init_db()

    def _connect(self) -> sqlite3.Connection:
        conn = sqlite3.connect(str(self.db_path), check_same_thread=False)
        conn.row_factory = sqlite3.Row
        return conn

    def _init_db(self) -> None:
        self.db_path.parent.mkdir(parents=True, exist_ok=True)
        with self._lock, self._connect() as conn:
            conn.executescript(
                """
                CREATE TABLE IF NOT EXISTS pairings (
                    pair_code TEXT PRIMARY KEY,
                    pair_token_hash TEXT NOT NULL,
                    created_at REAL NOT NULL,
                    expires_at REAL NOT NULL,
                    used_at REAL
                );

                CREATE TABLE IF NOT EXISTS devices (
                    device_id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    model TEXT NOT NULL,
                    android_version TEXT NOT NULL,
                    app_version TEXT NOT NULL,
                    token_hash TEXT NOT NULL UNIQUE,
                    created_at REAL NOT NULL,
                    last_seen_at REAL NOT NULL,
                    revoked_at REAL
                );

                CREATE TABLE IF NOT EXISTS audit_logs (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    ts REAL NOT NULL,
                    device_id TEXT,
                    direction TEXT NOT NULL,
                    action TEXT NOT NULL,
                    status TEXT NOT NULL,
                    summary TEXT NOT NULL
                );
                """
            )

    def create_pairing(self, ttl_sec: int = 300) -> dict[str, Any]:
        now = time.time()
        expires_at = now + max(30, min(ttl_sec, 1800))
        pair_code = f"{secrets.randbelow(900000) + 100000}"
        pair_token = secrets.token_urlsafe(32)
        token_hash = _sha256_hex(pair_token)

        with self._lock, self._connect() as conn:
            conn.execute("DELETE FROM pairings WHERE expires_at < ? OR used_at IS NOT NULL", (now,))
            conn.execute(
                """
                INSERT OR REPLACE INTO pairings (pair_code, pair_token_hash, created_at, expires_at, used_at)
                VALUES (?, ?, ?, ?, NULL)
                """,
                (pair_code, token_hash, now, expires_at),
            )

        return {
            "pair_code": pair_code,
            "pair_token": pair_token,
            "created_at": now,
            "expires_at": expires_at,
            "ttl_sec": int(expires_at - now),
        }

    def _check_rate_limit(self, client_ip: str) -> bool:
        now = time.time()
        window = [t for t in self._failed_attempts[client_ip] if now - t < 60.0]
        self._failed_attempts[client_ip] = window
        return len(window) < 5

    def _record_failure(self, client_ip: str) -> None:
        self._failed_attempts[client_ip].append(time.time())

    def exchange_pairing(
        self,
        pair_code: str,
        pair_token: str,
        device_name: str,
        model: str = "",
        android_version: str = "",
        app_version: str = "1.0.0",
        client_ip: str = "unknown",
    ) -> tuple[dict[str, Any] | None, str | None]:
        with self._lock:
            if not self._check_rate_limit(client_ip):
                return None, "RATE_LIMITED"

            now = time.time()
            with self._connect() as conn:
                row = conn.execute(
                    "SELECT * FROM pairings WHERE pair_code = ?",
                    (pair_code.strip(),),
                ).fetchone()

                if row is None:
                    self._record_failure(client_ip)
                    return None, "INVALID_PAIR_CODE"

                if row["used_at"] is not None:
                    self._record_failure(client_ip)
                    return None, "PAIR_CODE_ALREADY_USED"

                if now > float(row["expires_at"]):
                    self._record_failure(client_ip)
                    return None, "PAIR_CODE_EXPIRED"

                expected_hash = row["pair_token_hash"]
                provided_hash = _sha256_hex(pair_token.strip())
                if not hmac.compare_digest(expected_hash, provided_hash):
                    self._record_failure(client_ip)
                    return None, "INVALID_PAIR_TOKEN"

                device_id = f"dev_{uuid.uuid4().hex[:12]}"
                device_token = f"atyg_{secrets.token_urlsafe(36)}"
                device_token_hash = _sha256_hex(device_token)

                conn.execute(
                    "UPDATE pairings SET used_at = ? WHERE pair_code = ?",
                    (now, pair_code.strip()),
                )
                conn.execute(
                    """
                    INSERT INTO devices (
                        device_id, name, model, android_version, app_version,
                        token_hash, created_at, last_seen_at, revoked_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL)
                    """,
                    (
                        device_id,
                        (device_name or "Android Device").strip()[:80],
                        (model or "").strip()[:80],
                        (android_version or "").strip()[:32],
                        (app_version or "1.0.0").strip()[:32],
                        device_token_hash,
                        now,
                        now,
                    ),
                )

            return {
                "device_id": device_id,
                "device_token": device_token,
                "name": (device_name or "Android Device").strip()[:80],
                "created_at": now,
            }, None

    def verify_device_token(self, token: str) -> dict[str, Any] | None:
        if not token or not token.strip():
            return None
        token_hash = _sha256_hex(token.strip())
        now = time.time()
        with self._lock, self._connect() as conn:
            row = conn.execute(
                "SELECT * FROM devices WHERE token_hash = ? AND revoked_at IS NULL",
                (token_hash,),
            ).fetchone()
            if row is None:
                return None
            conn.execute(
                "UPDATE devices SET last_seen_at = ? WHERE device_id = ?",
                (now, row["device_id"]),
            )
            return {
                "device_id": row["device_id"],
                "name": row["name"],
                "model": row["model"],
                "android_version": row["android_version"],
                "app_version": row["app_version"],
                "created_at": row["created_at"],
                "last_seen_at": now,
            }

    def list_devices(self, include_revoked: bool = False) -> list[dict[str, Any]]:
        query = (
            "SELECT device_id, name, model, android_version, app_version, created_at, last_seen_at, revoked_at "
            "FROM devices"
        )
        if not include_revoked:
            query += " WHERE revoked_at IS NULL"
        query += " ORDER BY last_seen_at DESC"
        with self._lock, self._connect() as conn:
            rows = conn.execute(query).fetchall()
            return [dict(r) for r in rows]

    def revoke_device(self, device_id: str) -> bool:
        now = time.time()
        with self._lock, self._connect() as conn:
            cur = conn.execute(
                "UPDATE devices SET revoked_at = ? WHERE device_id = ? AND revoked_at IS NULL",
                (now, device_id),
            )
            return cur.rowcount > 0

    def record_audit(
        self,
        device_id: str | None,
        direction: str,
        action: str,
        status: str,
        summary: str = "",
    ) -> None:
        with self._lock, self._connect() as conn:
            conn.execute(
                """
                INSERT INTO audit_logs (ts, device_id, direction, action, status, summary)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                (time.time(), device_id, direction, action, status, summary[:300]),
            )

    def recent_audit(self, limit: int = 50) -> list[dict[str, Any]]:
        with self._lock, self._connect() as conn:
            rows = conn.execute(
                "SELECT id, ts, device_id, direction, action, status, summary "
                "FROM audit_logs ORDER BY id DESC LIMIT ?",
                (max(1, min(limit, 200)),),
            ).fetchall()
            return [dict(r) for r in rows]
