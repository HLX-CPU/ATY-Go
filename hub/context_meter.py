"""Context Viewer & Token Telemetry Bridge for ATY-Go Hub.

Reads live Antigravity quota pools via LanguageServerService (GetUserStatus + RetrieveUserQuotaSummary)
and local Antigravity Context Viewer ledgers (pricing_ledger_v1.json + custom_plan_v1.json).
"""
from __future__ import annotations

import json
import time
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any

import httpx


def _parse_iso_dt(raw: str) -> datetime | None:
    s = str(raw or "").strip()
    if not s:
        return None
    try:
        if s.endswith("Z"):
            s = s[:-1] + "+00:00"
        return datetime.fromisoformat(s)
    except Exception:
        return None


def _format_reset_countdown(reset_iso: str, now_utc: datetime) -> str:
    dt = _parse_iso_dt(reset_iso)
    if dt is None:
        return ""
    diff_sec = int((dt.astimezone(timezone.utc) - now_utc).total_seconds())
    if diff_sec <= 0:
        return "即将刷新"
    mins = diff_sec // 60
    hours = mins // 60
    days = hours // 24
    if days > 0:
        rem_h = hours % 24
        return f"{days}天{rem_h}小时后刷新" if rem_h > 0 else f"{days}天后刷新"
    if hours > 0:
        rem_m = mins % 60
        return f"{hours}小时{rem_m}分后刷新" if rem_m > 0 else f"{hours}小时后刷新"
    return f"{max(1, mins)}分钟后刷新"


def _default_context_limit(model_name: str) -> int:
    low = str(model_name or "").lower()
    if "claude" in low:
        return 200_000
    if "gpt" in low:
        return 200_000
    return 1_000_000


def _norm_model_key(raw: str) -> str:
    s = str(raw or "").lower().strip()
    s = s.replace("(", " ").replace(")", " ").replace("_", "-").replace("tiered-", "")
    parts = [p for p in s.replace("-", " ").split() if p]
    return "-".join(parts)


class ContextMeterService:
    def __init__(
        self,
        agy_data_dir: Path,
        ls_address: str = "",
        csrf_token: str = "",
    ) -> None:
        self.agy_data_dir = agy_data_dir
        self.ls_address = ls_address.strip()
        self.csrf_token = csrf_token.strip()
        self._ledger_mtime: float = -1.0
        self._ledger_calls: list[dict[str, Any]] = []
        self._calls_by_conv: dict[str, list[dict[str, Any]]] = {}
        self._quota_cache_ts: float = 0.0
        self._quota_cache: dict[str, Any] | None = None

    def _ls_headers(self) -> dict[str, str]:
        return {
            "Content-Type": "application/json",
            "Connect-Protocol-Version": "1",
            "x-antigravity-csrf-token": self.csrf_token,
            "x-codeium-csrf-token": self.csrf_token,
        }

    def _reload_ledger_if_needed(self) -> list[dict[str, Any]]:
        ledger_path = self.agy_data_dir / "pricing_ledger_v1.json"
        if not ledger_path.exists():
            self._ledger_mtime = -1.0
            self._ledger_calls = []
            self._calls_by_conv = {}
            return []
        try:
            mtime = ledger_path.stat().st_mtime
            if mtime == self._ledger_mtime and self._ledger_calls:
                return self._ledger_calls
            raw = json.loads(ledger_path.read_text(encoding="utf-8", errors="replace"))
            calls_dict = raw.get("calls") if isinstance(raw, dict) else {}
            calls: list[dict[str, Any]] = []
            by_conv: dict[str, list[dict[str, Any]]] = {}
            if isinstance(calls_dict, dict):
                for c in calls_dict.values():
                    if not isinstance(c, dict):
                        continue
                    calls.append(c)
                    cid = str(c.get("cascadeId") or "").strip()
                    if cid:
                        by_conv.setdefault(cid, []).append(c)
            calls.sort(key=lambda c: int(c.get("timestamp") or 0))
            for cid_list in by_conv.values():
                cid_list.sort(key=lambda c: (int(c.get("stepIndex") or 0), int(c.get("timestamp") or 0)))
            self._ledger_mtime = mtime
            self._ledger_calls = calls
            self._calls_by_conv = by_conv
            return calls
        except Exception:
            return self._ledger_calls

    def _load_custom_plan(self) -> dict[str, Any]:
        plan_path = self.agy_data_dir / "custom_plan_v1.json"
        if not plan_path.exists():
            return {}
        try:
            data = json.loads(plan_path.read_text(encoding="utf-8", errors="replace"))
            if not isinstance(data, dict):
                return {}
            last_acc = str(data.get("lastAccount") or "").strip()
            accounts = data.get("accounts") or {}
            acc_cfg = accounts.get(last_acc) or accounts.get("default") or {}
            if not isinstance(acc_cfg, dict):
                acc_cfg = {}
            return {
                "account": last_acc,
                "currency_symbol": str(acc_cfg.get("currencySymbol") or "$"),
                "currency": str(acc_cfg.get("currency") or "USD"),
                "price_paid": acc_cfg.get("customActualPrice")
                if acc_cfg.get("customActualPrice") is not None
                else acc_cfg.get("actualPricePaid"),
                "billing_cycle": str(acc_cfg.get("billingCycle") or ""),
                "region": str(acc_cfg.get("accountRegion") or ""),
            }
        except Exception:
            return {}

    async def fetch_live_quota(self, force_refresh: bool = False) -> dict[str, Any]:
        now_mono = time.monotonic()
        if not force_refresh and self._quota_cache is not None and (now_mono - self._quota_cache_ts) < 15.0:
            return self._quota_cache

        if not (self.ls_address and self.csrf_token):
            return {
                "ok": False,
                "account": {},
                "groups": [],
                "model_quotas": {},
                "primary_5h_pct": -1.0,
                "primary_7d_pct": -1.0,
            }

        now_utc = datetime.now(timezone.utc)
        user_status: dict[str, Any] = {}
        quota_summary: dict[str, Any] = {}
        try:
            async with httpx.AsyncClient(timeout=8.0, trust_env=False) as client:
                r_q = await client.post(
                    f"http://{self.ls_address}/exa.language_server_pb.LanguageServerService/RetrieveUserQuotaSummary",
                    headers=self._ls_headers(),
                    json={},
                )
                if r_q.status_code == 200:
                    quota_summary = r_q.json()
                r_u = await client.post(
                    f"http://{self.ls_address}/exa.language_server_pb.LanguageServerService/GetUserStatus",
                    headers=self._ls_headers(),
                    json={},
                )
                if r_u.status_code == 200:
                    user_status = r_u.json()
        except Exception:
            if self._quota_cache is not None:
                return self._quota_cache
            return {
                "ok": False,
                "account": {},
                "groups": [],
                "model_quotas": {},
                "primary_5h_pct": -1.0,
                "primary_7d_pct": -1.0,
            }

        us = user_status.get("userStatus") or {}
        plan_info = (us.get("planStatus") or {}).get("planInfo") or {}
        account = {
            "name": str(us.get("name") or ""),
            "email": str(us.get("email") or ""),
            "plan_name": str(plan_info.get("planName") or ""),
            "teams_tier": str(plan_info.get("teamsTier") or ""),
        }

        raw_groups = (quota_summary.get("response") or {}).get("groups") or []
        groups: list[dict[str, Any]] = []
        primary_5h = -1.0
        primary_7d = -1.0
        for g in raw_groups:
            if not isinstance(g, dict):
                continue
            g_name = str(g.get("displayName") or "").strip()
            g_desc = str(g.get("description") or "").strip()
            buckets_out: list[dict[str, Any]] = []
            for b in g.get("buckets") or []:
                if not isinstance(b, dict):
                    continue
                frac = float(b.get("remainingFraction", -1.0))
                pct = round(max(0.0, min(1.0, frac)) * 100.0, 1) if frac >= 0 else -1.0
                win = str(b.get("window") or "").strip().lower()
                reset_time = str(b.get("resetTime") or "").strip()
                buckets_out.append(
                    {
                        "bucket_id": str(b.get("bucketId") or ""),
                        "window": win,
                        "label": "5 小时额度" if win == "5h" else ("每周额度" if win == "weekly" else str(b.get("displayName") or win)),
                        "remaining_pct": pct,
                        "reset_time": reset_time,
                        "reset_in": _format_reset_countdown(reset_time, now_utc),
                    }
                )
                if "gemini" in g_name.lower() or primary_5h < 0:
                    if win == "5h" and pct >= 0 and (primary_5h < 0 or "gemini" in g_name.lower()):
                        primary_5h = pct
                    if win == "weekly" and pct >= 0 and (primary_7d < 0 or "gemini" in g_name.lower()):
                        primary_7d = pct
            # Sort 5h first, then weekly
            buckets_out.sort(key=lambda item: 0 if item["window"] == "5h" else 1)
            groups.append(
                {
                    "name": g_name,
                    "description": g_desc,
                    "buckets": buckets_out,
                }
            )

        model_quotas: dict[str, dict[str, Any]] = {}
        client_models = (us.get("cascadeModelConfigData") or {}).get("clientModelConfigs") or []
        for cm in client_models:
            if not isinstance(cm, dict):
                continue
            label = str(cm.get("label") or "").strip()
            qi = cm.get("quotaInfo") or {}
            if not label or not isinstance(qi, dict) or "remainingFraction" not in qi:
                continue
            frac = float(qi.get("remainingFraction", -1.0))
            if frac < 0:
                continue
            pct = round(max(0.0, min(1.0, frac)) * 100.0, 1)
            reset_time = str(qi.get("resetTime") or "").strip()
            entry = {
                "label": label,
                "remaining_pct": pct,
                "reset_time": reset_time,
                "reset_in": _format_reset_countdown(reset_time, now_utc),
            }
            model_quotas[_norm_model_key(label)] = entry

        result = {
            "ok": True,
            "updated_at": now_utc.isoformat(),
            "account": account,
            "groups": groups,
            "model_quotas": model_quotas,
            "primary_5h_pct": primary_5h,
            "primary_7d_pct": primary_7d,
        }
        self._quota_cache = result
        self._quota_cache_ts = now_mono
        return result

    def lookup_model_quota(self, model_id: str, label: str, quota_data: dict[str, Any]) -> dict[str, Any] | None:
        mq = quota_data.get("model_quotas") or {}
        if not mq:
            return None
        for candidate in (label, model_id):
            key = _norm_model_key(candidate)
            if key in mq:
                return mq[key]
        # Fallback to group pool if model belongs to gemini or claude
        low = f"{model_id} {label}".lower()
        groups = quota_data.get("groups") or []
        for g in groups:
            gname = str(g.get("name") or "").lower()
            is_match = (
                ("claude" in low and "claude" in gname)
                or (("gemini" in low or low.strip() in ("pro", "flash", "flash_lite")) and "gemini" in gname)
            )
            if is_match:
                b5 = next((b for b in g.get("buckets") or [] if b.get("window") == "5h"), None)
                if b5:
                    return {
                        "remaining_pct": b5.get("remaining_pct", -1.0),
                        "reset_in": b5.get("reset_in", ""),
                        "reset_time": b5.get("reset_time", ""),
                    }
        return None

    def get_conversation_metrics(self, conversation_id: str) -> tuple[dict[int, dict[str, Any]], dict[str, Any]]:
        self._reload_ledger_if_needed()
        conv_calls = self._calls_by_conv.get(conversation_id) or []
        if not conv_calls:
            return {}, {
                "context_used": 0,
                "context_limit": 1_000_000,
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

        step_map: dict[int, dict[str, Any]] = {}
        total_tokens = 0
        total_in = 0
        total_cache = 0
        total_out = 0
        total_cost = 0.0
        tps_samples: list[float] = []

        for c in conv_calls:
            sidx = int(c.get("stepIndex") or -1)
            in_tok = int(c.get("inputTokens") or 0)
            cache_tok = int(c.get("cacheReadTokens") or 0)
            out_tok = int(c.get("outputTokens") or 0)
            tot_tok = int(c.get("totalTokens") or (in_tok + cache_tok + out_tok))
            ttft = float(c.get("ttftSec") or 0.0)
            stream_sec = float(c.get("streamingSec") or 0.0)
            dur_sec = float(c.get("durationSec") or 0.0)
            denom = stream_sec if stream_sec > 0.05 else max(0.0, dur_sec - ttft)
            if denom <= 0.05:
                denom = dur_sec
            tps = round(out_tok / denom, 1) if (out_tok > 0 and denom > 0.05) else 0.0
            cost = float(c.get("costUSD") or 0.0)

            total_tokens += tot_tok
            total_in += in_tok
            total_cache += cache_tok
            total_out += out_tok
            total_cost += cost
            if tps > 0:
                tps_samples.append(tps)

            if sidx >= 0:
                step_map[sidx] = {
                    "input_tokens": in_tok,
                    "cache_read_tokens": cache_tok,
                    "output_tokens": out_tok,
                    "total_tokens": tot_tok,
                    "ttft_sec": round(ttft, 2),
                    "duration_sec": round(dur_sec, 2),
                    "tokens_per_sec": tps,
                    "cost_usd": round(cost, 5),
                }

        last_call = conv_calls[-1]
        last_model = str(last_call.get("modelLabel") or last_call.get("model") or "")
        context_used = int(last_call.get("inputTokens") or 0) + int(last_call.get("cacheReadTokens") or 0)
        if context_used == 0:
            context_used = int(last_call.get("totalTokens") or 0)
        context_limit = _default_context_limit(last_model)
        used_pct = round(min(100.0, (context_used / context_limit) * 100.0), 1) if context_limit > 0 else 0.0

        summary = {
            "context_used": context_used,
            "context_limit": context_limit,
            "used_pct": used_pct,
            "total_tokens": total_tokens,
            "input_tokens": total_in,
            "cache_read_tokens": total_cache,
            "output_tokens": total_out,
            "total_cost_usd": round(total_cost, 4),
            "call_count": len(conv_calls),
            "avg_speed_tps": round(sum(tps_samples) / len(tps_samples), 1) if tps_samples else 0.0,
            "last_ttft_sec": round(float(last_call.get("ttftSec") or 0.0), 2),
            "last_model": last_model,
        }
        return step_map, summary

    async def get_dashboard(self, force_refresh: bool = False) -> dict[str, Any]:
        calls = self._reload_ledger_if_needed()
        quota = await self.fetch_live_quota(force_refresh=force_refresh)
        plan_cfg = self._load_custom_plan()

        today = datetime.now().date()
        date_7d = today - timedelta(days=6)
        date_30d = today - timedelta(days=29)
        today_str = today.isoformat()

        def _empty_bucket() -> dict[str, Any]:
            return {
                "calls": 0,
                "total_tokens": 0,
                "input_tokens": 0,
                "cache_read_tokens": 0,
                "output_tokens": 0,
                "cost_usd": 0.0,
            }

        win_today = _empty_bucket()
        win_7d = _empty_bucket()
        win_30d = _empty_bucket()
        win_all = _empty_bucket()

        daily_map: dict[str, dict[str, Any]] = {}
        model_map: dict[str, dict[str, Any]] = {}

        for c in calls:
            c_date_str = str(c.get("date") or "")[:10]
            in_tok = int(c.get("inputTokens") or 0)
            cache_tok = int(c.get("cacheReadTokens") or 0)
            out_tok = int(c.get("outputTokens") or 0)
            tot_tok = int(c.get("totalTokens") or (in_tok + cache_tok + out_tok))
            cost = float(c.get("costUSD") or 0.0)
            ttft = float(c.get("ttftSec") or 0.0)
            stream_sec = float(c.get("streamingSec") or 0.0)
            dur_sec = float(c.get("durationSec") or 0.0)
            denom = stream_sec if stream_sec > 0.05 else max(0.0, dur_sec - ttft)
            if denom <= 0.05:
                denom = dur_sec
            tps = (out_tok / denom) if (out_tok > 0 and denom > 0.05) else 0.0

            def _accum(b: dict[str, Any]) -> None:
                b["calls"] += 1
                b["total_tokens"] += tot_tok
                b["input_tokens"] += in_tok
                b["cache_read_tokens"] += cache_tok
                b["output_tokens"] += out_tok
                b["cost_usd"] += cost

            _accum(win_all)
            if c_date_str == today_str:
                _accum(win_today)
            try:
                cd = datetime.strptime(c_date_str, "%Y-%m-%d").date()
                if cd >= date_7d:
                    _accum(win_7d)
                if cd >= date_30d:
                    _accum(win_30d)
            except Exception:
                pass

            if c_date_str:
                dm = daily_map.setdefault(c_date_str, {"date": c_date_str, "calls": 0, "total_tokens": 0, "cost_usd": 0.0})
                dm["calls"] += 1
                dm["total_tokens"] += tot_tok
                dm["cost_usd"] += cost

            mlabel = str(c.get("modelLabel") or c.get("model") or "Unknown").strip()
            mm = model_map.setdefault(
                mlabel,
                {
                    "model_label": mlabel,
                    "calls": 0,
                    "total_tokens": 0,
                    "output_tokens": 0,
                    "cost_usd": 0.0,
                    "_tps_sum": 0.0,
                    "_tps_cnt": 0,
                    "_ttft_sum": 0.0,
                    "_ttft_cnt": 0,
                },
            )
            mm["calls"] += 1
            mm["total_tokens"] += tot_tok
            mm["output_tokens"] += out_tok
            mm["cost_usd"] += cost
            if tps > 0:
                mm["_tps_sum"] += tps
                mm["_tps_cnt"] += 1
            if ttft > 0:
                mm["_ttft_sum"] += ttft
                mm["_ttft_cnt"] += 1

        for w in (win_today, win_7d, win_30d, win_all):
            w["cost_usd"] = round(w["cost_usd"], 4)

        # Build 35-day heatmap (5 weeks)
        heatmap_days: list[dict[str, Any]] = []
        max_day_tok = 0
        for offset in range(34, -1, -1):
            d_str = (today - timedelta(days=offset)).isoformat()
            rec = daily_map.get(d_str) or {"date": d_str, "calls": 0, "total_tokens": 0, "cost_usd": 0.0}
            if rec["total_tokens"] > max_day_tok:
                max_day_tok = rec["total_tokens"]
            heatmap_days.append(
                {
                    "date": d_str,
                    "calls": rec["calls"],
                    "total_tokens": rec["total_tokens"],
                    "cost_usd": round(rec["cost_usd"], 4),
                    "level": 0,
                }
            )
        if max_day_tok > 0:
            for item in heatmap_days:
                tok = item["total_tokens"]
                if tok <= 0:
                    item["level"] = 0
                else:
                    ratio = tok / max_day_tok
                    item["level"] = 1 if ratio < 0.25 else (2 if ratio < 0.5 else (3 if ratio < 0.78 else 4))

        model_breakdown: list[dict[str, Any]] = []
        for mm in sorted(model_map.values(), key=lambda x: x["total_tokens"], reverse=True)[:12]:
            model_breakdown.append(
                {
                    "model_label": mm["model_label"],
                    "calls": mm["calls"],
                    "total_tokens": mm["total_tokens"],
                    "output_tokens": mm["output_tokens"],
                    "cost_usd": round(mm["cost_usd"], 4),
                    "avg_tps": round(mm["_tps_sum"] / mm["_tps_cnt"], 1) if mm["_tps_cnt"] > 0 else 0.0,
                    "avg_ttft_sec": round(mm["_ttft_sum"] / mm["_ttft_cnt"], 2) if mm["_ttft_cnt"] > 0 else 0.0,
                }
            )

        recent_calls: list[dict[str, Any]] = []
        for c in reversed(calls[-15:]):
            in_tok = int(c.get("inputTokens") or 0)
            cache_tok = int(c.get("cacheReadTokens") or 0)
            out_tok = int(c.get("outputTokens") or 0)
            ttft = float(c.get("ttftSec") or 0.0)
            stream_sec = float(c.get("streamingSec") or 0.0)
            dur_sec = float(c.get("durationSec") or 0.0)
            denom = stream_sec if stream_sec > 0.05 else max(0.0, dur_sec - ttft)
            if denom <= 0.05:
                denom = dur_sec
            tps = round(out_tok / denom, 1) if (out_tok > 0 and denom > 0.05) else 0.0
            recent_calls.append(
                {
                    "conversation_id": str(c.get("cascadeId") or ""),
                    "step_index": int(c.get("stepIndex") or 0),
                    "model_label": str(c.get("modelLabel") or c.get("model") or ""),
                    "context_tokens": in_tok + cache_tok,
                    "output_tokens": out_tok,
                    "tokens_per_sec": tps,
                    "ttft_sec": round(ttft, 2),
                    "cost_usd": round(float(c.get("costUSD") or 0.0), 4),
                    "created_at": str(c.get("created_at") or ""),
                }
            )

        return {
            "ok": True,
            "quota": quota,
            "plan": plan_cfg,
            "windows": {
                "today": win_today,
                "last_7d": win_7d,
                "last_30d": win_30d,
                "all_time": win_all,
            },
            "heatmap": heatmap_days,
            "model_breakdown": model_breakdown,
            "recent_calls": recent_calls,
        }
