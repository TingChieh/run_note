"""Integration tests for manual/treadmill activity creation, idempotency, and edits."""

from decimal import Decimal
from uuid import uuid4

import pytest
from sqlalchemy import text

from tests.conftest import headers, register, upload

pytestmark = pytest.mark.integration


def _version(engine, owner):
    with engine.connect() as db:
        return db.scalar(
            text("SELECT activity_data_version FROM users WHERE id=:id"), {"id": owner}
        )


def test_create_treadmill_activity_idempotency_and_edit_flow(clients):
    a, b, engine, _ = clients
    owner_a = register(a)
    register(b)
    shoe = a.post("/api/v1/me/shoes", headers=headers(a), json={"name": "Pegasus 41"}).json()[
        "data"
    ]
    other_shoe = b.post("/api/v1/me/shoes", headers=headers(b), json={"name": "Other"}).json()[
        "data"
    ]

    # Cross-user expected_owner_id rejected with 409.
    mismatch = a.post(
        "/api/v1/activities",
        headers=headers(a),
        json={"distance_m": 5000, "timer_seconds": 1800, "expected_owner_id": str(uuid4())},
    )
    assert mismatch.status_code == 409
    assert mismatch.json()["error"]["code"] == "ACCOUNT_MISMATCH"

    # Cross-user shoe_id rejected with 404 (no existence leak).
    bad_shoe = a.post(
        "/api/v1/activities",
        headers=headers(a),
        json={"distance_m": 5000, "timer_seconds": 1800, "shoe_id": other_shoe["id"]},
    )
    assert bad_shoe.status_code == 404

    key = str(uuid4())
    payload = {
        "distance_m": 5240,
        "timer_seconds": 1694,
        "started_at": "2026-12-15T08:02:00+00:00",
        "ended_at": "2026-12-15T08:30:14+00:00",
        "timezone": "Asia/Shanghai",
        "mode": "treadmill",
        "recording_method": "timer",
        "incline_pct": 1.0,
        "shoe_id": shoe["id"],
        "expected_owner_id": owner_a,
    }
    created_resp = a.post(
        "/api/v1/activities",
        headers={**headers(a), "Idempotency-Key": key},
        json=payload,
    )
    assert created_resp.status_code == 201, created_resp.text
    created = created_resp.json()["data"]
    assert created["has_route"] is False
    assert created["category"] == "跑步机"
    assert created["temporal_quality"] == "manual"
    assert created["metrics_version"] == "manual-v1"
    assert Decimal(str(created["avg_pace_seconds_per_km"])) == Decimal("323.282")
    assert "_idempotency_key" not in created["quality_summary"]
    assert created["quality_summary"]["incline_pct"] == 1.0
    v1 = _version(engine, owner_a)

    # Edit title and metrics on manual run; pace recalculates.
    edited = a.patch(
        f"/api/v1/activities/{created['id']}",
        headers=headers(a),
        json={
            "title": "修正后的跑步机",
            "distance_m": 6000,
            "timer_seconds": 1800,
            "incline_pct": 2.0,
        },
    )
    assert edited.status_code == 200, edited.text
    edited_data = edited.json()["data"]
    assert edited_data["title"] == "修正后的跑步机"
    assert Decimal(str(edited_data["avg_pace_seconds_per_km"])) == Decimal("300.000")
    assert edited_data["quality_summary"]["incline_pct"] == 2.0
    v2 = _version(engine, owner_a)
    assert v2 == v1 + 1

    # Replay with identical payload returns 200 with CURRENT edited view and does not bump version.
    replay = a.post(
        "/api/v1/activities",
        headers={**headers(a), "Idempotency-Key": key},
        json=payload,
    )
    assert replay.status_code == 200
    assert replay.json()["data"]["id"] == created["id"]
    assert replay.json()["data"]["title"] == "修正后的跑步机"
    assert _version(engine, owner_a) == v2

    # Replay with different payload under same key conflicts with 409.
    conflict = a.post(
        "/api/v1/activities",
        headers={**headers(a), "Idempotency-Key": key},
        json={**payload, "distance_m": 7000},
    )
    assert conflict.status_code == 409
    assert conflict.json()["error"]["code"] == "IDEMPOTENCY_CONFLICT"

    # Cross-user PATCH returns 404.
    assert (
        b.patch(
            f"/api/v1/activities/{created['id']}",
            headers=headers(b),
            json={"distance_m": 9999},
        ).status_code
        == 404
    )

    # GPX imported activity metrics stay strictly read-only.
    gpx = upload(a).json()["data"]["activity"]
    refused = a.patch(
        f"/api/v1/activities/{gpx['id']}",
        headers=headers(a),
        json={"distance_m": 9999},
    )
    assert refused.status_code == 422
    assert refused.json()["error"]["code"] == "METRICS_READ_ONLY"

    # Retired shoe cannot be attached to a new manual run.
    assert (
        a.patch(
            f"/api/v1/me/shoes/{shoe['id']}", headers=headers(a), json={"retired": True}
        ).status_code
        == 200
    )
    retired = a.post(
        "/api/v1/activities",
        headers=headers(a),
        json={"distance_m": 3000, "timer_seconds": 1000, "shoe_id": shoe["id"]},
    )
    assert retired.status_code == 409
    assert retired.json()["error"]["code"] == "SHOE_RETIRED"
