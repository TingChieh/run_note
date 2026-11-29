import hashlib
from datetime import date, datetime, timedelta
from uuid import UUID
from zoneinfo import ZoneInfo

from sqlalchemy import delete, func, select, text
from sqlalchemy.dialects.postgresql import insert as pg_insert

from app.core.errors import ApiError
from app.modules.health_sync.model import HealthDailySummary, HealthSyncPreference
from app.modules.health_sync.schema import (
    DECIMAL_FIELDS,
    METRIC_FIELDS,
    HealthDailyBatchUpsert,
    HealthDailySummaryList,
    HealthDailySummaryView,
    HealthDailySyncResult,
    HealthSyncSettingsView,
    quantize_decimal_metric,
)


def _health_sync_lock_key(owner: UUID) -> int:
    digest = hashlib.blake2b(f"runnote:health_sync:{owner}".encode(), digest_size=8).digest()
    return int.from_bytes(digest, byteorder="big", signed=True)


def _lock_health_sync_owner(db, owner: UUID) -> None:
    """Serialize all health_sync writes for one user within the current transaction."""
    db.execute(
        text("SELECT pg_advisory_xact_lock(:key)"),
        {"key": _health_sync_lock_key(owner)},
    )


def _load_preference(db, owner: UUID) -> HealthSyncPreference | None:
    return db.scalar(
        select(HealthSyncPreference)
        .where(HealthSyncPreference.user_id == owner)
        .execution_options(populate_existing=True)
    )


def require_health_sync_enabled_locked(db, owner: UUID) -> None:
    """Acquire the per-user health_sync transaction lock and require opt-in sync to be enabled."""
    _lock_health_sync_owner(db, owner)
    pref = _load_preference(db, owner)
    if pref is None or not pref.enabled:
        raise ApiError(
            409,
            "HEALTH_SYNC_DISABLED",
            "健康数据云端保存未开启，请先在「设置 → 目标与隐私」中开启后再保存",
        )


def _upsert_preference(db, owner: UUID, enabled: bool, now: datetime) -> None:
    stmt = (
        pg_insert(HealthSyncPreference)
        .values(user_id=owner, enabled=enabled, updated_at=now)
        .on_conflict_do_update(
            index_elements=[HealthSyncPreference.user_id],
            set_={"enabled": enabled, "updated_at": now},
        )
    )
    db.execute(stmt)


def _to_view(row: HealthDailySummary) -> HealthDailySummaryView:
    return HealthDailySummaryView(
        **{field: getattr(row, field) for field in HealthDailySummaryView.model_fields}
    )


def _quantize(field: str, value):
    if value is None:
        return None
    if field in DECIMAL_FIELDS:
        return quantize_decimal_metric(field, value)
    return value


def _validate_hr_order(min_hr: int | None, avg_hr: int | None, max_hr: int | None) -> None:
    if min_hr is not None and avg_hr is not None and min_hr > avg_hr:
        raise ApiError(422, "VALIDATION_ERROR", "最低心率不能高于平均心率")
    if avg_hr is not None and max_hr is not None and avg_hr > max_hr:
        raise ApiError(422, "VALIDATION_ERROR", "平均心率不能高于最高心率")
    if min_hr is not None and max_hr is not None and min_hr > max_hr:
        raise ApiError(422, "VALIDATION_ERROR", "最低心率不能高于最高心率")


def get_settings(db, owner: UUID) -> HealthSyncSettingsView:
    pref = _load_preference(db, owner)
    row = db.execute(
        select(
            func.count(HealthDailySummary.id),
            func.max(HealthDailySummary.summary_date),
            func.max(HealthDailySummary.updated_at),
        ).where(HealthDailySummary.user_id == owner)
    ).one()
    return HealthSyncSettingsView(
        enabled=bool(pref.enabled) if pref is not None else False,
        stored_days=int(row[0] or 0),
        latest_date=row[1],
        last_synced_at=row[2],
    )


def update_settings(db, owner: UUID, enabled: bool, now: datetime) -> HealthSyncSettingsView:
    _lock_health_sync_owner(db, owner)
    _upsert_preference(db, owner, enabled, now)
    db.flush()
    return get_settings(db, owner)


def list_days(
    db,
    owner: UUID,
    start: date | None,
    end: date | None,
    limit: int,
    offset: int,
) -> HealthDailySummaryList:
    if start is not None and end is not None and start > end:
        raise ApiError(422, "VALIDATION_ERROR", "开始日期不能晚于结束日期")
    filters = [HealthDailySummary.user_id == owner]
    if start is not None:
        filters.append(HealthDailySummary.summary_date >= start)
    if end is not None:
        filters.append(HealthDailySummary.summary_date <= end)
    rows = db.scalars(
        select(HealthDailySummary)
        .where(*filters)
        .order_by(HealthDailySummary.summary_date.desc())
        .limit(limit)
        .offset(offset)
    ).all()
    total = int(
        db.scalar(select(func.count()).select_from(HealthDailySummary).where(*filters)) or 0
    )
    return HealthDailySummaryList(
        items=[_to_view(row) for row in rows],
        total=total,
        limit=limit,
        offset=offset,
    )


def upsert_days(
    db,
    owner: UUID,
    payload: HealthDailyBatchUpsert,
    now: datetime,
) -> HealthDailySyncResult:
    require_health_sync_enabled_locked(db, owner)

    dates = [item.summary_date for item in payload.items]
    existing_rows = {
        row.summary_date: row
        for row in db.scalars(
            select(HealthDailySummary)
            .where(
                HealthDailySummary.user_id == owner,
                HealthDailySummary.summary_date.in_(dates),
            )
            .with_for_update()
            .execution_options(populate_existing=True)
        ).all()
    }

    created = 0
    updated = 0
    saved_rows: list[HealthDailySummary] = []

    for item in payload.items:
        # Allow up to +1 calendar day tolerance against caller's IANA timezone to avoid clock skew
        # near midnight while rejecting bogus far-future summary dates.
        max_date = now.astimezone(ZoneInfo(item.timezone)).date() + timedelta(days=1)
        if item.summary_date > max_date:
            raise ApiError(422, "INVALID_SUMMARY_DATE", "健康汇总日期不能晚于当前本地日期")

        changes = item.model_dump(exclude_unset=True)
        existing = existing_rows.get(item.summary_date)
        if existing is None:
            row = HealthDailySummary(
                user_id=owner,
                summary_date=item.summary_date,
                timezone=item.timezone,
                created_at=now,
                updated_at=now,
            )
            for field in METRIC_FIELDS:
                if field in changes:
                    setattr(row, field, _quantize(field, changes[field]))
            db.add(row)
            existing_rows[item.summary_date] = row
            saved_rows.append(row)
            created += 1
        else:
            # Explicit cross-timezone guard: two different IANA day windows for the same calendar
            # date are not equivalent, so refuse partial merging across timezones instead of
            # silently relabeling prior metrics under a different timezone.
            if existing.timezone != item.timezone:
                raise ApiError(
                    409,
                    "HEALTH_SYNC_TIMEZONE_CONFLICT",
                    "该日期已按其他时区保存每日汇总，无法跨时区合并；请先删除该日记录后再以新时区重新上传",
                )

            merged_min = (
                changes["min_heart_rate_bpm"]
                if "min_heart_rate_bpm" in changes and changes["min_heart_rate_bpm"] is not None
                else existing.min_heart_rate_bpm
            )
            merged_avg = (
                changes["avg_heart_rate_bpm"]
                if "avg_heart_rate_bpm" in changes and changes["avg_heart_rate_bpm"] is not None
                else existing.avg_heart_rate_bpm
            )
            merged_max = (
                changes["max_heart_rate_bpm"]
                if "max_heart_rate_bpm" in changes and changes["max_heart_rate_bpm"] is not None
                else existing.max_heart_rate_bpm
            )
            _validate_hr_order(merged_min, merged_avg, merged_max)

            changed = False
            for field in METRIC_FIELDS:
                if field not in changes:
                    continue
                new_val = _quantize(field, changes[field])
                # Partial-permission uploads omit/null ungranted fields; preserve stored
                # values when an incoming field is null so revoking one metric keeps others.
                if new_val is None:
                    continue
                if getattr(existing, field) != new_val:
                    setattr(existing, field, new_val)
                    changed = True
            if changed:
                existing.updated_at = now
                updated += 1
            saved_rows.append(existing)

    db.flush()
    saved_rows.sort(key=lambda r: r.summary_date, reverse=True)
    return HealthDailySyncResult(
        synced_count=len(saved_rows),
        created_count=created,
        updated_count=updated,
        items=[_to_view(row) for row in saved_rows],
    )


def delete_day(db, owner: UUID, day: date, expected_id: UUID | None = None) -> None:
    _lock_health_sync_owner(db, owner)
    row = db.scalar(
        select(HealthDailySummary)
        .where(
            HealthDailySummary.user_id == owner,
            HealthDailySummary.summary_date == day,
        )
        .execution_options(populate_existing=True)
    )
    if row is None:
        raise ApiError(404, "RESOURCE_NOT_FOUND", "健康汇总记录不存在")
    if expected_id is not None and row.id != expected_id:
        raise ApiError(
            409,
            "HEALTH_SYNC_DAY_STALE",
            "该日期的云端汇总已发生变化，请刷新确认后再删除",
        )
    db.delete(row)
    db.flush()


def delete_all_days(db, owner: UUID, disable: bool, now: datetime) -> int:
    _lock_health_sync_owner(db, owner)
    result = db.execute(delete(HealthDailySummary).where(HealthDailySummary.user_id == owner))
    deleted_count = int(result.rowcount or 0)
    if disable:
        _upsert_preference(db, owner, False, now)
    db.flush()
    return deleted_count
