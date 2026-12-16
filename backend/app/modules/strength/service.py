"""Strength-training log rules: ownership, exercise library, workouts, templates, and metrics.

Writes take the owner row lock (lock_owner) to serialise one user's edits, but do not bump
`activity_data_version`: that counter drives footprint snapshot rebuilds, which strength
workouts never affect.
"""

import hashlib
import json
from collections import defaultdict
from datetime import date, datetime, timedelta
from decimal import Decimal
from uuid import UUID
from zoneinfo import ZoneInfo

from sqlalchemy import and_, delete, func, select, tuple_

from app.core.errors import ApiError
from app.modules.activities.service import lock_owner
from app.modules.strength import catalog
from app.modules.strength.metrics import (
    Bests,
    SetValues,
    bests,
    estimated_1rm,
    new_records,
    set_volume,
)
from app.modules.strength.model import (
    StrengthExercise,
    StrengthSet,
    StrengthTemplate,
    StrengthTemplateSet,
    StrengthWorkout,
)
from app.modules.strength.schema import (
    MAX_TEMPLATES,
    ExerciseEntryInput,
    ExerciseHistory,
    ExerciseInput,
    ExerciseList,
    ExercisePatch,
    ExerciseRecords,
    ExerciseRef,
    ExerciseSession,
    ExerciseSuggestion,
    ExerciseTotal,
    ExerciseView,
    MuscleGroupTotal,
    SetView,
    StrengthSummary,
    TemplateExerciseView,
    TemplateInput,
    TemplateList,
    TemplateSetView,
    TemplateView,
    WeekTotal,
    WorkoutExerciseView,
    WorkoutInput,
    WorkoutList,
    WorkoutPatch,
    WorkoutSummary,
    WorkoutView,
)

SUMMARY_MAX_DAYS = 366
SUMMARY_TOP_EXERCISES = 20
SUMMARY_NAMES = 6
SUGGESTION_LIMIT = 20


def workout_not_found():
    return ApiError(404, "RESOURCE_NOT_FOUND", "训练记录不存在")


def exercise_not_found():
    return ApiError(404, "RESOURCE_NOT_FOUND", "动作不存在")


def owned_workout(db, owner: UUID, identifier: UUID) -> StrengthWorkout:
    workout = db.scalar(
        select(StrengthWorkout).where(
            StrengthWorkout.id == identifier, StrengthWorkout.user_id == owner
        )
    )
    if workout is None:
        raise workout_not_found()
    return workout


def owned_exercise(db, owner: UUID, identifier: UUID) -> StrengthExercise:
    exercise = db.scalar(
        select(StrengthExercise).where(
            StrengthExercise.id == identifier, StrengthExercise.user_id == owner
        )
    )
    if exercise is None:
        raise exercise_not_found()
    return exercise


def _values(row: StrengthSet) -> SetValues:
    return SetValues(row.reps, row.weight_kg, row.duration_seconds, row.is_warmup)


def _set_view(row: StrengthSet) -> SetView:
    values = _values(row)
    return SetView(
        id=row.id,
        set_index=row.set_index,
        reps=row.reps,
        weight_kg=row.weight_kg,
        duration_seconds=row.duration_seconds,
        rpe=row.rpe,
        is_warmup=row.is_warmup,
        volume_kg=set_volume(values),
        estimated_1rm_kg=estimated_1rm(values),
    )


def _ref(exercise: StrengthExercise) -> ExerciseRef:
    return ExerciseRef(
        id=exercise.id,
        name=exercise.name,
        muscle_group=exercise.muscle_group,
        equipment=exercise.equipment,
        measure=exercise.measure,
    )


def _local_title(reference: datetime, timezone: str) -> str:
    hour = reference.astimezone(ZoneInfo(timezone)).hour
    if 5 <= hour < 11:
        period = "晨间"
    elif 11 <= hour < 14:
        period = "午间"
    elif 14 <= hour < 18:
        period = "午后"
    elif 18 <= hour < 22:
        period = "晚间"
    else:
        period = "夜间"
    return f"{period}力量训练"


# --- exercise library -------------------------------------------------------------------------


def _name_taken(db, owner: UUID, name: str, exclude: UUID | None = None) -> bool:
    query = select(StrengthExercise.id).where(
        StrengthExercise.user_id == owner, func.lower(StrengthExercise.name) == func.lower(name)
    )
    if exclude is not None:
        query = query.where(StrengthExercise.id != exclude)
    return db.scalar(query.limit(1)) is not None


def _usage_query(owner: UUID):
    workout_count = func.count(func.distinct(StrengthSet.workout_id))
    last_used = func.max(StrengthWorkout.workout_date).label("last_used")
    query = (
        select(StrengthExercise, workout_count, last_used)
        .outerjoin(
            StrengthSet,
            and_(
                StrengthSet.exercise_id == StrengthExercise.id,
                StrengthSet.user_id == StrengthExercise.user_id,
            ),
        )
        .outerjoin(
            StrengthWorkout,
            and_(
                StrengthWorkout.id == StrengthSet.workout_id,
                StrengthWorkout.user_id == StrengthSet.user_id,
            ),
        )
        .where(StrengthExercise.user_id == owner)
        .group_by(StrengthExercise.id)
    )
    return query, last_used


def _exercise_view(row) -> ExerciseView:
    exercise, workout_count, last_used = row
    return ExerciseView(
        **_ref(exercise).model_dump(),
        archived=exercise.archived_at is not None,
        workout_count=workout_count,
        last_used_on=last_used,
        created_at=exercise.created_at,
    )


def exercise_detail(db, owner: UUID, identifier: UUID) -> ExerciseView:
    query, _ = _usage_query(owner)
    row = db.execute(query.where(StrengthExercise.id == identifier)).one_or_none()
    if row is None:
        raise exercise_not_found()
    return _exercise_view(row)


def _contains(column, needle: str):
    escaped = needle.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
    return column.ilike(f"%{escaped}%", escape="\\")


def list_exercises(
    db, owner: UUID, status: str, q: str | None, limit: int, offset: int
) -> ExerciseList:
    filters = []
    if status == "active":
        filters.append(StrengthExercise.archived_at.is_(None))
    elif status == "archived":
        filters.append(StrengthExercise.archived_at.is_not(None))
    if q:
        filters.append(_contains(StrengthExercise.name, q))
    query, last_used = _usage_query(owner)
    rows = db.execute(
        query.where(*filters)
        .order_by(
            last_used.desc().nulls_last(), func.lower(StrengthExercise.name), StrengthExercise.id
        )
        .limit(limit)
        .offset(offset)
    )
    total = db.scalar(
        select(func.count())
        .select_from(StrengthExercise)
        .where(StrengthExercise.user_id == owner, *filters)
    )
    return ExerciseList(
        items=[_exercise_view(row) for row in rows], total=total, limit=limit, offset=offset
    )


def suggestions(db, owner: UUID, q: str | None) -> list[ExerciseSuggestion]:
    """Owner's active exercises (recent first), then built-in names they have not logged yet.

    Unfiltered calls (initial preload) return all unused built-in presets in addition to the
    owner's top recent exercises so clients know every built-in measure; filtered calls cap at
    SUGGESTION_LIMIT.
    """
    own = list_exercises(db, owner, "active", q, SUGGESTION_LIMIT, 0).items
    items = [
        ExerciseSuggestion(
            exercise_id=item.id,
            name=item.name,
            muscle_group=item.muscle_group,
            equipment=item.equipment,
            measure=item.measure,
        )
        for item in own
    ]
    needle = (q or "").lower()
    if needle and len(items) >= SUGGESTION_LIMIT:
        return items
    known = set(
        db.scalars(
            select(func.lower(StrengthExercise.name)).where(StrengthExercise.user_id == owner)
        )
    )
    for entry in catalog.CATALOG:
        if needle and len(items) >= SUGGESTION_LIMIT:
            break
        if entry.name.lower() in known or needle not in entry.name.lower():
            continue
        items.append(ExerciseSuggestion(exercise_id=None, **entry._asdict()))
    return items


def create_exercise(db, owner: UUID, payload: ExerciseInput, now: datetime) -> ExerciseView:
    lock_owner(db, owner)
    if _name_taken(db, owner, payload.name):
        raise ApiError(409, "EXERCISE_NAME_TAKEN", "动作库中已有同名动作")
    exercise = StrengthExercise(
        user_id=owner, created_at=now, updated_at=now, **payload.model_dump()
    )
    db.add(exercise)
    db.flush()
    return exercise_detail(db, owner, exercise.id)


def _has_sets(db, owner: UUID, exercise_id: UUID) -> bool:
    """Whether a logged or a planned (template) set uses the exercise."""
    return any(
        db.scalar(
            select(model.id)
            .where(model.user_id == owner, model.exercise_id == exercise_id)
            .limit(1)
        )
        is not None
        for model in (StrengthSet, StrengthTemplateSet)
    )


def update_exercise(
    db, owner: UUID, identifier: UUID, payload: ExercisePatch, now: datetime
) -> ExerciseView:
    lock_owner(db, owner)
    exercise = owned_exercise(db, owner, identifier)
    changes = payload.model_dump(exclude_unset=True)
    archived = changes.pop("archived", None)
    if "name" in changes and _name_taken(db, owner, changes["name"], exclude=exercise.id):
        raise ApiError(409, "EXERCISE_NAME_TAKEN", "动作库中已有同名动作")
    if (
        "measure" in changes
        and changes["measure"] != exercise.measure
        and _has_sets(db, owner, exercise.id)
    ):
        raise ApiError(409, "EXERCISE_MEASURE_LOCKED", "该动作已有训练记录或模板，不能更改计量方式")
    for field, value in changes.items():
        setattr(exercise, field, value)
    if archived is True and exercise.archived_at is None:
        exercise.archived_at = now
    elif archived is False:
        exercise.archived_at = None
    exercise.updated_at = now
    db.flush()
    return exercise_detail(db, owner, identifier)


def delete_exercise(db, owner: UUID, identifier: UUID) -> None:
    lock_owner(db, owner)
    exercise = owned_exercise(db, owner, identifier)
    if _has_sets(db, owner, exercise.id):
        raise ApiError(409, "EXERCISE_IN_USE", "已有训练记录或模板使用该动作，请改为归档")
    db.delete(exercise)
    db.flush()


def resolve_exercise(db, owner: UUID, entry: ExerciseEntryInput, now: datetime) -> StrengthExercise:
    """Find the entry's exercise; a new name joins the library, an archived one is revived."""
    if entry.exercise_id is not None:
        existing = owned_exercise(db, owner, entry.exercise_id)
        if existing.archived_at is not None:
            existing.archived_at = None
            existing.updated_at = now
        return existing
    existing = db.scalar(
        select(StrengthExercise).where(
            StrengthExercise.user_id == owner,
            func.lower(StrengthExercise.name) == func.lower(entry.name),
        )
    )
    if existing is not None:
        if existing.archived_at is not None:
            existing.archived_at = None
            existing.updated_at = now
        return existing
    preset = catalog.BY_NAME.get(entry.name.lower())
    exercise = StrengthExercise(
        user_id=owner,
        name=entry.name,
        muscle_group=entry.muscle_group or (preset.muscle_group if preset else "other"),
        equipment=entry.equipment or (preset.equipment if preset else "other"),
        measure=entry.measure or (preset.measure if preset else "weight_reps"),
        created_at=now,
        updated_at=now,
    )
    db.add(exercise)
    db.flush()
    return exercise


# --- workouts ---------------------------------------------------------------------------------


def _invalid_set(entry_index: int, set_index: int, reason: str) -> ApiError:
    return ApiError(
        422,
        "STRENGTH_SET_INVALID",
        f"第 {entry_index + 1} 个动作的第 {set_index + 1} 组：{reason}",
        details=[{"field": f"exercises.{entry_index}.sets.{set_index}", "reason": reason}],
    )


def _check_set(measure: str, item, entry_index: int, set_index: int) -> None:
    if measure in ("weight_reps", "reps") and item.reps is None:
        raise _invalid_set(entry_index, set_index, "需要填写次数")
    if measure in ("weight_reps", "reps") and item.duration_seconds is not None:
        raise _invalid_set(entry_index, set_index, "按次数计的动作不记录时长")
    if measure == "reps" and item.weight_kg is not None:
        raise _invalid_set(entry_index, set_index, "徒手动作不记录重量，负重请改用“负重×次数”")
    if measure == "duration" and item.duration_seconds is None:
        raise _invalid_set(entry_index, set_index, "需要填写时长")
    if measure == "duration" and item.reps is not None:
        raise _invalid_set(entry_index, set_index, "计时动作不记录次数")


def _write_sets(
    db, owner: UUID, workout_id: UUID, entries: list[ExerciseEntryInput], now: datetime
) -> None:
    for order, entry in enumerate(entries):
        exercise = resolve_exercise(db, owner, entry, now)
        for index, item in enumerate(entry.sets):
            _check_set(exercise.measure, item, order, index)
            db.add(
                StrengthSet(
                    user_id=owner,
                    workout_id=workout_id,
                    exercise_id=exercise.id,
                    exercise_order=order,
                    set_index=index,
                    reps=item.reps,
                    weight_kg=item.weight_kg,
                    duration_seconds=item.duration_seconds,
                    rpe=item.rpe,
                    is_warmup=item.is_warmup,
                )
            )
    db.flush()


def _payload_hash(payload: WorkoutInput) -> str:
    canonical = json.dumps(
        payload.model_dump(mode="json", exclude={"expected_owner_id"}),
        sort_keys=True,
        separators=(",", ":"),
        ensure_ascii=False,
    )
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()


def create_workout(
    db, owner: UUID, payload: WorkoutInput, now: datetime, *, idempotency_key: UUID | None = None
) -> tuple[WorkoutView, bool]:
    """Create a workout with all its sets; an `Idempotency-Key` replay returns (view, True)."""
    if payload.expected_owner_id is not None and payload.expected_owner_id != owner:
        raise ApiError(409, "ACCOUNT_MISMATCH", "当前登录账号已变更，已取消保存以防记录归属错误")
    user = lock_owner(db, owner)
    if user is None:
        raise ApiError(401, "AUTH_REQUIRED", "请先登录")
    digest = _payload_hash(payload) if idempotency_key is not None else None
    if idempotency_key is not None:
        existing = db.scalar(
            select(StrengthWorkout).where(
                StrengthWorkout.user_id == owner,
                StrengthWorkout.idempotency_key == idempotency_key,
            )
        )
        if existing is not None:
            if existing.idempotency_hash != digest:
                raise ApiError(409, "IDEMPOTENCY_CONFLICT", "该请求标识已用于其他训练记录")
            return workout_detail(db, owner, existing.id), True

    timezone = payload.timezone or user.timezone
    reference = payload.started_at or now
    workout_date = payload.workout_date or reference.astimezone(ZoneInfo(timezone)).date()
    if not 1900 <= workout_date.year <= 2100:
        raise ApiError(422, "STRENGTH_DATE_INVALID", "训练日期需在 1900–2100 年之间")
    workout = StrengthWorkout(
        user_id=owner,
        title=payload.title or _local_title(reference, timezone),
        notes=payload.notes,
        workout_date=workout_date,
        timezone=timezone,
        started_at=payload.started_at,
        ended_at=payload.ended_at,
        perceived_effort=payload.perceived_effort,
        idempotency_key=idempotency_key,
        idempotency_hash=digest,
        created_at=now,
        updated_at=now,
    )
    db.add(workout)
    db.flush()
    _write_sets(db, owner, workout.id, payload.exercises, now)
    return workout_detail(db, owner, workout.id), False


def update_workout(
    db, owner: UUID, identifier: UUID, payload: WorkoutPatch, now: datetime
) -> WorkoutView:
    lock_owner(db, owner)
    workout = owned_workout(db, owner, identifier)
    for field, value in payload.model_dump(exclude_unset=True).items():
        setattr(workout, field, value)
    if workout.started_at and workout.ended_at and workout.ended_at < workout.started_at:
        raise ApiError(422, "STRENGTH_TIME_ORDER", "结束时间不能早于开始时间")
    workout.updated_at = now
    db.flush()
    return workout_detail(db, owner, identifier)


def replace_sets(
    db, owner: UUID, identifier: UUID, entries: list[ExerciseEntryInput], now: datetime
) -> WorkoutView:
    """Replace every set at once, so a client never leaves a half-edited workout behind."""
    lock_owner(db, owner)
    workout = owned_workout(db, owner, identifier)
    db.execute(
        delete(StrengthSet).where(
            StrengthSet.user_id == owner, StrengthSet.workout_id == workout.id
        )
    )
    db.flush()
    _write_sets(db, owner, workout.id, entries, now)
    workout.updated_at = now
    db.flush()
    return workout_detail(db, owner, identifier)


def delete_workout(db, owner: UUID, identifier: UUID) -> None:
    lock_owner(db, owner)
    db.delete(owned_workout(db, owner, identifier))
    db.flush()


def _sets_with_exercises(db, owner: UUID, *filters):
    return db.execute(
        select(StrengthSet, StrengthExercise)
        .join(
            StrengthExercise,
            and_(
                StrengthExercise.id == StrengthSet.exercise_id,
                StrengthExercise.user_id == StrengthSet.user_id,
            ),
        )
        .where(StrengthSet.user_id == owner, *filters)
        .order_by(StrengthSet.workout_id, StrengthSet.exercise_order, StrengthSet.set_index)
    ).all()


def _previous_bests(db, owner: UUID, workout: StrengthWorkout, exercise_ids) -> dict[UUID, Bests]:
    """Bests per exercise over every workout logged before this one (date, then creation)."""
    if not exercise_ids:
        return {}
    rows = db.scalars(
        select(StrengthSet)
        .join(
            StrengthWorkout,
            and_(
                StrengthWorkout.id == StrengthSet.workout_id,
                StrengthWorkout.user_id == StrengthSet.user_id,
            ),
        )
        .where(
            StrengthSet.user_id == owner,
            StrengthSet.exercise_id.in_(exercise_ids),
            tuple_(StrengthWorkout.workout_date, StrengthWorkout.created_at, StrengthWorkout.id)
            < tuple_(workout.workout_date, workout.created_at, workout.id),
        )
    )
    grouped: dict[UUID, list[SetValues]] = defaultdict(list)
    for row in rows:
        grouped[row.exercise_id].append(_values(row))
    return {exercise_id: bests(values) for exercise_id, values in grouped.items()}


def _summary(workout: StrengthWorkout, rows) -> WorkoutSummary:
    orders, names, working, volume = set(), [], 0, Decimal(0)
    for item, exercise in rows:
        orders.add(item.exercise_order)
        if exercise.name not in names:
            names.append(exercise.name)
        if not item.is_warmup:
            working += 1
        volume += set_volume(_values(item))
    return WorkoutSummary(
        id=workout.id,
        title=workout.title,
        workout_date=workout.workout_date,
        timezone=workout.timezone,
        started_at=workout.started_at,
        ended_at=workout.ended_at,
        perceived_effort=workout.perceived_effort,
        exercise_count=len(orders),
        working_set_count=working,
        volume_kg=volume,
        exercise_names=names[:SUMMARY_NAMES],
        created_at=workout.created_at,
        updated_at=workout.updated_at,
    )


def workout_detail(db, owner: UUID, identifier: UUID) -> WorkoutView:
    workout = owned_workout(db, owner, identifier)
    rows = _sets_with_exercises(db, owner, StrengthSet.workout_id == workout.id)
    previous = _previous_bests(db, owner, workout, {exercise.id for _, exercise in rows})
    entries = []
    for _, group in _group_by_order(rows):
        exercise = group[0][1]
        values = [_values(item) for item, _ in group]
        current = bests(values)
        entries.append(
            WorkoutExerciseView(
                exercise=_ref(exercise),
                sets=[_set_view(item) for item, _ in group],
                working_set_count=sum(not v.is_warmup for v in values),
                volume_kg=sum((set_volume(v) for v in values), Decimal(0)),
                best_e1rm_kg=current.best_e1rm_kg,
                new_records=new_records(exercise.measure, current, previous.get(exercise.id)),
            )
        )
    return WorkoutView(
        **_summary(workout, rows).model_dump(), notes=workout.notes, exercises=entries
    )


def _group_by_order(rows):
    groups: dict[int, list] = {}
    for item, exercise in rows:
        groups.setdefault(item.exercise_order, []).append((item, exercise))
    return sorted(groups.items())


def list_workouts(
    db,
    owner: UUID,
    start: date | None,
    end: date | None,
    exercise_id: UUID | None,
    limit: int,
    offset: int,
) -> WorkoutList:
    filters = [StrengthWorkout.user_id == owner]
    if start is not None:
        filters.append(StrengthWorkout.workout_date >= start)
    if end is not None:
        filters.append(StrengthWorkout.workout_date <= end)
    if exercise_id is not None:
        filters.append(
            StrengthWorkout.id.in_(
                select(StrengthSet.workout_id).where(
                    StrengthSet.user_id == owner, StrengthSet.exercise_id == exercise_id
                )
            )
        )
    workouts = db.scalars(
        select(StrengthWorkout)
        .where(*filters)
        .order_by(
            StrengthWorkout.workout_date.desc(),
            StrengthWorkout.created_at.desc(),
            StrengthWorkout.id.desc(),
        )
        .limit(limit)
        .offset(offset)
    ).all()
    total = db.scalar(select(func.count()).select_from(StrengthWorkout).where(*filters))
    rows_by_workout = defaultdict(list)
    if workouts:
        ids = [workout.id for workout in workouts]
        for item, exercise in _sets_with_exercises(db, owner, StrengthSet.workout_id.in_(ids)):
            rows_by_workout[item.workout_id].append((item, exercise))
    return WorkoutList(
        items=[_summary(workout, rows_by_workout[workout.id]) for workout in workouts],
        total=total,
        limit=limit,
        offset=offset,
    )


# --- history and summaries ---------------------------------------------------------------------


def exercise_history(db, owner: UUID, identifier: UUID, limit: int) -> ExerciseHistory:
    exercise = exercise_detail(db, owner, identifier)
    rows = db.execute(
        select(StrengthSet, StrengthWorkout.workout_date)
        .join(
            StrengthWorkout,
            and_(
                StrengthWorkout.id == StrengthSet.workout_id,
                StrengthWorkout.user_id == StrengthSet.user_id,
            ),
        )
        .where(StrengthSet.user_id == owner, StrengthSet.exercise_id == identifier)
        .order_by(
            StrengthWorkout.workout_date.desc(),
            StrengthWorkout.created_at.desc(),
            StrengthWorkout.id.desc(),
            StrengthSet.exercise_order,
            StrengthSet.set_index,
        )
    ).all()
    overall = bests([_values(item) for item, _ in rows])
    sessions: list[ExerciseSession] = []
    by_workout: dict[UUID, ExerciseSession] = {}
    for item, workout_date in rows:
        session = by_workout.get(item.workout_id)
        if session is None:
            if len(sessions) >= limit:
                continue
            session = ExerciseSession(
                workout_id=item.workout_id,
                workout_date=workout_date,
                sets=[],
                volume_kg=Decimal(0),
                best_e1rm_kg=None,
            )
            by_workout[item.workout_id] = session
            sessions.append(session)
        session.sets.append(_set_view(item))
    for session in sessions:
        values = [
            SetValues(s.reps, s.weight_kg, s.duration_seconds, s.is_warmup) for s in session.sets
        ]
        session.volume_kg = sum((set_volume(v) for v in values), Decimal(0))
        session.best_e1rm_kg = bests(values).best_e1rm_kg
    return ExerciseHistory(
        exercise=exercise,
        records=ExerciseRecords(**overall.__dict__),
        sessions=sessions,
    )


def strength_summary(db, owner: UUID, start: date, end: date) -> StrengthSummary:
    if end < start or (end - start).days >= SUMMARY_MAX_DAYS:
        raise ApiError(422, "STRENGTH_RANGE_INVALID", f"统计区间需在 1–{SUMMARY_MAX_DAYS} 天之间")
    workout_dates = dict(
        db.execute(
            select(StrengthWorkout.id, StrengthWorkout.workout_date).where(
                StrengthWorkout.user_id == owner,
                StrengthWorkout.workout_date >= start,
                StrengthWorkout.workout_date <= end,
            )
        ).all()
    )
    rows = (
        db.execute(
            select(StrengthSet, StrengthExercise)
            .join(
                StrengthWorkout,
                and_(
                    StrengthWorkout.id == StrengthSet.workout_id,
                    StrengthWorkout.user_id == StrengthSet.user_id,
                ),
            )
            .join(
                StrengthExercise,
                and_(
                    StrengthExercise.id == StrengthSet.exercise_id,
                    StrengthExercise.user_id == StrengthSet.user_id,
                ),
            )
            .where(
                StrengthSet.user_id == owner,
                StrengthWorkout.workout_date >= start,
                StrengthWorkout.workout_date <= end,
            )
            .order_by(StrengthSet.workout_id, StrengthSet.exercise_order, StrengthSet.set_index)
        ).all()
        if workout_dates
        else []
    )
    total_sets, total_volume = 0, Decimal(0)
    muscles: dict[str, list] = defaultdict(lambda: [0, Decimal(0)])
    exercises: dict[UUID, dict] = {}
    weeks: dict[date, dict] = {}
    for workout_id, day in workout_dates.items():
        week = weeks.setdefault(
            day - timedelta(days=day.weekday()),
            {"workouts": set(), "sets": 0, "volume": Decimal(0)},
        )
        week["workouts"].add(workout_id)
    for item, exercise in rows:
        values = _values(item)
        volume = set_volume(values)
        working = 0 if item.is_warmup else 1
        total_sets += working
        total_volume += volume
        muscles[exercise.muscle_group][0] += working
        muscles[exercise.muscle_group][1] += volume
        entry = exercises.setdefault(
            exercise.id,
            {"ref": _ref(exercise), "workouts": set(), "sets": 0, "volume": Decimal(0), "v": []},
        )
        entry["workouts"].add(item.workout_id)
        entry["sets"] += working
        entry["volume"] += volume
        entry["v"].append(values)
        day = workout_dates[item.workout_id]
        week = weeks[day - timedelta(days=day.weekday())]
        week["sets"] += working
        week["volume"] += volume
    ranked = sorted(exercises.values(), key=lambda e: (-e["sets"], -e["volume"], e["ref"].name))[
        :SUMMARY_TOP_EXERCISES
    ]
    return StrengthSummary(
        start=start,
        end=end,
        workout_count=len(workout_dates),
        working_set_count=total_sets,
        volume_kg=total_volume,
        muscle_groups=[
            MuscleGroupTotal(muscle_group=group, working_set_count=sets, volume_kg=volume)
            for group, (sets, volume) in sorted(
                muscles.items(), key=lambda kv: (-kv[1][0], -kv[1][1], kv[0])
            )
        ],
        exercises=[
            ExerciseTotal(
                exercise=e["ref"],
                workout_count=len(e["workouts"]),
                working_set_count=e["sets"],
                volume_kg=e["volume"],
                best_e1rm_kg=bests(e["v"]).best_e1rm_kg,
            )
            for e in ranked
        ],
        weeks=[
            WeekTotal(
                week_start=week_start,
                workout_count=len(w["workouts"]),
                working_set_count=w["sets"],
                volume_kg=w["volume"],
            )
            for week_start, w in sorted(weeks.items())
        ],
    )


# --- templates --------------------------------------------------------------------------------


def template_not_found():
    return ApiError(404, "RESOURCE_NOT_FOUND", "训练模板不存在")


def owned_template(db, owner: UUID, identifier: UUID) -> StrengthTemplate:
    template = db.scalar(
        select(StrengthTemplate).where(
            StrengthTemplate.id == identifier, StrengthTemplate.user_id == owner
        )
    )
    if template is None:
        raise template_not_found()
    return template


def _template_name_taken(db, owner: UUID, name: str, exclude: UUID | None = None) -> bool:
    query = select(StrengthTemplate.id).where(
        StrengthTemplate.user_id == owner,
        func.lower(StrengthTemplate.name) == func.lower(name),
    )
    if exclude is not None:
        query = query.where(StrengthTemplate.id != exclude)
    return db.scalar(query.limit(1)) is not None


def _write_template_sets(
    db, owner: UUID, template_id: UUID, entries: list[ExerciseEntryInput], now: datetime
) -> None:
    for order, entry in enumerate(entries):
        exercise = resolve_exercise(db, owner, entry, now)
        for index, item in enumerate(entry.sets):
            _check_set(exercise.measure, item, order, index)
            db.add(
                StrengthTemplateSet(
                    user_id=owner,
                    template_id=template_id,
                    exercise_id=exercise.id,
                    exercise_order=order,
                    set_index=index,
                    reps=item.reps,
                    weight_kg=item.weight_kg,
                    duration_seconds=item.duration_seconds,
                    is_warmup=item.is_warmup,
                )
            )
    db.flush()


def _template_views(db, owner: UUID, templates: list[StrengthTemplate]) -> list[TemplateView]:
    rows = db.execute(
        select(StrengthTemplateSet, StrengthExercise)
        .join(
            StrengthExercise,
            and_(
                StrengthExercise.id == StrengthTemplateSet.exercise_id,
                StrengthExercise.user_id == StrengthTemplateSet.user_id,
            ),
        )
        .where(
            StrengthTemplateSet.user_id == owner,
            StrengthTemplateSet.template_id.in_([item.id for item in templates]),
        )
        .order_by(StrengthTemplateSet.exercise_order, StrengthTemplateSet.set_index)
    ).all()
    grouped: dict[UUID, dict[int, TemplateExerciseView]] = defaultdict(dict)
    for item, exercise in rows:
        entries = grouped[item.template_id]
        entry = entries.get(item.exercise_order)
        if entry is None:
            entry = entries[item.exercise_order] = TemplateExerciseView(
                exercise=_ref(exercise), sets=[]
            )
        entry.sets.append(
            TemplateSetView(
                set_index=item.set_index,
                reps=item.reps,
                weight_kg=item.weight_kg,
                duration_seconds=item.duration_seconds,
                is_warmup=item.is_warmup,
            )
        )
    return [
        TemplateView(
            id=template.id,
            name=template.name,
            exercises=list(grouped[template.id].values()),
            created_at=template.created_at,
            updated_at=template.updated_at,
        )
        for template in templates
    ]


def template_detail(db, owner: UUID, identifier: UUID) -> TemplateView:
    return _template_views(db, owner, [owned_template(db, owner, identifier)])[0]


def list_templates(db, owner: UUID, limit: int, offset: int) -> TemplateList:
    total = db.scalar(
        select(func.count()).select_from(StrengthTemplate).where(StrengthTemplate.user_id == owner)
    )
    templates = db.scalars(
        select(StrengthTemplate)
        .where(StrengthTemplate.user_id == owner)
        .order_by(func.lower(StrengthTemplate.name), StrengthTemplate.id)
        .limit(limit)
        .offset(offset)
    ).all()
    items = _template_views(db, owner, list(templates)) if templates else []
    return TemplateList(items=items, total=total or 0, limit=limit, offset=offset)


def create_template(db, owner: UUID, payload: TemplateInput, now: datetime) -> TemplateView:
    lock_owner(db, owner)
    count = db.scalar(
        select(func.count()).select_from(StrengthTemplate).where(StrengthTemplate.user_id == owner)
    )
    if (count or 0) >= MAX_TEMPLATES:
        raise ApiError(409, "STRENGTH_TEMPLATE_LIMIT", f"最多保存 {MAX_TEMPLATES} 个训练模板")
    if _template_name_taken(db, owner, payload.name):
        raise ApiError(409, "STRENGTH_TEMPLATE_NAME_TAKEN", "已有同名训练模板")
    template = StrengthTemplate(user_id=owner, name=payload.name, created_at=now, updated_at=now)
    db.add(template)
    db.flush()
    _write_template_sets(db, owner, template.id, payload.exercises, now)
    return template_detail(db, owner, template.id)


def replace_template(
    db, owner: UUID, identifier: UUID, payload: TemplateInput, now: datetime
) -> TemplateView:
    """Rename and replace every planned set at once, like replace_sets for a workout."""
    lock_owner(db, owner)
    template = owned_template(db, owner, identifier)
    if _template_name_taken(db, owner, payload.name, exclude=template.id):
        raise ApiError(409, "STRENGTH_TEMPLATE_NAME_TAKEN", "已有同名训练模板")
    db.execute(
        delete(StrengthTemplateSet).where(
            StrengthTemplateSet.user_id == owner, StrengthTemplateSet.template_id == template.id
        )
    )
    db.flush()
    template.name = payload.name
    template.updated_at = now
    _write_template_sets(db, owner, template.id, payload.exercises, now)
    return template_detail(db, owner, identifier)


def delete_template(db, owner: UUID, identifier: UUID) -> None:
    lock_owner(db, owner)
    db.delete(owned_template(db, owner, identifier))
    db.flush()
