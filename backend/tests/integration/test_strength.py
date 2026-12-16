from datetime import UTC, datetime
from decimal import Decimal
from uuid import UUID, uuid4

import pytest
from sqlalchemy import func, select

from app.modules.admin_users.service import delete_many
from app.modules.strength import service as strength_service
from app.modules.strength.model import (
    StrengthExercise,
    StrengthSet,
    StrengthTemplate,
    StrengthTemplateSet,
    StrengthWorkout,
)
from tests.conftest import headers, register
from tests.integration.test_migrations import assert_downgrade_guard
from tests.integration.test_mobile_auth import _bearer, _create_user, _mobile_login

pytestmark = pytest.mark.integration
BASE = "/api/v1/me/strength"
WORKOUTS = f"{BASE}/workouts"
EXERCISES = f"{BASE}/exercises"
TEMPLATES = f"{BASE}/templates"


def workout_body(**fields):
    return {
        "workout_date": "2026-12-14",
        "exercises": [
            {
                "name": "坐姿划船",
                "sets": [
                    {"reps": 12, "weight_kg": 20, "is_warmup": True},
                    {"reps": 12, "weight_kg": 45},
                    {"reps": 10, "weight_kg": 50, "rpe": 8},
                ],
            },
            {"name": "平板支撑", "sets": [{"duration_seconds": 60}, {"duration_seconds": 45}]},
        ],
        **fields,
    }


def create(client, body=None, extra=None):
    response = client.post(
        WORKOUTS, json=body or workout_body(), headers={**headers(client), **(extra or {})}
    )
    assert response.status_code == 201, response.text
    return response.json()["data"]


def counts(app, owner):
    with app.state.session_factory() as db:
        return tuple(
            db.scalar(select(func.count()).select_from(model).where(model.user_id == owner))
            for model in (StrengthWorkout, StrengthSet, StrengthExercise)
        )


def test_workout_builds_the_library_and_server_metrics(clients, monkeypatch):
    a, _, _, app = clients
    now = datetime(2026, 12, 14, 11, 30, tzinfo=UTC)  # 19:30 in Asia/Shanghai
    monkeypatch.setattr(app.state, "clock", lambda: now)
    register(a)
    workout = create(a, workout_body(workout_date=None))

    assert workout["title"] == "晚间力量训练"
    assert workout["workout_date"] == "2026-12-14"
    assert workout["timezone"] == "Asia/Shanghai"
    assert workout["exercise_count"] == 2
    assert workout["working_set_count"] == 4
    assert workout["volume_kg"] == "1040.00"
    assert workout["exercise_names"] == ["坐姿划船", "平板支撑"]
    row, plank = workout["exercises"]
    assert row["exercise"]["muscle_group"] == "back"
    assert row["exercise"]["equipment"] == "cable"
    assert [s["volume_kg"] for s in row["sets"]] == ["0", "540.00", "500.00"]
    assert row["best_e1rm_kg"] == "66.7"
    assert row["new_records"] == []
    assert plank["exercise"]["measure"] == "duration"
    assert plank["volume_kg"] == "0"

    library = a.get(EXERCISES).json()["data"]
    assert {item["name"]: item["workout_count"] for item in library["items"]} == {
        "坐姿划船": 1,
        "平板支撑": 1,
    }
    # Logging an alphabetically earlier exercise on a newer date puts it first (most recent first).
    create(
        a,
        {
            "workout_date": "2026-12-16",
            "exercises": [{"name": "A热身深蹲", "sets": [{"reps": 5, "weight_kg": 60}]}],
        },
    )
    ordered = a.get(EXERCISES).json()["data"]["items"]
    assert ordered[0]["name"] == "A热身深蹲"
    unfiltered = a.get(f"{EXERCISES}/suggestions").json()["data"]
    assert len(unfiltered) >= 40
    suggestions = a.get(f"{EXERCISES}/suggestions", params={"q": "划船"}).json()["data"]
    own = [item for item in suggestions if item["exercise_id"]]
    assert [item["name"] for item in own] == ["坐姿划船"]
    assert "坐姿划船" not in [item["name"] for item in suggestions if not item["exercise_id"]]
    assert "杠铃划船" in [item["name"] for item in suggestions]


def test_later_workouts_report_records_and_history(clients):
    a, _, _, _ = clients
    register(a)
    first = create(a)
    second = create(
        a,
        {
            "workout_date": "2026-12-16",
            "exercises": [
                {"name": "坐姿划船", "sets": [{"reps": 8, "weight_kg": 55}]},
                {"name": "平板支撑", "sets": [{"duration_seconds": 50}]},
            ],
        },
    )
    assert second["exercises"][0]["new_records"] == ["max_weight_kg", "best_e1rm_kg"]
    assert second["exercises"][1]["new_records"] == []
    # Records compare against earlier workouts only, so the first one stays unchanged.
    assert a.get(f"{WORKOUTS}/{first['id']}").json()["data"]["exercises"][0]["new_records"] == []

    exercise_id = second["exercises"][0]["exercise"]["id"]
    history = a.get(f"{EXERCISES}/{exercise_id}/history", params={"limit": 1}).json()["data"]
    assert history["records"]["max_weight_kg"] == "55.00"
    assert history["records"]["best_e1rm_kg"] == "69.7"
    assert [s["workout_id"] for s in history["sessions"]] == [second["id"]]
    listing = a.get(WORKOUTS, params={"exercise_id": exercise_id}).json()["data"]
    assert [item["id"] for item in listing["items"]] == [second["id"], first["id"]]
    assert a.get(WORKOUTS, params={"from": "2026-12-15"}).json()["data"]["total"] == 1


def test_idempotent_replay_and_conflict(clients):
    a, _, _, app = clients
    owner = register(a)
    key = {"Idempotency-Key": str(uuid4())}
    first = create(a, extra=key)
    replay = a.post(WORKOUTS, json=workout_body(), headers={**headers(a), **key})
    assert replay.status_code == 200, replay.text
    assert replay.json()["data"]["id"] == first["id"]
    conflict = a.post(WORKOUTS, json=workout_body(notes="changed"), headers={**headers(a), **key})
    assert conflict.status_code == 409
    assert conflict.json()["error"]["code"] == "IDEMPOTENCY_CONFLICT"
    assert counts(app, owner)[0] == 1


def test_android_quick_entry_payload_over_bearer(clients):
    """The exact body `OkHttpStrengthApi.buildBody` sends: names with a measure, numeric weights,
    no title or notes, the owner check and an idempotency key, authorised by a mobile token."""
    a, _, _, app = clients
    user = _create_user(a)
    login = _mobile_login(a, user["email"], user["password"])
    assert login.status_code == 200, login.text
    auth = _bearer(login.json()["data"]["access_token"])
    reads = (
        f"{WORKOUTS}?limit=20",
        f"{EXERCISES}?status=active&limit=100",
        f"{EXERCISES}/suggestions",
    )
    for path in reads:
        assert a.get(path, headers=auth).status_code == 200, path

    body = {
        "workout_date": "2026-12-16",
        "timezone": "Asia/Shanghai",
        "exercises": [
            {
                "name": "坐姿划船",
                "measure": "weight_reps",
                "sets": [{"weight_kg": 52.5, "reps": 10}, {"reps": 12}],
            },
            {"name": "引体向上", "measure": "reps", "sets": [{"reps": 8}]},
            {"name": "平板支撑", "measure": "duration", "sets": [{"duration_seconds": 60}]},
        ],
        "expected_owner_id": user["id"],
    }
    key = {"Idempotency-Key": str(uuid4())}
    created = a.post(WORKOUTS, json=body, headers={**auth, **key})
    assert created.status_code == 201, created.text
    data = created.json()["data"]
    assert data["title"] and data["notes"] == ""
    assert data["working_set_count"] == 4 and Decimal(data["volume_kg"]) == Decimal("525")

    replay = a.post(WORKOUTS, json=body, headers={**auth, **key})
    assert replay.status_code == 200 and replay.json()["data"]["id"] == data["id"]

    # The library now knows 坐姿划船 by weight × reps; a phone that guessed another measure for the
    # same name is still filed under the library's measure, so the weighted set is accepted.
    again = {**body, "exercises": [{**body["exercises"][0], "measure": "reps"}]}
    fresh = {**auth, "Idempotency-Key": str(uuid4())}
    assert a.post(WORKOUTS, json=again, headers=fresh).status_code == 201

    foreign = {**body, "expected_owner_id": str(uuid4())}
    mismatch = a.post(WORKOUTS, json=foreign, headers={**auth, "Idempotency-Key": str(uuid4())})
    assert mismatch.status_code == 409 and mismatch.json()["error"]["code"] == "ACCOUNT_MISMATCH"
    assert counts(app, UUID(user["id"]))[0] == 2


def test_sets_must_match_the_exercise_measure_and_write_nothing(clients):
    a, _, _, app = clients
    owner = register(a)
    before = counts(app, owner)
    body = {"exercises": [{"name": "俯卧撑", "sets": [{"reps": 20, "weight_kg": 10}]}]}
    response = a.post(WORKOUTS, json=body, headers=headers(a))
    assert response.status_code == 422
    assert response.json()["error"]["code"] == "STRENGTH_SET_INVALID"
    assert counts(app, owner) == before
    assert a.post(WORKOUTS, json=workout_body()).status_code == 403
    unknown = a.post(WORKOUTS, json=workout_body(user_id=str(uuid4())), headers=headers(a))
    assert unknown.status_code == 422


def test_edit_replace_archive_and_delete_rules(clients):
    a, _, _, app = clients
    owner = register(a)
    workout = create(a)
    url = f"{WORKOUTS}/{workout['id']}"
    patched = a.patch(url, json={"title": "背部日", "perceived_effort": 7}, headers=headers(a))
    assert patched.status_code == 200, patched.text
    assert patched.json()["data"]["title"] == "背部日"
    bad_time = a.patch(
        url,
        json={"started_at": "2026-12-14T19:00:00+08:00", "ended_at": "2026-12-14T18:00:00+08:00"},
        headers=headers(a),
    )
    assert bad_time.status_code == 422

    row_id = workout["exercises"][0]["exercise"]["id"]
    replaced = a.put(
        f"{url}/sets",
        json={"exercises": [{"exercise_id": row_id, "sets": [{"reps": 5, "weight_kg": 60}]}]},
        headers=headers(a),
    )
    assert replaced.status_code == 200, replaced.text
    data = replaced.json()["data"]
    assert data["title"] == "背部日"
    assert data["exercise_names"] == ["坐姿划船"]
    assert counts(app, owner)[1] == 1

    exercise_url = f"{EXERCISES}/{row_id}"
    in_use = a.delete(exercise_url, headers=headers(a))
    assert in_use.json()["error"]["code"] == "EXERCISE_IN_USE"
    locked = a.patch(exercise_url, json={"measure": "reps"}, headers=headers(a))
    assert locked.json()["error"]["code"] == "EXERCISE_MEASURE_LOCKED"
    plank = next(i for i in a.get(EXERCISES).json()["data"]["items"] if i["name"] == "平板支撑")
    taken = a.patch(exercise_url, json={"name": "平板支撑"}, headers=headers(a))
    assert taken.json()["error"]["code"] == "EXERCISE_NAME_TAKEN"
    archived = a.patch(exercise_url, json={"archived": True}, headers=headers(a))
    assert archived.json()["data"]["archived"] is True
    assert row_id not in [i["id"] for i in a.get(EXERCISES).json()["data"]["items"]]
    # Logging an archived name revives the same library entry.
    revived = create(a, {"exercises": [{"name": "坐姿划船", "sets": [{"reps": 1}]}]})
    assert revived["exercises"][0]["exercise"]["id"] == row_id
    assert a.get(exercise_url).json()["data"]["archived"] is False

    assert a.delete(f"{EXERCISES}/{plank['id']}", headers=headers(a)).status_code == 200
    assert a.delete(url, headers=headers(a)).status_code == 200
    assert a.get(url).status_code == 404


def test_summary_groups_by_week_muscle_group_and_exercise(clients):
    a, _, _, _ = clients
    register(a)
    create(a)
    create(
        a,
        {
            "workout_date": "2026-12-16",
            "exercises": [{"name": "杠铃深蹲", "sets": [{"reps": 5, "weight_kg": 80}] * 3}],
        },
    )
    summary = a.get(f"{BASE}/summary", params={"from": "2026-12-01", "to": "2026-12-31"})
    data = summary.json()["data"]
    assert data["workout_count"] == 2
    assert data["working_set_count"] == 7
    assert data["volume_kg"] == "2240.00"
    assert [(w["week_start"], w["workout_count"]) for w in data["weeks"]] == [("2026-12-14", 2)]
    assert {g["muscle_group"]: g["working_set_count"] for g in data["muscle_groups"]} == {
        "back": 2,
        "core": 2,
        "legs": 3,
    }
    assert data["exercises"][0]["exercise"]["name"] == "杠铃深蹲"
    invalid = a.get(f"{BASE}/summary", params={"from": "2026-12-31", "to": "2026-12-01"})
    assert invalid.json()["error"]["code"] == "STRENGTH_RANGE_INVALID"


def test_other_users_strength_ids_answer_404_and_change_nothing(clients):
    a, b, _, app = clients
    owner = register(a)
    workout = create(a)
    exercise_id = workout["exercises"][0]["exercise"]["id"]
    register(b)
    before = counts(app, owner)
    workout_url = f"{WORKOUTS}/{workout['id']}"
    exercise_url = f"{EXERCISES}/{exercise_id}"

    assert b.get(WORKOUTS).json()["data"]["total"] == 0
    assert b.get(EXERCISES).json()["data"]["total"] == 0
    for path in (workout_url, exercise_url, f"{exercise_url}/history"):
        assert b.get(path).status_code == 404
    assert b.patch(workout_url, json={"title": "x"}, headers=headers(b)).status_code == 404
    replace = {"exercises": [{"name": "深蹲", "sets": [{"reps": 1}]}]}
    assert b.put(f"{workout_url}/sets", json=replace, headers=headers(b)).status_code == 404
    assert b.delete(workout_url, headers=headers(b)).status_code == 404
    assert b.patch(exercise_url, json={"name": "y"}, headers=headers(b)).status_code == 404
    assert b.delete(exercise_url, headers=headers(b)).status_code == 404
    borrowed = {"exercises": [{"exercise_id": exercise_id, "sets": [{"reps": 1}]}]}
    assert b.post(WORKOUTS, json=borrowed, headers=headers(b)).status_code == 404
    assert b.get(WORKOUTS, params={"exercise_id": exercise_id}).json()["data"]["total"] == 0

    assert counts(app, owner) == before
    assert a.get(workout_url).json()["data"] == workout


def template_body(**fields):
    return {
        "name": "背部日",
        "exercises": [
            {
                "name": "坐姿划船",
                "sets": [
                    {"reps": 12, "weight_kg": 20, "is_warmup": True},
                    {"reps": 12, "weight_kg": 45},
                    {"reps": 12, "weight_kg": 45},
                ],
            },
            {"name": "平板支撑", "sets": [{"duration_seconds": 60}]},
        ],
        **fields,
    }


def template_counts(app, owner):
    with app.state.session_factory() as db:
        return tuple(
            db.scalar(select(func.count()).select_from(model).where(model.user_id == owner))
            for model in (StrengthTemplate, StrengthTemplateSet)
        )


def test_templates_plan_sets_share_the_library_and_guard_their_exercises(clients, monkeypatch):
    a, _, _, _ = clients
    register(a)
    response = a.post(TEMPLATES, json=template_body(), headers=headers(a))
    assert response.status_code == 201, response.text
    template = response.json()["data"]
    assert template["name"] == "背部日"
    row, plank = template["exercises"]
    assert row["exercise"]["muscle_group"] == "back"
    assert [(s["set_index"], s["reps"], s["weight_kg"], s["is_warmup"]) for s in row["sets"]] == [
        (0, 12, "20.00", True),
        (1, 12, "45.00", False),
        (2, 12, "45.00", False),
    ]
    assert plank["sets"] == [
        {
            "set_index": 0,
            "reps": None,
            "weight_kg": None,
            "duration_seconds": 60,
            "is_warmup": False,
        }
    ]
    # Template exercises join the library, so the picker and the workout form share them.
    names = {item["name"] for item in a.get(EXERCISES).json()["data"]["items"]}
    assert names == {"坐姿划船", "平板支撑"}

    duplicate = a.post(TEMPLATES, json=template_body(name="背部日 "), headers=headers(a))
    assert duplicate.status_code == 409
    assert duplicate.json()["error"]["code"] == "STRENGTH_TEMPLATE_NAME_TAKEN"
    with_rpe = template_body()
    with_rpe["exercises"][0]["sets"][1]["rpe"] = 8
    assert a.post(TEMPLATES, json=with_rpe, headers=headers(a)).status_code == 422
    mismatch = template_body(name="错的")
    mismatch["exercises"][1]["sets"] = [{"reps": 10}]
    assert a.post(TEMPLATES, json=mismatch, headers=headers(a)).status_code == 422
    assert a.get(TEMPLATES).json()["data"]["total"] == 1

    # Enforcing the per-account template cap and paging through multiple templates.
    second_resp = a.post(TEMPLATES, json=template_body(name="腿部日"), headers=headers(a))
    assert second_resp.status_code == 201, second_resp.text
    second = second_resp.json()["data"]
    paged = a.get(TEMPLATES, params={"limit": 1, "offset": 1}).json()["data"]
    assert paged["total"] == 2 and len(paged["items"]) == 1
    monkeypatch.setattr(strength_service, "MAX_TEMPLATES", 2)
    capped = a.post(TEMPLATES, json=template_body(name="第三份"), headers=headers(a))
    assert capped.status_code == 409
    assert capped.json()["error"]["code"] == "STRENGTH_TEMPLATE_LIMIT"

    url = f"{TEMPLATES}/{template['id']}"
    # Replacing with another template's name is rejected; keeping or changing its own name succeeds.
    clash = a.put(url, json=template_body(name="腿部日"), headers=headers(a))
    assert clash.status_code == 409
    assert clash.json()["error"]["code"] == "STRENGTH_TEMPLATE_NAME_TAKEN"
    same_name = a.put(url, json=template_body(name="背部日"), headers=headers(a))
    assert same_name.status_code == 200, same_name.text
    assert a.delete(f"{TEMPLATES}/{second['id']}", headers=headers(a)).status_code == 200

    replaced = a.put(
        url,
        json={
            "name": "拉",
            "exercises": [
                {"exercise_id": row["exercise"]["id"], "sets": [{"reps": 10, "weight_kg": 50}]}
            ],
        },
        headers=headers(a),
    )
    assert replaced.status_code == 200, replaced.text
    assert replaced.json()["data"]["name"] == "拉"
    assert [len(item["sets"]) for item in replaced.json()["data"]["exercises"]] == [1]
    assert a.get(url).json()["data"] == replaced.json()["data"]

    # A planned set keeps its exercise from being deleted or changing measure, like a logged one.
    exercise_url = f"{EXERCISES}/{row['exercise']['id']}"
    in_use = a.delete(exercise_url, headers=headers(a))
    assert in_use.status_code == 409
    assert in_use.json()["error"]["code"] == "EXERCISE_IN_USE"
    locked = a.patch(exercise_url, json={"measure": "reps"}, headers=headers(a))
    assert locked.json()["error"]["code"] == "EXERCISE_MEASURE_LOCKED"

    assert a.delete(url, headers=headers(a)).json()["data"] == {"deleted": True}
    assert a.get(url).status_code == 404
    assert a.delete(exercise_url, headers=headers(a)).status_code == 200


def test_other_users_templates_answer_404_and_change_nothing(clients):
    a, b, _, app = clients
    owner = register(a)
    template = a.post(TEMPLATES, json=template_body(), headers=headers(a)).json()["data"]
    register(b)
    before = template_counts(app, owner)
    url = f"{TEMPLATES}/{template['id']}"

    assert b.get(TEMPLATES).json()["data"]["total"] == 0
    assert b.get(url).status_code == 404
    assert b.put(url, json=template_body(name="x"), headers=headers(b)).status_code == 404
    assert b.delete(url, headers=headers(b)).status_code == 404
    borrowed = {
        "name": "借用",
        "exercises": [
            {"exercise_id": template["exercises"][0]["exercise"]["id"], "sets": [{"reps": 1}]}
        ],
    }
    assert b.post(TEMPLATES, json=borrowed, headers=headers(b)).status_code == 404
    own_b = b.post(TEMPLATES, json=template_body(name="自己的"), headers=headers(b)).json()["data"]
    assert b.put(f"{TEMPLATES}/{own_b['id']}", json=borrowed, headers=headers(b)).status_code == 404
    assert b.delete(f"{TEMPLATES}/{own_b['id']}", headers=headers(b)).status_code == 200

    assert template_counts(app, owner) == before
    assert a.get(url).json()["data"] == template


def test_downgrade_refuses_while_templates_exist(clients):
    a, _, engine, _ = clients
    register(a)
    assert a.post(TEMPLATES, json=template_body(), headers=headers(a)).status_code == 201
    assert_downgrade_guard(engine, "0039_strength_templates", "strength templates exist")


def test_downgrade_refuses_while_strength_data_exists(clients):
    a, _, engine, _ = clients
    register(a)
    create(a)
    assert_downgrade_guard(engine, "0037_strength_training", "strength workouts or exercises")


def test_deleting_an_account_removes_its_strength_log(clients):
    a, b, _, app = clients
    register(a)
    owner = register(b)
    create(b)
    assert b.post(TEMPLATES, json=template_body(), headers=headers(b)).status_code == 201
    with app.state.session_factory() as db:
        assert delete_many(db, [UUID(owner)], app.state.settings)["deleted_count"] == 1
        db.commit()
    assert counts(app, owner) == (0, 0, 0)
    assert template_counts(app, owner) == (0, 0)
