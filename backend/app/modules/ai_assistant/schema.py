"""StrictInput tool argument schemas, UI block schemas, and internal service views."""

from datetime import date, datetime
from typing import Annotated, Any, ClassVar, Literal
from uuid import UUID

from pydantic import BaseModel, Field, field_validator, model_validator

from app.core.responses import ExactView
from app.modules.users.schema import StrictInput

# Tool arguments arrive as JSON from the model; ISO date and UUID strings are parsed while
# remaining strict for integers, booleans, strings, and forbidding all unknown fields.
ToolDate = Annotated[date, Field(strict=False)]
ToolUUID = Annotated[UUID, Field(strict=False)]

RecordSection = Literal["personal_bests", "totals", "yearly", "weekday", "weekly", "monthly"]
ActivitySort = Literal["date_desc", "date_asc", "distance_desc", "pace_asc"]
FootprintScope = Literal["china", "global"]
RouteGroupSort = Literal["count", "recent", "distance"]
TrendPeriod = Literal["week", "month", "year"]
ReportPeriod = Literal["month", "year"]


class RunningSummaryInput(StrictInput):
    date_from: ToolDate | None = None
    date_to: ToolDate | None = None

    @model_validator(mode="after")
    def both_or_neither(self):
        if (self.date_from is None) != (self.date_to is None):
            raise ValueError("date_from and date_to must either both be provided or both omitted")
        if (
            self.date_from is not None
            and self.date_to is not None
            and self.date_from >= self.date_to
        ):
            raise ValueError("date_to must be after date_from")
        return self


class RunningTrendsInput(StrictInput):
    date_from: ToolDate
    date_to: ToolDate
    period: TrendPeriod = "week"
    include_device_metrics: bool = False

    @model_validator(mode="after")
    def ordered_dates(self):
        if self.date_from >= self.date_to:
            raise ValueError("date_to must be after date_from")
        return self


class PeriodReportInput(StrictInput):
    period: ReportPeriod
    year: int = Field(ge=1900, le=2100)
    month: int | None = Field(default=None, ge=1, le=12)

    @model_validator(mode="after")
    def check_month(self):
        if self.period == "month" and self.month is None:
            raise ValueError("month is required when period is 'month'")
        if self.period == "year" and self.month is not None:
            raise ValueError("month is not allowed when period is 'year'")
        return self


class PeriodWindowInput(StrictInput):
    date_from: ToolDate
    date_to: ToolDate
    label: str | None = Field(default=None, min_length=1, max_length=40)

    @model_validator(mode="after")
    def ordered_dates(self):
        if self.date_from >= self.date_to:
            raise ValueError("date_to must be after date_from")
        return self


class ComparePeriodsInput(StrictInput):
    period_a: PeriodWindowInput
    period_b: PeriodWindowInput


class PersonalRecordsInput(StrictInput):
    sections: list[RecordSection] = Field(
        default_factory=lambda: ["personal_bests", "totals", "yearly"],
        min_length=1,
        max_length=6,
    )

    @field_validator("sections")
    @classmethod
    def unique_sections(cls, value: list[RecordSection]) -> list[RecordSection]:
        return list(dict.fromkeys(value))


class StreaksAndGoalsInput(StrictInput):
    pass


class SearchActivitiesInput(StrictInput):
    date_from: ToolDate | None = None
    date_to: ToolDate | None = None
    category: str | None = Field(default=None, max_length=30)
    min_distance_m: int | None = Field(default=None, ge=0, le=1_000_000)
    max_distance_m: int | None = Field(default=None, ge=0, le=1_000_000)
    sort: ActivitySort = "date_desc"
    limit: int = Field(default=10, ge=1, le=20)

    @field_validator("category", mode="before")
    @classmethod
    def trim_category(cls, value):
        return value.strip() if isinstance(value, str) else value

    @model_validator(mode="after")
    def check_bounds(self):
        if (
            self.date_from is not None
            and self.date_to is not None
            and self.date_from >= self.date_to
        ):
            raise ValueError("date_to must be after date_from")
        if (
            self.min_distance_m is not None
            and self.max_distance_m is not None
            and self.min_distance_m > self.max_distance_m
        ):
            raise ValueError("min_distance_m cannot exceed max_distance_m")
        return self


class ActivityDetailInput(StrictInput):
    activity_id: ToolUUID


class FootprintSummaryInput(StrictInput):
    scope: FootprintScope = "china"
    year: int | None = Field(default=None, ge=1900, le=2100)
    limit: int = Field(default=20, ge=1, le=34)


class FrequentRoutesInput(StrictInput):
    sort: RouteGroupSort = "count"
    limit: int = Field(default=5, ge=1, le=10)
    group_id: ToolUUID | None = None


class UIBlock(ExactView):
    type: Literal[
        "metrics_card",
        "trend_chart",
        "period_card",
        "comparison_card",
        "records_summary",
        "records_chart",
        "goals_streaks_card",
        "activity_list",
        "activity_detail_card",
        "footprint_summary_card",
        "route_group_list",
    ]
    data: dict[str, Any]


class ConsentView(BaseModel):
    consented: bool
    consent_version: str | None
    required_version: str
    consented_at: datetime | None
    revoked_at: datetime | None


class QuotaStatusView(BaseModel):
    daily_message_limit: int
    messages_today: int
    remaining_messages_today: int
    daily_token_budget: int
    tokens_today: int
    remaining_tokens_today: int
    site_daily_token_budget: int
    site_tokens_today: int
    site_budget_exhausted: bool


class ConversationView(BaseModel):
    id: UUID
    title: str
    created_at: datetime
    updated_at: datetime
    last_message_at: datetime


class MessageView(BaseModel):
    id: UUID
    conversation_id: UUID
    role: Literal["user", "assistant"]
    status: Literal["pending", "streaming", "succeeded", "failed", "cancelled"]
    content: str | None
    tool_calls_summary: list[dict[str, Any]]
    ui_blocks: list[UIBlock]
    model: str | None
    prompt_version: str | None
    error_code: str | None
    input_tokens: int | None
    output_tokens: int | None
    cached_input_tokens: int | None
    created_at: datetime
    finished_at: datetime | None
    is_stale: bool


class AssistantContext(BaseModel):
    configured: bool
    enabled: bool
    model: str | None
    consent: ConsentView
    quota: QuotaStatusView


class ConsentUpdate(StrictInput):
    consented: bool


class ConversationCreate(StrictInput):
    title: str = Field(default="", max_length=120)

    @field_validator("title", mode="before")
    @classmethod
    def trim_title(cls, value):
        return value.strip() if isinstance(value, str) else value


class ConversationUpdate(StrictInput):
    title: str | None = Field(default=None, min_length=1, max_length=120)

    @field_validator("title", mode="before")
    @classmethod
    def trim_title(cls, value):
        return value.strip() if isinstance(value, str) else value


class ConversationList(BaseModel):
    items: list[ConversationView]
    total: int
    limit: int
    offset: int


class ConversationDetail(BaseModel):
    conversation: ConversationView
    messages: list[MessageView]
    total_messages: int
    limit: int
    offset: int


class ConversationDeleted(ExactView):
    deleted: Literal[True]


class MessageCreate(StrictInput):
    content: str = Field(min_length=1, max_length=4000)

    @field_validator("content", mode="before")
    @classmethod
    def trim_content(cls, value):
        return value.strip() if isinstance(value, str) else value


class MessageCancelled(ExactView):
    cancelled: bool
    status: Literal["pending", "streaming", "succeeded", "failed", "cancelled"]


DocumentKind = Literal["soul", "memory"]
DocumentAuthor = Literal["user", "assistant"]


class AgentDocumentView(BaseModel):
    kind: DocumentKind
    content: str
    revision: int
    max_chars: int
    is_default: bool
    updated_by: DocumentAuthor | None
    updated_at: datetime | None


class AgentDocumentSave(StrictInput):
    # Allow raw CRLF inputs above 3000 chars to reach save_document, which normalizes newlines
    # and enforces MAX_CHARS[kind] consistently with DOCUMENT_TOO_LONG.
    content: str = Field(max_length=6000)
    base_revision: int = Field(ge=0, le=1_000_000_000)

    @field_validator("content")
    @classmethod
    def no_nul(cls, value: str) -> str:
        if "\x00" in value:
            raise ValueError("内容不能包含空字符")
        return value


class AgentDocumentRestore(StrictInput):
    base_revision: int = Field(ge=0, le=1_000_000_000)


class AgentDocumentRevisionItem(BaseModel):
    revision: int
    updated_by: DocumentAuthor
    chars: int
    created_at: datetime


class AgentDocumentRevisionList(BaseModel):
    items: list[AgentDocumentRevisionItem]
    total: int
    limit: int
    offset: int


class AgentDocumentRevisionView(BaseModel):
    kind: DocumentKind
    revision: int
    content: str
    updated_by: DocumentAuthor
    created_at: datetime


MemoryOperation = Literal["append", "replace", "remove"]


class UpdateMemoryInput(StrictInput):
    operation: MemoryOperation
    section: str | None = Field(default=None, min_length=1, max_length=20)
    text: str | None = Field(default=None, min_length=1, max_length=300)
    old_text: str | None = Field(default=None, min_length=1, max_length=300)
    new_text: str | None = Field(default=None, min_length=1, max_length=300)

    @field_validator("section", "text", "old_text", "new_text")
    @classmethod
    def no_nul(cls, value: str | None) -> str | None:
        if value is not None and "\x00" in value:
            raise ValueError("内容不能包含空字符")
        return value

    @model_validator(mode="after")
    def operation_fields(self):
        needed = {
            "append": {"section", "text"},
            "replace": {"old_text", "new_text"},
            "remove": {"old_text"},
        }[self.operation]
        fields = ("section", "text", "old_text", "new_text")
        given = {name for name in fields if getattr(self, name)}
        if given != needed:
            raise ValueError(f"{self.operation} takes exactly: {', '.join(sorted(needed))}")
        return self


def _check_year_range(value: date | None) -> None:
    if value is not None and not 1900 <= value.year <= 2100:
        raise ValueError("date must be between 1900 and 2100")


class _BoundedRangeInput(StrictInput):
    """Left-closed, right-open local date window, like the running tools."""

    max_days: ClassVar[int] = 62
    date_from: ToolDate
    date_to: ToolDate

    @model_validator(mode="after")
    def bounded(self):
        _check_year_range(self.date_from)
        _check_year_range(self.date_to)
        if self.date_from >= self.date_to:
            raise ValueError("date_to must be after date_from")
        if (self.date_to - self.date_from).days > self.max_days:
            raise ValueError(f"the window may span at most {self.max_days} days")
        return self


class StrengthSummaryInput(_BoundedRangeInput):
    max_days: ClassVar[int] = 366


class ExerciseHistoryInput(StrictInput):
    exercise: str = Field(min_length=1, max_length=60)
    limit: int = Field(default=5, ge=1, le=10)

    @field_validator("exercise", mode="before")
    @classmethod
    def trim_exercise(cls, value):
        return value.strip() if isinstance(value, str) else value


class SearchStrengthWorkoutsInput(StrictInput):
    date_from: ToolDate | None = None
    date_to: ToolDate | None = None
    exercise: str | None = Field(default=None, min_length=1, max_length=60)
    limit: int = Field(default=5, ge=1, le=10)

    @field_validator("exercise", mode="before")
    @classmethod
    def trim_exercise(cls, value):
        return value.strip() if isinstance(value, str) else value

    @model_validator(mode="after")
    def ordered(self):
        _check_year_range(self.date_from)
        _check_year_range(self.date_to)
        if (
            self.date_from is not None
            and self.date_to is not None
            and self.date_from >= self.date_to
        ):
            raise ValueError("date_to must be after date_from")
        return self


class DailyHealthInput(_BoundedRangeInput):
    pass


class WellbeingInput(_BoundedRangeInput):
    pass
