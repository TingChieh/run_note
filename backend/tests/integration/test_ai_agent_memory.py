"""soul.md / memory.md documents, the update_memory tool, and the training/health/wellbeing
read tools of the personal assistant (docs/118), on an isolated PostGIS _test database."""

import json
from datetime import UTC, date, datetime
from decimal import Decimal
from uuid import UUID

import pytest
from sqlalchemy import func, select

from app.modules.ai_assistant import documents
from app.modules.ai_assistant.model import (
    AIAgentDocument,
    AIAgentDocumentRevision,
    AIConversation,
    AIMessage,
    AIUserConsent,
)
from app.modules.ai_assistant.orchestrator import _run_memory_update, build_system_prompt
from app.modules.ai_assistant.tools import ToolContext, execute_tool
from app.modules.health_sync.model import HealthDailySummary
from app.modules.users.model import User
from app.modules.wellbeing.model import DailyEntry, DoseEvent, SymptomEvent
from tests.conftest import headers, register
from tests.integration.test_migrations import assert_downgrade_guard

pytestmark = pytest.mark.integration
DOCS = "/api/v1/ai-assistant/documents"
NOW = datetime(2026, 12, 16, 12, 0, tzinfo=UTC)
NOTE_CANARY = "CANARY_PRIVATE_NOTE_118"


def save(client, kind, content, base, status=200):
    response = client.put(
        f"{DOCS}/{kind}",
        json={"content": content, "base_revision": base},
        headers=headers(client),
    )
    assert response.status_code == status, response.text
    return response.json()


def assistant_message(app, owner: UUID) -> UUID:
    with app.state.session_factory.begin() as db:
        conversation = AIConversation(user_id=owner, title="记忆")
        db.add(conversation)
        db.flush()
        message = AIMessage(
            conversation_id=conversation.id,
            user_id=owner,
            role="assistant",
            status="streaming",
        )
        db.add(message)
        db.flush()
        return message.id


def test_documents_default_then_save_conflict_revisions_and_restore(clients):
    a, _, _, _ = clients
    register(a)

    memory = a.get(f"{DOCS}/memory").json()["data"]
    assert memory["is_default"] is True
    assert memory["revision"] == 0
    assert memory["max_chars"] == 3000
    assert "## 身体与伤病" in memory["content"]
    soul = a.get(f"{DOCS}/soul").json()["data"]
    assert soul["max_chars"] == 1000 and "教练" in soul["content"]
    assert a.get(f"{DOCS}/diary").status_code == 422

    first = save(a, "memory", "# 记忆\r\n\r\n## 目标\r\n- 明年春天全马破四   \r\n", 0)["data"]
    assert first["revision"] == 1
    assert first["is_default"] is False
    assert first["updated_by"] == "user"
    assert first["content"] == "# 记忆\n\n## 目标\n- 明年春天全马破四\n"

    stale = save(a, "memory", "覆盖", 0, status=409)
    assert stale["error"]["code"] == "DOCUMENT_CONFLICT"
    assert stale["error"]["details"] == [{"revision": "1"}]
    too_long = save(a, "soul", "字" * 1001, 0, status=422)
    assert too_long["error"]["code"] == "DOCUMENT_TOO_LONG"
    unchanged = save(a, "memory", first["content"], 1)["data"]
    assert unchanged["revision"] == 1

    second = save(a, "memory", "# 记忆\n\n## 目标\n- 半马 1:45\n", 1)["data"]
    assert second["revision"] == 2
    revisions = a.get(f"{DOCS}/memory/revisions").json()["data"]
    assert revisions["total"] == 2
    assert [item["revision"] for item in revisions["items"]] == [2, 1]
    assert revisions["items"][1]["chars"] == len(first["content"])
    old = a.get(f"{DOCS}/memory/revisions/1").json()["data"]
    assert old["content"] == first["content"]
    assert a.get(f"{DOCS}/memory/revisions/9").status_code == 404

    restored = a.post(
        f"{DOCS}/memory/revisions/1/restore", json={"base_revision": 2}, headers=headers(a)
    )
    assert restored.status_code == 200, restored.text
    assert restored.json()["data"]["revision"] == 3
    assert restored.json()["data"]["content"] == first["content"]
    stale_restore = a.post(
        f"{DOCS}/memory/revisions/1/restore", json={"base_revision": 2}, headers=headers(a)
    )
    assert stale_restore.status_code == 409


def test_revision_history_keeps_the_newest_fifty(clients):
    a, _, _, app = clients
    owner = UUID(register(a))
    with app.state.session_factory.begin() as db:
        for revision in range(55):
            documents.save_document(db, owner, "soul", f"第 {revision} 版", revision, NOW)
    with app.state.session_factory() as db:
        kept = db.scalars(
            select(AIAgentDocumentRevision.revision)
            .where(AIAgentDocumentRevision.user_id == owner)
            .order_by(AIAgentDocumentRevision.revision)
        ).all()
    assert kept == list(range(6, 56))


def test_other_users_documents_stay_isolated(clients):
    a, b, _, app = clients
    owner_a = UUID(register(a))
    register(b)
    save(a, "memory", "# 记忆\n\n## 身体与伤病\n- 左膝髂胫束\n", 0)

    other = b.get(f"{DOCS}/memory").json()["data"]
    assert other["is_default"] is True and "髂胫束" not in other["content"]
    assert b.get(f"{DOCS}/memory/revisions").json()["data"]["total"] == 0
    assert b.get(f"{DOCS}/memory/revisions/1").status_code == 404
    restore = b.post(
        f"{DOCS}/memory/revisions/1/restore", json={"base_revision": 0}, headers=headers(b)
    )
    assert restore.status_code == 404
    save(b, "memory", "# 记忆\n", 0)

    with app.state.session_factory() as db:
        mine = db.get(AIAgentDocument, (owner_a, "memory"))
        assert mine.revision == 1 and "髂胫束" in mine.content
        assert (
            db.scalar(
                select(func.count())
                .select_from(AIAgentDocumentRevision)
                .where(AIAgentDocumentRevision.user_id == owner_a)
            )
            == 1
        )


def test_update_memory_tool_appends_replaces_removes_and_reports_errors(clients):
    a, _, _, app = clients
    owner = UUID(register(a))
    message = assistant_message(app, owner)
    factory = app.state.session_factory

    def run(**args):
        return _run_memory_update(factory, owner, message, json.dumps(args), NOW)

    added = run(operation="append", section="身体与伤病", text="左膝髂胫束，长距离后注意")
    assert added.payload == {"ok": True, "revision": 1} and added.revision == 1
    run(operation="append", section="器械", text="家里只有可调哑铃")
    current = a.get(f"{DOCS}/memory").json()["data"]
    assert current["updated_by"] == "assistant"
    lines = current["content"].split("\n")
    injury = lines.index("## 身体与伤病")
    assert lines[injury + 1] == "- 左膝髂胫束，长距离后注意"
    assert lines[injury + 2] == ""
    assert current["content"].endswith("## 器械\n- 家里只有可调哑铃\n")

    replaced = run(operation="replace", old_text="可调哑铃", new_text="可调哑铃（最大 24 kg）")
    assert replaced.revision == 3
    removed = run(operation="remove", old_text="左膝髂胫束，长距离后注意")
    assert removed.revision == 4
    content = a.get(f"{DOCS}/memory").json()["data"]["content"]
    assert "髂胫束" not in content and "\n-\n" not in content
    assert "最大 24 kg" in content

    missing = run(operation="remove", old_text="不存在的句子")
    assert missing.revision is None and missing.error_code == "AI_MEMORY_EDIT_REJECTED"
    assert "不存在" in missing.payload["message"]
    ambiguous = run(operation="replace", old_text="##", new_text="x")
    assert "出现多次" in ambiguous.payload["message"]
    bad = run(operation="append", text="缺少小节")
    assert bad.error_code == "AI_TOOL_INPUT_INVALID"
    full = run(operation="append", section="近期观察", text="长" * 300)
    for _ in range(12):
        full = run(operation="append", section="近期观察", text="长" * 300)
    assert full.revision is None and "上限" in full.payload["message"]

    with factory() as db:
        sources = db.scalars(
            select(AIAgentDocumentRevision.source_message_id).where(
                AIAgentDocumentRevision.user_id == owner
            )
        ).all()
        soul, memory = documents.prompt_documents(db, owner)
    assert set(sources) == {message}
    prompt = build_system_prompt(date(2026, 12, 16), "Asia/Shanghai", soul, memory)
    assert prompt.index("<soul.md>") < prompt.index("<memory.md>") < prompt.index("2026-12-16")
    assert "最大 24 kg" in prompt


def seed_training(app, owner: UUID, client) -> None:
    for day, weight in (("2026-12-01", 40), ("2026-12-08", 45)):
        response = client.post(
            "/api/v1/me/strength/workouts",
            json={
                "workout_date": day,
                "title": "CANARY_WORKOUT_TITLE",
                "notes": NOTE_CANARY,
                "perceived_effort": 7,
                "exercises": [
                    {
                        "name": "坐姿划船",
                        "sets": [
                            {"reps": 12, "weight_kg": 20, "is_warmup": True},
                            {"reps": 10, "weight_kg": weight, "rpe": 8},
                        ],
                    }
                ],
            },
            headers=headers(client),
        )
        assert response.status_code == 201, response.text
    with app.state.session_factory.begin() as db:
        db.add(
            HealthDailySummary(
                user_id=owner,
                summary_date=date(2026, 12, 8),
                timezone="Asia/Shanghai",
                steps=9000,
                resting_heart_rate_bpm=52,
                sleep_minutes=430,
                hrv_rmssd_ms=Decimal("48.50"),
                weight_kg=Decimal("68.20"),
            )
        )
        db.add(
            DailyEntry(
                user_id=owner,
                entry_date=date(2026, 12, 8),
                mood=6,
                energy=4,
                sleep_hours=Decimal("7.25"),
                note=NOTE_CANARY,
            )
        )
        db.add(
            DoseEvent(
                user_id=owner,
                entry_date=date(2026, 12, 8),
                medication_name="布洛芬",
                dose_amount=Decimal("200.000"),
                dose_unit="mg",
                taken_at=datetime(2026, 12, 8, 1, 0, tzinfo=UTC),
                regimen="as_needed",
                note=NOTE_CANARY,
            )
        )
        db.add(
            SymptomEvent(user_id=owner, entry_date=date(2026, 12, 8), symptom="膝痛", severity=4)
        )


def test_training_health_and_wellbeing_tools_return_allowlisted_owner_data(clients):
    a, b, _, app = clients
    owner = UUID(register(a))
    other = UUID(register(b))
    seed_training(app, owner, a)
    ctx = ToolContext(owner_id=owner, timezone="Asia/Shanghai", today=date(2026, 12, 16))
    window = {"date_from": "2026-12-01", "date_to": "2026-12-15"}

    with app.state.session_factory() as db:
        results = {
            name: execute_tool(db, ctx, name, args)
            for name, args in (
                ("get_strength_summary", window),
                ("get_exercise_history", {"exercise": "划船", "limit": 5}),
                ("search_strength_workouts", {"exercise": "坐姿划船"}),
                ("get_daily_health", window),
                ("get_wellbeing", window),
            )
        }
        missing = execute_tool(db, ctx, "get_exercise_history", {"exercise": "深蹲"})
        empty = execute_tool(
            db,
            ToolContext(owner_id=other, timezone="Asia/Shanghai", today=date(2026, 12, 16)),
            "get_wellbeing",
            window,
        )

    summary = results["get_strength_summary"].model_payload
    assert summary["workout_count"] == 2
    assert summary["volume_kg"] == "850.00"
    assert summary["exercises"][0]["exercise"] == "坐姿划船"
    history = results["get_exercise_history"].model_payload
    assert history["found"] is True and history["records"]["max_weight_kg"] == "45.00"
    assert [s["workout_date"] for s in history["sessions"]] == ["2026-12-08", "2026-12-01"]
    assert history["sessions"][0]["sets"][1] == {
        "reps": 10,
        "weight_kg": "45.00",
        "duration_seconds": None,
        "rpe": "8.0",
        "is_warmup": False,
    }
    workouts = results["search_strength_workouts"].model_payload
    assert workouts["total"] == 2
    assert workouts["workouts"][0]["exercises"][0]["new_records"] == [
        "max_weight_kg",
        "best_e1rm_kg",
        "best_set_volume_kg",
    ]
    assert missing.model_payload == {"found": False, "candidates": ["坐姿划船"]}
    health = results["get_daily_health"].model_payload
    assert health["days"] == [
        {
            "date": "2026-12-08",
            "steps": 9000,
            "resting_heart_rate_bpm": 52,
            "sleep_minutes": 430,
            "hrv_rmssd_ms": "48.50",
            "weight_kg": "68.20",
        }
    ]
    wellbeing = results["get_wellbeing"].model_payload
    assert wellbeing["days"] == [
        {
            "date": "2026-12-08",
            "mood": 6,
            "energy": 4,
            "sleep_hours": "7.25",
            "symptoms": [{"name": "膝痛", "severity": 4}],
            "medications": [{"name": "布洛芬", "regimen": "as_needed", "doses": 1}],
        }
    ]
    assert empty.model_payload["days"] == []

    for name, result in results.items():
        text = json.dumps(result.model_payload, ensure_ascii=False)
        for secret in (NOTE_CANARY, "CANARY_WORKOUT_TITLE", "200.000", "mg"):
            assert secret not in text, (name, secret)
        assert result.ui_blocks == []


def test_wellbeing_tool_respects_user_and_admin_switches(clients):
    a, _, _, app = clients
    owner = UUID(register(a))
    seed_training(app, owner, a)
    ctx = ToolContext(owner_id=owner, timezone="Asia/Shanghai", today=date(2026, 12, 16))
    window = {"date_from": "2026-12-01", "date_to": "2026-12-15"}

    for allowed, enabled in ((True, False), (False, True)):
        with app.state.session_factory.begin() as db:
            user = db.get(User, owner)
            user.wellbeing_allowed = allowed
            user.wellbeing_enabled = enabled
        with app.state.session_factory() as db:
            result = execute_tool(db, ctx, "get_wellbeing", window)
        assert result.model_payload["degraded"] is True
        assert result.model_payload["reason"] == "wellbeing_disabled"


def test_v1_consent_is_rejected_after_v2_upgrade(clients):
    a, _, _, app = clients
    owner = UUID(register(a))
    with app.state.session_factory.begin() as db:
        db.add(AIUserConsent(user_id=owner, consent_version="ai-assistant-v1", consented_at=NOW))
    context = a.get("/api/v1/ai-assistant/context").json()["data"]
    assert context["consent"]["consented"] is False
    assert context["consent"]["consent_version"] == "ai-assistant-v1"
    assert context["consent"]["required_version"] == "ai-assistant-v2"


def test_migration_0038_downgrade_refuses_to_drop_documents(clients):
    a, _, engine, _ = clients
    register(a)
    save(a, "soul", "# 教练\n", 0)
    assert_downgrade_guard(engine, "0038_ai_agent_memory", "Refusing to downgrade 0038")
