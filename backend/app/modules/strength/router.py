from datetime import date
from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Depends, Header, Query, Request, Response
from sqlalchemy.orm import Session

from app.api.dependencies import get_read_identity, get_session, require_write
from app.core.responses import ApiResponse
from app.modules.auth.router import envelope
from app.modules.strength import service
from app.modules.strength.schema import (
    ExerciseDeleted,
    ExerciseEntries,
    ExerciseHistory,
    ExerciseInput,
    ExerciseList,
    ExercisePatch,
    ExerciseStatus,
    ExerciseSuggestion,
    ExerciseView,
    StrengthSummary,
    TemplateDeleted,
    TemplateInput,
    TemplateList,
    TemplateView,
    WorkoutDeleted,
    WorkoutInput,
    WorkoutList,
    WorkoutPatch,
    WorkoutView,
)

router = APIRouter(prefix="/api/v1/me/strength", tags=["strength"])
Read = Annotated[tuple, Depends(get_read_identity)]
Write = Annotated[tuple, Depends(require_write)]
DB = Annotated[Session, Depends(get_session)]
Limit = Annotated[int, Query(ge=1, le=100)]
Offset = Annotated[int, Query(ge=0, le=1000000)]
Search = Annotated[str | None, Query(max_length=60)]


@router.get("/workouts", response_model=ApiResponse[WorkoutList])
def list_workouts(
    request: Request,
    identity: Read,
    db: DB,
    start: Annotated[date | None, Query(alias="from")] = None,
    end: Annotated[date | None, Query(alias="to")] = None,
    exercise_id: UUID | None = None,
    limit: Limit = 20,
    offset: Offset = 0,
):
    data = service.list_workouts(db, identity[1].id, start, end, exercise_id, limit, offset)
    return envelope(request, data)


@router.post("/workouts", status_code=201, response_model=ApiResponse[WorkoutView])
def create_workout(
    payload: WorkoutInput,
    request: Request,
    response: Response,
    identity: Write,
    db: DB,
    idempotency_key: Annotated[UUID | None, Header()] = None,
):
    """Create a workout with its sets; an `Idempotency-Key` replay answers 200."""
    data, replayed = service.create_workout(
        db, identity[1].id, payload, request.app.state.clock(), idempotency_key=idempotency_key
    )
    db.commit()
    if replayed:
        response.status_code = 200
    return envelope(request, data)


@router.get("/workouts/{identifier}", response_model=ApiResponse[WorkoutView])
def workout_detail(identifier: UUID, request: Request, identity: Read, db: DB):
    return envelope(request, service.workout_detail(db, identity[1].id, identifier))


@router.patch("/workouts/{identifier}", response_model=ApiResponse[WorkoutView])
def update_workout(
    identifier: UUID, payload: WorkoutPatch, request: Request, identity: Write, db: DB
):
    data = service.update_workout(
        db, identity[1].id, identifier, payload, request.app.state.clock()
    )
    db.commit()
    return envelope(request, data)


@router.put("/workouts/{identifier}/sets", response_model=ApiResponse[WorkoutView])
def replace_sets(
    identifier: UUID, payload: ExerciseEntries, request: Request, identity: Write, db: DB
):
    data = service.replace_sets(
        db, identity[1].id, identifier, payload.exercises, request.app.state.clock()
    )
    db.commit()
    return envelope(request, data)


@router.delete("/workouts/{identifier}", response_model=ApiResponse[WorkoutDeleted])
def delete_workout(identifier: UUID, request: Request, identity: Write, db: DB):
    service.delete_workout(db, identity[1].id, identifier)
    db.commit()
    return envelope(request, WorkoutDeleted())


@router.get("/exercises", response_model=ApiResponse[ExerciseList])
def list_exercises(
    request: Request,
    identity: Read,
    db: DB,
    status: ExerciseStatus = "active",
    q: Search = None,
    limit: Limit = 20,
    offset: Offset = 0,
):
    data = service.list_exercises(db, identity[1].id, status, (q or "").strip(), limit, offset)
    return envelope(request, data)


@router.get("/exercises/suggestions", response_model=ApiResponse[list[ExerciseSuggestion]])
def exercise_suggestions(request: Request, identity: Read, db: DB, q: Search = None):
    return envelope(request, service.suggestions(db, identity[1].id, (q or "").strip()))


@router.post("/exercises", status_code=201, response_model=ApiResponse[ExerciseView])
def create_exercise(payload: ExerciseInput, request: Request, identity: Write, db: DB):
    data = service.create_exercise(db, identity[1].id, payload, request.app.state.clock())
    db.commit()
    return envelope(request, data)


@router.get("/exercises/{identifier}", response_model=ApiResponse[ExerciseView])
def exercise_detail(identifier: UUID, request: Request, identity: Read, db: DB):
    return envelope(request, service.exercise_detail(db, identity[1].id, identifier))


@router.patch("/exercises/{identifier}", response_model=ApiResponse[ExerciseView])
def update_exercise(
    identifier: UUID, payload: ExercisePatch, request: Request, identity: Write, db: DB
):
    data = service.update_exercise(
        db, identity[1].id, identifier, payload, request.app.state.clock()
    )
    db.commit()
    return envelope(request, data)


@router.delete("/exercises/{identifier}", response_model=ApiResponse[ExerciseDeleted])
def delete_exercise(identifier: UUID, request: Request, identity: Write, db: DB):
    service.delete_exercise(db, identity[1].id, identifier)
    db.commit()
    return envelope(request, ExerciseDeleted())


@router.get("/exercises/{identifier}/history", response_model=ApiResponse[ExerciseHistory])
def exercise_history(
    identifier: UUID,
    request: Request,
    identity: Read,
    db: DB,
    limit: Annotated[int, Query(ge=1, le=50)] = 5,
):
    return envelope(request, service.exercise_history(db, identity[1].id, identifier, limit))


@router.get("/summary", response_model=ApiResponse[StrengthSummary])
def summary(
    request: Request,
    identity: Read,
    db: DB,
    start: Annotated[date, Query(alias="from")],
    end: Annotated[date, Query(alias="to")],
):
    return envelope(request, service.strength_summary(db, identity[1].id, start, end))


@router.get("/templates", response_model=ApiResponse[TemplateList])
def list_templates(request: Request, identity: Read, db: DB, limit: Limit = 50, offset: Offset = 0):
    return envelope(request, service.list_templates(db, identity[1].id, limit, offset))


@router.post("/templates", status_code=201, response_model=ApiResponse[TemplateView])
def create_template(payload: TemplateInput, request: Request, identity: Write, db: DB):
    data = service.create_template(db, identity[1].id, payload, request.app.state.clock())
    db.commit()
    return envelope(request, data)


@router.get("/templates/{identifier}", response_model=ApiResponse[TemplateView])
def template_detail(identifier: UUID, request: Request, identity: Read, db: DB):
    return envelope(request, service.template_detail(db, identity[1].id, identifier))


@router.put("/templates/{identifier}", response_model=ApiResponse[TemplateView])
def replace_template(
    identifier: UUID, payload: TemplateInput, request: Request, identity: Write, db: DB
):
    data = service.replace_template(
        db, identity[1].id, identifier, payload, request.app.state.clock()
    )
    db.commit()
    return envelope(request, data)


@router.delete("/templates/{identifier}", response_model=ApiResponse[TemplateDeleted])
def delete_template(identifier: UUID, request: Request, identity: Write, db: DB):
    service.delete_template(db, identity[1].id, identifier)
    db.commit()
    return envelope(request, TemplateDeleted())
