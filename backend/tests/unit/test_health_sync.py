from datetime import UTC, date, datetime
from decimal import Decimal
from types import SimpleNamespace
from unittest.mock import MagicMock
from uuid import uuid4

import pytest
from pydantic import ValidationError

from app.core.errors import ApiError
from app.modules.activities.schema import ActivityMetricFill, ActivityUpdate
from app.modules.activities.service import _apply_missing_metric_fill
from app.modules.health_sync.schema import (
    HealthDailyBatchUpsert,
    HealthDailySummaryInput,
    HealthSyncSettingsUpdate,
)
from app.modules.health_sync.service import upsert_days


def test_health_daily_input_rejects_raw_samples_gps_routes_and_unknown_fields():
    base = {
        "summary_date": "2026-11-23",
        "timezone": "Asia/Shanghai",
        "steps": 9500,
    }
    valid = HealthDailySummaryInput.model_validate(base)
    assert valid.steps == 9500
    assert valid.summary_date == date(2026, 11, 23)

    for forbidden_key, forbidden_val in (
        ("raw_samples", [{"bpm": 140}]),
        ("gps", [[121.4, 31.2]]),
        ("route", {"type": "LineString"}),
        ("exercise_sessions", [{"title": "Run"}]),
        ("blood_pressure", 120),
        ("body_temperature", 36.5),
    ):
        with pytest.raises(ValidationError):
            HealthDailySummaryInput.model_validate({**base, forbidden_key: forbidden_val})


def test_health_daily_input_validates_timezone_ranges_hr_order_and_non_empty():
    with pytest.raises(ValidationError):
        HealthDailySummaryInput.model_validate(
            {"summary_date": "2026-11-23", "timezone": "Not/A_Zone", "steps": 100}
        )

    with pytest.raises(ValidationError):
        HealthDailySummaryInput.model_validate(
            {"summary_date": "2026-11-23", "timezone": "Asia/Shanghai"}
        )

    with pytest.raises(ValidationError):
        HealthDailySummaryInput.model_validate(
            {
                "summary_date": "2026-11-23",
                "timezone": "Asia/Shanghai",
                "min_heart_rate_bpm": 160,
                "avg_heart_rate_bpm": 140,
            }
        )

    with pytest.raises(ValidationError):
        HealthDailySummaryInput.model_validate(
            {
                "summary_date": "2026-11-23",
                "timezone": "Asia/Shanghai",
                "oxygen_saturation_pct": 45.0,
            }
        )

    with pytest.raises(ValidationError):
        HealthDailySummaryInput.model_validate(
            {
                "summary_date": "2026-11-23",
                "timezone": "Asia/Shanghai",
                "distance_m": True,
            }
        )

    with pytest.raises(ValidationError):
        HealthDailyBatchUpsert.model_validate(
            {
                "items": [
                    {"summary_date": "2026-11-23", "timezone": "Asia/Shanghai", "steps": 5000},
                    {"summary_date": "2026-11-23", "timezone": "Asia/Shanghai", "steps": 6000},
                ]
            }
        )


def test_health_sync_settings_update_strict_bool():
    ok = HealthSyncSettingsUpdate.model_validate({"enabled": True})
    assert ok.enabled is True
    with pytest.raises(ValidationError):
        HealthSyncSettingsUpdate.model_validate({"enabled": "true"})
    with pytest.raises(ValidationError):
        HealthSyncSettingsUpdate.model_validate({"enabled": False, "extra": 1})


def test_upsert_days_rejects_when_disabled():
    db = MagicMock()
    db.scalar.return_value = None
    payload = HealthDailyBatchUpsert.model_validate(
        {"items": [{"summary_date": "2026-11-23", "timezone": "Asia/Shanghai", "steps": 5000}]}
    )
    with pytest.raises(ApiError) as exc_info:
        upsert_days(db, uuid4(), payload, datetime(2026, 11, 23, 12, 0, tzinfo=UTC))
    assert exc_info.value.status_code == 409
    assert exc_info.value.code == "HEALTH_SYNC_DISABLED"


def test_decimal_rounding_boundaries_reject_underflow_and_overflow():
    base = {"summary_date": "2026-11-23", "timezone": "Asia/Shanghai"}

    # Minimum positive and maximum storable values pass.
    valid_min = HealthDailySummaryInput.model_validate(
        {
            **base,
            "distance_m": 0.0,
            "hrv_rmssd_ms": 0.01,
            "oxygen_saturation_pct": 50.0,
            "vo2_max_ml_kg_min": 0.01,
            "weight_kg": 0.01,
            "body_fat_pct": 0.01,
        }
    )
    assert valid_min.hrv_rmssd_ms == 0.01

    valid_max = HealthDailySummaryInput.model_validate(
        {
            **base,
            "distance_m": 999999999.999,
            "hrv_rmssd_ms": 1000.0,
            "oxygen_saturation_pct": 100.0,
            "vo2_max_ml_kg_min": 150.0,
            "weight_kg": 500.0,
            "body_fat_pct": 100.0,
        }
    )
    assert valid_max.distance_m == 999999999.999

    # Rounding to zero or overflowing column precision/CHECK must fail validation (422), never 500.
    for bad_payload in (
        {**base, "hrv_rmssd_ms": 0.001},
        {**base, "hrv_rmssd_ms": 0.004},
        {**base, "hrv_rmssd_ms": 1000.006},
        {**base, "distance_m": 999999999.9995},
        {**base, "distance_m": 999999999.9999},
        {**base, "vo2_max_ml_kg_min": 0.004},
        {**base, "vo2_max_ml_kg_min": 150.006},
        {**base, "weight_kg": 0.004},
        {**base, "weight_kg": 500.006},
        {**base, "body_fat_pct": 0.004},
        {**base, "body_fat_pct": 100.006},
        {**base, "oxygen_saturation_pct": 49.994},
        {**base, "oxygen_saturation_pct": 100.006},
    ):
        with pytest.raises(ValidationError):
            HealthDailySummaryInput.model_validate(bad_payload)

    # ActivityMetricFill distance_m boundaries (Numeric(12, 3), > 0 and < 1_000_000_000)
    assert ActivityMetricFill.model_validate({"distance_m": 0.001}).distance_m == 0.001
    assert (
        ActivityMetricFill.model_validate({"distance_m": 999999999.999}).distance_m == 999999999.999
    )
    for bad_dist in (0.0001, 0.0004, 999999999.9995, 999999999.9999):
        with pytest.raises(ValidationError):
            ActivityMetricFill.model_validate({"distance_m": bad_dist})


def test_activity_metric_fill_schema_and_missing_only_protection():
    with pytest.raises(ValidationError):
        ActivityMetricFill.model_validate({})

    with pytest.raises(ValidationError):
        ActivityMetricFill.model_validate({"avg_heart_rate_bpm": 170, "max_heart_rate_bpm": 160})

    with pytest.raises(ValidationError):
        ActivityMetricFill.model_validate({"sleep_minutes": 420})

    patch = ActivityUpdate.model_validate(
        {
            "fill_missing_metrics": {
                "distance_m": 5120.5,
                "calories_kcal": 340,
                "steps": 4800,
                "avg_heart_rate_bpm": 152,
                "max_heart_rate_bpm": 176,
            }
        }
    )
    assert patch.fill_missing_metrics is not None
    owner_id = uuid4()
    now = datetime(2026, 11, 23, 12, 0, tzinfo=UTC)
    enabled_pref = SimpleNamespace(enabled=True)

    # Disabled sync switch MUST reject activity health fill before touching activity fills.
    db_disabled = MagicMock()
    db_disabled.scalar.return_value = None
    with pytest.raises(ApiError) as disabled_exc:
        _apply_missing_metric_fill(
            db_disabled,
            owner_id,
            SimpleNamespace(id=uuid4(), distance_m=Decimal("0.000")),
            patch.fill_missing_metrics,
            now,
        )
    assert disabled_exc.value.status_code == 409
    assert disabled_exc.value.code == "HEALTH_SYNC_DISABLED"
    db_disabled.add.assert_not_called()

    # Activity with GPS route and existing distance + calories must NOT overwrite them,
    # and HC fills are stored in ActivityHealthFill without mutating Activity columns.
    db_with_route = MagicMock()
    db_with_route.scalar.side_effect = [
        enabled_pref,
        uuid4(),
        None,
    ]  # pref=enabled, has_route=True, existing_fill=None
    routed_activity = SimpleNamespace(
        id=uuid4(),
        distance_m=Decimal("5000.000"),
        elapsed_seconds=Decimal("1500.000"),
        timer_seconds=None,
        avg_pace_seconds_per_km=Decimal("300.000"),
        calories_kcal=310,
        steps=None,
        avg_heart_rate_bpm=None,
        max_heart_rate_bpm=None,
        min_heart_rate_bpm=115,
    )
    _apply_missing_metric_fill(
        db_with_route, owner_id, routed_activity, patch.fill_missing_metrics, now
    )
    assert routed_activity.distance_m == Decimal("5000.000")
    assert routed_activity.calories_kcal == 310
    assert routed_activity.steps is None
    assert routed_activity.avg_heart_rate_bpm is None
    saved_routed_fill = db_with_route.add.call_args[0][0]
    assert saved_routed_fill.distance_m is None
    assert saved_routed_fill.calories_kcal is None
    assert saved_routed_fill.steps == 4800
    assert saved_routed_fill.avg_heart_rate_bpm == 152
    assert saved_routed_fill.max_heart_rate_bpm == 176

    # Activity without route and 0 distance fills distance and computes pace in ActivityHealthFill.
    db_no_route = MagicMock()
    db_no_route.scalar.side_effect = [
        enabled_pref,
        None,
        None,
    ]  # pref=enabled, has_route=False, existing_fill=None
    unrouted_activity = SimpleNamespace(
        id=uuid4(),
        distance_m=Decimal("0.000"),
        elapsed_seconds=Decimal("1500.000"),
        timer_seconds=None,
        avg_pace_seconds_per_km=None,
        calories_kcal=None,
        steps=None,
        avg_heart_rate_bpm=None,
        max_heart_rate_bpm=None,
        min_heart_rate_bpm=None,
    )
    _apply_missing_metric_fill(
        db_no_route, owner_id, unrouted_activity, patch.fill_missing_metrics, now
    )
    assert unrouted_activity.distance_m == Decimal("0.000")
    assert unrouted_activity.avg_pace_seconds_per_km is None
    saved_unrouted_fill = db_no_route.add.call_args[0][0]
    assert saved_unrouted_fill.distance_m == Decimal("5120.500")
    assert saved_unrouted_fill.avg_pace_seconds_per_km == Decimal("292.940")
    assert saved_unrouted_fill.calories_kcal == 340

    # Conflicting heart rate against existing min_heart_rate_bpm raises 422.
    db_bad_hr = MagicMock()
    db_bad_hr.scalar.side_effect = [enabled_pref, uuid4(), None]
    bad_hr_activity = SimpleNamespace(
        id=uuid4(),
        distance_m=Decimal("5000.000"),
        elapsed_seconds=Decimal("1500.000"),
        timer_seconds=None,
        avg_pace_seconds_per_km=Decimal("300.000"),
        calories_kcal=None,
        steps=None,
        avg_heart_rate_bpm=None,
        max_heart_rate_bpm=None,
        min_heart_rate_bpm=165,
    )
    with pytest.raises(ApiError) as hr_exc:
        _apply_missing_metric_fill(
            db_bad_hr, owner_id, bad_hr_activity, patch.fill_missing_metrics, now
        )
    assert hr_exc.value.status_code == 422


def test_delete_day_requires_matching_expected_id():
    from app.modules.health_sync.service import delete_day

    owner_id = uuid4()
    row_id = uuid4()
    other_id = uuid4()
    row = SimpleNamespace(id=row_id, user_id=owner_id, summary_date=date(2026, 11, 22))

    db_mismatch = MagicMock()
    db_mismatch.scalar.return_value = row
    with pytest.raises(ApiError) as exc:
        delete_day(db_mismatch, owner_id, date(2026, 11, 22), expected_id=other_id)
    assert exc.value.status_code == 409
    assert exc.value.code == "HEALTH_SYNC_DAY_STALE"
    db_mismatch.delete.assert_not_called()

    db_match = MagicMock()
    db_match.scalar.return_value = row
    delete_day(db_match, owner_id, date(2026, 11, 22), expected_id=row_id)
    db_match.delete.assert_called_once_with(row)
