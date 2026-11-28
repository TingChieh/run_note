from datetime import date, datetime
from decimal import Decimal
from uuid import UUID, uuid4

from sqlalchemy import (
    Boolean,
    CheckConstraint,
    Date,
    DateTime,
    ForeignKey,
    Index,
    Integer,
    Numeric,
    String,
    UniqueConstraint,
    func,
)
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import Base


class HealthSyncPreference(Base):
    """Per-user opt-in setting for foreground daily health aggregate upload (default off)."""

    __tablename__ = "health_sync_preferences"

    user_id: Mapped[UUID] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), primary_key=True
    )
    enabled: Mapped[bool] = mapped_column(Boolean, server_default="false")
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), onupdate=func.now()
    )


class HealthDailySummary(Base):
    """Per-user, per-local-day aggregated Health Connect summary (zero raw samples or GPS)."""

    __tablename__ = "health_daily_summaries"
    __table_args__ = (
        UniqueConstraint("user_id", "summary_date", name="uq_health_daily_summaries_user_date"),
        CheckConstraint(
            "summary_date >= DATE '1900-01-01' AND summary_date <= DATE '2100-12-31'",
            name="summary_date_range",
        ),
        CheckConstraint(
            "steps IS NULL OR (steps >= 0 AND steps < 1000000000)",
            name="steps_range",
        ),
        CheckConstraint(
            "distance_m IS NULL OR (distance_m >= 0 AND distance_m < 1000000000)",
            name="distance_range",
        ),
        CheckConstraint(
            "active_calories_kcal IS NULL OR "
            "(active_calories_kcal >= 0 AND active_calories_kcal < 1000000000)",
            name="calories_range",
        ),
        CheckConstraint(
            "avg_heart_rate_bpm IS NULL OR avg_heart_rate_bpm BETWEEN 1 AND 300",
            name="avg_hr_range",
        ),
        CheckConstraint(
            "min_heart_rate_bpm IS NULL OR min_heart_rate_bpm BETWEEN 1 AND 300",
            name="min_hr_range",
        ),
        CheckConstraint(
            "max_heart_rate_bpm IS NULL OR max_heart_rate_bpm BETWEEN 1 AND 300",
            name="max_hr_range",
        ),
        CheckConstraint(
            "(min_heart_rate_bpm IS NULL OR avg_heart_rate_bpm IS NULL "
            "OR min_heart_rate_bpm <= avg_heart_rate_bpm) AND "
            "(avg_heart_rate_bpm IS NULL OR max_heart_rate_bpm IS NULL "
            "OR avg_heart_rate_bpm <= max_heart_rate_bpm) AND "
            "(min_heart_rate_bpm IS NULL OR max_heart_rate_bpm IS NULL "
            "OR min_heart_rate_bpm <= max_heart_rate_bpm)",
            name="hr_order",
        ),
        CheckConstraint(
            "resting_heart_rate_bpm IS NULL OR resting_heart_rate_bpm BETWEEN 1 AND 300",
            name="resting_hr_range",
        ),
        CheckConstraint(
            "sleep_minutes IS NULL OR sleep_minutes BETWEEN 0 AND 1440",
            name="sleep_minutes_range",
        ),
        CheckConstraint(
            "sleep_awake_minutes IS NULL OR sleep_awake_minutes BETWEEN 0 AND 1440",
            name="sleep_awake_range",
        ),
        CheckConstraint(
            "sleep_awake_in_bed_minutes IS NULL OR sleep_awake_in_bed_minutes BETWEEN 0 AND 1440",
            name="sleep_awake_in_bed_range",
        ),
        CheckConstraint(
            "sleep_light_minutes IS NULL OR sleep_light_minutes BETWEEN 0 AND 1440",
            name="sleep_light_range",
        ),
        CheckConstraint(
            "sleep_deep_minutes IS NULL OR sleep_deep_minutes BETWEEN 0 AND 1440",
            name="sleep_deep_range",
        ),
        CheckConstraint(
            "sleep_rem_minutes IS NULL OR sleep_rem_minutes BETWEEN 0 AND 1440",
            name="sleep_rem_range",
        ),
        CheckConstraint(
            "hrv_rmssd_ms IS NULL OR (hrv_rmssd_ms > 0 AND hrv_rmssd_ms <= 1000)",
            name="hrv_range",
        ),
        CheckConstraint(
            "oxygen_saturation_pct IS NULL OR oxygen_saturation_pct BETWEEN 50 AND 100",
            name="spo2_range",
        ),
        CheckConstraint(
            "vo2_max_ml_kg_min IS NULL OR (vo2_max_ml_kg_min > 0 AND vo2_max_ml_kg_min <= 150)",
            name="vo2_max_range",
        ),
        CheckConstraint(
            "weight_kg IS NULL OR (weight_kg > 0 AND weight_kg <= 500)",
            name="weight_range",
        ),
        CheckConstraint(
            "body_fat_pct IS NULL OR (body_fat_pct > 0 AND body_fat_pct <= 100)",
            name="body_fat_range",
        ),
    )

    id: Mapped[UUID] = mapped_column(primary_key=True, default=uuid4)
    user_id: Mapped[UUID] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    summary_date: Mapped[date] = mapped_column(Date)
    timezone: Mapped[str] = mapped_column(String(64))
    steps: Mapped[int | None] = mapped_column(Integer)
    distance_m: Mapped[Decimal | None] = mapped_column(Numeric(12, 3))
    active_calories_kcal: Mapped[int | None] = mapped_column(Integer)
    avg_heart_rate_bpm: Mapped[int | None] = mapped_column(Integer)
    min_heart_rate_bpm: Mapped[int | None] = mapped_column(Integer)
    max_heart_rate_bpm: Mapped[int | None] = mapped_column(Integer)
    resting_heart_rate_bpm: Mapped[int | None] = mapped_column(Integer)
    sleep_minutes: Mapped[int | None] = mapped_column(Integer)
    sleep_awake_minutes: Mapped[int | None] = mapped_column(Integer)
    sleep_awake_in_bed_minutes: Mapped[int | None] = mapped_column(Integer)
    sleep_light_minutes: Mapped[int | None] = mapped_column(Integer)
    sleep_deep_minutes: Mapped[int | None] = mapped_column(Integer)
    sleep_rem_minutes: Mapped[int | None] = mapped_column(Integer)
    hrv_rmssd_ms: Mapped[Decimal | None] = mapped_column(Numeric(7, 2))
    oxygen_saturation_pct: Mapped[Decimal | None] = mapped_column(Numeric(5, 2))
    vo2_max_ml_kg_min: Mapped[Decimal | None] = mapped_column(Numeric(6, 2))
    weight_kg: Mapped[Decimal | None] = mapped_column(Numeric(6, 2))
    body_fat_pct: Mapped[Decimal | None] = mapped_column(Numeric(5, 2))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), onupdate=func.now()
    )


Index(
    "ix_health_daily_summaries_user_date",
    HealthDailySummary.user_id,
    HealthDailySummary.summary_date.desc(),
)
