from decimal import Decimal
from uuid import uuid4

import pytest
from pydantic import ValidationError
from sqlalchemy.dialects import postgresql

from app.modules.strength import catalog
from app.modules.strength import service as strength_service
from app.modules.strength.metrics import (
    Bests,
    SetValues,
    bests,
    estimated_1rm,
    new_records,
    set_volume,
)
from app.modules.strength.schema import ExerciseEntryInput, SetInput, WorkoutInput, WorkoutPatch


def lift(reps, kg, warmup=False):
    return SetValues(reps, None if kg is None else Decimal(str(kg)), None, warmup)


def test_volume_counts_only_weighted_working_sets():
    assert set_volume(lift(12, 45)) == Decimal("540.00")
    assert set_volume(lift(10, 20, warmup=True)) == 0
    assert set_volume(lift(15, None)) == 0
    assert set_volume(lift(0, 100)) == 0


def test_epley_estimate_is_limited_to_one_to_twelve_reps():
    assert estimated_1rm(lift(1, 100)) == Decimal("100.0")
    assert estimated_1rm(lift(5, 100)) == Decimal("116.7")
    assert estimated_1rm(lift(12, 45)) == Decimal("63.0")
    assert estimated_1rm(lift(13, 45)) is None
    assert estimated_1rm(lift(5, 100, warmup=True)) is None
    assert estimated_1rm(lift(5, None)) is None


def test_bests_ignore_warmups_and_missing_values():
    result = bests([lift(10, 60, warmup=True), lift(8, 50), lift(12, 45), lift(3, 55)])
    assert result.max_weight_kg == Decimal("55")
    assert result.best_e1rm_kg == Decimal("63.3")
    assert result.best_set_volume_kg == Decimal("540.00")
    assert result.max_reps == 12
    assert bests([]) == Bests()


def test_records_need_history_and_respect_the_measure():
    before = Bests(max_weight_kg=Decimal(50), best_e1rm_kg=Decimal(60), max_reps=8)
    after = Bests(max_weight_kg=Decimal(52.5), best_e1rm_kg=Decimal(60), max_reps=20)
    assert new_records("weight_reps", after, None) == []
    assert new_records("weight_reps", after, before) == ["max_weight_kg"]
    assert new_records("reps", after, before) == ["max_reps"]
    assert new_records("duration", after, before) == []


def test_catalog_names_are_unique_and_valid():
    assert len(catalog.BY_NAME) == len(catalog.CATALOG)
    for item in catalog.CATALOG:
        ExerciseEntryInput(
            name=item.name,
            muscle_group=item.muscle_group,
            equipment=item.equipment,
            measure=item.measure,
            sets=[{"reps": 1}],
        )


def entry(**fields):
    return {"name": "坐姿划船", "sets": [{"reps": 12, "weight_kg": 45}], **fields}


def test_workout_input_quantizes_and_rejects_bad_shapes():
    payload = WorkoutInput.model_validate(
        {"exercises": [entry(sets=[{"reps": 12, "weight_kg": 42.555, "rpe": 7.4}])]}
    )
    first = payload.exercises[0].sets[0]
    assert first.weight_kg == Decimal("42.56")
    assert first.rpe == Decimal("7.5")
    bad = [
        {"exercises": []},
        {"exercises": [entry(exercise_id="00000000-0000-0000-0000-000000000001")]},
        {"exercises": [{"sets": [{"reps": 1}]}]},
        {"exercises": [entry(sets=[{"reps": 1, "weight_kg": 1001}])]},
        {"exercises": [entry(sets=[{"reps": 1, "weight_kg": True}])]},
        {"exercises": [entry()], "workout_date": "2026/12/16"},
        {"exercises": [entry()], "started_at": "2026-12-16T10:00:00"},
        {
            "exercises": [entry()],
            "started_at": "2026-12-16T10:00:00+08:00",
            "ended_at": "2026-12-16T09:00:00+08:00",
        },
        {"exercises": [entry()], "user_id": "x"},
        {"exercises": [entry(sets=[{"reps": 1}] * 31)]},
        {"exercises": [entry(sets=[{"reps": 1}] * 30)] * 7},
    ]
    for body in bad:
        with pytest.raises(ValidationError):
            WorkoutInput.model_validate(body)


def test_patch_requires_a_field_and_keeps_required_values():
    with pytest.raises(ValidationError):
        WorkoutPatch.model_validate({})
    for body in ({"workout_date": None}, {"title": None}, {"notes": None}, {"title": " "}):
        with pytest.raises(ValidationError):
            WorkoutPatch.model_validate(body)
    assert WorkoutPatch.model_validate({"perceived_effort": None}).model_fields_set == {
        "perceived_effort"
    }


def test_epley_rounds_exact_halfway_midpoints_up():
    # 52.5*37/30 = 64.75 -> 64.8; 22.5*37/30 = 27.75 -> 27.8; 15.75*34/30 = 17.85 -> 17.9
    assert estimated_1rm(lift(7, "52.5")) == Decimal("64.8")
    assert estimated_1rm(lift(7, "22.5")) == Decimal("27.8")
    assert estimated_1rm(lift(4, "15.75")) == Decimal("17.9")


def test_zero_rep_failed_lift_does_not_set_max_weight_record():
    previous = bests([lift(5, 100)])
    failed = bests([lift(0, 150)])
    assert failed.max_weight_kg is None
    assert new_records("weight_reps", failed, previous) == []


def test_decimal_and_datetime_boundaries_reject_invalid_values_without_crashing():
    for bad_set in (
        {"reps": 5, "weight_kg": 1e30},
        {"reps": 5, "weight_kg": -1e30},
        {"reps": 5, "rpe": 1e30},
        {"reps": 5, "weight_kg": -0.001},
        {"reps": 5, "weight_kg": 1000.004},
        {"reps": 5, "rpe": 0.75},
        {"reps": 5, "rpe": 10.24},
    ):
        with pytest.raises(ValidationError):
            SetInput.model_validate(bad_set)

    zero = SetInput.model_validate({"reps": 5, "weight_kg": -0.0})
    assert zero.weight_kg == Decimal("0.00") and str(zero.weight_kg) == "0.00"

    for bad_workout in (
        {"exercises": [entry(name="深蹲\x00")]},
        {"exercises": [entry()], "title": "胸\x00日"},
        {"exercises": [entry()], "notes": "note\x00"},
        {"exercises": [entry()], "started_at": "2026-12-16T10:00:00+23:59"},
    ):
        with pytest.raises(ValidationError):
            WorkoutInput.model_validate(bad_workout)


def test_list_exercises_orders_by_last_used_not_name_desc():
    captured = []

    class FakeDB:
        def execute(self, statement):
            captured.append(str(statement.compile(dialect=postgresql.dialect())))
            return []

        def scalar(self, _statement):
            return 0

    strength_service.list_exercises(FakeDB(), uuid4(), "active", None, 20, 0)
    assert len(captured) == 1
    sql = captured[0]
    assert "max(strength_workouts.workout_date) AS last_used" in sql
    order_clause = sql.split("ORDER BY", 1)[1].strip()
    assert order_clause.startswith("last_used DESC NULLS LAST")
    assert "strength_exercises.name DESC" not in order_clause


def test_unfiltered_suggestions_include_every_unused_catalog_preset():
    class FakeDB:
        def execute(self, _statement):
            return []

        def scalar(self, _statement):
            return 0

        def scalars(self, _statement):
            return []

    unfiltered = strength_service.suggestions(FakeDB(), uuid4(), "")
    assert len(unfiltered) == len(catalog.CATALOG)
    names = {item.name for item in unfiltered}
    assert {"杠铃深蹲", "平板支撑", "跳绳"} <= names

    filtered = strength_service.suggestions(FakeDB(), uuid4(), "哑")
    assert 0 < len(filtered) <= strength_service.SUGGESTION_LIMIT
