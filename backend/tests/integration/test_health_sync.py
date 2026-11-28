from datetime import UTC, date, datetime
from decimal import Decimal
from uuid import UUID

import pytest

from app.modules.activities.model import Activity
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

    # Delete a single day.
    deleted_one = client.delete(f"{BASE}/days/2026-11-24", headers=headers(client))
    assert deleted_one.status_code == 200
    assert deleted_one.json()["data"]["deleted"] is True
    assert client.delete(f"{BASE}/days/2026-11-24", headers=headers(client)).status_code == 404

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

    b_del = b.delete(f"{BASE}/days/2026-11-22", headers=headers(b))
    assert b_del.status_code == 404

    b_del_all = b.delete(f"{BASE}/days", headers=headers(b))
    assert b_del_all.status_code == 200
    assert b_del_all.json()["data"]["deleted_count"] == 0

    # User A's row is completely intact.
    a_list = a.get(f"{BASE}/days").json()["data"]
    assert a_list["total"] == 1
    assert a_list["items"][0]["steps"] == 12345


def test_activity_missing_only_fill_never_overwrites_gps_distance_or_existing_metrics(clients):
    client, _, _, _ = clients
    register(client)
    activity_id = upload(client).json()["data"]["activity"]["id"]
    before = client.get(f"/api/v1/activities/{activity_id}").json()["data"]
    assert before["has_route"] is True
    original_distance = before["distance_m"]

    # First fill populates missing calories/steps/HR while preserving GPS distance.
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
