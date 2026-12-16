// Compile-time contract between the backend schemas and the frontend API layer, checked by
// `pnpm check`. Never imported at runtime.
//
// Each entry is `(backend) => frontend`: everything the backend can send must fit the type the
// frontend's parser promises, so renaming, removing or loosening a backend field fails here instead
// of in the browser. `Narrowed<T, K>` marks a field the frontend parser deliberately accepts in a
// narrower form than the backend sends; each one says why.
import type { RequestBody, ResponseData } from '#lib/api/generated/api.ts';
import type { Activity, ActivityList, ActivityUpdateResult, Route } from '#lib/api/activities.ts';
import type { Footprints } from '#lib/api/footprints.ts';
import type { AdminUserList } from '#lib/api/admin-users.ts';
import type {
  AgentDocument,
  AgentDocumentRevision,
  AgentDocumentRevisions,
  AssistantContext,
  ConsentUpdate,
  ConsentView,
  ConversationCreate,
  ConversationDetail,
  ConversationList,
  ConversationUpdate,
  ConversationView,
  MessageCancelled,
  MessageCreate,
} from '#lib/api/ai-assistant.ts';
import type { User } from '#lib/api/auth.ts';
import type { GlobalFootprints, Provinces, Streaks } from '#lib/api/milestones.ts';
import type { PeriodReport } from '#lib/api/period-report.ts';
import type { AnnualStory } from '#lib/api/annual-story.ts';
import type { Records } from '#lib/api/records.ts';
import type { ReplayData } from '#lib/api/replay.ts';
import type { RouteGroupDetail, RouteGroupList } from '#lib/api/route-groups.ts';
import type { CreatedShare, PublicActivity, Share } from '#lib/api/sharing.ts';
import type { ShowcaseProfile } from '#lib/api/showcase.ts';
import type { Calendar, Summary, Trends } from '#lib/api/statistics.ts';
import type { FeedPage } from '#lib/api/together.ts';
import type { ClientCapabilities } from '#lib/api/transport.ts';
import type { VersionInfo } from '#lib/api/version.ts';
import type { HealthDailySummaryList, HealthDailySyncResult, HealthSyncSettings } from '#lib/api/health-sync.ts';
import type {
  ExerciseEntryInput,
  ExerciseSuggestion,
  StrengthSummary,
  TemplateInput,
  TemplateView,
  WorkoutInput,
  WorkoutList,
  WorkoutPatch,
  WorkoutView,
} from '#lib/api/strength.ts';

type Narrowed<T, K extends keyof T> = Omit<T, K> & { [P in K]: unknown };
/** Request direction: what the frontend sends must not carry keys the strict backend rejects. */
type NoExtraKeys<Sent, Accepted> = Exclude<keyof Sent, keyof Accepted> extends never ? Sent : never;
type Assert<T extends true> = T;
type PatchActivityResponse = ResponseData<'/api/v1/activities/{identifier}', 'patch'>;

export const activityUpdateOmittedFieldContract: [
  Assert<undefined extends PatchActivityResponse['health_fill_skipped_reason'] ? true : false>,
  Assert<null extends PatchActivityResponse['health_fill_skipped_reason'] ? false : true>,
  Assert<'health_sync_disabled' extends PatchActivityResponse['health_fill_skipped_reason'] ? true : false>,
  (base: ResponseData<'/api/v1/activities/{identifier}', 'get'>) => PatchActivityResponse,
] = [true, true, true, (base) => base];

type RouteShape = Narrowed<Route, 'start' | 'end'>;

export const responses = {
  activityDetail: (v: ResponseData<'/api/v1/activities/{identifier}', 'get'>): Activity => v,
  activityUpdated: (v: ResponseData<'/api/v1/activities/{identifier}', 'patch'>): ActivityUpdateResult => v,
  activityList: (v: ResponseData<'/api/v1/activities', 'get'>): ActivityList => v,
  publicActivity: (v: ResponseData<'/api/v1/public/activities/{identifier}', 'get'>): PublicActivity => v,
  sharedActivity: (v: ResponseData<'/api/v1/shared/{token}', 'get'>): PublicActivity => v,
  shares: (v: ResponseData<'/api/v1/activities/{identifier}/shares', 'get'>): { items: Share[] } => v,
  shareCreated: (v: ResponseData<'/api/v1/activities/{identifier}/shares', 'post'>): CreatedShare => v,
  summary: (v: ResponseData<'/api/v1/statistics/summary', 'get'>): Summary => v,
  calendar: (v: ResponseData<'/api/v1/statistics/calendar', 'get'>): Calendar => v,
  // The frontend only requests week/month; the backend also accepts year.
  trends: (v: ResponseData<'/api/v1/statistics/trends', 'get'>): Narrowed<Trends, 'period'> => v,
  records: (v: ResponseData<'/api/v1/statistics/records', 'get'>): Records => v,
  periodReport: (v: ResponseData<'/api/v1/statistics/report', 'get'>): PeriodReport => v,
  annualStory: (v: ResponseData<'/api/v1/statistics/annual-story', 'get'>): AnnualStory => v,
  me: (v: ResponseData<'/api/v1/me', 'get'>): User => v,
  // An activity without segments sends start/end null; readRoute rejects that, and callers only
  // read routes when has_route is true.
  route: (v: ResponseData<'/api/v1/activities/{identifier}/route', 'get'>): RouteShape => v,
  showcaseRoute: (v: ResponseData<'/api/v1/showcase/activities/{identifier}/route', 'get'>): RouteShape => v,
  adminRoute: (v: ResponseData<'/api/v1/admin/users/{user_id}/activities/{activity_id}/route', 'get'>): RouteShape => v,
  replay: (v: ResponseData<'/api/v1/activities/{identifier}/replay', 'get'>): ReplayData => v,
  showcaseReplay: (v: ResponseData<'/api/v1/showcase/activities/{identifier}/replay', 'get'>): ReplayData => v,
  footprints: (v: ResponseData<'/api/v1/footprints', 'get'>): Footprints => v,
  showcaseFootprints: (v: ResponseData<'/api/v1/showcase/footprints', 'get'>): Footprints => v,
  global: (v: ResponseData<'/api/v1/footprints/global', 'get'>): GlobalFootprints => v,
  showcaseGlobal: (v: ResponseData<'/api/v1/showcase/footprints/global', 'get'>): GlobalFootprints => v,
  streaks: (v: ResponseData<'/api/v1/statistics/streaks', 'get'>): Streaks => v,
  showcaseStreaks: (v: ResponseData<'/api/v1/showcase/statistics/streaks', 'get'>): Streaks => v,
  provinces: (v: ResponseData<'/api/v1/footprints/provinces', 'get'>): Provinces => v,
  showcaseProvinces: (v: ResponseData<'/api/v1/showcase/footprints/provinces', 'get'>): Provinces => v,
  adminUsers: (v: ResponseData<'/api/v1/admin/users', 'get'>): AdminUserList => v,
  aiAssistantContext: (v: ResponseData<'/api/v1/ai-assistant/context', 'get'>): AssistantContext => v,
  aiAssistantConsent: (v: ResponseData<'/api/v1/ai-assistant/consent', 'put'>): ConsentView => v,
  aiAssistantConversations: (v: ResponseData<'/api/v1/ai-assistant/conversations', 'get'>): ConversationList => v,
  aiAssistantConversationCreated: (v: ResponseData<'/api/v1/ai-assistant/conversations', 'post'>): ConversationView =>
    v,
  aiAssistantConversationDetail: (
    v: ResponseData<'/api/v1/ai-assistant/conversations/{conversation_id}', 'get'>,
  ): ConversationDetail => v,
  aiAssistantConversationRenamed: (
    v: ResponseData<'/api/v1/ai-assistant/conversations/{conversation_id}', 'patch'>,
  ): ConversationView => v,
  aiAssistantMessageCancelled: (
    v: ResponseData<'/api/v1/ai-assistant/conversations/{conversation_id}/messages/{message_id}/cancel', 'post'>,
  ): MessageCancelled => v,
  aiAgentDocument: (v: ResponseData<'/api/v1/ai-assistant/documents/{kind}', 'get'>): AgentDocument => v,
  aiAgentDocumentSaved: (v: ResponseData<'/api/v1/ai-assistant/documents/{kind}', 'put'>): AgentDocument => v,
  aiAgentDocumentRevisions: (
    v: ResponseData<'/api/v1/ai-assistant/documents/{kind}/revisions', 'get'>,
  ): AgentDocumentRevisions => v,
  aiAgentDocumentRevision: (
    v: ResponseData<'/api/v1/ai-assistant/documents/{kind}/revisions/{revision}', 'get'>,
  ): AgentDocumentRevision => v,
  aiAgentDocumentRestored: (
    v: ResponseData<'/api/v1/ai-assistant/documents/{kind}/revisions/{revision}/restore', 'post'>,
  ): AgentDocument => v,
  strengthWorkouts: (v: ResponseData<'/api/v1/me/strength/workouts', 'get'>): WorkoutList => v,
  strengthWorkoutCreated: (v: ResponseData<'/api/v1/me/strength/workouts', 'post'>): WorkoutView => v,
  strengthWorkoutDetail: (v: ResponseData<'/api/v1/me/strength/workouts/{identifier}', 'get'>): WorkoutView => v,
  strengthWorkoutUpdated: (v: ResponseData<'/api/v1/me/strength/workouts/{identifier}', 'patch'>): WorkoutView => v,
  strengthSetsReplaced: (v: ResponseData<'/api/v1/me/strength/workouts/{identifier}/sets', 'put'>): WorkoutView => v,
  strengthSuggestions: (v: ResponseData<'/api/v1/me/strength/exercises/suggestions', 'get'>): ExerciseSuggestion[] => v,
  strengthExerciseHistory: (
    v: ResponseData<'/api/v1/me/strength/exercises/{identifier}/history', 'get'>,
  ): { sessions: { workout_id: string; workout_date: string; sets: WorkoutView['exercises'][number]['sets'] }[] } => v,
  strengthTemplates: (
    v: ResponseData<'/api/v1/me/strength/templates', 'get'>,
  ): { items: TemplateView[]; total: number; limit: number; offset: number } => v,
  strengthTemplateCreated: (v: ResponseData<'/api/v1/me/strength/templates', 'post'>): TemplateView => v,
  strengthTemplateDetail: (v: ResponseData<'/api/v1/me/strength/templates/{identifier}', 'get'>): TemplateView => v,
  strengthTemplateReplaced: (v: ResponseData<'/api/v1/me/strength/templates/{identifier}', 'put'>): TemplateView => v,
  strengthTemplateDeleted: (
    v: ResponseData<'/api/v1/me/strength/templates/{identifier}', 'delete'>,
  ): { deleted: true } => v,
  strengthSummary: (v: ResponseData<'/api/v1/me/strength/summary', 'get'>): StrengthSummary => v,
  routeGroups: (v: ResponseData<'/api/v1/routes/groups', 'get'>): RouteGroupList => v,
  routeGroup: (v: ResponseData<'/api/v1/routes/groups/{identifier}', 'get'>): RouteGroupDetail => v,
  showcaseProfile: (v: ResponseData<'/api/v1/showcase/profile', 'get'>): ShowcaseProfile => v,
  togetherFeed: (v: ResponseData<'/api/v1/together/feed', 'get'>): FeedPage => v,
  version: (v: ResponseData<'/api/v1/admin/version', 'get'>): VersionInfo => v,
  clientCapabilities: (v: ResponseData<'/api/v1/client/capabilities', 'get'>): ClientCapabilities => v,
  healthSyncSettings: (v: ResponseData<'/api/v1/me/health-sync/settings', 'get'>): HealthSyncSettings => v,
  healthSyncSettingsUpdated: (v: ResponseData<'/api/v1/me/health-sync/settings', 'patch'>): HealthSyncSettings => v,
  healthSyncDays: (v: ResponseData<'/api/v1/me/health-sync/days', 'get'>): HealthDailySummaryList => v,
  healthSyncUpsert: (v: ResponseData<'/api/v1/me/health-sync/days', 'put'>): HealthDailySyncResult => v,
};

export const requests = {
  aiAssistantConsent: (
    v: NoExtraKeys<ConsentUpdate, RequestBody<'/api/v1/ai-assistant/consent', 'put'>>,
  ): RequestBody<'/api/v1/ai-assistant/consent', 'put'> => v,
  aiAssistantConversationCreate: (
    v: NoExtraKeys<ConversationCreate, RequestBody<'/api/v1/ai-assistant/conversations', 'post'>>,
  ): RequestBody<'/api/v1/ai-assistant/conversations', 'post'> => v,
  aiAssistantConversationUpdate: (
    v: NoExtraKeys<ConversationUpdate, RequestBody<'/api/v1/ai-assistant/conversations/{conversation_id}', 'patch'>>,
  ): RequestBody<'/api/v1/ai-assistant/conversations/{conversation_id}', 'patch'> => v,
  aiAssistantMessageCreate: (
    v: NoExtraKeys<MessageCreate, RequestBody<'/api/v1/ai-assistant/conversations/{conversation_id}/messages', 'post'>>,
  ): RequestBody<'/api/v1/ai-assistant/conversations/{conversation_id}/messages', 'post'> => v,
  strengthWorkoutCreate: (
    v: NoExtraKeys<WorkoutInput, RequestBody<'/api/v1/me/strength/workouts', 'post'>>,
  ): RequestBody<'/api/v1/me/strength/workouts', 'post'> => v,
  strengthWorkoutUpdate: (
    v: NoExtraKeys<WorkoutPatch, RequestBody<'/api/v1/me/strength/workouts/{identifier}', 'patch'>>,
  ): RequestBody<'/api/v1/me/strength/workouts/{identifier}', 'patch'> => v,
  strengthSetsReplace: (
    v: NoExtraKeys<
      { exercises: ExerciseEntryInput[] },
      RequestBody<'/api/v1/me/strength/workouts/{identifier}/sets', 'put'>
    >,
  ): RequestBody<'/api/v1/me/strength/workouts/{identifier}/sets', 'put'> => v,
  strengthTemplateCreate: (
    v: NoExtraKeys<TemplateInput, RequestBody<'/api/v1/me/strength/templates', 'post'>>,
  ): RequestBody<'/api/v1/me/strength/templates', 'post'> => v,
  strengthTemplateReplace: (
    v: NoExtraKeys<TemplateInput, RequestBody<'/api/v1/me/strength/templates/{identifier}', 'put'>>,
  ): RequestBody<'/api/v1/me/strength/templates/{identifier}', 'put'> => v,
};

// Not listed: parsers that reshape the wire format into a different domain type (together.ts turns
// `tracks` into a footprint collection). Binary routes (images, CSV) are `unknown`.
