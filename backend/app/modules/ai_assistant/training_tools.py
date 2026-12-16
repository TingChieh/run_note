"""Read-only assistant tools over the owner's strength training log.

Handlers return raw dicts; `privacy.sanitize_tool_output` rebuilds each one from an explicit
allowlist before anything reaches the model. Workout titles and notes are never read here.
"""

from datetime import timedelta
from typing import Any

from sqlalchemy import select

from app.modules.strength import service as strength_service
from app.modules.strength.model import StrengthExercise


def _num(value) -> str | None:
    return None if value is None else format(value, "f")


def _set_line(item) -> dict[str, Any]:
    return {
        "reps": item.reps,
        "weight_kg": _num(item.weight_kg),
        "duration_seconds": item.duration_seconds,
        "rpe": _num(item.rpe),
        "is_warmup": item.is_warmup,
    }


def _find_exercise(db, owner, needle: str) -> tuple[StrengthExercise | None, list[str]]:
    rows = db.scalars(
        select(StrengthExercise)
        .where(StrengthExercise.user_id == owner)
        .order_by(StrengthExercise.name)
    ).all()
    wanted = needle.strip().lower()
    exact = [row for row in rows if row.name.lower() == wanted]
    if exact:
        return exact[0], []
    partial = [row for row in rows if wanted in row.name.lower()]
    if len(partial) == 1:
        return partial[0], []
    return None, [row.name for row in (partial or rows)][:20]


def run_strength_summary(db, ctx, args) -> dict[str, Any]:
    last_day = args.date_to - timedelta(days=1)
    summary = strength_service.strength_summary(db, ctx.owner_id, args.date_from, last_day)
    return {
        "date_from": args.date_from.isoformat(),
        "date_to": args.date_to.isoformat(),
        "workout_count": summary.workout_count,
        "working_set_count": summary.working_set_count,
        "volume_kg": _num(summary.volume_kg),
        "muscle_groups": [
            {
                "muscle_group": item.muscle_group,
                "working_set_count": item.working_set_count,
                "volume_kg": _num(item.volume_kg),
            }
            for item in summary.muscle_groups
        ],
        "exercises": [
            {
                "exercise": item.exercise.name,
                "muscle_group": item.exercise.muscle_group,
                "workout_count": item.workout_count,
                "working_set_count": item.working_set_count,
                "volume_kg": _num(item.volume_kg),
                "best_e1rm_kg": _num(item.best_e1rm_kg),
            }
            for item in summary.exercises
        ],
        "weeks": [
            {
                "week_start": item.week_start.isoformat(),
                "workout_count": item.workout_count,
                "working_set_count": item.working_set_count,
                "volume_kg": _num(item.volume_kg),
            }
            for item in summary.weeks
        ],
    }


def run_exercise_history(db, ctx, args) -> dict[str, Any]:
    exercise, candidates = _find_exercise(db, ctx.owner_id, args.exercise)
    if exercise is None:
        return {"found": False, "candidates": candidates}
    history = strength_service.exercise_history(db, ctx.owner_id, exercise.id, args.limit)
    records = history.records
    return {
        "found": True,
        "exercise": exercise.name,
        "muscle_group": exercise.muscle_group,
        "measure": exercise.measure,
        "workout_count": history.exercise.workout_count,
        "records": {
            "max_weight_kg": _num(records.max_weight_kg),
            "best_e1rm_kg": _num(records.best_e1rm_kg),
            "best_set_volume_kg": _num(records.best_set_volume_kg),
            "max_reps": records.max_reps,
            "max_duration_seconds": records.max_duration_seconds,
        },
        "sessions": [
            {
                "workout_date": session.workout_date.isoformat(),
                "volume_kg": _num(session.volume_kg),
                "best_e1rm_kg": _num(session.best_e1rm_kg),
                "sets": [_set_line(item) for item in session.sets],
            }
            for session in history.sessions
        ],
    }


def run_search_strength_workouts(db, ctx, args) -> dict[str, Any]:
    exercise_id = None
    if args.exercise:
        exercise, candidates = _find_exercise(db, ctx.owner_id, args.exercise)
        if exercise is None:
            return {"found": False, "candidates": candidates}
        exercise_id = exercise.id
    last_day = args.date_to - timedelta(days=1) if args.date_to else None
    listing = strength_service.list_workouts(
        db, ctx.owner_id, args.date_from, last_day, exercise_id, args.limit, 0
    )
    workouts = []
    for item in listing.items:
        detail = strength_service.workout_detail(db, ctx.owner_id, item.id)
        workouts.append(
            {
                "workout_date": detail.workout_date.isoformat(),
                "perceived_effort": detail.perceived_effort,
                "working_set_count": detail.working_set_count,
                "volume_kg": _num(detail.volume_kg),
                "exercises": [
                    {
                        "exercise": entry.exercise.name,
                        "muscle_group": entry.exercise.muscle_group,
                        "new_records": list(entry.new_records),
                        "sets": [_set_line(row) for row in entry.sets],
                    }
                    for entry in detail.exercises
                ],
            }
        )
    return {"found": True, "total": listing.total, "workouts": workouts}
