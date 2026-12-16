"""Add strength-training templates: named routines with their planned sets."""

import sqlalchemy as sa
from alembic import op

revision = "0039_strength_templates"
down_revision = "0038_ai_agent_memory"
branch_labels = None
depends_on = None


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
        "strength_templates",
        sa.Column("id", sa.Uuid(), nullable=False),
        sa.Column("user_id", sa.Uuid(), nullable=False),
        sa.Column("name", sa.String(length=60), nullable=False),
        *_timestamps(),
        sa.CheckConstraint(
            "char_length(btrim(name)) BETWEEN 1 AND 60",
            name=op.f("ck_strength_templates_name_length"),
        ),
        sa.ForeignKeyConstraint(
            ["user_id"],
            ["users.id"],
            name=op.f("fk_strength_templates_user_id_users"),
            ondelete="CASCADE",
        ),
        sa.PrimaryKeyConstraint("id", name=op.f("pk_strength_templates")),
        sa.UniqueConstraint("id", "user_id", name="uq_strength_templates_id_user_id"),
    )
    op.create_index(
        "uq_strength_templates_user_name",
        "strength_templates",
        ["user_id", sa.text("lower(name)")],
        unique=True,
    )

    op.create_table(
        "strength_template_sets",
        sa.Column("id", sa.Uuid(), nullable=False),
        sa.Column("user_id", sa.Uuid(), nullable=False),
        sa.Column("template_id", sa.Uuid(), nullable=False),
        sa.Column("exercise_id", sa.Uuid(), nullable=False),
        sa.Column("exercise_order", sa.SmallInteger(), nullable=False),
        sa.Column("set_index", sa.SmallInteger(), nullable=False),
        sa.Column("reps", sa.Integer(), nullable=True),
        sa.Column("weight_kg", sa.Numeric(precision=6, scale=2), nullable=True),
        sa.Column("duration_seconds", sa.Integer(), nullable=True),
        sa.Column("is_warmup", sa.Boolean(), server_default=sa.text("false"), nullable=False),
        sa.CheckConstraint(
            "exercise_order BETWEEN 0 AND 99",
            name=op.f("ck_strength_template_sets_exercise_order_range"),
        ),
        sa.CheckConstraint(
            "set_index BETWEEN 0 AND 99", name=op.f("ck_strength_template_sets_set_index_range")
        ),
        sa.CheckConstraint(
            "reps BETWEEN 0 AND 1000", name=op.f("ck_strength_template_sets_reps_range")
        ),
        sa.CheckConstraint(
            "weight_kg >= 0 AND weight_kg <= 1000",
            name=op.f("ck_strength_template_sets_weight_range"),
        ),
        sa.CheckConstraint(
            "duration_seconds BETWEEN 0 AND 86400",
            name=op.f("ck_strength_template_sets_duration_range"),
        ),
        sa.CheckConstraint(
            "reps IS NOT NULL OR duration_seconds IS NOT NULL",
            name=op.f("ck_strength_template_sets_has_measurement"),
        ),
        sa.ForeignKeyConstraint(
            ["user_id"],
            ["users.id"],
            name=op.f("fk_strength_template_sets_user_id_users"),
            ondelete="CASCADE",
        ),
        sa.ForeignKeyConstraint(
            ["template_id", "user_id"],
            ["strength_templates.id", "strength_templates.user_id"],
            name="fk_strength_template_sets_template_user",
            ondelete="CASCADE",
        ),
        sa.ForeignKeyConstraint(
            ["exercise_id", "user_id"],
            ["strength_exercises.id", "strength_exercises.user_id"],
            name="fk_strength_template_sets_exercise_user",
            ondelete="RESTRICT",
        ),
        sa.PrimaryKeyConstraint("id", name=op.f("pk_strength_template_sets")),
        sa.UniqueConstraint(
            "template_id",
            "exercise_order",
            "set_index",
            name="uq_strength_template_sets_position",
        ),
    )
    op.create_index(
        "ix_strength_template_sets_user_exercise",
        "strength_template_sets",
        ["user_id", "exercise_id"],
    )


def downgrade() -> None:
    connection = op.get_bind()
    if connection.execute(sa.text("SELECT EXISTS (SELECT 1 FROM strength_templates)")).scalar():
        raise RuntimeError(
            "Refusing to downgrade 0039_strength_templates while strength templates exist; "
            "restore from a pre-migration backup instead."
        )
    op.drop_index("ix_strength_template_sets_user_exercise", table_name="strength_template_sets")
    op.drop_table("strength_template_sets")
    op.drop_index("uq_strength_templates_user_name", table_name="strength_templates")
    op.drop_table("strength_templates")
