"""Import all phase-two entities into the single shared migration metadata."""

from app.db.base import Base
from app.modules.activities.model import Activity, ActivityHealthFill
from app.modules.ai_assistant.model import (
    AIAgentDocument,
    AIAgentDocumentRevision,
    AIConversation,
    AIMessage,
    AIUserConsent,
)
from app.modules.auth.model import AuthRateBucket, AuthSession, MobileSession
from app.modules.footprints.model import (
    ActivityGlobalFootprintCache,
    ActivityProvinceCache,
    FootprintActivityCache,
    FootprintSnapshot,
)
from app.modules.gpx.model import ActivityPoint, ActivitySegment, GpxImport
from app.modules.health_sync.model import HealthDailySummary, HealthSyncPreference
from app.modules.mifitness.model import MifitnessImport
from app.modules.place_titles.model import ActivityPlaceName, PlaceFeature
from app.modules.route_groups.model import RouteFingerprint, RouteGroup, RouteGroupMember
from app.modules.running_diary.model import ActivityDiary, ActivityDiaryPhoto
from app.modules.running_goals.model import RunningGoal
from app.modules.sharing.model import ActivityShareLink
from app.modules.shoes.model import Shoe
from app.modules.site_settings.model import SiteImage, SiteSettings
from app.modules.strength.model import (
    StrengthExercise,
    StrengthSet,
    StrengthTemplate,
    StrengthTemplateSet,
    StrengthWorkout,
)
from app.modules.tcx.model import TcxImport
from app.modules.users.model import User, UserAvatar
from app.modules.wellbeing.model import (
    DailyEntry,
    DoseEvent,
    Medication,
    StockMovement,
    SymptomEvent,
    SymptomName,
)

__all__ = [
    "Base",
    "RunningGoal",
    "AIConversation",
    "AIMessage",
    "AIUserConsent",
    "AIAgentDocument",
    "AIAgentDocumentRevision",
    "ActivityShareLink",
    "User",
    "UserAvatar",
    "SiteSettings",
    "SiteImage",
    "AuthSession",
    "MobileSession",
    "AuthRateBucket",
    "Activity",
    "ActivityHealthFill",
    "ActivityDiary",
    "ActivityDiaryPhoto",
    "Shoe",
    "GpxImport",
    "HealthDailySummary",
    "HealthSyncPreference",
    "TcxImport",
    "MifitnessImport",
    "ActivitySegment",
    "ActivityPoint",
    "ActivityGlobalFootprintCache",
    "ActivityProvinceCache",
    "FootprintActivityCache",
    "FootprintSnapshot",
    "RouteFingerprint",
    "RouteGroup",
    "RouteGroupMember",
    "ActivityPlaceName",
    "PlaceFeature",
    "DailyEntry",
    "DoseEvent",
    "SymptomEvent",
    "Medication",
    "SymptomName",
    "StockMovement",
    "StrengthExercise",
    "StrengthWorkout",
    "StrengthTemplate",
    "StrengthTemplateSet",
    "StrengthSet",
]
