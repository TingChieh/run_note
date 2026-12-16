"""The assistant's only read path into the private wellbeing journal.

This is the single module outside `app/modules/wellbeing/` allowed to import it (AGENTS.md
section 8): only the owner's own assistant, after consent `ai-assistant-v2`, may read ratings,
sleep, symptom names with severity, and per-medication dose counts. Free-text notes, dose
amounts and times are never selected.
"""

from collections import defaultdict
from typing import Any

from sqlalchemy import func, select

from app.modules.users.model import User
from app.modules.wellbeing.model import DailyEntry, DoseEvent, SymptomEvent

RATINGS = ("mood", "anxiety", "energy", "focus", "functioning")


def run_wellbeing(db, ctx, args) -> dict[str, Any]:
    switches = db.execute(
        select(User.wellbeing_allowed, User.wellbeing_enabled).where(User.id == ctx.owner_id)
    ).one_or_none()
    if switches is None or not (switches[0] and switches[1]):
        return {
            "degraded": True,
            "reason": "wellbeing_disabled",
            "message": "身心健康日记未开启，无法读取身心健康记录。",
        }

    window = (args.date_from, args.date_to)
    entries = db.execute(
        select(
            DailyEntry.entry_date,
            *(getattr(DailyEntry, name) for name in RATINGS),
            DailyEntry.sleep_hours,
            DailyEntry.sleep_quality,
            DailyEntry.sleep_wakeups,
        ).where(
            DailyEntry.user_id == ctx.owner_id,
            DailyEntry.entry_date >= window[0],
            DailyEntry.entry_date < window[1],
        )
    ).all()
    symptoms = db.execute(
        select(SymptomEvent.entry_date, SymptomEvent.symptom, SymptomEvent.severity)
        .where(
            SymptomEvent.user_id == ctx.owner_id,
            SymptomEvent.entry_date >= window[0],
            SymptomEvent.entry_date < window[1],
        )
        .order_by(SymptomEvent.entry_date, SymptomEvent.symptom)
    ).all()
    doses = db.execute(
        select(
            DoseEvent.entry_date,
            DoseEvent.medication_name,
            DoseEvent.regimen,
            func.count(),
        )
        .where(
            DoseEvent.user_id == ctx.owner_id,
            DoseEvent.entry_date >= window[0],
            DoseEvent.entry_date < window[1],
        )
        .group_by(DoseEvent.entry_date, DoseEvent.medication_name, DoseEvent.regimen)
        .order_by(DoseEvent.entry_date, DoseEvent.medication_name)
    ).all()

    days: dict[str, dict[str, Any]] = defaultdict(dict)
    for row in entries:
        entry_data: dict[str, Any] = {}
        for name in (*RATINGS, "sleep_quality", "sleep_wakeups"):
            value = getattr(row, name)
            if value is not None:
                entry_data[name] = value
        if row.sleep_hours is not None:
            entry_data["sleep_hours"] = format(row.sleep_hours, "f")
        if entry_data:
            days[row.entry_date.isoformat()].update(entry_data)
    for entry_date, symptom, severity in symptoms:
        days[entry_date.isoformat()].setdefault("symptoms", []).append(
            {"name": symptom, "severity": severity}
        )
    for entry_date, medication, regimen, count in doses:
        days[entry_date.isoformat()].setdefault("medications", []).append(
            {"name": medication, "regimen": regimen, "doses": int(count)}
        )
    return {
        "date_from": args.date_from.isoformat(),
        "date_to": args.date_to.isoformat(),
        "scale": "0-10",
        "days": [{"date": key, **days[key]} for key in sorted(days)],
    }
