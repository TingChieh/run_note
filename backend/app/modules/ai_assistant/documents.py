"""The owner's assistant persona (soul.md) and long-term memory (memory.md).

Both are plain Markdown the owner can edit at any time. The assistant changes memory.md only
through the `update_memory` tool, and every save keeps a revision so any change can be undone.
"""

from datetime import datetime
from uuid import UUID

from sqlalchemy import delete, func, select

from app.core.errors import ApiError
from app.modules.ai_assistant.model import AIAgentDocument, AIAgentDocumentRevision
from app.modules.ai_assistant.schema import (
    AgentDocumentRevisionItem,
    AgentDocumentRevisionList,
    AgentDocumentRevisionView,
    AgentDocumentView,
    UpdateMemoryInput,
)
from app.modules.ai_assistant.service import lock_user

MAX_CHARS = {"soul": 1000, "memory": 3000}
KEEP_REVISIONS = 50

DEFAULT_SOUL = """# 教练

你是我的私人训练教练，熟悉跑步和力量训练。

## 语气
- 直接、具体，用简体中文；先给结论，再给依据。
- 不说空话，不堆砌鼓励。

## 原则
- 判断以记录数据为准，数据不足时直说。
- 建议保守、循序渐进，优先避免受伤。
- 不做医疗诊断；涉及伤病、药物或心理状态时，建议咨询专业人士。
- 我提到的目标、伤病、作息和偏好，以后还用得上的，记进 memory.md。
"""

MEMORY_SECTIONS = ("关于我", "目标", "身体与伤病", "作息与偏好", "训练要点", "近期观察")
DEFAULT_MEMORY = "# 记忆\n\n" + "\n\n".join(f"## {name}" for name in MEMORY_SECTIONS) + "\n"
DEFAULTS = {"soul": DEFAULT_SOUL, "memory": DEFAULT_MEMORY}


class MemoryEditError(ValueError):
    """An update_memory call that cannot apply; the message goes back to the model."""


def _normalize(content: str, *, max_chars: int | None = None) -> str:
    if "\x00" in content:
        raise ValueError("内容不能包含空字符")
    lines = content.replace("\r\n", "\n").replace("\r", "\n").split("\n")
    body = "\n".join(line.rstrip() for line in lines).strip("\n")
    # Preserve exact max_chars input without letting a trailing newline push it over the limit.
    if max_chars is not None and len(body) == max_chars:
        return body
    return body + "\n"


def _view(kind: str, row: AIAgentDocument | None) -> AgentDocumentView:
    if row is None:
        return AgentDocumentView(
            kind=kind,
            content=DEFAULTS[kind],
            revision=0,
            max_chars=MAX_CHARS[kind],
            is_default=True,
            updated_by=None,
            updated_at=None,
        )
    return AgentDocumentView(
        kind=kind,
        content=row.content,
        revision=row.revision,
        max_chars=MAX_CHARS[kind],
        is_default=False,
        updated_by=row.updated_by,
        updated_at=row.updated_at,
    )


def get_document(db, owner_id: UUID, kind: str) -> AgentDocumentView:
    return _view(kind, db.get(AIAgentDocument, (owner_id, kind)))


def prompt_documents(db, owner_id: UUID) -> tuple[str, str]:
    """Current soul and memory text for the system prompt (built-in defaults until saved)."""
    rows = {
        row.kind: row.content
        for row in db.scalars(select(AIAgentDocument).where(AIAgentDocument.user_id == owner_id))
    }
    return rows.get("soul", DEFAULT_SOUL), rows.get("memory", DEFAULT_MEMORY)


def save_document(
    db,
    owner_id: UUID,
    kind: str,
    content: str,
    base_revision: int,
    now: datetime,
    *,
    updated_by: str = "user",
    source_message_id: UUID | None = None,
) -> AgentDocumentView:
    # The users row lock serializes saves per owner, including the first insert of a document.
    # It does not bump activity_data_version: memory is not activity data.
    lock_user(db, owner_id)
    row = db.get(AIAgentDocument, (owner_id, kind), populate_existing=True)
    current = row.revision if row else 0
    if base_revision != current:
        raise ApiError(
            409,
            "DOCUMENT_CONFLICT",
            "文档已在别处更新，请刷新后再保存",
            details=[{"revision": str(current)}],
        )
    text = _normalize(content, max_chars=MAX_CHARS[kind])
    if len(text) > MAX_CHARS[kind]:
        raise ApiError(
            422,
            "DOCUMENT_TOO_LONG",
            f"内容不能超过 {MAX_CHARS[kind]} 字",
            details=[{"field": "content", "reason": "too_long"}],
        )
    if row is not None and row.content == text:
        return _view(kind, row)
    if row is None:
        row = AIAgentDocument(user_id=owner_id, kind=kind)
        db.add(row)
    row.content = text
    row.revision = current + 1
    row.updated_by = updated_by
    row.updated_at = now
    db.add(
        AIAgentDocumentRevision(
            user_id=owner_id,
            kind=kind,
            revision=row.revision,
            content=text,
            updated_by=updated_by,
            source_message_id=source_message_id,
            created_at=now,
        )
    )
    db.flush()
    db.execute(
        delete(AIAgentDocumentRevision).where(
            AIAgentDocumentRevision.user_id == owner_id,
            AIAgentDocumentRevision.kind == kind,
            AIAgentDocumentRevision.revision <= row.revision - KEEP_REVISIONS,
        )
    )
    return _view(kind, row)


def list_revisions(
    db, owner_id: UUID, kind: str, limit: int, offset: int
) -> AgentDocumentRevisionList:
    where = (AIAgentDocumentRevision.user_id == owner_id, AIAgentDocumentRevision.kind == kind)
    total = db.scalar(select(func.count()).select_from(AIAgentDocumentRevision).where(*where))
    rows = db.execute(
        select(
            AIAgentDocumentRevision.revision,
            AIAgentDocumentRevision.updated_by,
            func.char_length(AIAgentDocumentRevision.content),
            AIAgentDocumentRevision.created_at,
        )
        .where(*where)
        .order_by(AIAgentDocumentRevision.revision.desc())
        .limit(limit)
        .offset(offset)
    ).all()
    return AgentDocumentRevisionList(
        items=[
            AgentDocumentRevisionItem(
                revision=revision, updated_by=updated_by, chars=chars, created_at=created_at
            )
            for revision, updated_by, chars, created_at in rows
        ],
        total=int(total or 0),
        limit=limit,
        offset=offset,
    )


def _owned_revision(db, owner_id: UUID, kind: str, revision: int) -> AIAgentDocumentRevision:
    row = db.scalar(
        select(AIAgentDocumentRevision).where(
            AIAgentDocumentRevision.user_id == owner_id,
            AIAgentDocumentRevision.kind == kind,
            AIAgentDocumentRevision.revision == revision,
        )
    )
    if row is None:
        raise ApiError(404, "RESOURCE_NOT_FOUND", "该版本不存在或已被清理")
    return row


def get_revision(db, owner_id: UUID, kind: str, revision: int) -> AgentDocumentRevisionView:
    row = _owned_revision(db, owner_id, kind, revision)
    return AgentDocumentRevisionView(
        kind=kind,
        revision=row.revision,
        content=row.content,
        updated_by=row.updated_by,
        created_at=row.created_at,
    )


def restore_revision(
    db, owner_id: UUID, kind: str, revision: int, base_revision: int, now: datetime
) -> AgentDocumentView:
    content = _owned_revision(db, owner_id, kind, revision).content
    return save_document(db, owner_id, kind, content, base_revision, now)


def _section_bounds(lines: list[str], section: str) -> tuple[int, int] | None:
    heading = f"## {section}"
    in_fence = False
    for start, line in enumerate(lines):
        stripped = line.lstrip()
        if stripped.startswith("```"):
            in_fence = not in_fence
            continue
        if in_fence:
            continue
        if line.strip() == heading:
            end = start + 1
            sub_fence = False
            while end < len(lines):
                candidate = lines[end].lstrip()
                if candidate.startswith("```"):
                    sub_fence = not sub_fence
                elif not sub_fence and (candidate.startswith("## ") or candidate.startswith("# ")):
                    break
                end += 1
            return start, end
    return None


def _single_line(value: str) -> str:
    text = " ".join(value.split())
    if not text:
        raise MemoryEditError("内容不能为空")
    return text


def _touches_heading(content: str, start: int, end: int) -> bool:
    line_start = content.rfind("\n", 0, start) + 1
    line_end = content.find("\n", end)
    segment = content[line_start : len(content) if line_end == -1 else line_end]
    return any(line.lstrip().startswith("#") for line in segment.split("\n"))


def edit_memory(content: str, edit: UpdateMemoryInput) -> str:
    """Apply one append/replace/remove to memory.md text, or raise MemoryEditError."""
    if edit.operation == "append":
        section = _single_line(edit.section or "").lstrip("#").strip()
        if not section:
            raise MemoryEditError("小节名称不能为空")
        item = "- " + _single_line(edit.text or "").removeprefix("- ")
        lines = content.rstrip("\n").split("\n")
        bounds = _section_bounds(lines, section)
        if bounds is None:
            lines += ["", f"## {section}", item]
        else:
            _, end = bounds
            while end > 0 and not lines[end - 1].strip():
                end -= 1
            lines.insert(end, item)
        return "\n".join(lines) + "\n"
    old = edit.old_text or ""
    count = content.count(old)
    if count == 0:
        raise MemoryEditError("old_text 在 memory.md 中不存在，请按原文逐字引用")
    if count > 1:
        raise MemoryEditError("old_text 在 memory.md 中出现多次，请引用更长、唯一的一段")
    pos = content.index(old)
    if _touches_heading(content, pos, pos + len(old)):
        raise MemoryEditError("不能用 replace 或 remove 修改或删除标题行")
    if edit.operation == "replace":
        return content.replace(old, _single_line(edit.new_text or ""), 1)
    # Remove the match and drop the bullet line if the removal emptied it.
    line_start = content.rfind("\n", 0, pos) + 1
    line_end = content.find("\n", pos + len(old))
    end_idx = len(content) if line_end == -1 else line_end
    remainder = (content[line_start:pos] + content[pos + len(old) : end_idx]).strip()
    if remainder in {"", "-", "*"}:
        # Remove the whole emptied line (including its newline) to avoid stray blank lines.
        cut_end = end_idx + 1 if line_end != -1 else end_idx
        return content[:line_start] + content[cut_end:]
    return content[:pos] + content[pos + len(old) :]


def apply_memory_edit(
    db, owner_id: UUID, edit: UpdateMemoryInput, now: datetime, source_message_id: UUID
) -> AgentDocumentView:
    """Run one assistant memory edit in the caller's write transaction."""
    lock_user(db, owner_id)
    row = db.get(AIAgentDocument, (owner_id, "memory"), populate_existing=True)
    current = _view("memory", row)
    updated = _normalize(edit_memory(current.content, edit), max_chars=MAX_CHARS["memory"])
    if len(updated) > MAX_CHARS["memory"]:
        raise MemoryEditError(
            f"memory.md 将超过 {MAX_CHARS['memory']} 字上限；"
            "请先用 replace 合并或 remove 删除过时条目"
        )
    if updated == current.content:
        raise MemoryEditError("这次修改没有改变 memory.md")
    return save_document(
        db,
        owner_id,
        "memory",
        updated,
        current.revision,
        now,
        updated_by="assistant",
        source_message_id=source_message_id,
    )
