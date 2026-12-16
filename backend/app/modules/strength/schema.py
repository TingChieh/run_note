import math
import re
from datetime import date, datetime, timedelta
from decimal import ROUND_HALF_UP, Decimal, InvalidOperation
from typing import Annotated, Any, Literal
from uuid import UUID

from pydantic import BaseModel, BeforeValidator, Field, field_validator, model_validator

from app.modules.users.schema import StrictInput, valid_timezone

MuscleGroup = Literal[
    "chest", "back", "shoulders", "arms", "legs", "glutes", "core", "full_body", "cardio", "other"
]
Equipment = Literal[
    "barbell", "dumbbell", "machine", "cable", "bodyweight", "kettlebell", "band", "other"
]
Measure = Literal["weight_reps", "reps", "duration"]
RecordKind = Literal[
    "max_weight_kg", "best_e1rm_kg", "best_set_volume_kg", "max_reps", "max_duration_seconds"
]
ExerciseStatus = Literal["active", "archived", "all"]

MAX_EXERCISES_PER_WORKOUT = 30
MAX_SETS_PER_EXERCISE = 30
MAX_SETS_PER_WORKOUT = 200
_ISO_DATE = re.compile(r"^[0-9]{4}-[0-9]{2}-[0-9]{2}$")


def _trim(value):
    if isinstance(value, str):
        if "\x00" in value:
            raise ValueError("内容不能包含空字符")
        return value.strip()
    return value


def _blank_to_none(value):
    value = _trim(value)
    return None if value == "" else value


def _iso_date(value: Any) -> date | None:
    if value is None:
        return None
    if isinstance(value, str) and _ISO_DATE.fullmatch(value):
        parsed = date.fromisoformat(value)
    elif isinstance(value, date) and not isinstance(value, datetime):
        parsed = value
    else:
        raise ValueError("日期需为 YYYY-MM-DD 格式")
    if not 1900 <= parsed.year <= 2100:
        raise ValueError("日期需在 1900–2100 年之间")
    return parsed


def _aware_datetime(value: Any) -> datetime | None:
    if value is None:
        return None
    if isinstance(value, str):
        try:
            value = datetime.fromisoformat(value)
        except ValueError:
            raise ValueError("时间需为包含时区的 ISO 8601 格式") from None
    if not isinstance(value, datetime) or value.utcoffset() is None:
        raise ValueError("时间需为包含时区的 ISO 8601 格式")
    # PostgreSQL timestamptz rejects offsets outside ±15:59; real IANA zones fit within ±14:00.
    if abs(value.utcoffset()) > timedelta(hours=14):
        raise ValueError("时区偏移超出有效范围")
    if not 1900 <= value.year <= 2100:
        raise ValueError("时间需在 1900–2100 年之间")
    return value


def _decimal(step: str, low: str, high: str, label: str):
    min_value, max_value, unit = Decimal(low), Decimal(high), Decimal(step)

    def parse(value: Any) -> Decimal | None:
        if value is None:
            return None
        if (
            isinstance(value, bool)
            or not isinstance(value, (int, float))
            or not math.isfinite(value)
        ):
            raise ValueError(f"{label}必须为有限数值")
        try:
            raw = Decimal(str(value))
            if not min_value <= raw <= max_value:
                raise ValueError(f"{label}需在 {low}–{high} 之间")
            steps = (raw / unit).quantize(Decimal(1), rounding=ROUND_HALF_UP)
            quantized = (steps * unit).quantize(unit)
        except InvalidOperation:
            raise ValueError(f"{label}必须为有限数值") from None
        if quantized == 0:
            quantized = Decimal(0).quantize(unit)
        if not min_value <= quantized <= max_value:
            raise ValueError(f"{label}需在 {low}–{high} 之间")
        return quantized

    return BeforeValidator(parse)


Name = Annotated[str, BeforeValidator(_trim), Field(min_length=1, max_length=60)]
Title = Annotated[str | None, BeforeValidator(_blank_to_none), Field(max_length=120)]
RequiredTitle = Annotated[str, BeforeValidator(_trim), Field(min_length=1, max_length=120)]
Notes = Annotated[str, BeforeValidator(_trim), Field(max_length=5000)]
Day = Annotated[date | None, BeforeValidator(_iso_date)]
Moment = Annotated[datetime | None, BeforeValidator(_aware_datetime)]
WeightKg = Annotated[Decimal | None, _decimal("0.01", "0", "1000", "重量")]
Rpe = Annotated[Decimal | None, _decimal("0.5", "1", "10", "RPE")]
Identifier = Annotated[UUID, Field(strict=False)]


class SetInput(StrictInput):
    reps: int | None = Field(default=None, ge=0, le=1000)
    weight_kg: WeightKg = None
    duration_seconds: int | None = Field(default=None, ge=0, le=86400)
    rpe: Rpe = None
    is_warmup: bool = False


class ExerciseEntryInput(StrictInput):
    """One exercise in a workout: an existing library entry by id, or a name to find or create."""

    exercise_id: Identifier | None = None
    name: Name | None = None
    muscle_group: MuscleGroup | None = None
    equipment: Equipment | None = None
    measure: Measure | None = None
    sets: list[SetInput] = Field(min_length=1, max_length=MAX_SETS_PER_EXERCISE)

    @model_validator(mode="after")
    def one_reference(self):
        if (self.exercise_id is None) == (self.name is None):
            raise ValueError("exercise_id 与 name 需且仅需提供一项")
        if self.exercise_id is not None and (self.muscle_group or self.equipment or self.measure):
            raise ValueError("引用已有动作时不能同时修改动作属性")
        return self


class ExerciseEntries(StrictInput):
    exercises: list[ExerciseEntryInput] = Field(min_length=1, max_length=MAX_EXERCISES_PER_WORKOUT)

    @field_validator("exercises")
    @classmethod
    def bounded_sets(cls, value):
        if sum(len(entry.sets) for entry in value) > MAX_SETS_PER_WORKOUT:
            raise ValueError(f"单次训练最多 {MAX_SETS_PER_WORKOUT} 组")
        return value


class WorkoutInput(ExerciseEntries):
    title: Title = None
    notes: Notes = ""
    workout_date: Day = None
    timezone: str | None = Field(default=None, min_length=1, max_length=64)
    started_at: Moment = None
    ended_at: Moment = None
    perceived_effort: int | None = Field(default=None, ge=1, le=10)
    expected_owner_id: Identifier | None = None

    @field_validator("timezone")
    @classmethod
    def check_timezone(cls, value):
        return valid_timezone(value) if value is not None else None

    @model_validator(mode="after")
    def time_order(self):
        if self.started_at and self.ended_at and self.ended_at < self.started_at:
            raise ValueError("结束时间不能早于开始时间")
        return self


class WorkoutPatch(StrictInput):
    title: RequiredTitle = None
    notes: Notes = None
    workout_date: Day = None
    started_at: Moment = None
    ended_at: Moment = None
    perceived_effort: int | None = Field(default=None, ge=1, le=10)

    @model_validator(mode="after")
    def require_changes(self):
        if not self.model_fields_set:
            raise ValueError("At least one allowed field required")
        if "workout_date" in self.model_fields_set and self.workout_date is None:
            raise ValueError("训练日期不能为空")
        return self


class ExerciseInput(StrictInput):
    name: Name
    muscle_group: MuscleGroup = "other"
    equipment: Equipment = "other"
    measure: Measure = "weight_reps"


class ExercisePatch(StrictInput):
    name: Name = None
    muscle_group: MuscleGroup = None
    equipment: Equipment = None
    measure: Measure = None
    archived: bool = None

    @model_validator(mode="after")
    def require_changes(self):
        if not self.model_fields_set:
            raise ValueError("At least one allowed field required")
        return self


class ExerciseRef(BaseModel):
    id: UUID
    name: str
    muscle_group: MuscleGroup
    equipment: Equipment
    measure: Measure


class ExerciseView(ExerciseRef):
    archived: bool
    workout_count: int
    last_used_on: date | None
    created_at: datetime


class ExerciseList(BaseModel):
    items: list[ExerciseView]
    total: int
    limit: int
    offset: int


class ExerciseSuggestion(BaseModel):
    exercise_id: UUID | None
    name: str
    muscle_group: MuscleGroup
    equipment: Equipment
    measure: Measure


class SetView(BaseModel):
    id: UUID
    set_index: int
    reps: int | None
    weight_kg: Decimal | None
    duration_seconds: int | None
    rpe: Decimal | None
    is_warmup: bool
    volume_kg: Decimal
    estimated_1rm_kg: Decimal | None


class WorkoutExerciseView(BaseModel):
    exercise: ExerciseRef
    sets: list[SetView]
    working_set_count: int
    volume_kg: Decimal
    best_e1rm_kg: Decimal | None
    new_records: list[RecordKind]


class WorkoutSummary(BaseModel):
    id: UUID
    title: str
    workout_date: date
    timezone: str
    started_at: datetime | None
    ended_at: datetime | None
    perceived_effort: int | None
    exercise_count: int
    working_set_count: int
    volume_kg: Decimal
    exercise_names: list[str]
    created_at: datetime
    updated_at: datetime


class WorkoutView(WorkoutSummary):
    notes: str
    exercises: list[WorkoutExerciseView]


class WorkoutList(BaseModel):
    items: list[WorkoutSummary]
    total: int
    limit: int
    offset: int


MAX_TEMPLATES = 50


class TemplateInput(ExerciseEntries):
    """A routine to start workouts from: its name and planned sets (replaced as a whole on edit)."""

    name: Name

    @field_validator("exercises")
    @classmethod
    def no_rpe(cls, value):
        if any(item.rpe is not None for entry in value for item in entry.sets):
            raise ValueError("模板里的组不记录 RPE")
        return value


class TemplateSetView(BaseModel):
    set_index: int
    reps: int | None
    weight_kg: Decimal | None
    duration_seconds: int | None
    is_warmup: bool


class TemplateExerciseView(BaseModel):
    exercise: ExerciseRef
    sets: list[TemplateSetView]


class TemplateView(BaseModel):
    id: UUID
    name: str
    exercises: list[TemplateExerciseView]
    created_at: datetime
    updated_at: datetime


class TemplateList(BaseModel):
    items: list[TemplateView]
    total: int
    limit: int
    offset: int


class TemplateDeleted(BaseModel):
    deleted: Literal[True] = True


class WorkoutDeleted(BaseModel):
    deleted: Literal[True] = True


class ExerciseDeleted(BaseModel):
    deleted: Literal[True] = True


class ExerciseRecords(BaseModel):
    max_weight_kg: Decimal | None
    best_e1rm_kg: Decimal | None
    best_set_volume_kg: Decimal | None
    max_reps: int | None
    max_duration_seconds: int | None


class ExerciseSession(BaseModel):
    workout_id: UUID
    workout_date: date
    sets: list[SetView]
    volume_kg: Decimal
    best_e1rm_kg: Decimal | None


class ExerciseHistory(BaseModel):
    exercise: ExerciseView
    records: ExerciseRecords
    sessions: list[ExerciseSession]


class MuscleGroupTotal(BaseModel):
    muscle_group: MuscleGroup
    working_set_count: int
    volume_kg: Decimal


class ExerciseTotal(BaseModel):
    exercise: ExerciseRef
    workout_count: int
    working_set_count: int
    volume_kg: Decimal
    best_e1rm_kg: Decimal | None


class WeekTotal(BaseModel):
    week_start: date
    workout_count: int
    working_set_count: int
    volume_kg: Decimal


class StrengthSummary(BaseModel):
    start: date
    end: date
    workout_count: int
    working_set_count: int
    volume_kg: Decimal
    muscle_groups: list[MuscleGroupTotal]
    exercises: list[ExerciseTotal]
    weeks: list[WeekTotal]
