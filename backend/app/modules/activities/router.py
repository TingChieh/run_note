from datetime import date, datetime
from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Depends, Header, Query, Request, Response
from sqlalchemy.orm import Session

from app.api.dependencies import get_identity, get_read_identity, get_session, require_write
from app.core.responses import ApiResponse, ResponseMeta
from app.modules.activities import service
from app.modules.activities.schema import (
    ActivitiesDeleted,
    ActivityBatchDelete,
    ActivityCreate,
    ActivityDeleted,
    ActivityList,
    ActivitySyncView,
    ActivityUpdate,
    ActivityUpdateView,
    ActivityView,
    ReplayView,
    RouteView,
)
from app.modules.footprints.worker import wake_footprint_worker

router = APIRouter(prefix="/api/v1/activities", tags=["activities"])


def envelope(request, data):
    return ApiResponse(data=data, meta=ResponseMeta(request_id=request.state.request_id))


@router.get("", response_model=ApiResponse[ActivityList])
def listing(
    request: Request,
    identity: Annotated[tuple, Depends(get_identity)],
    db: Annotated[Session, Depends(get_session)],
    limit: Annotated[int, Query(ge=1, le=100)] = 20,
    offset: Annotated[int, Query(ge=0, le=1000000)] = 0,
    activity_date: date | None = None,
    category: Annotated[str | None, Query(max_length=30)] = None,
    activity_month: Annotated[
        str | None,
        Query(pattern=r"^([1-9][0-9]{3}|0[1-9][0-9]{2}|00[1-9][0-9]|000[1-9])-(0[1-9]|1[0-2])$"),
    ] = None,
):
    data = service.listing(
        db,
        identity[1].id,
        limit,
        offset,
        activity_date,
        category,
        activity_month,
        include_health_fills=True,
    )
    db.commit()
    return envelope(request, data)


@router.post("", status_code=201, response_model=ApiResponse[ActivityView])
def create_activity(
    payload: ActivityCreate,
    request: Request,
    response: Response,
    identity: Annotated[tuple, Depends(require_write)],
    db: Annotated[Session, Depends(get_session)],
    idempotency_key: Annotated[UUID | None, Header()] = None,
):
    """Create a manual/treadmill activity without GPS; `Idempotency-Key` replays return 200."""
    data, replayed = service.create_activity(
        db,
        identity[1].id,
        payload,
        request.app.state.clock(),
        idempotency_key=idempotency_key,
    )
    db.commit()
    if replayed:
        response.status_code = 200
    return envelope(request, data)


@router.get("/categories", response_model=ApiResponse[list[str]])
def categories(
    request: Request,
    identity: Annotated[tuple, Depends(get_identity)],
    db: Annotated[Session, Depends(get_session)],
):
    data = service.categories(db, identity[1].id)
    db.commit()
    return envelope(request, data)


@router.get("/sync", response_model=ApiResponse[ActivitySyncView])
def sync(
    request: Request,
    response: Response,
    identity: Annotated[tuple, Depends(get_read_identity)],
    db: Annotated[Session, Depends(get_session)],
    limit: Annotated[int, Query(ge=1, le=100)] = 50,
    since_version: Annotated[int | None, Query(ge=0)] = None,
    updated_since: datetime | None = None,
    cursor: Annotated[str | None, Query(max_length=128)] = None,
):
    data = service.sync_activities(
        db,
        identity[1].id,
        request.app.state.clock(),
        limit=limit,
        since_version=since_version,
        updated_since=updated_since,
        cursor=cursor,
    )
    response.headers["Cache-Control"] = "private, no-store"
    response.headers["ETag"] = f'W/"v{data.data_version}"'
    db.commit()
    return envelope(request, data)


@router.post("/batch-delete", response_model=ApiResponse[ActivitiesDeleted])
def delete_activities(
    payload: ActivityBatchDelete,
    request: Request,
    identity: Annotated[tuple, Depends(require_write)],
    db: Annotated[Session, Depends(get_session)],
):
    data = service.delete_activities(db, identity[1].id, payload.ids)
    db.commit()
    wake_footprint_worker(request.app)
    return envelope(request, data)


@router.get("/{identifier}", response_model=ApiResponse[ActivityView])
def detail(
    identifier: UUID,
    request: Request,
    identity: Annotated[tuple, Depends(get_identity)],
    db: Annotated[Session, Depends(get_session)],
):
    data = service.detail(db, identity[1].id, identifier, include_health_fills=True)
    db.commit()
    return envelope(request, data)


@router.patch("/{identifier}", response_model=ApiResponse[ActivityUpdateView])
def update_activity(
    identifier: UUID,
    payload: ActivityUpdate,
    request: Request,
    identity: Annotated[tuple, Depends(require_write)],
    db: Annotated[Session, Depends(get_session)],
):
    data = service.update_activity(
        db, identity[1].id, identifier, payload, request.app.state.clock()
    )
    db.commit()
    wake_footprint_worker(request.app)
    return envelope(request, data)


@router.delete("/{identifier}", response_model=ApiResponse[ActivityDeleted])
def delete_activity(
    identifier: UUID,
    request: Request,
    identity: Annotated[tuple, Depends(require_write)],
    db: Annotated[Session, Depends(get_session)],
):
    data = service.delete_activity(db, identity[1].id, identifier)
    db.commit()
    wake_footprint_worker(request.app)
    return envelope(request, data)


@router.get("/{identifier}/route", response_model=ApiResponse[RouteView])
def route(
    identifier: UUID,
    request: Request,
    identity: Annotated[tuple, Depends(get_identity)],
    db: Annotated[Session, Depends(get_session)],
):
    data = service.route(db, identity[1].id, identifier)
    db.commit()
    return envelope(request, data)


@router.get("/{identifier}/replay", response_model=ApiResponse[ReplayView])
def replay(
    identifier: UUID,
    request: Request,
    identity: Annotated[tuple, Depends(get_identity)],
    db: Annotated[Session, Depends(get_session)],
):
    data = service.replay(db, identity[1].id, identifier)
    db.commit()
    return envelope(request, data)
