from datetime import date
from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Depends, Query, Request
from sqlalchemy.orm import Session

from app.api.dependencies import get_read_identity, get_session, require_auth_config, require_write
from app.core.responses import ApiResponse
from app.modules.auth.router import envelope
from app.modules.health_sync import service
from app.modules.health_sync.schema import (
    HealthDailyBatchUpsert,
    HealthDailySummaryList,
    HealthDailySyncResult,
    HealthSyncBatchDeleted,
    HealthSyncDeleted,
    HealthSyncSettingsUpdate,
    HealthSyncSettingsView,
)

# Private by construction: strictly owner-only aggregated health summaries, never exposed to
# showcase, sharing, together, or AI assistant modules.
router = APIRouter(
    prefix="/api/v1/me/health-sync",
    tags=["health_sync"],
    dependencies=[Depends(require_auth_config)],
)

Read = Annotated[tuple, Depends(get_read_identity)]
Write = Annotated[tuple, Depends(require_write)]
DB = Annotated[Session, Depends(get_session)]


@router.get("/settings", response_model=ApiResponse[HealthSyncSettingsView])
def read_settings(request: Request, identity: Read, db: DB):
    data = service.get_settings(db, identity[1].id)
    db.commit()
    return envelope(request, data)


@router.patch("/settings", response_model=ApiResponse[HealthSyncSettingsView])
def update_settings(payload: HealthSyncSettingsUpdate, request: Request, identity: Write, db: DB):
    data = service.update_settings(db, identity[1].id, payload.enabled, request.app.state.clock())
    db.commit()
    return envelope(request, data)


@router.get("/days", response_model=ApiResponse[HealthDailySummaryList])
def list_days(
    request: Request,
    identity: Read,
    db: DB,
    start: Annotated[date | None, Query(alias="from")] = None,
    end: Annotated[date | None, Query(alias="to")] = None,
    limit: Annotated[int, Query(ge=1, le=100)] = 30,
    offset: Annotated[int, Query(ge=0, le=1000000)] = 0,
):
    data = service.list_days(db, identity[1].id, start, end, limit, offset)
    db.commit()
    return envelope(request, data)


@router.put("/days", response_model=ApiResponse[HealthDailySyncResult])
def upsert_days(payload: HealthDailyBatchUpsert, request: Request, identity: Write, db: DB):
    data = service.upsert_days(db, identity[1].id, payload, request.app.state.clock())
    db.commit()
    return envelope(request, data)


@router.delete("/days/{day}", response_model=ApiResponse[HealthSyncDeleted])
def delete_day(
    day: date,
    request: Request,
    identity: Write,
    db: DB,
    expected_id: Annotated[UUID | None, Query()] = None,
):
    service.delete_day(db, identity[1].id, day, expected_id=expected_id)
    db.commit()
    return envelope(request, HealthSyncDeleted())


@router.delete("/days", response_model=ApiResponse[HealthSyncBatchDeleted])
def delete_all_days(
    request: Request,
    identity: Write,
    db: DB,
    disable: Annotated[bool, Query()] = False,
):
    count = service.delete_all_days(db, identity[1].id, disable, request.app.state.clock())
    db.commit()
    return envelope(request, HealthSyncBatchDeleted(deleted_count=count))
