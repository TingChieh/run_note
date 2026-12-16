"""Private strength-training log: the owner's exercise library, workouts, sets, and templates."""

from datetime import date, datetime
from decimal import Decimal
from uuid import UUID, uuid4

from sqlalchemy import (
    Boolean,
    CheckConstraint,
    Date,
    DateTime,
    ForeignKey,
    ForeignKeyConstraint,
    Index,
    Integer,
    Numeric,
    SmallInteger,
    String,
    Text,
    UniqueConstraint,
    func,
    text,
)
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import Base

# The same sets as the CHECK constraints below and the API schema literals.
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


class StrengthExercise(Base):
    __tablename__ = "strength_exercises"
    __table_args__ = (
        UniqueConstraint("id", "user_id", name="uq_strength_exercises_id_user_id"),
        CheckConstraint("char_length(btrim(name)) BETWEEN 1 AND 60", name="name_length"),
        CheckConstraint(_in("muscle_group", MUSCLE_GROUPS), name="muscle_group"),
        CheckConstraint(_in("equipment", EQUIPMENT), name="equipment"),
        CheckConstraint(_in("measure", MEASURES), name="measure"),
        # One library entry per name, archived or not: logging an archived name revives it.
        Index("uq_strength_exercises_user_name", "user_id", text("lower(name)"), unique=True),
    )

    id: Mapped[UUID] = mapped_column(primary_key=True, default=uuid4)
    user_id: Mapped[UUID] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    name: Mapped[str] = mapped_column(String(60))
    muscle_group: Mapped[str] = mapped_column(String(20))
    equipment: Mapped[str] = mapped_column(String(20))
    measure: Mapped[str] = mapped_column(String(16))
    archived_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), onupdate=func.now()
    )


class StrengthWorkout(Base):
    __tablename__ = "strength_workouts"
    __table_args__ = (
        UniqueConstraint("id", "user_id", name="uq_strength_workouts_id_user_id"),
        CheckConstraint("char_length(btrim(title)) BETWEEN 1 AND 120", name="title_length"),
        CheckConstraint("char_length(notes) <= 5000", name="notes_length"),
        CheckConstraint(
            "workout_date >= DATE '1900-01-01' AND workout_date <= DATE '2100-12-31'",
            name="date_range",
        ),
        CheckConstraint(
            "ended_at IS NULL OR started_at IS NULL OR ended_at >= started_at", name="time_order"
        ),
        CheckConstraint("perceived_effort BETWEEN 1 AND 10", name="effort_range"),
        CheckConstraint(
            "(idempotency_key IS NULL) = (idempotency_hash IS NULL)", name="idempotency_pair"
        ),
        Index(
            "ix_strength_workouts_user_date",
            "user_id",
            text("workout_date DESC"),
            text("created_at DESC"),
        ),
        Index(
            "uq_strength_workouts_user_idempotency",
            "user_id",
            "idempotency_key",
            unique=True,
            postgresql_where=text("idempotency_key IS NOT NULL"),
        ),
    )

    id: Mapped[UUID] = mapped_column(primary_key=True, default=uuid4)
    user_id: Mapped[UUID] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    title: Mapped[str] = mapped_column(String(120))
    notes: Mapped[str] = mapped_column(Text, server_default="")
    workout_date: Mapped[date] = mapped_column(Date)
    timezone: Mapped[str] = mapped_column(String(64))
    started_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    ended_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    perceived_effort: Mapped[int | None] = mapped_column(SmallInteger)
    idempotency_key: Mapped[UUID | None] = mapped_column()
    idempotency_hash: Mapped[str | None] = mapped_column(String(64))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), onupdate=func.now()
    )


class StrengthSet(Base):
    __tablename__ = "strength_sets"
    __table_args__ = (
        ForeignKeyConstraint(
            ["workout_id", "user_id"],
            ["strength_workouts.id", "strength_workouts.user_id"],
            ondelete="CASCADE",
            name="fk_strength_sets_workout_user",
        ),
        ForeignKeyConstraint(
            ["exercise_id", "user_id"],
            ["strength_exercises.id", "strength_exercises.user_id"],
            ondelete="RESTRICT",
            name="fk_strength_sets_exercise_user",
        ),
        UniqueConstraint(
            "workout_id", "exercise_order", "set_index", name="uq_strength_sets_position"
        ),
        CheckConstraint("exercise_order BETWEEN 0 AND 99", name="exercise_order_range"),
        CheckConstraint("set_index BETWEEN 0 AND 99", name="set_index_range"),
        CheckConstraint("reps BETWEEN 0 AND 1000", name="reps_range"),
        CheckConstraint("weight_kg >= 0 AND weight_kg <= 1000", name="weight_range"),
        CheckConstraint("duration_seconds BETWEEN 0 AND 86400", name="duration_range"),
        CheckConstraint("rpe >= 1 AND rpe <= 10", name="rpe_range"),
        CheckConstraint("reps IS NOT NULL OR duration_seconds IS NOT NULL", name="has_measurement"),
        Index("ix_strength_sets_user_exercise", "user_id", "exercise_id"),
    )

    id: Mapped[UUID] = mapped_column(primary_key=True, default=uuid4)
    user_id: Mapped[UUID] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    workout_id: Mapped[UUID] = mapped_column()
    exercise_id: Mapped[UUID] = mapped_column()
    exercise_order: Mapped[int] = mapped_column(SmallInteger)
    set_index: Mapped[int] = mapped_column(SmallInteger)
    reps: Mapped[int | None] = mapped_column(Integer)
    weight_kg: Mapped[Decimal | None] = mapped_column(Numeric(6, 2))
    duration_seconds: Mapped[int | None] = mapped_column(Integer)
    rpe: Mapped[Decimal | None] = mapped_column(Numeric(3, 1))
    is_warmup: Mapped[bool] = mapped_column(Boolean, server_default="false")


class StrengthTemplate(Base):
    """A named routine (背部日, 推/拉/腿): the exercises and target sets a workout starts from."""

    __tablename__ = "strength_templates"
    __table_args__ = (
        UniqueConstraint("id", "user_id", name="uq_strength_templates_id_user_id"),
        CheckConstraint("char_length(btrim(name)) BETWEEN 1 AND 60", name="name_length"),
        Index("uq_strength_templates_user_name", "user_id", text("lower(name)"), unique=True),
    )

    id: Mapped[UUID] = mapped_column(primary_key=True, default=uuid4)
    user_id: Mapped[UUID] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    name: Mapped[str] = mapped_column(String(60))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), onupdate=func.now()
    )


class StrengthTemplateSet(Base):
    """A planned set: a logged set's measurements without RPE, which is felt, not planned."""

    __tablename__ = "strength_template_sets"
    __table_args__ = (
        ForeignKeyConstraint(
            ["template_id", "user_id"],
            ["strength_templates.id", "strength_templates.user_id"],
            ondelete="CASCADE",
            name="fk_strength_template_sets_template_user",
        ),
        ForeignKeyConstraint(
            ["exercise_id", "user_id"],
            ["strength_exercises.id", "strength_exercises.user_id"],
            ondelete="RESTRICT",
            name="fk_strength_template_sets_exercise_user",
        ),
        UniqueConstraint(
            "template_id", "exercise_order", "set_index", name="uq_strength_template_sets_position"
        ),
        CheckConstraint("exercise_order BETWEEN 0 AND 99", name="exercise_order_range"),
        CheckConstraint("set_index BETWEEN 0 AND 99", name="set_index_range"),
        CheckConstraint("reps BETWEEN 0 AND 1000", name="reps_range"),
        CheckConstraint("weight_kg >= 0 AND weight_kg <= 1000", name="weight_range"),
        CheckConstraint("duration_seconds BETWEEN 0 AND 86400", name="duration_range"),
        CheckConstraint("reps IS NOT NULL OR duration_seconds IS NOT NULL", name="has_measurement"),
        Index("ix_strength_template_sets_user_exercise", "user_id", "exercise_id"),
    )

    id: Mapped[UUID] = mapped_column(primary_key=True, default=uuid4)
    user_id: Mapped[UUID] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    template_id: Mapped[UUID] = mapped_column()
    exercise_id: Mapped[UUID] = mapped_column()
    exercise_order: Mapped[int] = mapped_column(SmallInteger)
    set_index: Mapped[int] = mapped_column(SmallInteger)
    reps: Mapped[int | None] = mapped_column(Integer)
    weight_kg: Mapped[Decimal | None] = mapped_column(Numeric(6, 2))
    duration_seconds: Mapped[int | None] = mapped_column(Integer)
    is_warmup: Mapped[bool] = mapped_column(Boolean, server_default="false")
