"""Unit tests for manual/treadmill activity validation and service helpers (no DB)."""

from datetime import UTC, date, datetime
from decimal import Decimal
from types import SimpleNamespace
from unittest.mock import MagicMock
from uuid import uuid4

import pytest
from pydantic import ValidationError

from app.core.errors import ApiError
from app.modules.activities import service
from app.modules.activities.schema import ActivityCreate, ActivityUpdate


def _make_activity(**overrides):
    now = datetime(2026, 12, 15, 8, 30, tzinfo=UTC)
    defaults = dict(
        id=uuid4(),
        user_id=uuid4(),
        shoe_id=None,
        source="manual",
        title="午后跑步机",
        notes="",
        category="跑步机",
        tags=[],
        activity_date=date(2026, 12, 15),
        date_source="timestamp",
        timezone="Asia/Shanghai",
        started_at=datetime(2026, 12, 15, 8, 2, tzinfo=UTC),
        ended_at=datetime(2026, 12, 15, 8, 30, 14, tzinfo=UTC),
        distance_m=Decimal("5240.000"),
        elapsed_seconds=Decimal("1694.000"),
        timer_seconds=Decimal("1694.000"),
        calories_kcal=None,
        steps=None,
        avg_heart_rate_bpm=None,
        max_heart_rate_bpm=None,
        min_heart_rate_bpm=None,
        avg_cadence_spm=None,
        max_cadence_spm=None,
        vo2_max_ml_kg_min=None,
        training_load=None,
        aerobic_training_effect=None,
        anaerobic_training_effect=None,
        avg_pace_seconds_per_km=Decimal("323.282"),
        temporal_quality="manual",
        quality_summary={
            "warnings": [],
            "mode": "treadmill",
            "incline_pct": 1.0,
            "_idempotency_key": str(uuid4()),
            "_idempotency_hash": "abc123",
        },
        metrics_version="manual-v1",
        visibility="private",
        allow_shared_route=False,
        created_at=now,
        updated_at=now,
    )
    defaults.update(overrides)
    return SimpleNamespace(**defaults)


def test_activity_create_validates_and_normalizes_treadmill_payload():
    shoe_id = uuid4()
    payload = ActivityCreate(
        title="   ",
        distance_m=5240.1234,
        timer_seconds=1694,
        activity_date="2026-12-15",
        timezone="Asia/Shanghai",
        started_at="2026-12-15T16:02:00+08:00",
        ended_at="2026-12-15T16:30:14+08:00",
        category="  跑步机 ",
        tags=["室内", " 室内 ", "有氧"],
        shoe_id=str(shoe_id),
        mode="treadmill",
        recording_method="timer",
        incline_pct=1.06,
    )
    assert payload.title is None
    assert payload.distance_m == 5240.123
    assert payload.timer_seconds == 1694.0
    assert payload.category == "跑步机"
    assert payload.tags == ["室内", "有氧"]
    assert payload.shoe_id == shoe_id
    assert payload.incline_pct == 1.1


@pytest.mark.parametrize(
    "kwargs",
    [
        {"distance_m": 0, "timer_seconds": 600},
        {"distance_m": -10, "timer_seconds": 600},
        {"distance_m": float("nan"), "timer_seconds": 600},
        {"distance_m": True, "timer_seconds": 600},
        {"distance_m": 1000},
        {"distance_m": 1000, "timer_seconds": 600, "elapsed_seconds": 500},
        {
            "distance_m": 1000,
            "timer_seconds": 600,
            "started_at": "2026-12-15T16:30:00",
        },
        {
            "distance_m": 1000,
            "timer_seconds": 600,
            "started_at": "2026-12-15T16:30:00+08:00",
            "ended_at": "2026-12-15T16:00:00+08:00",
        },
        {"distance_m": 1000, "timer_seconds": 600, "activity_date": "1899-12-31"},
        {"distance_m": 1000, "timer_seconds": 600, "timezone": "Not/A_Zone"},
        {
            "distance_m": 1000,
            "timer_seconds": 600,
            "avg_heart_rate_bpm": 180,
            "max_heart_rate_bpm": 170,
        },
        {"distance_m": 1000, "timer_seconds": 600, "incline_pct": 50},
        {"distance_m": 1000, "timer_seconds": 600, "avg_cadence_spm": 0.0001},
        {"distance_m": 1000, "timer_seconds": 600, "unexpected": "nope"},
    ],
)
def test_activity_create_rejects_invalid_inputs(kwargs):
    with pytest.raises(ValidationError):
        ActivityCreate(**kwargs)


def test_activity_update_rejects_null_distance_and_bad_hr_order():
    with pytest.raises(ValidationError):
        ActivityUpdate(distance_m=None)
    with pytest.raises(ValidationError):
        ActivityUpdate(avg_heart_rate_bpm=175, max_heart_rate_bpm=160)
    ok = ActivityUpdate(distance_m=6000, timer_seconds=1800, incline_pct=None)
    assert "incline_pct" in ok.model_fields_set and ok.incline_pct is None


def test_view_strips_private_idempotency_keys_from_quality_summary():
    activity = _make_activity()
    rendered = service.view(activity, has_route=False)
    assert rendered.quality_summary == {"warnings": [], "mode": "treadmill", "incline_pct": 1.0}
    assert "_idempotency_key" not in rendered.quality_summary
    assert "_idempotency_hash" not in rendered.quality_summary

    synced = service.sync_item_view(activity, has_route=False)
    assert synced.quality_summary == {"warnings": [], "mode": "treadmill", "incline_pct": 1.0}


def test_create_activity_rejects_account_mismatch_before_locking():
    db = MagicMock()
    payload = ActivityCreate(distance_m=3000, timer_seconds=1200, expected_owner_id=uuid4())
    with pytest.raises(ApiError) as exc:
        service.create_activity(db, uuid4(), payload, datetime(2026, 12, 15, 8, 0, tzinfo=UTC))
    assert exc.value.status_code == 409
    assert exc.value.code == "ACCOUNT_MISMATCH"
    db.scalar.assert_not_called()


def test_create_activity_computes_defaults_and_pace_and_bumps_version():
    owner = uuid4()
    user = SimpleNamespace(id=owner, timezone="Asia/Shanghai", activity_data_version=4)
    db = MagicMock()
    db.scalar.side_effect = [user, None]
    added = []

    def fake_add(obj):
        obj.id = uuid4()
        added.append(obj)

    db.add.side_effect = fake_add
    now = datetime(2026, 12, 15, 11, 15, tzinfo=UTC)  # 19:15 Asia/Shanghai -> 晚间
    payload = ActivityCreate(
        distance_m=5240,
        timer_seconds=1694,
        mode="treadmill",
        recording_method="quick_log",
        incline_pct=1.0,
    )
    key = uuid4()
    created, replayed = service.create_activity(db, owner, payload, now, idempotency_key=key)
    assert replayed is False
    assert created.title == "晚间跑步机"
    assert created.category == "跑步机"
    assert created.activity_date == date(2026, 12, 15)
    assert created.temporal_quality == "manual"
    assert created.metrics_version == "manual-v1"
    assert created.has_route is False
    assert created.avg_pace_seconds_per_km == Decimal("323.282")
    assert created.quality_summary == {
        "warnings": [],
        "mode": "treadmill",
        "recording_method": "quick_log",
        "incline_pct": 1.0,
    }
    assert added[0].quality_summary["_idempotency_key"] == str(key)
    assert user.activity_data_version == 5


def test_update_activity_blocks_metrics_on_imported_runs_and_allows_manual():
    owner = uuid4()
    user = SimpleNamespace(id=owner, activity_data_version=1)
    gpx = _make_activity(user_id=owner, source="gpx", metrics_version="gpx-v1")
    db = MagicMock()
    db.scalar.side_effect = [user, gpx, uuid4()]
    with pytest.raises(ApiError) as exc:
        service.update_activity(
            db,
            owner,
            gpx.id,
            ActivityUpdate(distance_m=6000),
            datetime(2026, 12, 15, 9, 0, tzinfo=UTC),
        )
    assert exc.value.status_code == 422
    assert exc.value.code == "METRICS_READ_ONLY"
    assert user.activity_data_version == 1

    manual = _make_activity(user_id=owner, source="manual")
    db2 = MagicMock()
    # lock_owner, owned_activity, has_route check, then detail() lookups.
    db2.scalar.side_effect = [user, manual, None, manual, None, None]
    updated = service.update_activity(
        db2,
        owner,
        manual.id,
        ActivityUpdate(distance_m=6000, timer_seconds=1800, incline_pct=None),
        datetime(2026, 12, 15, 9, 0, tzinfo=UTC),
    )
    assert updated.distance_m == Decimal("6000.000")
    assert updated.timer_seconds == Decimal("1800.000")
    assert updated.elapsed_seconds == Decimal("1800.000")
    assert updated.avg_pace_seconds_per_km == Decimal("300.000")
    assert "incline_pct" not in updated.quality_summary
    assert "_idempotency_key" in manual.quality_summary
    assert "_idempotency_key" not in updated.quality_summary
