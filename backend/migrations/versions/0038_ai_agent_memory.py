"""Add the AI assistant's per-user soul/memory documents and their revision history."""

import sqlalchemy as sa
from alembic import op

revision = "0038_ai_agent_memory"
down_revision = "0037_strength_training"
branch_labels = None
depends_on = None


def _created_at(name: str) -> sa.Column:
    return sa.Column(
        name, sa.DateTime(timezone=True), server_default=sa.text("now()"), nullable=False
    )


def upgrade() -> None:
    op.create_table(
        "ai_agent_documents",
        sa.Column("user_id", sa.Uuid(), nullable=False),
        sa.Column("kind", sa.String(length=16), nullable=False),
        sa.Column("content", sa.Text(), nullable=False),
        sa.Column("revision", sa.Integer(), nullable=False),
        sa.Column("updated_by", sa.String(length=16), nullable=False),
        _created_at("updated_at"),
        sa.CheckConstraint("kind IN ('soul','memory')", name=op.f("ck_ai_agent_documents_kind")),
        sa.CheckConstraint(
            "updated_by IN ('user','assistant')", name=op.f("ck_ai_agent_documents_updated_by")
        ),
        sa.CheckConstraint(
            "(kind = 'soul' AND char_length(content) <= 1000) "
            "OR (kind = 'memory' AND char_length(content) <= 3000)",
            name=op.f("ck_ai_agent_documents_content_length"),
        ),
        sa.CheckConstraint("revision >= 1", name=op.f("ck_ai_agent_documents_revision_positive")),
        sa.ForeignKeyConstraint(
            ["user_id"],
            ["users.id"],
            name=op.f("fk_ai_agent_documents_user_id_users"),
            ondelete="CASCADE",
        ),
        sa.PrimaryKeyConstraint("user_id", "kind", name=op.f("pk_ai_agent_documents")),
    )
    op.create_table(
        "ai_agent_document_revisions",
        sa.Column("id", sa.Uuid(), nullable=False),
        sa.Column("user_id", sa.Uuid(), nullable=False),
        sa.Column("kind", sa.String(length=16), nullable=False),
        sa.Column("revision", sa.Integer(), nullable=False),
        sa.Column("content", sa.Text(), nullable=False),
        sa.Column("updated_by", sa.String(length=16), nullable=False),
        sa.Column("source_message_id", sa.Uuid(), nullable=True),
        _created_at("created_at"),
        sa.CheckConstraint(
            "kind IN ('soul','memory')", name=op.f("ck_ai_agent_document_revisions_kind")
        ),
        sa.CheckConstraint(
            "updated_by IN ('user','assistant')",
            name=op.f("ck_ai_agent_document_revisions_updated_by"),
        ),
        sa.CheckConstraint(
            "(kind = 'soul' AND char_length(content) <= 1000) "
            "OR (kind = 'memory' AND char_length(content) <= 3000)",
            name=op.f("ck_ai_agent_document_revisions_content_length"),
        ),
        sa.CheckConstraint(
            "revision >= 1", name=op.f("ck_ai_agent_document_revisions_revision_positive")
        ),
        sa.ForeignKeyConstraint(
            ["user_id"],
            ["users.id"],
            name=op.f("fk_ai_agent_document_revisions_user_id_users"),
            ondelete="CASCADE",
        ),
        sa.ForeignKeyConstraint(
            ["source_message_id"],
            ["ai_messages.id"],
            name=op.f("fk_ai_agent_document_revisions_source_message_id_ai_messages"),
            ondelete="SET NULL",
        ),
        sa.PrimaryKeyConstraint("id", name=op.f("pk_ai_agent_document_revisions")),
        sa.UniqueConstraint("user_id", "kind", "revision", name="uq_ai_agent_document_revisions"),
    )
    op.create_index(
        "ix_ai_agent_document_revisions_source_message",
        "ai_agent_document_revisions",
        ["source_message_id"],
        postgresql_where=sa.text("source_message_id IS NOT NULL"),
    )


def downgrade() -> None:
    connection = op.get_bind()
    has_data = connection.execute(
        sa.text(
            "SELECT EXISTS (SELECT 1 FROM ai_agent_documents) "
            "OR EXISTS (SELECT 1 FROM ai_agent_document_revisions)"
        )
    ).scalar()
    if has_data:
        raise RuntimeError(
            "Refusing to downgrade 0038_ai_agent_memory while assistant soul/memory documents "
            "exist; restore from a pre-migration backup instead."
        )
    op.drop_index(
        "ix_ai_agent_document_revisions_source_message", table_name="ai_agent_document_revisions"
    )
    op.drop_table("ai_agent_document_revisions")
    op.drop_table("ai_agent_documents")
