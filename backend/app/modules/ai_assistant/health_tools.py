"""The assistant's only read path into Health Connect daily summaries (AGENTS.md section 8).

Only the owner's own assistant, after consent `ai-assistant-v2`, reads these per-day
aggregates; raw samples and GPS are never stored in the first place.
"""

from typing import Any

from sqlalchemy import func, select

from app.modules.health_sync.model import HealthDailySummary


def _num(value) -> str:
    return format(value, "f")


HEALTH_FIELDS = (
    "steps",
    "active_calories_kcal",
    "resting_heart_rate_bpm",
    "avg_heart_rate_bpm",
    "sleep_minutes",
    "sleep_deep_minutes",
    "sleep_rem_minutes",
    "sleep_light_minutes",
    "sleep_awake_minutes",
    "hrv_rmssd_ms",
    "oxygen_saturation_pct",
    "vo2_max_ml_kg_min",
    "weight_kg",
    "body_fat_pct",
)


def run_daily_health(db, ctx, args) -> dict[str, Any]:
    rows = db.scalars(
        select(HealthDailySummary)
        .where(
            HealthDailySummary.user_id == ctx.owner_id,
            HealthDailySummary.summary_date >= args.date_from,
            HealthDailySummary.summary_date < args.date_to,
        )
        .order_by(HealthDailySummary.summary_date)
    ).all()
    days = []
    for row in rows:
        day = {"date": row.summary_date.isoformat()}
        for field in HEALTH_FIELDS:
            value = getattr(row, field)
            if value is not None:
                day[field] = value if isinstance(value, int) else _num(value)
        days.append(day)
    synced = db.scalar(
        select(func.count())
        .select_from(HealthDailySummary)
        .where(HealthDailySummary.user_id == ctx.owner_id)
    )
    return {
        "date_from": args.date_from.isoformat(),
        "date_to": args.date_to.isoformat(),
        "has_any_health_data": bool(synced),
        "days": days,
    }
