from concurrent.futures import ThreadPoolExecutor
from datetime import UTC, date, datetime
from decimal import Decimal
from threading import Event
from uuid import UUID

import pytest
from sqlalchemy import func, select

from app.core.errors import ApiError
from app.modules.activities import service as activities_service
from app.modules.activities.model import Activity, ActivityHealthFill
from app.modules.activities.schema import ActivityUpdate
from app.modules.ai_assistant.schema import ActivityDetailInput, SearchActivitiesInput
from app.modules.ai_assistant.tools import (
    ToolContext,
    _run_get_activity_detail,
    _run_search_activities,
)
from app.modules.health_sync import service as health_sync_service
from app.modules.health_sync.model import HealthDailySummary, HealthSyncPreference
from app.modules.health_sync.schema import HealthDailyBatchUpsert
from app.modules.statistics.device_metrics import device_summary_for_range
from app.modules.users.model import User
from tests.conftest import headers, register, upload

pytestmark = pytest.mark.integration
BASE = "/api/v1/me/health-sync"


def test_health_sync_requires_authentication(clients):
    client, _, _, _ = clients
    assert client.get(f"{BASE}/settings").status_code == 401
    assert client.get(f"{BASE}/days").status_code == 401
    assert client.patch(f"{BASE}/settings", json={"enabled": True}).status_code in {401, 403}
    assert client.put(
        f"{BASE}/days",
        json={
            "items": [{"summary_date": "2026-11-20", "timezone": "Asia/Shanghai", "steps": 8000}]
        },
    ).status_code in {401, 403}


def test_health_sync_default_off_idempotent_upsert_partial_merge_timezone_and_delete(clients):
    client, _, _, app = clients
    app.state.clock = lambda: datetime(2026, 11, 23, 12, 0, tzinfo=UTC)
    register(client)

    # Default setting is strictly OFF.
    initial = client.get(f"{BASE}/settings")
    assert initial.status_code == 200, initial.text
    assert initial.json()["data"]["enabled"] is False
    assert initial.json()["data"]["stored_days"] == 0

    # Uploading while disabled is rejected and stores zero rows.
    blocked = client.put(
        f"{BASE}/days",
        headers=headers(client),
        json={
            "items": [{"summary_date": "2026-11-22", "timezone": "Asia/Shanghai", "steps": 9000}]
        },
    )
    assert blocked.status_code == 409
    assert blocked.json()["error"]["code"] == "HEALTH_SYNC_DISABLED"
    assert client.get(f"{BASE}/days").json()["data"]["total"] == 0

    # Opt-in enable.
    enabled = client.patch(f"{BASE}/settings", headers=headers(client), json={"enabled": True})
    assert enabled.status_code == 200
    assert enabled.json()["data"]["enabled"] is True

    # Reject unknown/raw fields.
    raw_rejected = client.put(
        f"{BASE}/days",
        headers=headers(client),
        json={
            "items": [
                {
                    "summary_date": "2026-11-22",
                    "timezone": "Asia/Shanghai",
                    "steps": 9000,
                    "raw_samples": [140, 145],
                }
            ]
        },
    )
    assert raw_rejected.status_code == 422

    # Reject far-future date in caller timezone.
    future = client.put(
        f"{BASE}/days",
        headers=headers(client),
        json={
            "items": [{"summary_date": "2026-11-28", "timezone": "Asia/Shanghai", "steps": 1000}]
        },
    )
    assert future.status_code == 422
    assert future.json()["error"]["code"] == "INVALID_SUMMARY_DATE"

    # Timezone boundary check: 2026-11-23T12:00Z is 2026-11-24T01:00 in Pacific/Auckland (+13),
    # and 2026-11-23T07:00 in America/New_York (-5). Both valid local calendar dates!
    first_payload = {
        "items": [
            {
                "summary_date": "2026-11-22",
                "timezone": "Asia/Shanghai",
                "steps": 10420,
                "distance_m": 8120.5,
                "active_calories_kcal": 520,
                "avg_heart_rate_bpm": 146,
                "min_heart_rate_bpm": 55,
                "max_heart_rate_bpm": 176,
                "resting_heart_rate_bpm": 52,
                "sleep_minutes": 445,
                "sleep_awake_minutes": 18,
                "sleep_awake_in_bed_minutes": 12,
                "sleep_light_minutes": 215,
                "sleep_deep_minutes": 120,
                "sleep_rem_minutes": 110,
                "hrv_rmssd_ms": 54.25,
                "oxygen_saturation_pct": 98.4,
                "vo2_max_ml_kg_min": 51.2,
                "weight_kg": 67.5,
                "body_fat_pct": 14.8,
            },
            {
                "summary_date": "2026-11-24",
                "timezone": "Pacific/Auckland",
                "steps": 3200,
            },
        ]
    }
    first = client.put(f"{BASE}/days", headers=headers(client), json=first_payload)
    assert first.status_code == 200, first.text
    assert first.json()["data"]["created_count"] == 2
    assert first.json()["data"]["updated_count"] == 0

    # Idempotent repeat upload: zero duplicates, zero updates.
    repeat = client.put(f"{BASE}/days", headers=headers(client), json=first_payload)
    assert repeat.status_code == 200, repeat.text
    assert repeat.json()["data"]["created_count"] == 0
    assert repeat.json()["data"]["updated_count"] == 0

    # Partial update on 2026-11-22 updates steps while preserving existing sleep/HRV/body fat!
    partial = client.put(
        f"{BASE}/days",
        headers=headers(client),
        json={
            "items": [
                {
                    "summary_date": "2026-11-22",
                    "timezone": "Asia/Shanghai",
                    "steps": 11200,
                }
            ]
        },
    )
    assert partial.status_code == 200, partial.text
    assert partial.json()["data"]["updated_count"] == 1
    row = partial.json()["data"]["items"][0]
    assert row["steps"] == 11200
    assert row["sleep_minutes"] == 445
    assert row["sleep_deep_minutes"] == 120
    assert row["hrv_rmssd_ms"] == "54.25"

    # List with date range filter.
    listed = client.get(f"{BASE}/days?from=2026-11-22&to=2026-11-22")
    assert listed.status_code == 200
    assert listed.json()["data"]["total"] == 1
    assert listed.json()["data"]["items"][0]["summary_date"] == "2026-11-22"

    # Delete a single day (requires non-reusable row id).
    day_24_id = client.get(f"{BASE}/days?from=2026-11-24&to=2026-11-24").json()["data"]["items"][0][
        "id"
    ]
    deleted_one = client.delete(
        f"{BASE}/days/2026-11-24?expected_id={day_24_id}", headers=headers(client)
    )
    assert deleted_one.status_code == 200
    assert deleted_one.json()["data"]["deleted"] is True
    assert (
        client.delete(
            f"{BASE}/days/2026-11-24?expected_id={day_24_id}", headers=headers(client)
        ).status_code
        == 404
    )

    # Delete all and disable atomically.
    deleted_all = client.delete(f"{BASE}/days?disable=true", headers=headers(client))
    assert deleted_all.status_code == 200
    assert deleted_all.json()["data"]["deleted_count"] == 1

    after = client.get(f"{BASE}/settings").json()["data"]
    assert after["enabled"] is False
    assert after["stored_days"] == 0
    assert client.get(f"{BASE}/days").json()["data"]["total"] == 0

    # Future uploads are now blocked again.
    blocked_again = client.put(
        f"{BASE}/days",
        headers=headers(client),
        json={"items": [{"summary_date": "2026-11-22", "timezone": "Asia/Shanghai", "steps": 100}]},
    )
    assert blocked_again.status_code == 409


def test_other_user_cannot_read_or_delete_health_sync_days(clients):
    a, b, _, app = clients
    app.state.clock = lambda: datetime(2026, 11, 23, 12, 0, tzinfo=UTC)
    register(a)
    register(b)

    assert (
        a.patch(f"{BASE}/settings", headers=headers(a), json={"enabled": True}).status_code == 200
    )
    assert (
        a.put(
            f"{BASE}/days",
            headers=headers(a),
            json={
                "items": [
                    {
                        "summary_date": "2026-11-22",
                        "timezone": "Asia/Shanghai",
                        "steps": 12345,
                        "hrv_rmssd_ms": 61.5,
                    }
                ]
            },
        ).status_code
        == 200
    )

    # User B sees 0 rows and gets 404 when trying to delete user A's date.
    b_list = b.get(f"{BASE}/days")
    assert b_list.status_code == 200
    assert b_list.json()["data"]["total"] == 0
    assert "12345" not in b_list.text

    a_row_id = a.get(f"{BASE}/days?from=2026-11-22&to=2026-11-22").json()["data"]["items"][0]["id"]
    b_del = b.delete(f"{BASE}/days/2026-11-22?expected_id={a_row_id}", headers=headers(b))
    assert b_del.status_code == 404

    b_del_all = b.delete(f"{BASE}/days", headers=headers(b))
    assert b_del_all.status_code == 200
    assert b_del_all.json()["data"]["deleted_count"] == 0

    # User A's row is completely intact.
    a_list = a.get(f"{BASE}/days").json()["data"]
    assert a_list["total"] == 1
    assert a_list["items"][0]["steps"] == 12345


def test_activity_missing_only_fill_never_overwrites_gps_distance_or_existing_metrics(clients):
    client, _, _, app = clients
    owner_id = UUID(register(client))
    activity_id = upload(client).json()["data"]["activity"]["id"]
    before = client.get(f"/api/v1/activities/{activity_id}").json()["data"]
    assert before["has_route"] is True
    original_distance = before["distance_m"]

    # Default OFF: direct PATCH with fill_missing_metrics must return 409 and write 0 rows.
    blocked = client.patch(
        f"/api/v1/activities/{activity_id}",
        headers=headers(client),
        json={"fill_missing_metrics": {"steps": 6200}},
    )
    assert blocked.status_code == 409, blocked.text
    assert blocked.json()["error"]["code"] == "HEALTH_SYNC_DISABLED"
    with app.state.session_factory() as db:
        fill_count = db.scalar(
            select(func.count())
            .select_from(ActivityHealthFill)
            .where(ActivityHealthFill.user_id == owner_id)
        )
        assert fill_count == 0

    # Ordinary activity edits still succeed while health sync is OFF.
    ordinary = client.patch(
        f"/api/v1/activities/{activity_id}",
        headers=headers(client),
        json={"title": "Edited while sync off"},
    )
    assert ordinary.status_code == 200, ordinary.text
    assert ordinary.json()["data"]["title"] == "Edited while sync off"

    # Enable health sync -> first fill populates calories/steps/HR while preserving GPS distance.
    assert (
        client.patch(
            f"{BASE}/settings", headers=headers(client), json={"enabled": True}
        ).status_code
        == 200
    )
    patched = client.patch(
        f"/api/v1/activities/{activity_id}",
        headers=headers(client),
        json={
            "fill_missing_metrics": {
                "distance_m": 99999.0,
                "calories_kcal": 410,
                "steps": 6200,
                "avg_heart_rate_bpm": 150,
                "max_heart_rate_bpm": 175,
            }
        },
    )
    assert patched.status_code == 200, patched.text
    after_first = patched.json()["data"]
    assert after_first["distance_m"] == original_distance
    assert after_first["calories_kcal"] == 410
    assert after_first["steps"] == 6200
    assert after_first["avg_heart_rate_bpm"] == 150
    assert after_first["max_heart_rate_bpm"] == 175

    # Second fill must NOT overwrite any already-populated field.
    second = client.patch(
        f"/api/v1/activities/{activity_id}",
        headers=headers(client),
        json={
            "fill_missing_metrics": {
                "calories_kcal": 999,
                "steps": 99999,
                "avg_heart_rate_bpm": 190,
                "max_heart_rate_bpm": 200,
            }
        },
    )
    assert second.status_code == 200, second.text
    after_second = second.json()["data"]
    assert after_second["calories_kcal"] == 410
    assert after_second["steps"] == 6200
    assert after_second["avg_heart_rate_bpm"] == 150
    assert after_second["max_heart_rate_bpm"] == 175


def test_activity_missing_only_fill_preserves_explicit_zero_timer_without_pace_error(clients):
    client, _, _, app = clients
    owner_id = UUID(register(client))
    assert (
        client.patch(
            f"{BASE}/settings", headers=headers(client), json={"enabled": True}
        ).status_code
        == 200
    )

    with app.state.session_factory() as db:
        zero_timer = Activity(
            user_id=owner_id,
            source="mifitness",
            title="Zero timer run",
            activity_date=date(2026, 11, 22),
            date_source="timestamp",
            timezone="Asia/Shanghai",
            started_at=datetime(2026, 11, 22, 0, 0, tzinfo=UTC),
            ended_at=datetime(2026, 11, 22, 0, 30, tzinfo=UTC),
            distance_m=Decimal("0.000"),
            elapsed_seconds=Decimal("1800.000"),
            timer_seconds=Decimal("0.000"),
            avg_pace_seconds_per_km=None,
            temporal_quality="complete",
            quality_summary={},
            metrics_version="v1",
        )
        null_timer = Activity(
            user_id=owner_id,
            source="mifitness",
            title="Null timer run",
            activity_date=date(2026, 11, 22),
            date_source="timestamp",
            timezone="Asia/Shanghai",
            started_at=datetime(2026, 11, 22, 1, 0, tzinfo=UTC),
            ended_at=datetime(2026, 11, 22, 1, 30, tzinfo=UTC),
            distance_m=Decimal("0.000"),
            elapsed_seconds=Decimal("1800.000"),
            timer_seconds=None,
            avg_pace_seconds_per_km=None,
            temporal_quality="complete",
            quality_summary={},
            metrics_version="v1",
        )
        db.add_all([zero_timer, null_timer])
        db.commit()
        zero_timer_id = str(zero_timer.id)
        null_timer_id = str(null_timer.id)

    # Explicit timer_seconds=0 must NOT fall back to elapsed_seconds or fail pace_inputs CHECK.
    zero_resp = client.patch(
        f"/api/v1/activities/{zero_timer_id}",
        headers=headers(client),
        json={"fill_missing_metrics": {"distance_m": 5000.0, "steps": 4800}},
    )
    assert zero_resp.status_code == 200, zero_resp.text
    zero_data = zero_resp.json()["data"]
    assert Decimal(zero_data["distance_m"]) == Decimal("5000.000")
    assert zero_data["avg_pace_seconds_per_km"] is None
    assert zero_data["steps"] == 4800

    # When timer_seconds is None, elapsed_seconds IS used to derive pace cleanly.
    null_resp = client.patch(
        f"/api/v1/activities/{null_timer_id}",
        headers=headers(client),
        json={"fill_missing_metrics": {"distance_m": 5000.0}},
    )
    assert null_resp.status_code == 200, null_resp.text
    null_data = null_resp.json()["data"]
    assert Decimal(null_data["distance_m"]) == Decimal("5000.000")
    assert Decimal(null_data["avg_pace_seconds_per_km"]) == Decimal("360.000")


@pytest.mark.parametrize("keep_sync_enabled_after_fill", [False, True])
def test_hc_activity_fill_never_leaks_to_showcase_sharing_together_or_ai(
    clients, keep_sync_enabled_after_fill
):
    client, anon_client, _, app = clients
    # Both apps share the clock: share links last 30 days and the anonymous side opens them.
    app.state.clock = lambda: datetime(2026, 11, 23, 12, 0, tzinfo=UTC)
    anon_client.app.state.clock = app.state.clock
    owner_id = UUID(register(client))

    # Make user the site owner on both app instances, with public profile, showcase, and together.
    with app.state.session_factory() as db:
        user = db.get(User, owner_id)
        app.state.settings.site_owner_email = user.email_normalized
        anon_client.app.state.settings.site_owner_email = user.email_normalized
        user.profile_is_public = True
        user.showcase_enabled = True
        user.together_allowed = True
        user.together_enabled = True
        db.commit()

    # Enable opt-in sync switch to permit confirmed activity health fills.
    enable_resp = client.patch(f"{BASE}/settings", headers=headers(client), json={"enabled": True})
    assert enable_resp.status_code == 200

    # 1. Routed public GPX activity (missing calories, steps, avg/max HR)
    routed_id = upload(client).json()["data"]["activity"]["id"]
    vis_resp = client.patch(
        f"/api/v1/activities/{routed_id}",
        headers=headers(client),
        json={"visibility": "public"},
    )
    assert vis_resp.status_code == 200
    link_resp = client.post(
        f"/api/v1/activities/{routed_id}/shares",
        headers=headers(client),
        json={},
    )
    assert link_resp.status_code == 201
    share_token = link_resp.json()["data"]["share_url"].rsplit("/", 1)[-1]

    # 2. Route-less public 0-distance activity (missing distance, pace, calories, steps, HR)
    with app.state.session_factory() as db:
        routeless = Activity(
            user_id=owner_id,
            source="manual",
            title="Public routeless run",
            activity_date=date(2026, 11, 22),
            date_source="timestamp",
            timezone="Asia/Shanghai",
            started_at=datetime(2026, 11, 22, 0, 0, tzinfo=UTC),
            ended_at=datetime(2026, 11, 22, 0, 30, tzinfo=UTC),
            distance_m=Decimal("0.000"),
            elapsed_seconds=Decimal("1800.000"),
            timer_seconds=None,
            avg_pace_seconds_per_km=None,
            temporal_quality="complete",
            quality_summary={},
            metrics_version="v1",
            visibility="public",
        )
        db.add(routeless)
        db.commit()
        routeless_id = str(routeless.id)

    link2_resp = client.post(
        f"/api/v1/activities/{routeless_id}/shares",
        headers=headers(client),
        json={},
    )
    assert link2_resp.status_code == 201
    share_token_routeless = link2_resp.json()["data"]["share_url"].rsplit("/", 1)[-1]

    # Apply Health Connect missing-only fills to both activities.
    fill_routed = client.patch(
        f"/api/v1/activities/{routed_id}",
        headers=headers(client),
        json={
            "fill_missing_metrics": {
                "calories_kcal": 388,
                "steps": 5432,
                "avg_heart_rate_bpm": 153,
                "max_heart_rate_bpm": 179,
            }
        },
    )
    assert fill_routed.status_code == 200, fill_routed.text

    fill_routeless = client.patch(
        f"/api/v1/activities/{routeless_id}",
        headers=headers(client),
        json={
            "fill_missing_metrics": {
                "distance_m": 6000.0,
                "calories_kcal": 412,
                "steps": 6123,
                "avg_heart_rate_bpm": 149,
                "max_heart_rate_bpm": 172,
            }
        },
    )
    assert fill_routeless.status_code == 200, fill_routeless.text

    if not keep_sync_enabled_after_fill:
        disable_resp = client.patch(
            f"{BASE}/settings", headers=headers(client), json={"enabled": False}
        )
        assert disable_resp.status_code == 200

    # Authenticated owner MUST still see HC-filled values in detail, list, and sync.
    owner_routed = client.get(f"/api/v1/activities/{routed_id}").json()["data"]
    assert owner_routed["calories_kcal"] == 388
    assert owner_routed["steps"] == 5432
    assert owner_routed["avg_heart_rate_bpm"] == 153
    assert owner_routed["max_heart_rate_bpm"] == 179

    owner_routeless = client.get(f"/api/v1/activities/{routeless_id}").json()["data"]
    assert Decimal(owner_routeless["distance_m"]) == Decimal("6000.000")
    assert Decimal(owner_routeless["avg_pace_seconds_per_km"]) == Decimal("300.000")
    assert owner_routeless["steps"] == 6123

    sync_items = {
        item["id"]: item for item in client.get("/api/v1/activities/sync").json()["data"]["items"]
    }
    assert sync_items[routed_id]["steps"] == 5432
    assert Decimal(sync_items[routeless_id]["distance_m"]) == Decimal("6000.000")

    # Anonymous showcase detail & listing MUST exclude all HC-filled values.
    sc_routed = anon_client.get(f"/api/v1/showcase/activities/{routed_id}").json()["data"]
    assert sc_routed["calories_kcal"] is None
    assert sc_routed["steps"] is None
    assert sc_routed["avg_heart_rate_bpm"] is None
    assert sc_routed["max_heart_rate_bpm"] is None

    sc_routeless = anon_client.get(f"/api/v1/showcase/activities/{routeless_id}").json()["data"]
    assert Decimal(sc_routeless["distance_m"]) == Decimal("0.000")
    assert sc_routeless["avg_pace_seconds_per_km"] is None
    assert sc_routeless["calories_kcal"] is None
    assert sc_routeless["steps"] is None
    assert sc_routeless["avg_heart_rate_bpm"] is None
    assert sc_routeless["max_heart_rate_bpm"] is None

    sc_list = {
        item["id"]: item
        for item in anon_client.get("/api/v1/showcase/activities").json()["data"]["items"]
    }
    assert sc_list[routed_id]["steps"] is None
    assert sc_list[routed_id]["avg_heart_rate_bpm"] is None
    assert Decimal(sc_list[routeless_id]["distance_m"]) == Decimal("0.000")

    # Public activity endpoint & share links MUST exclude HC-filled distance/pace.
    pub_routeless = anon_client.get(f"/api/v1/public/activities/{routeless_id}").json()["data"]
    assert Decimal(pub_routeless["distance_m"]) == Decimal("0.000")
    assert pub_routeless["avg_pace_seconds_per_km"] is None

    shared_routeless = anon_client.get(f"/api/v1/shared/{share_token_routeless}").json()["data"]
    assert Decimal(shared_routeless["distance_m"]) == Decimal("0.000")
    assert shared_routeless["avg_pace_seconds_per_km"] is None
    assert anon_client.get(f"/api/v1/shared/{share_token}").status_code == 200

    # Together feed MUST exclude HC-filled heart rate and distance.
    together_items = {
        item["id"]: item
        for item in anon_client.get("/api/v1/together/feed").json()["data"]["items"]
    }
    assert together_items[routed_id]["avg_heart_rate_bpm"] is None
    assert Decimal(together_items[routeless_id]["distance_m"]) == Decimal("0.000")
    assert together_items[routeless_id]["avg_heart_rate_bpm"] is None

    # AI assistant tools MUST exclude all HC-filled metrics.
    ctx = ToolContext(owner_id=owner_id, timezone="Asia/Shanghai", today=date(2026, 11, 23))
    with app.state.session_factory() as db:
        ai_routed = _run_get_activity_detail(
            db, ctx, ActivityDetailInput(activity_id=UUID(routed_id))
        )
        assert ai_routed["calories_kcal"] is None
        assert ai_routed["steps"] is None
        assert ai_routed["avg_heart_rate_bpm"] is None
        assert ai_routed["max_heart_rate_bpm"] is None

        ai_routeless = _run_get_activity_detail(
            db, ctx, ActivityDetailInput(activity_id=UUID(routeless_id))
        )
        assert Decimal(ai_routeless["distance_m"]) == Decimal("0.000")
        assert ai_routeless["avg_pace_seconds_per_km"] is None
        assert ai_routeless["steps"] is None
        assert ai_routeless["avg_heart_rate_bpm"] is None

        ai_search = {
            item["activity_id"]: item
            for item in _run_search_activities(db, ctx, SearchActivitiesInput())["items"]
        }
        assert ai_search[routed_id]["avg_heart_rate_bpm"] is None
        assert Decimal(ai_search[routeless_id]["distance_m"]) == Decimal("0.000")

        dev_summary = device_summary_for_range(db, owner_id)
        assert dev_summary["avg_heart_rate_bpm"] is None
        assert dev_summary["calories_kcal"] is None
        assert dev_summary["steps"] is None


def test_delete_disable_and_inflight_upload_serialize_in_both_orders(clients):
    client, _, _, app = clients
    now = datetime(2026, 11, 23, 12, 0, tzinfo=UTC)
    owner_id = UUID(register(client))
    assert (
        client.patch(
            f"{BASE}/settings", headers=headers(client), json={"enabled": True}
        ).status_code
        == 200
    )

    payload_1 = HealthDailyBatchUpsert.model_validate(
        {"items": [{"summary_date": "2026-11-22", "timezone": "Asia/Shanghai", "steps": 9001}]}
    )

    # Order 1: Upload A acquires lock and flushes before committing; Delete+Disable B waits on
    # the same per-user transaction lock until A commits, then deletes A's row and disables sync.
    a_flushed = Event()
    b_started = Event()

    def run_delete_disable():
        with app.state.session_factory() as db_b:
            b_started.set()
            deleted = health_sync_service.delete_all_days(db_b, owner_id, True, now)
            db_b.commit()
            return deleted

    with app.state.session_factory() as db_a, ThreadPoolExecutor(max_workers=1) as pool:
        health_sync_service.upsert_days(db_a, owner_id, payload_1, now)
        a_flushed.set()
        future_b = pool.submit(run_delete_disable)
        assert b_started.wait(timeout=5)
        # B is blocked waiting on the user's advisory xact lock until A commits.
        assert not future_b.done()
        db_a.commit()
        deleted_count = future_b.result(timeout=5)

    assert deleted_count == 1
    with app.state.session_factory() as check_db:
        pref = check_db.get(HealthSyncPreference, owner_id)
        assert pref is not None and pref.enabled is False
        remaining = check_db.scalar(
            select(func.count())
            .select_from(HealthDailySummary)
            .where(HealthDailySummary.user_id == owner_id)
        )
        assert remaining == 0

    # Order 2: Re-enable, seed a row, then Delete+Disable B holds lock first; Upload A blocks
    # until B commits and MUST then be rejected with 409 HEALTH_SYNC_DISABLED leaving 0 rows.
    with app.state.session_factory() as setup_db:
        health_sync_service.update_settings(setup_db, owner_id, True, now)
        health_sync_service.upsert_days(setup_db, owner_id, payload_1, now)
        setup_db.commit()

    a_started = Event()

    def run_upload_after_disable():
        with app.state.session_factory() as db_a:
            a_started.set()
            try:
                health_sync_service.upsert_days(db_a, owner_id, payload_1, now)
                db_a.commit()
                return None
            except ApiError as exc:
                db_a.rollback()
                return exc

    with app.state.session_factory() as db_b, ThreadPoolExecutor(max_workers=1) as pool:
        deleted_2 = health_sync_service.delete_all_days(db_b, owner_id, True, now)
        future_a = pool.submit(run_upload_after_disable)
        assert a_started.wait(timeout=5)
        assert not future_a.done()
        db_b.commit()
        upload_err = future_a.result(timeout=5)

    assert deleted_2 == 1
    assert isinstance(upload_err, ApiError)
    assert upload_err.status_code == 409
    assert upload_err.code == "HEALTH_SYNC_DISABLED"
    with app.state.session_factory() as check_db:
        pref = check_db.get(HealthSyncPreference, owner_id)
        assert pref is not None and pref.enabled is False
        remaining = check_db.scalar(
            select(func.count())
            .select_from(HealthDailySummary)
            .where(HealthDailySummary.user_id == owner_id)
        )
        assert remaining == 0


def test_concurrent_first_time_uploads_and_preference_creation_have_no_23505(clients):
    client, _, _, app = clients
    now = datetime(2026, 11, 23, 12, 0, tzinfo=UTC)
    owner_id = UUID(register(client))

    # 1. Concurrent first-time preference creation from two independent sessions.
    def enable_once():
        with app.state.session_factory() as db:
            res = health_sync_service.update_settings(db, owner_id, True, now)
            db.commit()
            return res.enabled

    with ThreadPoolExecutor(max_workers=2) as pool:
        results = list(pool.map(lambda _: enable_once(), range(2)))
    assert results == [True, True]

    # 2. Concurrent first-time upload of the same day with identical payload.
    same_payload = HealthDailyBatchUpsert.model_validate(
        {"items": [{"summary_date": "2026-11-21", "timezone": "Asia/Shanghai", "steps": 8888}]}
    )

    def upload_payload(payload):
        with app.state.session_factory() as db:
            res = health_sync_service.upsert_days(db, owner_id, payload, now)
            db.commit()
            return res

    with ThreadPoolExecutor(max_workers=2) as pool:
        f1 = pool.submit(upload_payload, same_payload)
        f2 = pool.submit(upload_payload, same_payload)
        r1, r2 = f1.result(timeout=5), f2.result(timeout=5)
    assert r1.synced_count == 1 and r2.synced_count == 1

    # 3. Concurrent first-time upload of the same day with disjoint fields merges cleanly.
    p_steps = HealthDailyBatchUpsert.model_validate(
        {"items": [{"summary_date": "2026-11-22", "timezone": "Asia/Shanghai", "steps": 12345}]}
    )
    p_weight = HealthDailyBatchUpsert.model_validate(
        {"items": [{"summary_date": "2026-11-22", "timezone": "Asia/Shanghai", "weight_kg": 68.5}]}
    )
    with ThreadPoolExecutor(max_workers=2) as pool:
        fa = pool.submit(upload_payload, p_steps)
        fb = pool.submit(upload_payload, p_weight)
        fa.result(timeout=5)
        fb.result(timeout=5)

    with app.state.session_factory() as db:
        rows = db.scalars(
            select(HealthDailySummary)
            .where(HealthDailySummary.user_id == owner_id)
            .order_by(HealthDailySummary.summary_date.asc())
        ).all()
        assert len(rows) == 2
        assert rows[0].summary_date == date(2026, 11, 21)
        assert rows[0].steps == 8888
        assert rows[1].summary_date == date(2026, 11, 22)
        assert rows[1].steps == 12345
        assert rows[1].weight_kg == Decimal("68.50")


def test_cross_timezone_partial_merge_rejected_and_dst_same_timezone_reupload_works(clients):
    client, _, _, app = clients
    app.state.clock = lambda: datetime(2026, 11, 2, 12, 0, tzinfo=UTC)
    register(client)
    assert (
        client.patch(
            f"{BASE}/settings", headers=headers(client), json={"enabled": True}
        ).status_code
        == 200
    )

    # Save 2026-03-08 (US spring-forward DST date) in UTC with 123 steps.
    first = client.put(
        f"{BASE}/days",
        headers=headers(client),
        json={"items": [{"summary_date": "2026-03-08", "timezone": "UTC", "steps": 123}]},
    )
    assert first.status_code == 200, first.text

    # Partial upload for same calendar date in America/New_York MUST be rejected (409) instead
    # of relabeling UTC's 123 steps under America/New_York.
    conflict = client.put(
        f"{BASE}/days",
        headers=headers(client),
        json={
            "items": [
                {"summary_date": "2026-03-08", "timezone": "America/New_York", "weight_kg": 70.0}
            ]
        },
    )
    assert conflict.status_code == 409
    assert conflict.json()["error"]["code"] == "HEALTH_SYNC_TIMEZONE_CONFLICT"

    stored = client.get(f"{BASE}/days?from=2026-03-08&to=2026-03-08").json()["data"]["items"][0]
    assert stored["timezone"] == "UTC"
    assert stored["steps"] == 123
    assert stored["weight_kg"] is None

    # After explicitly deleting the old UTC day, uploading under America/New_York across both
    # spring-forward (2026-03-08) and fall-back (2026-11-01) DST dates + partial re-upload works.
    assert (
        client.delete(
            f"{BASE}/days/2026-03-08?expected_id={stored['id']}", headers=headers(client)
        ).status_code
        == 200
    )
    dst_initial = client.put(
        f"{BASE}/days",
        headers=headers(client),
        json={
            "items": [
                {"summary_date": "2026-03-08", "timezone": "America/New_York", "steps": 8100},
                {"summary_date": "2026-11-01", "timezone": "America/New_York", "steps": 9400},
            ]
        },
    )
    assert dst_initial.status_code == 200, dst_initial.text

    dst_partial = client.put(
        f"{BASE}/days",
        headers=headers(client),
        json={
            "items": [
                {"summary_date": "2026-03-08", "timezone": "America/New_York", "weight_kg": 70.0},
                {
                    "summary_date": "2026-11-01",
                    "timezone": "America/New_York",
                    "sleep_minutes": 460,
                },
            ]
        },
    )
    assert dst_partial.status_code == 200, dst_partial.text
    by_day = {
        row["summary_date"]: row for row in client.get(f"{BASE}/days").json()["data"]["items"]
    }
    assert by_day["2026-03-08"]["timezone"] == "America/New_York"
    assert by_day["2026-03-08"]["steps"] == 8100
    assert Decimal(by_day["2026-03-08"]["weight_kg"]) == Decimal("70.00")
    assert by_day["2026-11-01"]["steps"] == 9400
    assert by_day["2026-11-01"]["sleep_minutes"] == 460


def test_decimal_rounding_boundaries_return_422_never_500(clients):
    client, _, _, app = clients
    app.state.clock = lambda: datetime(2026, 11, 23, 12, 0, tzinfo=UTC)
    owner_id = UUID(register(client))
    assert (
        client.patch(
            f"{BASE}/settings", headers=headers(client), json={"enabled": True}
        ).status_code
        == 200
    )

    # Rounding to zero or overflowing Numeric(12, 3) returns 422, never 500.
    for bad_item in (
        {"summary_date": "2026-11-22", "timezone": "Asia/Shanghai", "hrv_rmssd_ms": 0.001},
        {"summary_date": "2026-11-22", "timezone": "Asia/Shanghai", "distance_m": 999999999.9999},
    ):
        resp = client.put(f"{BASE}/days", headers=headers(client), json={"items": [bad_item]})
        assert resp.status_code == 422, resp.text

    # Exact min positive (0.01) and exact max storable (999999999.999) succeed with 200.
    ok_resp = client.put(
        f"{BASE}/days",
        headers=headers(client),
        json={
            "items": [
                {
                    "summary_date": "2026-11-22",
                    "timezone": "Asia/Shanghai",
                    "hrv_rmssd_ms": 0.01,
                    "distance_m": 999999999.999,
                }
            ]
        },
    )
    assert ok_resp.status_code == 200, ok_resp.text
    saved = ok_resp.json()["data"]["items"][0]
    assert Decimal(saved["hrv_rmssd_ms"]) == Decimal("0.01")
    assert Decimal(saved["distance_m"]) == Decimal("999999999.999")

    # Same rounding guard on route-less activity distance fill.
    with app.state.session_factory() as db:
        act = Activity(
            user_id=owner_id,
            source="manual",
            title="Boundary run",
            activity_date=date(2026, 11, 22),
            date_source="timestamp",
            timezone="Asia/Shanghai",
            distance_m=Decimal("0.000"),
            elapsed_seconds=Decimal("1800.000"),
            timer_seconds=None,
            avg_pace_seconds_per_km=None,
            temporal_quality="complete",
            quality_summary={},
            metrics_version="v1",
        )
        db.add(act)
        db.commit()
        act_id = str(act.id)

    for bad_dist in (0.0001, 999999999.9999):
        bad_act = client.patch(
            f"/api/v1/activities/{act_id}",
            headers=headers(client),
            json={"fill_missing_metrics": {"distance_m": bad_dist}},
        )
        assert bad_act.status_code == 422, bad_act.text

    ok_act = client.patch(
        f"/api/v1/activities/{act_id}",
        headers=headers(client),
        json={"fill_missing_metrics": {"distance_m": 999999999.999}},
    )
    assert ok_act.status_code == 200, ok_act.text
    assert Decimal(ok_act.json()["data"]["distance_m"]) == Decimal("999999999.999")


def test_stale_single_day_delete_protects_rebuilt_day_across_timezones_and_same_timezone(clients):
    client_a, client_b, _, app = clients
    app.state.clock = lambda: datetime(2026, 11, 23, 12, 0, tzinfo=UTC)
    client_b.app.state.clock = app.state.clock
    register(client_a)
    # Share cookies so client_b acts as a second session of the same account.
    client_b.cookies.update(client_a.cookies)

    assert (
        client_a.patch(
            f"{BASE}/settings", headers=headers(client_a), json={"enabled": True}
        ).status_code
        == 200
    )

    # Seed an unrelated day (2026-11-20) and a conflicting day (2026-11-22 in UTC).
    seed = client_a.put(
        f"{BASE}/days",
        headers=headers(client_a),
        json={
            "items": [
                {"summary_date": "2026-11-20", "timezone": "Asia/Shanghai", "steps": 7777},
                {"summary_date": "2026-11-22", "timezone": "UTC", "steps": 123},
            ]
        },
    )
    assert seed.status_code == 200, seed.text

    # Client A inspects 2026-11-22 and holds its non-reusable row id.
    days_before = client_a.get(f"{BASE}/days?from=2026-11-22&to=2026-11-22").json()["data"]["items"]
    assert len(days_before) == 1
    stale_id_utc = days_before[0]["id"]

    # Missing, empty, or malformed expected_id MUST be rejected with 422 without deleting the row.
    for bad_url in (
        f"{BASE}/days/2026-11-22",
        f"{BASE}/days/2026-11-22?expected_id=",
        f"{BASE}/days/2026-11-22?expected_id=not-a-uuid",
    ):
        bad_del = client_a.delete(bad_url, headers=headers(client_a))
        assert bad_del.status_code == 422, f"{bad_url} -> {bad_del.status_code} {bad_del.text}"
    still_present = client_a.get(f"{BASE}/days").json()["data"]
    assert still_present["total"] == 2
    assert {r["summary_date"]: r["id"] for r in still_present["items"]}["2026-11-22"] == (
        stale_id_utc
    )

    # Client B deletes 2026-11-22 with valid expected_id and rebuilds it in Asia/Singapore.
    b_del = client_b.delete(
        f"{BASE}/days/2026-11-22?expected_id={stale_id_utc}", headers=headers(client_b)
    )
    assert b_del.status_code == 200, b_del.text
    b_rebuild = client_b.put(
        f"{BASE}/days",
        headers=headers(client_b),
        json={
            "items": [{"summary_date": "2026-11-22", "timezone": "Asia/Singapore", "steps": 9999}]
        },
    )
    assert b_rebuild.status_code == 200, b_rebuild.text
    rebuilt_sg_id = b_rebuild.json()["data"]["items"][0]["id"]
    assert rebuilt_sg_id != stale_id_utc

    # Client A clicks stale delete button with stale_id_utc -> MUST return 409 and preserve B's row!
    a_stale_del = client_a.delete(
        f"{BASE}/days/2026-11-22?expected_id={stale_id_utc}", headers=headers(client_a)
    )
    assert a_stale_del.status_code == 409, a_stale_del.text
    assert a_stale_del.json()["error"]["code"] == "HEALTH_SYNC_DAY_STALE"

    after_cross_tz = {
        row["summary_date"]: row for row in client_a.get(f"{BASE}/days").json()["data"]["items"]
    }
    assert set(after_cross_tz) == {"2026-11-20", "2026-11-22"}
    assert after_cross_tz["2026-11-20"]["steps"] == 7777
    assert after_cross_tz["2026-11-22"]["id"] == rebuilt_sg_id
    assert after_cross_tz["2026-11-22"]["timezone"] == "Asia/Singapore"
    assert after_cross_tz["2026-11-22"]["steps"] == 9999
    assert client_a.get(f"{BASE}/settings").json()["data"]["stored_days"] == 2

    # Same-timezone rebuild: B deletes Asia/Singapore row and rebuilds with the SAME Asia/Singapore
    # timezone -> A's stale delete using rebuilt_sg_id MUST STILL be rejected with 409!
    assert (
        client_b.delete(
            f"{BASE}/days/2026-11-22?expected_id={rebuilt_sg_id}", headers=headers(client_b)
        ).status_code
        == 200
    )
    b_same_tz = client_b.put(
        f"{BASE}/days",
        headers=headers(client_b),
        json={
            "items": [{"summary_date": "2026-11-22", "timezone": "Asia/Singapore", "steps": 8888}]
        },
    )
    assert b_same_tz.status_code == 200
    rebuilt_sg_id_2 = b_same_tz.json()["data"]["items"][0]["id"]
    assert rebuilt_sg_id_2 != rebuilt_sg_id

    a_stale_same_tz = client_a.delete(
        f"{BASE}/days/2026-11-22?expected_id={rebuilt_sg_id}", headers=headers(client_a)
    )
    assert a_stale_same_tz.status_code == 409
    assert a_stale_same_tz.json()["error"]["code"] == "HEALTH_SYNC_DAY_STALE"
    still_sg2 = client_a.get(f"{BASE}/days?from=2026-11-22&to=2026-11-22").json()["data"]["items"]
    assert still_sg2[0]["id"] == rebuilt_sg_id_2
    assert still_sg2[0]["steps"] == 8888

    # Valid expected_id deletes cleanly; retrying the same id after a lost response returns 404 and
    # leaves 2026-11-20 completely untouched.
    valid_del = client_a.delete(
        f"{BASE}/days/2026-11-22?expected_id={rebuilt_sg_id_2}", headers=headers(client_a)
    )
    assert valid_del.status_code == 200
    lost_response_retry = client_a.delete(
        f"{BASE}/days/2026-11-22?expected_id={rebuilt_sg_id_2}", headers=headers(client_a)
    )
    assert lost_response_retry.status_code == 404
    remaining = client_a.get(f"{BASE}/days").json()["data"]
    assert remaining["total"] == 1
    assert remaining["items"][0]["summary_date"] == "2026-11-20"
    assert remaining["items"][0]["steps"] == 7777


def test_activity_health_fill_respects_sync_switch_and_serializes_with_disable(clients):
    client, _, _, app = clients
    now = datetime(2026, 11, 23, 12, 0, tzinfo=UTC)
    owner_id = UUID(register(client))
    act_1_id = UUID(upload(client).json()["data"]["activity"]["id"])
    with app.state.session_factory() as db:
        act_2 = Activity(
            user_id=owner_id,
            source="manual",
            title="Second run for switch check",
            activity_date=date(2026, 11, 23),
            date_source="timestamp",
            timezone="Asia/Shanghai",
            distance_m=Decimal("5000.000"),
            elapsed_seconds=Decimal("1500.000"),
            timer_seconds=None,
            avg_pace_seconds_per_km=Decimal("300.000"),
            temporal_quality="complete",
            quality_summary={},
            metrics_version="v1",
        )
        db.add(act_2)
        db.commit()
        act_2_id = act_2.id

    # Enable -> fill act_1 succeeds -> disable -> fill act_2 rejected while ordinary PATCH works.
    assert (
        client.patch(
            f"{BASE}/settings", headers=headers(client), json={"enabled": True}
        ).status_code
        == 200
    )
    ok_fill = client.patch(
        f"/api/v1/activities/{act_1_id}",
        headers=headers(client),
        json={"fill_missing_metrics": {"steps": 5100}},
    )
    assert ok_fill.status_code == 200
    assert ok_fill.json()["data"]["steps"] == 5100

    assert (
        client.patch(
            f"{BASE}/settings", headers=headers(client), json={"enabled": False}
        ).status_code
        == 200
    )
    # Fill-only PATCH while disabled MUST return 409 HEALTH_SYNC_DISABLED with 0 fill rows.
    fill_only_rejected = client.patch(
        f"/api/v1/activities/{act_2_id}",
        headers=headers(client),
        json={"fill_missing_metrics": {"steps": 5200}},
    )
    assert fill_only_rejected.status_code == 409
    assert fill_only_rejected.json()["error"]["code"] == "HEALTH_SYNC_DISABLED"
    assert client.get(f"/api/v1/activities/{act_2_id}").json()["data"]["steps"] is None
    with app.state.session_factory() as check_db:
        assert check_db.get(ActivityHealthFill, act_2_id) is None

    # Mixed PATCH (ordinary field + health fill) while disabled MUST preserve the ordinary field,
    # skip writing any ActivityHealthFill row, and report health_fill_skipped_reason explicitly.
    mixed_while_disabled = client.patch(
        f"/api/v1/activities/{act_2_id}",
        headers=headers(client),
        json={"title": "Saved while sync off", "fill_missing_metrics": {"steps": 5200}},
    )
    assert mixed_while_disabled.status_code == 200, mixed_while_disabled.text
    mixed_data = mixed_while_disabled.json()["data"]
    assert mixed_data["title"] == "Saved while sync off"
    assert mixed_data["steps"] is None
    assert mixed_data["health_fill_skipped_reason"] == "health_sync_disabled"
    with app.state.session_factory() as check_db:
        assert check_db.get(ActivityHealthFill, act_2_id) is None

    # Ordinary edit without fill_missing_metrics still works cleanly with null skipped reason.
    ordinary_after_disable = client.patch(
        f"/api/v1/activities/{act_2_id}",
        headers=headers(client),
        json={"title": "Regular edit works"},
    )
    assert ordinary_after_disable.status_code == 200
    assert ordinary_after_disable.json()["data"]["title"] == "Regular edit works"
    assert "health_fill_skipped_reason" not in ordinary_after_disable.json()["data"]

    # Order 1a: Disable acquires health_sync lock first; concurrent mixed PATCH blocks until
    # disable commits, then saves ordinary title while dropping health fill (0 fill rows).
    with app.state.session_factory() as setup_db:
        health_sync_service.update_settings(setup_db, owner_id, True, now)
        setup_db.commit()

    mixed_started = Event()

    def run_mixed_act2():
        with app.state.session_factory() as db_mixed:
            mixed_started.set()
            result = activities_service.update_activity(
                db_mixed,
                owner_id,
                act_2_id,
                ActivityUpdate.model_validate(
                    {"title": "Concurrent ordinary saved", "fill_missing_metrics": {"steps": 5250}}
                ),
                now,
            )
            db_mixed.commit()
            return result

    with app.state.session_factory() as db_disable, ThreadPoolExecutor(max_workers=1) as pool:
        health_sync_service.update_settings(db_disable, owner_id, False, now)
        fut_mixed = pool.submit(run_mixed_act2)
        assert mixed_started.wait(timeout=5)
        assert not fut_mixed.done()
        db_disable.commit()
        mixed_res = fut_mixed.result(timeout=5)

    assert mixed_res.title == "Concurrent ordinary saved"
    assert mixed_res.steps is None
    assert mixed_res.health_fill_skipped_reason == "health_sync_disabled"
    with app.state.session_factory() as check_db:
        assert check_db.get(ActivityHealthFill, act_2_id) is None

    # Order 1b: Disable acquires health_sync lock first; concurrent fill-only PATCH blocks until
    # disable commits, then fails with 409 HEALTH_SYNC_DISABLED and writes zero fill row.
    with app.state.session_factory() as setup_db:
        health_sync_service.update_settings(setup_db, owner_id, True, now)
        setup_db.commit()

    fill_started = Event()

    def run_fill_act2():
        with app.state.session_factory() as db_fill:
            fill_started.set()
            try:
                activities_service.update_activity(
                    db_fill,
                    owner_id,
                    act_2_id,
                    ActivityUpdate.model_validate({"fill_missing_metrics": {"steps": 5300}}),
                    now,
                )
                db_fill.commit()
                return None
            except ApiError as exc:
                db_fill.rollback()
                return exc

    with app.state.session_factory() as db_disable, ThreadPoolExecutor(max_workers=1) as pool:
        health_sync_service.update_settings(db_disable, owner_id, False, now)
        fut_fill = pool.submit(run_fill_act2)
        assert fill_started.wait(timeout=5)
        assert not fut_fill.done()
        db_disable.commit()
        err = fut_fill.result(timeout=5)

    assert isinstance(err, ApiError)
    assert err.status_code == 409
    assert err.code == "HEALTH_SYNC_DISABLED"
    with app.state.session_factory() as check_db:
        assert check_db.get(ActivityHealthFill, act_2_id) is None

    # Order 2: Fill acquires health_sync lock first while enabled; concurrent disable blocks until
    # fill commits, then commits disabled=False so any subsequent fill is rejected with 409.
    with app.state.session_factory() as setup_db:
        health_sync_service.update_settings(setup_db, owner_id, True, now)
        setup_db.commit()

    disable_started = Event()

    def run_disable():
        with app.state.session_factory() as db_dis:
            disable_started.set()
            health_sync_service.update_settings(db_dis, owner_id, False, now)
            db_dis.commit()
            return True

    with app.state.session_factory() as db_fill, ThreadPoolExecutor(max_workers=1) as pool:
        activities_service.update_activity(
            db_fill,
            owner_id,
            act_2_id,
            ActivityUpdate.model_validate({"fill_missing_metrics": {"steps": 5400}}),
            now,
        )
        fut_dis = pool.submit(run_disable)
        assert disable_started.wait(timeout=5)
        assert not fut_dis.done()
        db_fill.commit()
        assert fut_dis.result(timeout=5) is True

    with app.state.session_factory() as check_db:
        saved_fill = check_db.get(ActivityHealthFill, act_2_id)
        assert saved_fill is not None and saved_fill.steps == 5400
        pref = check_db.get(HealthSyncPreference, owner_id)
        assert pref is not None and pref.enabled is False

    # Subsequent fill after serialized disable MUST be rejected.
    blocked_again = client.patch(
        f"/api/v1/activities/{act_2_id}",
        headers=headers(client),
        json={"fill_missing_metrics": {"calories_kcal": 350}},
    )
    assert blocked_again.status_code == 409
    assert blocked_again.json()["error"]["code"] == "HEALTH_SYNC_DISABLED"
