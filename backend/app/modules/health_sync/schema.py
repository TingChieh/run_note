import math
from datetime import date, datetime
from decimal import Decimal
from typing import Annotated, Literal

from pydantic import BaseModel, Field, field_validator, model_validator

from app.core.responses import ExactView
from app.modules.users.schema import StrictInput, valid_timezone

Day = Annotated[date, Field(strict=False)]

METRIC_FIELDS = (
    "steps",
    "distance_m",
    "active_calories_kcal",
    "avg_heart_rate_bpm",
    "min_heart_rate_bpm",
    "max_heart_rate_bpm",
    "resting_heart_rate_bpm",
    "sleep_minutes",
    "sleep_awake_minutes",
    "sleep_awake_in_bed_minutes",
    "sleep_light_minutes",
    "sleep_deep_minutes",
    "sleep_rem_minutes",
    "hrv_rmssd_ms",
    "oxygen_saturation_pct",
    "vo2_max_ml_kg_min",
    "weight_kg",
    "body_fat_pct",
)

DECIMAL_FIELDS = {
    "distance_m": 3,
    "hrv_rmssd_ms": 2,
    "oxygen_saturation_pct": 2,
    "vo2_max_ml_kg_min": 2,
    "weight_kg": 2,
    "body_fat_pct": 2,
}


def _finite_number(value):
    if value is None:
        return None
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise ValueError("必须为有限数值")
    if not math.isfinite(value):
        raise ValueError("必须为有限数值")
    return float(value)


class HealthSyncSettingsView(BaseModel):
    enabled: bool
    stored_days: int
    latest_date: date | None
    last_synced_at: datetime | None


class HealthSyncSettingsUpdate(StrictInput):
    enabled: bool


class HealthDailySummaryInput(StrictInput):
    """Approved daily aggregate fields only; unknown fields (raw samples, GPS) are rejected."""

    summary_date: Day
    timezone: str = Field(min_length=1, max_length=64)
    steps: int | None = Field(default=None, ge=0, lt=1000000000)
    distance_m: float | None = Field(default=None, ge=0, lt=1000000000)
    active_calories_kcal: int | None = Field(default=None, ge=0, lt=1000000000)
    avg_heart_rate_bpm: int | None = Field(default=None, ge=1, le=300)
    min_heart_rate_bpm: int | None = Field(default=None, ge=1, le=300)
    max_heart_rate_bpm: int | None = Field(default=None, ge=1, le=300)
    resting_heart_rate_bpm: int | None = Field(default=None, ge=1, le=300)
    sleep_minutes: int | None = Field(default=None, ge=0, le=1440)
    sleep_awake_minutes: int | None = Field(default=None, ge=0, le=1440)
    sleep_awake_in_bed_minutes: int | None = Field(default=None, ge=0, le=1440)
    sleep_light_minutes: int | None = Field(default=None, ge=0, le=1440)
    sleep_deep_minutes: int | None = Field(default=None, ge=0, le=1440)
    sleep_rem_minutes: int | None = Field(default=None, ge=0, le=1440)
    hrv_rmssd_ms: float | None = Field(default=None, gt=0, le=1000)
    oxygen_saturation_pct: float | None = Field(default=None, ge=50, le=100)
    vo2_max_ml_kg_min: float | None = Field(default=None, gt=0, le=150)
    weight_kg: float | None = Field(default=None, gt=0, le=500)
    body_fat_pct: float | None = Field(default=None, gt=0, le=100)

    @field_validator("summary_date")
    @classmethod
    def check_date_bounds(cls, value: date) -> date:
        if value < date(1900, 1, 1) or value > date(2100, 12, 31):
            raise ValueError("日期超出允许范围")
        return value

    @field_validator("timezone")
    @classmethod
    def check_timezone(cls, value: str) -> str:
        return valid_timezone(value)

    @field_validator(
        "distance_m",
        "hrv_rmssd_ms",
        "oxygen_saturation_pct",
        "vo2_max_ml_kg_min",
        "weight_kg",
        "body_fat_pct",
        mode="before",
    )
    @classmethod
    def check_finite(cls, value):
        return _finite_number(value)

    @model_validator(mode="after")
    def check_metrics_and_hr_order(self):
        if not any(getattr(self, field) is not None for field in METRIC_FIELDS):
            raise ValueError("至少需要包含一项有效的每日健康汇总指标")
        min_hr, avg_hr, max_hr = (
            self.min_heart_rate_bpm,
            self.avg_heart_rate_bpm,
            self.max_heart_rate_bpm,
        )
        if min_hr is not None and avg_hr is not None and min_hr > avg_hr:
            raise ValueError("最低心率不能高于平均心率")
        if avg_hr is not None and max_hr is not None and avg_hr > max_hr:
            raise ValueError("平均心率不能高于最高心率")
        if min_hr is not None and max_hr is not None and min_hr > max_hr:
            raise ValueError("最低心率不能高于最高心率")
        return self


class HealthDailyBatchUpsert(StrictInput):
    items: list[HealthDailySummaryInput] = Field(min_length=1, max_length=31)

    @model_validator(mode="after")
    def unique_dates(self):
        dates = [item.summary_date for item in self.items]
        if len(set(dates)) != len(dates):
            raise ValueError("同一次同步请求不能包含重复日期")
        return self


class HealthDailySummaryView(BaseModel):
    summary_date: date
    timezone: str
    steps: int | None
    distance_m: Decimal | None
    active_calories_kcal: int | None
    avg_heart_rate_bpm: int | None
    min_heart_rate_bpm: int | None
    max_heart_rate_bpm: int | None
    resting_heart_rate_bpm: int | None
    sleep_minutes: int | None
    sleep_awake_minutes: int | None
    sleep_awake_in_bed_minutes: int | None
    sleep_light_minutes: int | None
    sleep_deep_minutes: int | None
    sleep_rem_minutes: int | None
    hrv_rmssd_ms: Decimal | None
    oxygen_saturation_pct: Decimal | None
    vo2_max_ml_kg_min: Decimal | None
    weight_kg: Decimal | None
    body_fat_pct: Decimal | None
    updated_at: datetime


class HealthDailySummaryList(BaseModel):
    items: list[HealthDailySummaryView]
    total: int
    limit: int
    offset: int


class HealthDailySyncResult(ExactView):
    synced_count: int
    created_count: int
    updated_count: int
    items: list[HealthDailySummaryView]


class HealthSyncDeleted(ExactView):
    deleted: Literal[True] = True


class HealthSyncBatchDeleted(ExactView):
    deleted: Literal[True] = True
    deleted_count: int
