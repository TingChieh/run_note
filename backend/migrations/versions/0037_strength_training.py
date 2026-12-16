"""Add the private strength-training log: exercise library, workouts, and sets."""

import sqlalchemy as sa
from alembic import op

revision = "0037_strength_training"
down_revision = "0036_health_daily_summaries"
branch_labels = None
depends_on = None

MUSCLE_GROUPS = (
    "chest",
    "back",
    "shoulders",
    "arms",
    "legs",
    "glutes",
    "core",
    "full_body",
    "cardio",
    "other",
)
EQUIPMENT = ("barbell", "dumbbell", "machine", "cable", "bodyweight", "kettlebell", "band", "other")
MEASURES = ("weight_reps", "reps", "duration")


def _in(column: str, values: tuple[str, ...]) -> str:
    return f"{column} IN ({', '.join(repr(v) for v in values)})"


def _timestamps() -> list[sa.Column]:
    return [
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
    ]


def upgrade() -> None:
    op.create_table(
        "strength_exercises",
        sa.Column("id", sa.Uuid(), nullable=False),
        sa.Column("user_id", sa.Uuid(), nullable=False),
        sa.Column("name", sa.String(length=60), nullable=False),
        sa.Column("muscle_group", sa.String(length=20), nullable=False),
        sa.Column("equipment", sa.String(length=20), nullable=False),
        sa.Column("measure", sa.String(length=16), nullable=False),
        sa.Column("archived_at", sa.DateTime(timezone=True), nullable=True),
        *_timestamps(),
        sa.CheckConstraint(
            "char_length(btrim(name)) BETWEEN 1 AND 60",
            name=op.f("ck_strength_exercises_name_length"),
        ),
        sa.CheckConstraint(
            _in("muscle_group", MUSCLE_GROUPS), name=op.f("ck_strength_exercises_muscle_group")
        ),
        sa.CheckConstraint(
            _in("equipment", EQUIPMENT), name=op.f("ck_strength_exercises_equipment")
        ),
        sa.CheckConstraint(_in("measure", MEASURES), name=op.f("ck_strength_exercises_measure")),
        sa.ForeignKeyConstraint(
            ["user_id"],
            ["users.id"],
            name=op.f("fk_strength_exercises_user_id_users"),
            ondelete="CASCADE",
        ),
        sa.PrimaryKeyConstraint("id", name=op.f("pk_strength_exercises")),
        sa.UniqueConstraint("id", "user_id", name="uq_strength_exercises_id_user_id"),
    )
    op.create_index(
        "uq_strength_exercises_user_name",
        "strength_exercises",
        ["user_id", sa.text("lower(name)")],
        unique=True,
    )

    op.create_table(
        "strength_workouts",
        sa.Column("id", sa.Uuid(), nullable=False),
        sa.Column("user_id", sa.Uuid(), nullable=False),
        sa.Column("title", sa.String(length=120), nullable=False),
        sa.Column("notes", sa.Text(), server_default="", nullable=False),
        sa.Column("workout_date", sa.Date(), nullable=False),
        sa.Column("timezone", sa.String(length=64), nullable=False),
        sa.Column("started_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("ended_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("perceived_effort", sa.SmallInteger(), nullable=True),
        sa.Column("idempotency_key", sa.Uuid(), nullable=True),
        sa.Column("idempotency_hash", sa.String(length=64), nullable=True),
        *_timestamps(),
        sa.CheckConstraint(
            "char_length(btrim(title)) BETWEEN 1 AND 120",
            name=op.f("ck_strength_workouts_title_length"),
        ),
        sa.CheckConstraint(
            "char_length(notes) <= 5000", name=op.f("ck_strength_workouts_notes_length")
        ),
        sa.CheckConstraint(
            "workout_date >= DATE '1900-01-01' AND workout_date <= DATE '2100-12-31'",
            name=op.f("ck_strength_workouts_date_range"),
        ),
        sa.CheckConstraint(
            "ended_at IS NULL OR started_at IS NULL OR ended_at >= started_at",
            name=op.f("ck_strength_workouts_time_order"),
        ),
        sa.CheckConstraint(
            "perceived_effort BETWEEN 1 AND 10", name=op.f("ck_strength_workouts_effort_range")
        ),
        sa.CheckConstraint(
            "(idempotency_key IS NULL) = (idempotency_hash IS NULL)",
            name=op.f("ck_strength_workouts_idempotency_pair"),
        ),
        sa.ForeignKeyConstraint(
            ["user_id"],
            ["users.id"],
            name=op.f("fk_strength_workouts_user_id_users"),
            ondelete="CASCADE",
        ),
        sa.PrimaryKeyConstraint("id", name=op.f("pk_strength_workouts")),
        sa.UniqueConstraint("id", "user_id", name="uq_strength_workouts_id_user_id"),
    )
    op.create_index(
        "ix_strength_workouts_user_date",
        "strength_workouts",
        ["user_id", sa.text("workout_date DESC"), sa.text("created_at DESC")],
    )
    op.create_index(
        "uq_strength_workouts_user_idempotency",
        "strength_workouts",
        ["user_id", "idempotency_key"],
        unique=True,
        postgresql_where=sa.text("idempotency_key IS NOT NULL"),
    )

    op.create_table(
        "strength_sets",
        sa.Column("id", sa.Uuid(), nullable=False),
        sa.Column("user_id", sa.Uuid(), nullable=False),
        sa.Column("workout_id", sa.Uuid(), nullable=False),
        sa.Column("exercise_id", sa.Uuid(), nullable=False),
        sa.Column("exercise_order", sa.SmallInteger(), nullable=False),
        sa.Column("set_index", sa.SmallInteger(), nullable=False),
        sa.Column("reps", sa.Integer(), nullable=True),
        sa.Column("weight_kg", sa.Numeric(precision=6, scale=2), nullable=True),
        sa.Column("duration_seconds", sa.Integer(), nullable=True),
        sa.Column("rpe", sa.Numeric(precision=3, scale=1), nullable=True),
        sa.Column("is_warmup", sa.Boolean(), server_default=sa.text("false"), nullable=False),
        sa.CheckConstraint(
            "exercise_order BETWEEN 0 AND 99", name=op.f("ck_strength_sets_exercise_order_range")
        ),
        sa.CheckConstraint(
            "set_index BETWEEN 0 AND 99", name=op.f("ck_strength_sets_set_index_range")
        ),
        sa.CheckConstraint("reps BETWEEN 0 AND 1000", name=op.f("ck_strength_sets_reps_range")),
        sa.CheckConstraint(
            "weight_kg >= 0 AND weight_kg <= 1000", name=op.f("ck_strength_sets_weight_range")
        ),
        sa.CheckConstraint(
            "duration_seconds BETWEEN 0 AND 86400", name=op.f("ck_strength_sets_duration_range")
        ),
        sa.CheckConstraint("rpe >= 1 AND rpe <= 10", name=op.f("ck_strength_sets_rpe_range")),
        sa.CheckConstraint(
            "reps IS NOT NULL OR duration_seconds IS NOT NULL",
            name=op.f("ck_strength_sets_has_measurement"),
        ),
        sa.ForeignKeyConstraint(
            ["user_id"],
            ["users.id"],
            name=op.f("fk_strength_sets_user_id_users"),
            ondelete="CASCADE",
        ),
        sa.ForeignKeyConstraint(
            ["workout_id", "user_id"],
            ["strength_workouts.id", "strength_workouts.user_id"],
            name="fk_strength_sets_workout_user",
            ondelete="CASCADE",
        ),
        sa.ForeignKeyConstraint(
            ["exercise_id", "user_id"],
            ["strength_exercises.id", "strength_exercises.user_id"],
            name="fk_strength_sets_exercise_user",
            ondelete="RESTRICT",
        ),
        sa.PrimaryKeyConstraint("id", name=op.f("pk_strength_sets")),
        sa.UniqueConstraint(
            "workout_id", "exercise_order", "set_index", name="uq_strength_sets_position"
        ),
    )
    op.create_index("ix_strength_sets_user_exercise", "strength_sets", ["user_id", "exercise_id"])


def downgrade() -> None:
    connection = op.get_bind()
    has_data = connection.execute(
        sa.text(
            "SELECT EXISTS (SELECT 1 FROM strength_workouts) "
            "OR EXISTS (SELECT 1 FROM strength_exercises)"
        )
    ).scalar()
    if has_data:
        raise RuntimeError(
            "Refusing to downgrade 0037_strength_training while strength workouts or exercises "
            "exist; restore from a pre-migration backup instead."
        )
    op.drop_index("ix_strength_sets_user_exercise", table_name="strength_sets")
    op.drop_table("strength_sets")
    op.drop_index("uq_strength_workouts_user_idempotency", table_name="strength_workouts")
    op.drop_index("ix_strength_workouts_user_date", table_name="strength_workouts")
    op.drop_table("strength_workouts")
    op.drop_index("uq_strength_exercises_user_name", table_name="strength_exercises")
    op.drop_table("strength_exercises")
