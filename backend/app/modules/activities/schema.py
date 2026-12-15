import math
import re
from datetime import date, datetime
from decimal import ROUND_HALF_UP, Decimal, InvalidOperation
from typing import Annotated, Any, Literal
from uuid import UUID

from pydantic import BaseModel, Field, field_validator, model_serializer, model_validator

from app.core.responses import ExactView, LonLat
from app.modules.users.schema import StrictInput, valid_timezone

# The same sets as the activities table's CHECK constraints.
TemporalQuality = Literal["complete", "incomplete", "invalid", "manual"]
Visibility = Literal["private", "unlisted", "public"]


class ActivityView(BaseModel):
    id: UUID
    title: str
    notes: str = ""
    category: str = ""
    tags: list[str] = Field(default_factory=list)
    activity_date: date
    timezone: str
    started_at: datetime | None
    ended_at: datetime | None
    distance_m: Decimal
    elapsed_seconds: Decimal | None
    timer_seconds: Decimal | None = None
    calories_kcal: int | None = None
    steps: int | None = None
    avg_heart_rate_bpm: int | None = None
    max_heart_rate_bpm: int | None = None
    min_heart_rate_bpm: int | None = None
    avg_cadence_spm: Decimal | None = None
    max_cadence_spm: Decimal | None = None
    vo2_max_ml_kg_min: Decimal | None = None
    training_load: Decimal | None = None
    aerobic_training_effect: Decimal | None = None
    anaerobic_training_effect: Decimal | None = None
    avg_pace_seconds_per_km: Decimal | None
    temporal_quality: TemporalQuality
    quality_summary: dict[str, Any]
    metrics_version: str
    visibility: Visibility
    allow_shared_route: bool
    has_route: bool
    created_at: datetime


class ActivityUpdateView(ActivityView):
    health_fill_skipped_reason: Literal["health_sync_disabled"] | None = Field(
        default=None,
        json_schema_extra={"x-omit-when-null": True},
    )

    @model_serializer(mode="wrap")
    def _omit_null_health_fill_skipped_reason(self, handler):
        data = handler(self)
        if isinstance(data, dict) and data.get("health_fill_skipped_reason") is None:
            data.pop("health_fill_skipped_reason", None)
        return data


class ActivityList(BaseModel):
    items: list[ActivityView]
    total: int
    limit: int
    offset: int


class ActivitySyncItem(ActivityView):
    updated_at: datetime


class ActivitySyncView(BaseModel):
    data_version: int
    unchanged: bool
    server_time: datetime
    total_count: int
    items: list[ActivitySyncItem]
    next_cursor: str | None = None
    has_more: bool = False
    active_ids: list[UUID] | None = None
    full_resync_required: bool = False


MAX_STORED_DISTANCE_M = Decimal("999999999.999")
MIN_POSITIVE_DISTANCE_M = Decimal("0.001")
MAX_STORED_SECONDS = Decimal("999999999.999")
MIN_POSITIVE_SECONDS = Decimal("0.001")
MIN_INCLINE_PCT = Decimal("-10.0")
MAX_INCLINE_PCT = Decimal("40.0")
MIN_ACTIVITY_YEAR = 1900
MAX_ACTIVITY_YEAR = 2100
_ISO_DATE_RE = re.compile(r"^[0-9]{4}-[0-9]{2}-[0-9]{2}$")
OptionalUuid = Annotated[UUID, Field(strict=False)] | None
ActivityMode = Literal["treadmill", "manual"]
RecordingMethod = Literal["timer", "quick_log"]


def quantize_activity_distance(value: float | int) -> Decimal:
    try:
        quantized = Decimal(str(value)).quantize(Decimal("0.001"), rounding=ROUND_HALF_UP)
    except InvalidOperation:
        raise ValueError("距离必须为有限数值") from None
    if quantized < MIN_POSITIVE_DISTANCE_M or quantized > MAX_STORED_DISTANCE_M:
        raise ValueError("距离超出允许存储范围（0.001–999999999.999 米）")
    return quantized


def quantize_activity_seconds(value: float | int) -> Decimal:
    try:
        quantized = Decimal(str(value)).quantize(Decimal("0.001"), rounding=ROUND_HALF_UP)
    except InvalidOperation:
        raise ValueError("时长必须为有限数值") from None
    if quantized < MIN_POSITIVE_SECONDS or quantized > MAX_STORED_SECONDS:
        raise ValueError("时长超出允许存储范围（0.001–999999999.999 秒）")
    return quantized


def quantize_incline_pct(value: float | int) -> Decimal:
    try:
        quantized = Decimal(str(value)).quantize(Decimal("0.1"), rounding=ROUND_HALF_UP)
    except InvalidOperation:
        raise ValueError("坡度必须为有限数值") from None
    if quantized < MIN_INCLINE_PCT or quantized > MAX_INCLINE_PCT:
        raise ValueError("坡度需在 -10.0% 到 40.0% 之间")
    return quantized


def _check_finite_number(value: Any, label: str) -> float | int:
    if isinstance(value, bool) or not isinstance(value, (int, float)) or not math.isfinite(value):
        raise ValueError(f"{label}必须为有限数值")
    return value


def _parse_optional_iso_date(value: Any) -> date | None:
    if value is None:
        return None
    if isinstance(value, datetime):
        raise ValueError("日期需为 YYYY-MM-DD 格式")
    if isinstance(value, date):
        parsed = value
    elif isinstance(value, str) and _ISO_DATE_RE.fullmatch(value):
        parsed = date.fromisoformat(value)
    else:
        raise ValueError("日期需为 YYYY-MM-DD 格式")
    if parsed.year < MIN_ACTIVITY_YEAR or parsed.year > MAX_ACTIVITY_YEAR:
        raise ValueError("日期需在 1900–2100 年之间")
    return parsed


def _parse_optional_tz_datetime(value: Any) -> datetime | None:
    if value is None:
        return None
    if isinstance(value, datetime):
        parsed = value
    elif isinstance(value, str):
        parsed = datetime.fromisoformat(value)
    else:
        raise ValueError("时间需为包含时区的 ISO 8601 格式")
    if parsed.tzinfo is None or parsed.utcoffset() is None:
        raise ValueError("时间必须包含时区")
    if parsed.year < MIN_ACTIVITY_YEAR or parsed.year > MAX_ACTIVITY_YEAR:
        raise ValueError("时间需在 1900–2100 年之间")
    return parsed


class ActivityMetricFill(StrictInput):
    """Missing-only activity metric fill payload; existing values are never overwritten."""

    distance_m: float | None = Field(default=None, gt=0, lt=1000000000)
    calories_kcal: int | None = Field(default=None, ge=0, lt=1000000000)
    steps: int | None = Field(default=None, ge=0, lt=1000000000)
    avg_heart_rate_bpm: int | None = Field(default=None, ge=1, le=300)
    max_heart_rate_bpm: int | None = Field(default=None, ge=1, le=300)

    @field_validator("distance_m", mode="before")
    @classmethod
    def check_distance_finite(cls, value):
        if value is None:
            return None
        if (
            isinstance(value, bool)
            or not isinstance(value, (int, float))
            or not math.isfinite(value)
        ):
            raise ValueError("距离必须为有限数值")
        quantized = quantize_activity_distance(value)
        return float(quantized)

    @model_validator(mode="after")
    def validate_fill(self):
        if (
            self.distance_m is None
            and self.calories_kcal is None
            and self.steps is None
            and self.avg_heart_rate_bpm is None
            and self.max_heart_rate_bpm is None
        ):
            raise ValueError("至少需要提供一项待补全指标")
        if (
            self.avg_heart_rate_bpm is not None
            and self.max_heart_rate_bpm is not None
            and self.avg_heart_rate_bpm > self.max_heart_rate_bpm
        ):
            raise ValueError("平均心率不能高于最高心率")
        return self


MANUAL_EDITABLE_METRIC_FIELDS = frozenset(
    {
        "distance_m",
        "timer_seconds",
        "elapsed_seconds",
        "calories_kcal",
        "steps",
        "avg_heart_rate_bpm",
        "max_heart_rate_bpm",
        "incline_pct",
    }
)


class ActivityCreate(StrictInput):
    """Manual / indoor treadmill activity creation payload (no GPS track)."""

    title: str | None = Field(default=None, max_length=120)
    distance_m: float = Field(gt=0, lt=1000000000)
    timer_seconds: float | None = Field(default=None, gt=0, lt=1000000000)
    elapsed_seconds: float | None = Field(default=None, gt=0, lt=1000000000)
    activity_date: date | None = None
    timezone: str | None = Field(default=None, min_length=1, max_length=64)
    started_at: datetime | None = None
    ended_at: datetime | None = None
    category: str = Field(default="", max_length=30)
    notes: str = Field(default="", max_length=5000)
    tags: list[Annotated[str, Field(min_length=1, max_length=30)]] = Field(
        default_factory=list, max_length=10
    )
    visibility: Visibility = "private"
    shoe_id: OptionalUuid = None
    calories_kcal: int | None = Field(default=None, ge=0, lt=1000000000)
    steps: int | None = Field(default=None, ge=0, lt=1000000000)
    avg_heart_rate_bpm: int | None = Field(default=None, ge=1, le=300)
    max_heart_rate_bpm: int | None = Field(default=None, ge=1, le=300)
    avg_cadence_spm: float | None = Field(default=None, gt=0, le=400)
    mode: ActivityMode = "manual"
    recording_method: RecordingMethod | None = None
    incline_pct: float | None = Field(default=None, ge=-10, le=40)
    expected_owner_id: OptionalUuid = None

    @field_validator("title", mode="before")
    @classmethod
    def normalize_title(cls, value):
        if value is None:
            return None
        if isinstance(value, str):
            trimmed = value.strip()
            return trimmed or None
        return value

    @field_validator("category", mode="before")
    @classmethod
    def trim_category(cls, value):
        return value.strip() if isinstance(value, str) else value

    @field_validator("tags", mode="before")
    @classmethod
    def trim_tags(cls, value):
        if isinstance(value, list):
            return [item.strip() if isinstance(item, str) else item for item in value]
        return value

    @field_validator("tags")
    @classmethod
    def unique_tags(cls, value):
        return list(dict.fromkeys(value))

    @field_validator("timezone")
    @classmethod
    def check_timezone(cls, value):
        return valid_timezone(value) if value is not None else None

    @field_validator("activity_date", mode="before")
    @classmethod
    def check_activity_date(cls, value):
        return _parse_optional_iso_date(value)

    @field_validator("started_at", "ended_at", mode="before")
    @classmethod
    def check_timestamps(cls, value):
        return _parse_optional_tz_datetime(value)

    @field_validator("distance_m", mode="before")
    @classmethod
    def check_distance(cls, value):
        checked = _check_finite_number(value, "距离")
        return float(quantize_activity_distance(checked))

    @field_validator("timer_seconds", "elapsed_seconds", mode="before")
    @classmethod
    def check_seconds(cls, value):
        if value is None:
            return None
        checked = _check_finite_number(value, "时长")
        return float(quantize_activity_seconds(checked))

    @field_validator("avg_cadence_spm", mode="before")
    @classmethod
    def check_cadence(cls, value):
        if value is None:
            return None
        checked = _check_finite_number(value, "步频")
        quantized = Decimal(str(checked)).quantize(Decimal("0.001"), rounding=ROUND_HALF_UP)
        if quantized <= 0 or quantized > Decimal("400"):
            raise ValueError("步频需在 0.001–400 之间")
        return float(quantized)

    @field_validator("incline_pct", mode="before")
    @classmethod
    def check_incline(cls, value):
        if value is None:
            return None
        checked = _check_finite_number(value, "坡度")
        return float(quantize_incline_pct(checked))

    @model_validator(mode="after")
    def validate_consistency(self):
        if self.timer_seconds is None and self.elapsed_seconds is None:
            raise ValueError("请提供有效的运动用时")
        if (
            self.timer_seconds is not None
            and self.elapsed_seconds is not None
            and quantize_activity_seconds(self.elapsed_seconds)
            < quantize_activity_seconds(self.timer_seconds)
        ):
            raise ValueError("总耗时不能短于运动用时")
        if (
            self.started_at is not None
            and self.ended_at is not None
            and self.ended_at < self.started_at
        ):
            raise ValueError("结束时间不能早于开始时间")
        if (
            self.avg_heart_rate_bpm is not None
            and self.max_heart_rate_bpm is not None
            and self.avg_heart_rate_bpm > self.max_heart_rate_bpm
        ):
            raise ValueError("平均心率不能高于最高心率")
        return self


class ActivityUpdate(StrictInput):
    title: str = Field(default=None, min_length=1, max_length=120)
    notes: str = Field(default=None, max_length=5000)
    visibility: Visibility = None
    category: str = Field(default=None, max_length=30)
    tags: list[Annotated[str, Field(min_length=1, max_length=30)]] = Field(
        default=None, max_length=10
    )
    fill_missing_metrics: ActivityMetricFill | None = None
    distance_m: float = Field(default=None, gt=0, lt=1000000000)
    timer_seconds: float | None = Field(default=None, gt=0, lt=1000000000)
    elapsed_seconds: float | None = Field(default=None, gt=0, lt=1000000000)
    calories_kcal: int | None = Field(default=None, ge=0, lt=1000000000)
    steps: int | None = Field(default=None, ge=0, lt=1000000000)
    avg_heart_rate_bpm: int | None = Field(default=None, ge=1, le=300)
    max_heart_rate_bpm: int | None = Field(default=None, ge=1, le=300)
    incline_pct: float | None = Field(default=None, ge=-10, le=40)

    @field_validator("category", mode="before")
    @classmethod
    def trim_category(cls, value):
        return value.strip() if isinstance(value, str) else value

    @field_validator("tags", mode="before")
    @classmethod
    def trim_tags(cls, value):
        if isinstance(value, list):
            return [item.strip() if isinstance(item, str) else item for item in value]
        return value

    @field_validator("tags")
    @classmethod
    def unique_tags(cls, value):
        return list(dict.fromkeys(value))

    @field_validator("title", mode="before")
    @classmethod
    def trim_title(cls, value):
        return value.strip() if isinstance(value, str) else value

    @field_validator("distance_m", mode="before")
    @classmethod
    def check_distance_update(cls, value):
        if value is None:
            raise ValueError("距离不能为空")
        checked = _check_finite_number(value, "距离")
        return float(quantize_activity_distance(checked))

    @field_validator("timer_seconds", "elapsed_seconds", mode="before")
    @classmethod
    def check_seconds_update(cls, value):
        if value is None:
            return None
        checked = _check_finite_number(value, "时长")
        return float(quantize_activity_seconds(checked))

    @field_validator("incline_pct", mode="before")
    @classmethod
    def check_incline_update(cls, value):
        if value is None:
            return None
        checked = _check_finite_number(value, "坡度")
        return float(quantize_incline_pct(checked))

    @model_validator(mode="after")
    def require_changes(self):
        if not self.model_fields_set:
            raise ValueError("At least one allowed field required")
        if (
            self.avg_heart_rate_bpm is not None
            and self.max_heart_rate_bpm is not None
            and self.avg_heart_rate_bpm > self.max_heart_rate_bpm
        ):
            raise ValueError("平均心率不能高于最高心率")
        return self


class ImportView(BaseModel):
    activity: ActivityView
    import_id: UUID
    warnings: list[str]
    point_count: int
    segment_count: int
    metrics_version: str


class ActivityBatchDelete(StrictInput):
    ids: list[Annotated[UUID, Field(strict=False)]] = Field(min_length=1, max_length=100)

    @field_validator("ids")
    @classmethod
    def unique_ids(cls, value):
        if len(set(value)) != len(value):
            raise ValueError("Activity ids must be unique")
        return value


class ActivityDeleted(ExactView):
    deleted: Literal[True]


class ActivitiesDeleted(ExactView):
    deleted: Literal[True]
    deleted_count: int


class LineStringGeometry(ExactView):
    type: Literal["LineString"]
    coordinates: list[LonLat]


class PointGeometry(ExactView):
    type: Literal["Point"]
    coordinates: LonLat


class RouteSegment(ExactView):
    segment_index: int
    point_count: int


class RouteFeature(ExactView):
    type: Literal["Feature"]
    geometry: LineStringGeometry | PointGeometry
    properties: RouteSegment


class RouteView(ExactView):
    type: Literal["FeatureCollection"]
    features: list[RouteFeature]
    start: LonLat | None
    end: LonLat | None


class ReplaySegment(ExactView):
    segment_index: int
    coordinates: list[LonLat]
    elapsed_s: list[float]
    moving_s: list[float]
    distance_m: list[float]
    pace_s_per_km: list[float | None] | None


class ReplayView(ExactView):
    mode: Literal["real", "simulated"]
    point_count: int
    interpolated_point_count: int
    distance_m: float
    elapsed_seconds: float
    moving_seconds: float
    segments: list[ReplaySegment]
