import base64
import hashlib
import json
from calendar import monthrange
from datetime import date, datetime
from decimal import Decimal
from itertools import groupby
from uuid import UUID
from zoneinfo import ZoneInfo

from sqlalchemy import and_, func, or_, select, text, update

from app.core.errors import ApiError
from app.modules.activities.model import Activity, ActivityHealthFill
from app.modules.activities.schema import (
    MANUAL_EDITABLE_METRIC_FIELDS,
    ActivityCreate,
    ActivityList,
    ActivitySyncItem,
    ActivitySyncView,
    ActivityUpdateView,
    ActivityView,
    quantize_activity_distance,
    quantize_activity_seconds,
    quantize_incline_pct,
)
from app.modules.gpx.model import ActivitySegment
from app.modules.gpx.queries import replay_points
from app.modules.gpx.replay import ReplayPoint, build_replay
from app.modules.health_sync.service import require_health_sync_enabled_locked
from app.modules.sharing.model import ActivityShareLink
from app.modules.shoes.model import Shoe
from app.modules.statistics.service import pace_seconds_per_km
from app.modules.users.model import User

MAX_SYNC_ACTIVE_IDS = 5000
MANUAL_METRICS_VERSION = "manual-v1"


def _overlay_health_fill(fields: dict, activity: Activity, has_route: bool, health_fill) -> None:
    if health_fill is None:
        return
    if not has_route and activity.distance_m <= 0 and health_fill.distance_m is not None:
        fields["distance_m"] = health_fill.distance_m
        if (
            activity.avg_pace_seconds_per_km is None
            and health_fill.avg_pace_seconds_per_km is not None
        ):
            fields["avg_pace_seconds_per_km"] = health_fill.avg_pace_seconds_per_km
    for name in ("calories_kcal", "steps", "avg_heart_rate_bpm", "max_heart_rate_bpm"):
        if fields.get(name) is None and getattr(health_fill, name) is not None:
            fields[name] = getattr(health_fill, name)


def _public_quality_summary(raw) -> dict:
    """Strip underscore-prefixed internal bookkeeping keys before exposing to clients."""
    if not isinstance(raw, dict):
        return {}
    return {k: v for k, v in raw.items() if not str(k).startswith("_")}


def _compute_manual_pace(duration: Decimal | None, distance: Decimal) -> Decimal | None:
    if duration is None or duration <= 0 or distance <= 0:
        return None
    pace = pace_seconds_per_km(duration, distance)
    if pace < Decimal("0.001") or pace >= Decimal("1000000000"):
        return None
    return pace


def _default_manual_title(mode: str, reference: datetime, timezone: str) -> str:
    local_hour = reference.astimezone(ZoneInfo(timezone)).hour
    if 5 <= local_hour < 11:
        period = "晨间"
    elif 11 <= local_hour < 14:
        period = "午间"
    elif 14 <= local_hour < 18:
        period = "午后"
    elif 18 <= local_hour < 22:
        period = "晚间"
    else:
        period = "夜间"
    return f"{period}跑步机" if mode == "treadmill" else f"{period}跑步"


def _manual_payload_hash(payload: ActivityCreate) -> str:
    canonical = json.dumps(
        payload.model_dump(mode="json", exclude={"expected_owner_id"}),
        sort_keys=True,
        separators=(",", ":"),
        ensure_ascii=False,
    )
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()


def view(activity, has_route=True, health_fill=None):
    fields = {
        name: getattr(activity, name) for name in ActivityView.model_fields if name != "has_route"
    }
    fields["quality_summary"] = _public_quality_summary(fields.get("quality_summary"))
    _overlay_health_fill(fields, activity, has_route, health_fill)
    return ActivityView(**fields, has_route=has_route)


def sync_item_view(activity, has_route=True, health_fill=None):
    fields = {
        name: getattr(activity, name)
        for name in ActivitySyncItem.model_fields
        if name != "has_route"
    }
    fields["quality_summary"] = _public_quality_summary(fields.get("quality_summary"))
    _overlay_health_fill(fields, activity, has_route, health_fill)
    return ActivitySyncItem(**fields, has_route=has_route)


def encode_sync_cursor(updated_at: datetime, activity_id: UUID) -> str:
    raw = f"{updated_at.isoformat()}|{activity_id}".encode()
    return base64.urlsafe_b64encode(raw).decode("ascii").rstrip("=")


def decode_sync_cursor(raw: str) -> tuple[datetime, UUID]:
    if not raw or len(raw) > 128:
        raise ApiError(422, "VALIDATION_ERROR", "同步游标无效")
    try:
        padded = raw + "=" * (-len(raw) % 4)
        decoded = base64.urlsafe_b64decode(padded.encode("ascii")).decode("utf-8")
        ts_part, sep, id_part = decoded.partition("|")
        if not sep or "|" in id_part:
            raise ValueError("malformed cursor")
        parsed_ts = datetime.fromisoformat(ts_part)
        if parsed_ts.tzinfo is None:
            raise ValueError("naive timestamp")
        parsed_id = UUID(id_part)
    except ValueError:
        raise ApiError(422, "VALIDATION_ERROR", "同步游标无效") from None
    return parsed_ts, parsed_id


def owned_activity(db, owner: UUID, identifier: UUID):
    activity = db.scalar(
        select(Activity).where(Activity.id == identifier, Activity.user_id == owner)
    )
    if activity is None:
        raise ApiError(404, "RESOURCE_NOT_FOUND", "记录不存在")
    return activity


def lock_owner(db, owner):
    return db.scalar(
        select(User)
        .where(User.id == owner)
        .with_for_update()
        .execution_options(populate_existing=True)
    )


def _apply_missing_metric_fill(db, owner: UUID, activity: Activity, fill, now: datetime) -> None:
    """Persist Health Connect missing-only fills in the private overlay table.

    Activity columns remain untouched so public showcase, sharing links, together feeds,
    and AI assistant tools never read Health Connect-sourced values.
    """
    if fill is None:
        return
    # Enforce the user's opt-in health sync switch under the same per-user transaction lock used
    # by settings disable/delete so closing sync immediately stops persisting HC activity fills.
    require_health_sync_enabled_locked(db, owner)
    has_route = (
        db.scalar(
            select(ActivitySegment.id).where(ActivitySegment.activity_id == activity.id).limit(1)
        )
        is not None
    )
    existing_fill = db.scalar(
        select(ActivityHealthFill)
        .where(
            ActivityHealthFill.activity_id == activity.id,
            ActivityHealthFill.user_id == owner,
        )
        .with_for_update()
    )

    next_distance = existing_fill.distance_m if existing_fill is not None else None
    next_pace = existing_fill.avg_pace_seconds_per_km if existing_fill is not None else None
    if (
        fill.distance_m is not None
        and not has_route
        and activity.distance_m <= 0
        and next_distance is None
    ):
        next_distance = quantize_activity_distance(fill.distance_m)
        duration = (
            activity.timer_seconds
            if activity.timer_seconds is not None
            else activity.elapsed_seconds
        )
        if (
            activity.avg_pace_seconds_per_km is None
            and duration is not None
            and duration > 0
            and next_distance > 0
        ):
            pace = duration / (next_distance / Decimal("1000"))
            if pace < Decimal("1000000000"):
                quantized_pace = pace.quantize(Decimal("0.001"))
                if Decimal("0.001") <= quantized_pace < Decimal("1000000000"):
                    next_pace = quantized_pace

    next_calories = existing_fill.calories_kcal if existing_fill is not None else None
    if fill.calories_kcal is not None and activity.calories_kcal is None and next_calories is None:
        next_calories = fill.calories_kcal

    next_steps = existing_fill.steps if existing_fill is not None else None
    if fill.steps is not None and activity.steps is None and next_steps is None:
        next_steps = fill.steps

    existing_fill_avg = existing_fill.avg_heart_rate_bpm if existing_fill is not None else None
    existing_fill_max = existing_fill.max_heart_rate_bpm if existing_fill is not None else None

    next_fill_avg = (
        fill.avg_heart_rate_bpm
        if (
            fill.avg_heart_rate_bpm is not None
            and activity.avg_heart_rate_bpm is None
            and existing_fill_avg is None
        )
        else existing_fill_avg
    )
    next_fill_max = (
        fill.max_heart_rate_bpm
        if (
            fill.max_heart_rate_bpm is not None
            and activity.max_heart_rate_bpm is None
            and existing_fill_max is None
        )
        else existing_fill_max
    )

    effective_avg = (
        activity.avg_heart_rate_bpm if activity.avg_heart_rate_bpm is not None else next_fill_avg
    )
    effective_max = (
        activity.max_heart_rate_bpm if activity.max_heart_rate_bpm is not None else next_fill_max
    )
    existing_min = activity.min_heart_rate_bpm
    if (
        (existing_min is not None and effective_avg is not None and existing_min > effective_avg)
        or (
            effective_avg is not None
            and effective_max is not None
            and effective_avg > effective_max
        )
        or (existing_min is not None and effective_max is not None and existing_min > effective_max)
    ):
        raise ApiError(422, "VALIDATION_ERROR", "补全的心率指标与已有记录不一致")

    has_any_fill = any(
        val is not None
        for val in (
            next_distance,
            next_pace,
            next_calories,
            next_steps,
            next_fill_avg,
            next_fill_max,
        )
    )
    if not has_any_fill:
        return

    if existing_fill is None:
        db.add(
            ActivityHealthFill(
                activity_id=activity.id,
                user_id=owner,
                distance_m=next_distance,
                avg_pace_seconds_per_km=next_pace,
                calories_kcal=next_calories,
                steps=next_steps,
                avg_heart_rate_bpm=next_fill_avg,
                max_heart_rate_bpm=next_fill_max,
                created_at=now,
                updated_at=now,
            )
        )
    else:
        existing_fill.distance_m = next_distance
        existing_fill.avg_pace_seconds_per_km = next_pace
        existing_fill.calories_kcal = next_calories
        existing_fill.steps = next_steps
        existing_fill.avg_heart_rate_bpm = next_fill_avg
        existing_fill.max_heart_rate_bpm = next_fill_max
        existing_fill.updated_at = now


def create_activity(
    db,
    owner: UUID,
    payload: ActivityCreate,
    now: datetime,
    *,
    idempotency_key: UUID | None = None,
) -> tuple[ActivityView, bool]:
    """Create a GPS-less manual/treadmill activity; replays return (current_view, True)."""
    if payload.expected_owner_id is not None and payload.expected_owner_id != owner:
        raise ApiError(
            409,
            "ACCOUNT_MISMATCH",
            "当前登录账号已变更，已取消保存以防记录归属错误",
        )
    user = lock_owner(db, owner)
    if user is None:
        raise ApiError(401, "AUTH_REQUIRED", "请先登录")

    payload_hash = _manual_payload_hash(payload) if idempotency_key is not None else None
    if idempotency_key is not None:
        existing = db.scalar(
            select(Activity)
            .where(
                Activity.user_id == owner,
                Activity.source == "manual",
                Activity.quality_summary["_idempotency_key"].astext == str(idempotency_key),
            )
            .limit(1)
        )
        if existing is not None:
            stored_hash = (existing.quality_summary or {}).get("_idempotency_hash")
            if stored_hash != payload_hash:
                raise ApiError(409, "IDEMPOTENCY_CONFLICT", "该请求标识已用于其他手动记录")
            return detail(db, owner, existing.id, include_health_fills=True), True

    shoe_id = payload.shoe_id
    if shoe_id is not None:
        shoe = db.scalar(select(Shoe).where(Shoe.id == shoe_id, Shoe.user_id == owner))
        if shoe is None:
            raise ApiError(404, "RESOURCE_NOT_FOUND", "跑鞋不存在")
        if shoe.retired_on is not None:
            raise ApiError(409, "SHOE_RETIRED", "跑鞋已退役，请选择使用中的跑鞋")

    timezone = payload.timezone or user.timezone
    distance_m = quantize_activity_distance(payload.distance_m)
    timer_seconds = (
        quantize_activity_seconds(payload.timer_seconds)
        if payload.timer_seconds is not None
        else None
    )
    elapsed_seconds = (
        quantize_activity_seconds(payload.elapsed_seconds)
        if payload.elapsed_seconds is not None
        else None
    )
    if elapsed_seconds is None and timer_seconds is not None:
        if payload.started_at is not None and payload.ended_at is not None:
            span = Decimal(str((payload.ended_at - payload.started_at).total_seconds())).quantize(
                Decimal("0.001")
            )
            elapsed_seconds = (
                max(timer_seconds, span) if span < Decimal("1000000000") else timer_seconds
            )
        else:
            elapsed_seconds = timer_seconds
    primary_duration = timer_seconds if timer_seconds is not None else elapsed_seconds
    avg_pace = _compute_manual_pace(primary_duration, distance_m)

    reference_time = payload.started_at or now
    activity_date = payload.activity_date or reference_time.astimezone(ZoneInfo(timezone)).date()
    date_source = "timestamp" if payload.started_at is not None else "manual"
    title = payload.title or _default_manual_title(payload.mode, reference_time, timezone)
    category = payload.category or ("跑步机" if payload.mode == "treadmill" else "")
    cadence = (
        Decimal(str(payload.avg_cadence_spm)).quantize(Decimal("0.001"))
        if payload.avg_cadence_spm is not None
        else None
    )

    quality_summary: dict = {"warnings": [], "mode": payload.mode}
    if payload.recording_method is not None:
        quality_summary["recording_method"] = payload.recording_method
    if payload.incline_pct is not None:
        quality_summary["incline_pct"] = float(quantize_incline_pct(payload.incline_pct))
    if idempotency_key is not None:
        quality_summary["_idempotency_key"] = str(idempotency_key)
        quality_summary["_idempotency_hash"] = payload_hash

    activity = Activity(
        user_id=owner,
        shoe_id=shoe_id,
        source="manual",
        title=title,
        notes=payload.notes,
        category=category,
        tags=payload.tags,
        activity_date=activity_date,
        date_source=date_source,
        timezone=timezone,
        started_at=payload.started_at,
        ended_at=payload.ended_at,
        distance_m=distance_m,
        elapsed_seconds=elapsed_seconds,
        timer_seconds=timer_seconds,
        calories_kcal=payload.calories_kcal,
        steps=payload.steps,
        avg_heart_rate_bpm=payload.avg_heart_rate_bpm,
        max_heart_rate_bpm=payload.max_heart_rate_bpm,
        avg_cadence_spm=cadence,
        avg_pace_seconds_per_km=avg_pace,
        temporal_quality="manual",
        quality_summary=quality_summary,
        metrics_version=MANUAL_METRICS_VERSION,
        visibility=payload.visibility,
        allow_shared_route=False,
        created_at=now,
        updated_at=now,
    )
    db.add(activity)
    user.activity_data_version += 1
    db.flush()
    return view(activity, has_route=False), False


def update_activity(db, owner, identifier, payload, now):
    user = lock_owner(db, owner)
    activity = owned_activity(db, owner, identifier)
    updates = payload.model_dump(exclude_unset=True)
    updates.pop("fill_missing_metrics", None)
    metric_keys = payload.model_fields_set & MANUAL_EDITABLE_METRIC_FIELDS
    if metric_keys:
        has_route = (
            db.scalar(
                select(ActivitySegment.id)
                .where(ActivitySegment.activity_id == activity.id)
                .limit(1)
            )
            is not None
        )
        if activity.source != "manual" or has_route:
            raise ApiError(422, "METRICS_READ_ONLY", "导入的运动记录指标不可修改")

    incline_provided = "incline_pct" in updates
    incline_value = updates.pop("incline_pct", None)
    has_ordinary_updates = bool(updates) or incline_provided

    if "distance_m" in updates:
        activity.distance_m = quantize_activity_distance(updates.pop("distance_m"))
    if "timer_seconds" in updates:
        raw_timer = updates.pop("timer_seconds")
        activity.timer_seconds = (
            quantize_activity_seconds(raw_timer) if raw_timer is not None else None
        )
        if (
            "elapsed_seconds" not in updates
            and activity.timer_seconds is not None
            and (
                activity.elapsed_seconds is None
                or activity.elapsed_seconds < activity.timer_seconds
            )
        ):
            activity.elapsed_seconds = activity.timer_seconds
    if "elapsed_seconds" in updates:
        raw_elapsed = updates.pop("elapsed_seconds")
        activity.elapsed_seconds = (
            quantize_activity_seconds(raw_elapsed) if raw_elapsed is not None else None
        )
    if metric_keys:
        if activity.timer_seconds is None and activity.elapsed_seconds is None:
            raise ApiError(422, "VALIDATION_ERROR", "运动用时不能为空")
        if (
            activity.timer_seconds is not None
            and activity.elapsed_seconds is not None
            and activity.elapsed_seconds < activity.timer_seconds
        ):
            raise ApiError(422, "VALIDATION_ERROR", "总耗时不能短于运动用时")

    for name, value in updates.items():
        setattr(activity, name, value)

    if metric_keys:
        min_hr = activity.min_heart_rate_bpm
        avg_hr = activity.avg_heart_rate_bpm
        max_hr = activity.max_heart_rate_bpm
        if (
            (min_hr is not None and avg_hr is not None and min_hr > avg_hr)
            or (avg_hr is not None and max_hr is not None and avg_hr > max_hr)
            or (min_hr is not None and max_hr is not None and min_hr > max_hr)
        ):
            raise ApiError(422, "VALIDATION_ERROR", "心率指标顺序不合法")
        duration = (
            activity.timer_seconds
            if activity.timer_seconds is not None
            else activity.elapsed_seconds
        )
        activity.avg_pace_seconds_per_km = _compute_manual_pace(duration, activity.distance_m)

    if incline_provided:
        next_summary = dict(activity.quality_summary or {})
        if incline_value is None:
            next_summary.pop("incline_pct", None)
        else:
            next_summary["incline_pct"] = float(quantize_incline_pct(incline_value))
        activity.quality_summary = next_summary
    health_fill_skipped_reason = None
    if (
        "fill_missing_metrics" in payload.model_fields_set
        and payload.fill_missing_metrics is not None
    ):
        try:
            _apply_missing_metric_fill(db, owner, activity, payload.fill_missing_metrics, now)
        except ApiError as exc:
            if exc.code == "HEALTH_SYNC_DISABLED" and has_ordinary_updates:
                health_fill_skipped_reason = "health_sync_disabled"
            else:
                raise
    if "visibility" in payload.model_fields_set:
        # Sharing remains summary-only; private transitions revoke old links atomically.
        activity.allow_shared_route = False
        if activity.visibility == "private":
            db.execute(
                update(ActivityShareLink)
                .where(
                    ActivityShareLink.activity_id == identifier,
                    ActivityShareLink.revoked_at.is_(None),
                )
                .values(revoked_at=now)
            )
    activity.updated_at = now
    user.activity_data_version += 1
    db.flush()
    updated = detail(db, owner, identifier, include_health_fills=True)
    return ActivityUpdateView(
        **updated.model_dump(),
        health_fill_skipped_reason=health_fill_skipped_reason,
    )


def delete_activity(db, owner, identifier):
    user = lock_owner(db, owner)
    activity = owned_activity(db, owner, identifier)
    db.delete(activity)
    user.activity_data_version += 1
    db.flush()
    return {"deleted": True}


def detail(db, owner, identifier, *, include_health_fills: bool = False):
    activity = owned_activity(db, owner, identifier)
    exists = db.scalar(
        select(ActivitySegment.id).where(ActivitySegment.activity_id == identifier).limit(1)
    )
    health_fill = (
        db.scalar(
            select(ActivityHealthFill).where(
                ActivityHealthFill.activity_id == identifier,
                ActivityHealthFill.user_id == owner,
            )
        )
        if include_health_fills
        else None
    )
    return view(activity, exists is not None, health_fill)


def categories(db, owner):
    return list(
        db.scalars(
            select(Activity.category)
            .where(Activity.user_id == owner)
            .distinct()
            .order_by(Activity.category)
        )
    )


def listing(
    db,
    owner,
    limit,
    offset,
    activity_date=None,
    category=None,
    activity_month=None,
    *,
    include_health_fills: bool = False,
):
    filters = [Activity.user_id == owner]
    if activity_date is not None:
        filters.append(Activity.activity_date == activity_date)
    if category is not None:
        filters.append(Activity.category == category)
    if activity_month is not None:
        year, month = map(int, activity_month.split("-"))
        filters.extend(
            [
                Activity.activity_date >= date(year, month, 1),
                Activity.activity_date <= date(year, month, monthrange(year, month)[1]),
            ]
        )
    activities = db.scalars(
        select(Activity)
        .where(*filters)
        .order_by(Activity.activity_date.desc(), Activity.id.desc())
        .limit(limit)
        .offset(offset)
    ).all()
    ids = [a.id for a in activities]
    routed = (
        set(
            db.scalars(
                select(ActivitySegment.activity_id)
                .where(ActivitySegment.activity_id.in_(ids))
                .distinct()
            )
        )
        if ids
        else set()
    )
    health_fills = (
        {
            row.activity_id: row
            for row in db.scalars(
                select(ActivityHealthFill).where(
                    ActivityHealthFill.activity_id.in_(ids),
                    ActivityHealthFill.user_id == owner,
                )
            ).all()
        }
        if include_health_fills and ids
        else {}
    )
    total = db.scalar(select(func.count()).select_from(Activity).where(*filters))
    return ActivityList(
        items=[view(a, a.id in routed, health_fills.get(a.id)) for a in activities],
        total=total,
        limit=limit,
        offset=offset,
    )


def sync_activities(
    db,
    owner: UUID,
    now: datetime,
    *,
    limit: int = 50,
    since_version: int | None = None,
    updated_since: datetime | None = None,
    cursor: str | None = None,
) -> ActivitySyncView:
    if updated_since is not None and updated_since.tzinfo is None:
        raise ApiError(422, "VALIDATION_ERROR", "同步时间必须包含时区")
    cursor_pair = decode_sync_cursor(cursor) if cursor is not None else None
    data_version = db.scalar(
        select(User.activity_data_version)
        .where(User.id == owner)
        .execution_options(populate_existing=True)
    )
    if data_version is None:
        raise ApiError(401, "AUTH_REQUIRED", "请先登录")
    total_count = int(
        db.scalar(select(func.count()).select_from(Activity).where(Activity.user_id == owner)) or 0
    )
    if since_version is not None and since_version == data_version and cursor_pair is None:
        return ActivitySyncView(
            data_version=int(data_version),
            unchanged=True,
            server_time=now,
            total_count=total_count,
            items=[],
            next_cursor=None,
            has_more=False,
            active_ids=None,
            full_resync_required=False,
        )

    filters = [Activity.user_id == owner]
    if updated_since is not None:
        filters.append(Activity.updated_at >= updated_since)
    if cursor_pair is not None:
        cursor_ts, cursor_id = cursor_pair
        filters.append(
            or_(
                Activity.updated_at > cursor_ts,
                and_(Activity.updated_at == cursor_ts, Activity.id > cursor_id),
            )
        )

    rows = db.scalars(
        select(Activity)
        .where(*filters)
        .order_by(Activity.updated_at.asc(), Activity.id.asc())
        .limit(limit + 1)
    ).all()
    has_more = len(rows) > limit
    page_rows = rows[:limit]
    ids = [row.id for row in page_rows]
    routed = (
        set(
            db.scalars(
                select(ActivitySegment.activity_id)
                .where(ActivitySegment.activity_id.in_(ids))
                .distinct()
            )
        )
        if ids
        else set()
    )
    next_cursor = (
        encode_sync_cursor(page_rows[-1].updated_at, page_rows[-1].id)
        if has_more and page_rows
        else None
    )

    active_ids: list[UUID] | None = None
    full_resync_required = False
    if since_version is not None and cursor_pair is None:
        if total_count <= MAX_SYNC_ACTIVE_IDS:
            active_ids = list(
                db.scalars(
                    select(Activity.id)
                    .where(Activity.user_id == owner)
                    .order_by(Activity.activity_date.desc(), Activity.id.desc())
                ).all()
            )
        else:
            full_resync_required = True

    server_time = now
    if page_rows:
        latest_item_ts = max(row.updated_at for row in page_rows)
        if latest_item_ts > server_time:
            server_time = latest_item_ts

    health_fills = (
        {
            row.activity_id: row
            for row in db.scalars(
                select(ActivityHealthFill).where(
                    ActivityHealthFill.activity_id.in_(ids),
                    ActivityHealthFill.user_id == owner,
                )
            ).all()
        }
        if ids
        else {}
    )
    return ActivitySyncView(
        data_version=int(data_version),
        unchanged=False,
        server_time=server_time,
        total_count=total_count,
        items=[
            sync_item_view(row, row.id in routed, health_fills.get(row.id)) for row in page_rows
        ],
        next_cursor=next_cursor,
        has_more=has_more,
        active_ids=active_ids,
        full_resync_required=full_resync_required,
    )


def route(db, owner, identifier):
    owned_activity(db, owner, identifier)
    # 7 decimals is ~1 cm: display-only, and far shorter than full double precision.
    rows = db.execute(
        text("""SELECT s.segment_index,s.point_count,ST_AsGeoJSON(s.geom,7)::json AS geometry,
        (SELECT ST_AsGeoJSON(p.position,7)::json FROM activity_points p WHERE p.segment_id=s.id
         ORDER BY p.point_index LIMIT 1) AS first,
        (SELECT ST_AsGeoJSON(p.position,7)::json FROM activity_points p WHERE p.segment_id=s.id
         ORDER BY p.point_index DESC LIMIT 1) AS last
        FROM activity_segments s JOIN activities a ON a.id=s.activity_id
        WHERE a.id=:id AND a.user_id=:owner ORDER BY s.segment_index"""),
        {"id": identifier, "owner": owner},
    ).all()
    features = []
    for row in rows:
        geometry = row.geometry or row.first
        if isinstance(geometry, str):
            geometry = json.loads(geometry)
        features.append(
            {
                "type": "Feature",
                "geometry": geometry,
                "properties": {"segment_index": row.segment_index, "point_count": row.point_count},
            }
        )
    return {
        "type": "FeatureCollection",
        "features": features,
        "start": rows[0].first["coordinates"] if rows else None,
        "end": rows[-1].last["coordinates"] if rows else None,
    }


def replay(db, owner, identifier):
    activity = owned_activity(db, owner, identifier)
    rows = replay_points(db, owner, identifier)
    if not rows:
        raise ApiError(404, "REPLAY_UNAVAILABLE", "此活动没有可回放的轨迹")
    segments = [
        (index, [ReplayPoint(r.lon, r.lat, r.recorded_at, r.edge_m) for r in group])
        for index, group in groupby(rows, key=lambda r: r.segment_index)
    ]
    pace = activity.avg_pace_seconds_per_km
    return build_replay(segments, float(pace) if pace else None)


def delete_activities(db, owner, identifiers):
    user = lock_owner(db, owner)
    activities = db.scalars(
        select(Activity).where(Activity.id.in_(identifiers), Activity.user_id == owner)
    ).all()
    if len(activities) != len(identifiers):
        raise ApiError(404, "RESOURCE_NOT_FOUND", "部分记录不存在，请刷新后重试")
    for activity in activities:
        db.delete(activity)
    user.activity_data_version += 1
    db.flush()
    return {"deleted": True, "deleted_count": len(activities)}
