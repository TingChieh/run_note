"""Add 0036_health_daily_summaries and health_sync_preferences tables."""

import sqlalchemy as sa
from alembic import op

revision = "0036_health_daily_summaries"
down_revision = "0035_mobile_sessions"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "health_sync_preferences",
        sa.Column("user_id", sa.Uuid(), nullable=False),
        sa.Column("enabled", sa.Boolean(), server_default=sa.text("false"), nullable=False),
        sa.Column(
            "updated_at",
            sa.DateTime(timezone=True),
            server_default=sa.text("now()"),
            nullable=False,
        ),
        sa.ForeignKeyConstraint(
            ["user_id"],
            ["users.id"],
            name=op.f("fk_health_sync_preferences_user_id_users"),
            ondelete="CASCADE",
        ),
        sa.PrimaryKeyConstraint("user_id", name=op.f("pk_health_sync_preferences")),
    )

    op.create_table(
        "health_daily_summaries",
        sa.Column("id", sa.Uuid(), nullable=False),
        sa.Column("user_id", sa.Uuid(), nullable=False),
        sa.Column("summary_date", sa.Date(), nullable=False),
        sa.Column("timezone", sa.String(length=64), nullable=False),
        sa.Column("steps", sa.Integer(), nullable=True),
        sa.Column("distance_m", sa.Numeric(precision=12, scale=3), nullable=True),
        sa.Column("active_calories_kcal", sa.Integer(), nullable=True),
        sa.Column("avg_heart_rate_bpm", sa.Integer(), nullable=True),
        sa.Column("min_heart_rate_bpm", sa.Integer(), nullable=True),
        sa.Column("max_heart_rate_bpm", sa.Integer(), nullable=True),
        sa.Column("resting_heart_rate_bpm", sa.Integer(), nullable=True),
        sa.Column("sleep_minutes", sa.Integer(), nullable=True),
        sa.Column("sleep_awake_minutes", sa.Integer(), nullable=True),
        sa.Column("sleep_awake_in_bed_minutes", sa.Integer(), nullable=True),
        sa.Column("sleep_light_minutes", sa.Integer(), nullable=True),
        sa.Column("sleep_deep_minutes", sa.Integer(), nullable=True),
        sa.Column("sleep_rem_minutes", sa.Integer(), nullable=True),
        sa.Column("hrv_rmssd_ms", sa.Numeric(precision=7, scale=2), nullable=True),
        sa.Column("oxygen_saturation_pct", sa.Numeric(precision=5, scale=2), nullable=True),
        sa.Column("vo2_max_ml_kg_min", sa.Numeric(precision=6, scale=2), nullable=True),
        sa.Column("weight_kg", sa.Numeric(precision=6, scale=2), nullable=True),
        sa.Column("body_fat_pct", sa.Numeric(precision=5, scale=2), nullable=True),
        sa.Column(
            "created_at",
            sa.DateTime(timezone=True),
            server_default=sa.text("now()"),
            nullable=False,
        ),
        sa.Column(
            "updated_at",
            sa.DateTime(timezone=True),
            server_default=sa.text("now()"),
            nullable=False,
        ),
        sa.CheckConstraint(
            "summary_date >= DATE '1900-01-01' AND summary_date <= DATE '2100-12-31'",
            name=op.f("ck_health_daily_summaries_summary_date_range"),
        ),
        sa.CheckConstraint(
            "steps IS NULL OR (steps >= 0 AND steps < 1000000000)",
            name=op.f("ck_health_daily_summaries_steps_range"),
        ),
        sa.CheckConstraint(
            "distance_m IS NULL OR (distance_m >= 0 AND distance_m < 1000000000)",
            name=op.f("ck_health_daily_summaries_distance_range"),
        ),
        sa.CheckConstraint(
            "active_calories_kcal IS NULL OR "
            "(active_calories_kcal >= 0 AND active_calories_kcal < 1000000000)",
            name=op.f("ck_health_daily_summaries_calories_range"),
        ),
        sa.CheckConstraint(
            "avg_heart_rate_bpm IS NULL OR avg_heart_rate_bpm BETWEEN 1 AND 300",
            name=op.f("ck_health_daily_summaries_avg_hr_range"),
        ),
        sa.CheckConstraint(
            "min_heart_rate_bpm IS NULL OR min_heart_rate_bpm BETWEEN 1 AND 300",
            name=op.f("ck_health_daily_summaries_min_hr_range"),
        ),
        sa.CheckConstraint(
            "max_heart_rate_bpm IS NULL OR max_heart_rate_bpm BETWEEN 1 AND 300",
            name=op.f("ck_health_daily_summaries_max_hr_range"),
        ),
        sa.CheckConstraint(
            "(min_heart_rate_bpm IS NULL OR avg_heart_rate_bpm IS NULL "
            "OR min_heart_rate_bpm <= avg_heart_rate_bpm) AND "
            "(avg_heart_rate_bpm IS NULL OR max_heart_rate_bpm IS NULL "
            "OR avg_heart_rate_bpm <= max_heart_rate_bpm) AND "
            "(min_heart_rate_bpm IS NULL OR max_heart_rate_bpm IS NULL "
            "OR min_heart_rate_bpm <= max_heart_rate_bpm)",
            name=op.f("ck_health_daily_summaries_hr_order"),
        ),
        sa.CheckConstraint(
            "resting_heart_rate_bpm IS NULL OR resting_heart_rate_bpm BETWEEN 1 AND 300",
            name=op.f("ck_health_daily_summaries_resting_hr_range"),
        ),
        sa.CheckConstraint(
            "sleep_minutes IS NULL OR sleep_minutes BETWEEN 0 AND 1440",
            name=op.f("ck_health_daily_summaries_sleep_minutes_range"),
        ),
        sa.CheckConstraint(
            "sleep_awake_minutes IS NULL OR sleep_awake_minutes BETWEEN 0 AND 1440",
            name=op.f("ck_health_daily_summaries_sleep_awake_range"),
        ),
        sa.CheckConstraint(
            "sleep_awake_in_bed_minutes IS NULL OR sleep_awake_in_bed_minutes BETWEEN 0 AND 1440",
            name=op.f("ck_health_daily_summaries_sleep_awake_in_bed_range"),
        ),
        sa.CheckConstraint(
            "sleep_light_minutes IS NULL OR sleep_light_minutes BETWEEN 0 AND 1440",
            name=op.f("ck_health_daily_summaries_sleep_light_range"),
        ),
        sa.CheckConstraint(
            "sleep_deep_minutes IS NULL OR sleep_deep_minutes BETWEEN 0 AND 1440",
            name=op.f("ck_health_daily_summaries_sleep_deep_range"),
        ),
        sa.CheckConstraint(
            "sleep_rem_minutes IS NULL OR sleep_rem_minutes BETWEEN 0 AND 1440",
            name=op.f("ck_health_daily_summaries_sleep_rem_range"),
        ),
        sa.CheckConstraint(
            "hrv_rmssd_ms IS NULL OR (hrv_rmssd_ms > 0 AND hrv_rmssd_ms <= 1000)",
            name=op.f("ck_health_daily_summaries_hrv_range"),
        ),
        sa.CheckConstraint(
            "oxygen_saturation_pct IS NULL OR oxygen_saturation_pct BETWEEN 50 AND 100",
            name=op.f("ck_health_daily_summaries_spo2_range"),
        ),
        sa.CheckConstraint(
            "vo2_max_ml_kg_min IS NULL OR (vo2_max_ml_kg_min > 0 AND vo2_max_ml_kg_min <= 150)",
            name=op.f("ck_health_daily_summaries_vo2_max_range"),
        ),
        sa.CheckConstraint(
            "weight_kg IS NULL OR (weight_kg > 0 AND weight_kg <= 500)",
            name=op.f("ck_health_daily_summaries_weight_range"),
        ),
        sa.CheckConstraint(
            "body_fat_pct IS NULL OR (body_fat_pct > 0 AND body_fat_pct <= 100)",
            name=op.f("ck_health_daily_summaries_body_fat_range"),
        ),
        sa.ForeignKeyConstraint(
            ["user_id"],
            ["users.id"],
            name=op.f("fk_health_daily_summaries_user_id_users"),
            ondelete="CASCADE",
        ),
        sa.PrimaryKeyConstraint("id", name=op.f("pk_health_daily_summaries")),
        sa.UniqueConstraint("user_id", "summary_date", name="uq_health_daily_summaries_user_date"),
    )
    op.create_index(
        "ix_health_daily_summaries_user_date",
        "health_daily_summaries",
        ["user_id", sa.text("summary_date DESC")],
        unique=False,
    )

    op.create_table(
        "activity_health_fills",
        sa.Column("activity_id", sa.Uuid(), nullable=False),
        sa.Column("user_id", sa.Uuid(), nullable=False),
        sa.Column("distance_m", sa.Numeric(precision=12, scale=3), nullable=True),
        sa.Column("avg_pace_seconds_per_km", sa.Numeric(precision=12, scale=3), nullable=True),
        sa.Column("calories_kcal", sa.Integer(), nullable=True),
        sa.Column("steps", sa.Integer(), nullable=True),
        sa.Column("avg_heart_rate_bpm", sa.Integer(), nullable=True),
        sa.Column("max_heart_rate_bpm", sa.Integer(), nullable=True),
        sa.Column(
            "created_at",
            sa.DateTime(timezone=True),
            server_default=sa.text("now()"),
            nullable=False,
        ),
        sa.Column(
            "updated_at",
            sa.DateTime(timezone=True),
            server_default=sa.text("now()"),
            nullable=False,
        ),
        sa.CheckConstraint(
            "distance_m IS NULL OR (distance_m > 0 AND distance_m < 1000000000)",
            name=op.f("ck_activity_health_fills_distance_range"),
        ),
        sa.CheckConstraint(
            "avg_pace_seconds_per_km IS NULL OR "
            "(avg_pace_seconds_per_km > 0 AND avg_pace_seconds_per_km < 1000000000)",
            name=op.f("ck_activity_health_fills_pace_range"),
        ),
        sa.CheckConstraint(
            "calories_kcal IS NULL OR (calories_kcal >= 0 AND calories_kcal < 1000000000)",
            name=op.f("ck_activity_health_fills_calories_range"),
        ),
        sa.CheckConstraint(
            "steps IS NULL OR (steps >= 0 AND steps < 1000000000)",
            name=op.f("ck_activity_health_fills_steps_range"),
        ),
        sa.CheckConstraint(
            "avg_heart_rate_bpm IS NULL OR avg_heart_rate_bpm BETWEEN 1 AND 300",
            name=op.f("ck_activity_health_fills_avg_hr_range"),
        ),
        sa.CheckConstraint(
            "max_heart_rate_bpm IS NULL OR max_heart_rate_bpm BETWEEN 1 AND 300",
            name=op.f("ck_activity_health_fills_max_hr_range"),
        ),
        sa.CheckConstraint(
            "avg_heart_rate_bpm IS NULL OR max_heart_rate_bpm IS NULL OR "
            "avg_heart_rate_bpm <= max_heart_rate_bpm",
            name=op.f("ck_activity_health_fills_hr_order"),
        ),
        sa.ForeignKeyConstraint(
            ["activity_id", "user_id"],
            ["activities.id", "activities.user_id"],
            name="fk_activity_health_fills_activity_user",
            ondelete="CASCADE",
        ),
        sa.ForeignKeyConstraint(
            ["user_id"],
            ["users.id"],
            name=op.f("fk_activity_health_fills_user_id_users"),
            ondelete="CASCADE",
        ),
        sa.PrimaryKeyConstraint("activity_id", name=op.f("pk_activity_health_fills")),
    )
    op.create_index(
        "ix_activity_health_fills_user_id",
        "activity_health_fills",
        ["user_id"],
        unique=False,
    )


def downgrade() -> None:
    connection = op.get_bind()
    has_rows = connection.execute(
        sa.text("SELECT EXISTS (SELECT 1 FROM health_daily_summaries)")
    ).scalar()
    has_enabled = connection.execute(
        sa.text("SELECT EXISTS (SELECT 1 FROM health_sync_preferences WHERE enabled = true)")
    ).scalar()
    has_fills = connection.execute(
        sa.text("SELECT EXISTS (SELECT 1 FROM activity_health_fills)")
    ).scalar()
    if has_rows or has_enabled or has_fills:
        raise RuntimeError(
            "Refusing to downgrade 0036_health_daily_summaries while synced health summaries, "
            "activity health fills, or enabled sync preferences exist; restore from a "
            "pre-migration backup instead."
        )
    op.drop_index("ix_activity_health_fills_user_id", table_name="activity_health_fills")
    op.drop_table("activity_health_fills")
    op.drop_index("ix_health_daily_summaries_user_date", table_name="health_daily_summaries")
    op.drop_table("health_daily_summaries")
    op.drop_table("health_sync_preferences")
