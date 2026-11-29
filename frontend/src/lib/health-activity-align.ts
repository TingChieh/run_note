import { formatDistance, number as parseMetric, type Activity, type ActivityMetricFill } from '#lib/api/activities.ts';
import type {
  HealthActivityWindowFallback,
  HealthActivityWindowResult,
  HealthExerciseKind,
  HealthExerciseSession,
} from '#lib/capacitor-health.ts';

/**
 * Local alignment tolerances & disambiguation constants:
 * - Primary match: ExerciseSession start delta <= 30 min, OR interval overlap >= 50% with start delta <= 45 min.
 * - Duration check: when both activity and session have durations, difference must be <= 35% (or <= 10 min).
 * - Disambiguation: running / treadmill sessions get preference over walking / hiking / other; if two candidates
 *   score within AMBIGUITY_SCORE_MARGIN (0.15) or share a local calendar date without exact timestamps,
 *   all qualifying candidates are surfaced for explicit user selection rather than auto-picking silently.
 * - Fallback: overlapping sample aggregation is used ONLY when no exercise session matched and the activity
 *   has explicit start & end timestamps spanning <= 12 hours.
 */
export const START_TIME_TOLERANCE_MS = 30 * 60 * 1000;
export const OVERLAP_START_TOLERANCE_MS = 45 * 60 * 1000;
export const MIN_OVERLAP_RATIO = 0.5;
export const MAX_DURATION_RATIO_DIFF = 0.35;
export const DURATION_GRACE_MS = 10 * 60 * 1000;
export const AMBIGUITY_SCORE_MARGIN = 0.15;
export const MAX_FALLBACK_DURATION_MS = 12 * 60 * 60 * 1000;

export type MatchKind = 'exercise_session' | 'date_session' | 'window_samples';

export interface ActivityMatchCandidate {
  id: string;
  kind: MatchKind;
  confidence: 'high' | 'medium';
  score: number;
  label: string;
  reason: string;
  startTime: string;
  endTime: string;
  startDeltaMinutes: number | null;
  distanceMeters: number | null;
  activeCaloriesKcal: number | null;
  steps: number | null;
  avgHeartRateBpm: number | null;
  maxHeartRateBpm: number | null;
}

export interface ActivityAlignmentResult {
  candidates: ActivityMatchCandidate[];
  selected: ActivityMatchCandidate | null;
  ambiguous: boolean;
}

export interface FillPreviewRow {
  field: keyof ActivityMetricFill;
  label: string;
  previewValue: string;
  rawValue: number;
}

export interface ProtectedFieldRow {
  field: string;
  label: string;
  existingValue: string;
  reason: string;
}

export interface MissingFillPlan {
  fill: ActivityMetricFill;
  previewRows: FillPreviewRow[];
  protectedRows: ProtectedFieldRow[];
  skippedInconsistent: string[];
  hasFillable: boolean;
}

const EXERCISE_KIND_LABELS: Record<HealthExerciseKind, string> = {
  running: '户外跑步',
  running_treadmill: '室内跑',
  walking: '健走',
  hiking: '徒步',
  other: '其他运动',
};

function localCalendarDate(iso: string, timezone: string): string | null {
  const ts = Date.parse(iso);
  if (!Number.isFinite(ts)) return null;
  try {
    return new Intl.DateTimeFormat('sv-SE', {
      timeZone: timezone,
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
    }).format(new Date(ts));
  } catch {
    return new Date(ts).toISOString().slice(0, 10);
  }
}

function formatShortTimeRange(startIso: string, endIso: string, timezone: string): string {
  try {
    const fmt = new Intl.DateTimeFormat('zh-CN', {
      timeZone: timezone,
      hour: '2-digit',
      minute: '2-digit',
      hourCycle: 'h23',
    });
    return `${fmt.format(new Date(startIso))}–${fmt.format(new Date(endIso))}`;
  } catch {
    return `${startIso.slice(11, 16)}–${endIso.slice(11, 16)}`;
  }
}

/**
 * Computes the bounded foreground Health Connect query window around a RunNote activity.
 */
export function buildActivityQueryWindow(
  activity: Pick<
    Activity,
    'activity_date' | 'timezone' | 'started_at' | 'ended_at' | 'elapsed_seconds' | 'timer_seconds'
  >,
): { startDate: string; endDate: string; activityStart?: string; activityEnd?: string } {
  const startMs = activity.started_at ? Date.parse(activity.started_at) : NaN;
  const endMs = activity.ended_at ? Date.parse(activity.ended_at) : NaN;
  const durationSec = parseMetric(activity.timer_seconds ?? activity.elapsed_seconds);

  if (Number.isFinite(startMs)) {
    const effectiveEndMs =
      Number.isFinite(endMs) && endMs > startMs
        ? endMs
        : durationSec && durationSec > 0
          ? startMs + durationSec * 1000
          : startMs + 60 * 60 * 1000;
    const padMs = 2 * 60 * 60 * 1000;
    return {
      startDate: new Date(startMs - padMs).toISOString(),
      endDate: new Date(effectiveEndMs + padMs).toISOString(),
      ...(Number.isFinite(endMs) && endMs > startMs && endMs - startMs <= MAX_FALLBACK_DURATION_MS
        ? { activityStart: new Date(startMs).toISOString(), activityEnd: new Date(endMs).toISOString() }
        : {}),
    };
  }

  // Date-only activity: query +/- 1 UTC day around activity_date to cover every IANA timezone offset.
  const baseMs = Date.parse(`${activity.activity_date}T00:00:00Z`);
  return {
    startDate: new Date(baseMs - 24 * 60 * 60 * 1000).toISOString(),
    endDate: new Date(baseMs + 48 * 60 * 60 * 1000).toISOString(),
  };
}

function isRunningKind(kind: HealthExerciseKind): boolean {
  return kind === 'running' || kind === 'running_treadmill';
}

function scoreSessionAgainstActivity(
  activity: Pick<
    Activity,
    'activity_date' | 'timezone' | 'started_at' | 'ended_at' | 'elapsed_seconds' | 'timer_seconds'
  >,
  session: HealthExerciseSession,
  index: number,
): ActivityMatchCandidate | null {
  const sStart = Date.parse(session.startTime);
  const sEnd = Date.parse(session.endTime);
  if (!Number.isFinite(sStart) || !Number.isFinite(sEnd) || sEnd <= sStart) return null;
  const sDur = sEnd - sStart;
  const timeRangeLabel = formatShortTimeRange(session.startTime, session.endTime, activity.timezone);
  const kindLabel = EXERCISE_KIND_LABELS[session.exerciseType];
  const baseLabel = session.title ? `${session.title}（${timeRangeLabel}）` : `${kindLabel}（${timeRangeLabel}）`;

  const aStart = activity.started_at ? Date.parse(activity.started_at) : NaN;
  const aEndRaw = activity.ended_at ? Date.parse(activity.ended_at) : NaN;
  const durationSec = parseMetric(activity.timer_seconds ?? activity.elapsed_seconds);

  if (Number.isFinite(aStart)) {
    const aDur =
      Number.isFinite(aEndRaw) && aEndRaw > aStart
        ? aEndRaw - aStart
        : durationSec && durationSec > 0
          ? durationSec * 1000
          : null;
    const aEnd = aDur !== null ? aStart + aDur : aStart + sDur;
    const startDeltaMs = Math.abs(sStart - aStart);
    const overlapMs = Math.max(0, Math.min(aEnd, sEnd) - Math.max(aStart, sStart));
    const overlapRatio = aDur !== null ? overlapMs / Math.max(1, Math.min(aDur, sDur)) : 0;

    const withinStart = startDeltaMs <= START_TIME_TOLERANCE_MS;
    const withinOverlap = overlapRatio >= MIN_OVERLAP_RATIO && startDeltaMs <= OVERLAP_START_TOLERANCE_MS;
    if (!withinStart && !withinOverlap) return null;

    if (aDur !== null) {
      const durDiff = Math.abs(sDur - aDur);
      const durRatio = durDiff / Math.max(aDur, sDur);
      if (durDiff > DURATION_GRACE_MS && durRatio > MAX_DURATION_RATIO_DIFF) {
        return null;
      }
    }

    const startScore = Math.max(0, 1 - startDeltaMs / OVERLAP_START_TOLERANCE_MS);
    const typeBonus = isRunningKind(session.exerciseType) ? 0.2 : 0;
    const score = overlapRatio * 0.55 + startScore * 0.25 + typeBonus;
    const deltaMin = Math.round(startDeltaMs / 60000);
    const confidence: 'high' | 'medium' = isRunningKind(session.exerciseType) && deltaMin <= 10 ? 'high' : 'medium';

    return {
      id: `session-${index}-${session.startTime}`,
      kind: 'exercise_session',
      confidence,
      score,
      label: baseLabel,
      reason:
        deltaMin === 0
          ? `匹配运动记录（${kindLabel}，开始时间一致）`
          : `匹配运动记录（${kindLabel}，开始时间相差 ${deltaMin} 分钟）`,
      startTime: session.startTime,
      endTime: session.endTime,
      startDeltaMinutes: deltaMin,
      distanceMeters: session.distanceMeters,
      activeCaloriesKcal: session.activeCaloriesKcal,
      steps: session.steps,
      avgHeartRateBpm: session.avgHeartRateBpm,
      maxHeartRateBpm: session.maxHeartRateBpm,
    };
  }

  // Date-only activity: match by local calendar date in activity.timezone.
  const sessionDate = localCalendarDate(session.startTime, activity.timezone);
  if (sessionDate !== activity.activity_date) return null;
  return {
    id: `date-session-${index}-${session.startTime}`,
    kind: 'date_session',
    confidence: 'medium',
    score: isRunningKind(session.exerciseType) ? 0.65 : 0.45,
    label: baseLabel,
    reason: `同日运动记录匹配（${activity.activity_date}，请核对时间）`,
    startTime: session.startTime,
    endTime: session.endTime,
    startDeltaMinutes: null,
    distanceMeters: session.distanceMeters,
    activeCaloriesKcal: session.activeCaloriesKcal,
    steps: session.steps,
    avgHeartRateBpm: session.avgHeartRateBpm,
    maxHeartRateBpm: session.maxHeartRateBpm,
  };
}

function buildFallbackCandidate(
  activity: Pick<Activity, 'timezone' | 'started_at' | 'ended_at'>,
  fallback: HealthActivityWindowFallback | null,
): ActivityMatchCandidate | null {
  if (!fallback || !activity.started_at || !activity.ended_at) return null;
  const aStart = Date.parse(activity.started_at);
  const aEnd = Date.parse(activity.ended_at);
  if (
    !Number.isFinite(aStart) ||
    !Number.isFinite(aEnd) ||
    aEnd <= aStart ||
    aEnd - aStart > MAX_FALLBACK_DURATION_MS
  ) {
    return null;
  }
  const hasAny =
    fallback.distanceMeters !== null ||
    fallback.activeCaloriesKcal !== null ||
    fallback.steps !== null ||
    fallback.avgHeartRateBpm !== null ||
    fallback.maxHeartRateBpm !== null;
  if (!hasAny) return null;
  const range = formatShortTimeRange(fallback.startTime, fallback.endTime, activity.timezone);
  return {
    id: `window-${fallback.startTime}`,
    kind: 'window_samples',
    confidence: 'medium',
    score: 0.5,
    label: `活动时段跨来源汇总（${range}）`,
    reason: '按活动时段聚合全部已授权来源样本（独立跨来源时段候选，非单一运动会话）',
    startTime: fallback.startTime,
    endTime: fallback.endTime,
    startDeltaMinutes: 0,
    distanceMeters: fallback.distanceMeters,
    activeCaloriesKcal: fallback.activeCaloriesKcal,
    steps: fallback.steps,
    avgHeartRateBpm: fallback.avgHeartRateBpm,
    maxHeartRateBpm: fallback.maxHeartRateBpm,
  };
}

/**
 * Aligns Health Connect exercise sessions / overlapping samples with a single RunNote activity.
 * Never creates a duplicate activity; returns ranked candidates and flags ambiguity explicitly.
 */
export function matchHealthCandidates(
  activity: Pick<
    Activity,
    'activity_date' | 'timezone' | 'started_at' | 'ended_at' | 'elapsed_seconds' | 'timer_seconds'
  >,
  windowResult: HealthActivityWindowResult,
): ActivityAlignmentResult {
  if (windowResult.status !== 'ok') {
    return { candidates: [], selected: null, ambiguous: false };
  }

  const scored = windowResult.exerciseSessions
    .map((session, idx) => scoreSessionAgainstActivity(activity, session, idx))
    .filter((item): item is ActivityMatchCandidate => item !== null)
    .sort((a, b) => {
      if (b.score !== a.score) return b.score - a.score;
      return (a.startDeltaMinutes ?? 9999) - (b.startDeltaMinutes ?? 9999);
    });

  if (scored.length > 0) {
    const ambiguous =
      scored.length > 1 &&
      (scored[0].kind === 'date_session' || scored[0].score - scored[1].score < AMBIGUITY_SCORE_MARGIN);
    return {
      candidates: scored,
      selected: ambiguous ? null : scored[0],
      ambiguous,
    };
  }

  const fallback = buildFallbackCandidate(activity, windowResult.windowFallback);
  if (fallback) {
    return { candidates: [fallback], selected: fallback, ambiguous: false };
  }

  return { candidates: [], selected: null, ambiguous: false };
}

/**
 * Computes strictly missing-only activity fields to preview before user confirmation.
 * Existing values (especially RunNote GPS distance) are NEVER overwritten.
 * Recovery/context metrics (sleep, resting HR, HRV, SpO2, VO2max, weight, body fat) are excluded.
 */
export function computeMissingActivityFill(
  activity: Pick<
    Activity,
    | 'distance_m'
    | 'has_route'
    | 'calories_kcal'
    | 'steps'
    | 'avg_heart_rate_bpm'
    | 'max_heart_rate_bpm'
    | 'min_heart_rate_bpm'
  >,
  candidate: ActivityMatchCandidate | null,
): MissingFillPlan {
  const fill: ActivityMetricFill = {};
  const previewRows: FillPreviewRow[] = [];
  const protectedRows: ProtectedFieldRow[] = [];
  const skippedInconsistent: string[] = [];

  if (!candidate) {
    return { fill, previewRows, protectedRows, skippedInconsistent, hasFillable: false };
  }

  const existingDist = parseMetric(activity.distance_m) ?? 0;
  if (activity.has_route || existingDist > 0) {
    protectedRows.push({
      field: 'distance_m',
      label: '距离',
      existingValue: formatDistance(activity.distance_m),
      reason: activity.has_route ? '已有 GPS 轨迹距离，不会覆盖' : '已有距离记录，不会覆盖',
    });
  } else if (candidate.distanceMeters !== null && candidate.distanceMeters > 0) {
    const rounded = Math.round(candidate.distanceMeters * 10) / 10;
    fill.distance_m = rounded;
    previewRows.push({
      field: 'distance_m',
      label: '距离',
      previewValue: formatDistance(rounded),
      rawValue: rounded,
    });
  }

  if (activity.calories_kcal != null) {
    protectedRows.push({
      field: 'calories_kcal',
      label: '活动热量',
      existingValue: `${activity.calories_kcal} kcal`,
      reason: '已有热量数据，不会覆盖',
    });
  } else if (candidate.activeCaloriesKcal !== null && candidate.activeCaloriesKcal > 0) {
    fill.calories_kcal = candidate.activeCaloriesKcal;
    previewRows.push({
      field: 'calories_kcal',
      label: '活动热量',
      previewValue: `${candidate.activeCaloriesKcal} kcal`,
      rawValue: candidate.activeCaloriesKcal,
    });
  }

  if (activity.steps != null) {
    protectedRows.push({
      field: 'steps',
      label: '步数',
      existingValue: `${activity.steps.toLocaleString('zh-CN')} 步`,
      reason: '已有步数数据，不会覆盖',
    });
  } else if (candidate.steps !== null && candidate.steps > 0) {
    fill.steps = candidate.steps;
    previewRows.push({
      field: 'steps',
      label: '步数',
      previewValue: `${candidate.steps.toLocaleString('zh-CN')} 步`,
      rawValue: candidate.steps,
    });
  }

  const existingMinHr = activity.min_heart_rate_bpm ?? null;
  const existingAvgHr = activity.avg_heart_rate_bpm ?? null;
  const existingMaxHr = activity.max_heart_rate_bpm ?? null;

  let proposedAvg: number | null = null;
  let proposedMax: number | null = null;

  if (existingAvgHr != null) {
    protectedRows.push({
      field: 'avg_heart_rate_bpm',
      label: '平均心率',
      existingValue: `${existingAvgHr} bpm`,
      reason: '已有平均心率，不会覆盖',
    });
  } else if (candidate.avgHeartRateBpm !== null) {
    proposedAvg = candidate.avgHeartRateBpm;
  }

  if (existingMaxHr != null) {
    protectedRows.push({
      field: 'max_heart_rate_bpm',
      label: '最高心率',
      existingValue: `${existingMaxHr} bpm`,
      reason: '已有最高心率，不会覆盖',
    });
  } else if (candidate.maxHeartRateBpm !== null) {
    proposedMax = candidate.maxHeartRateBpm;
  }

  // Validate HR order against both existing and proposed values so PATCH never fails check constraints.
  if (proposedAvg !== null) {
    const upperBound = existingMaxHr ?? proposedMax;
    if ((existingMinHr !== null && proposedAvg < existingMinHr) || (upperBound !== null && proposedAvg > upperBound)) {
      skippedInconsistent.push('平均心率与已有心率区间冲突，已跳过');
      proposedAvg = null;
    }
  }
  if (proposedMax !== null) {
    const lowerBound = existingAvgHr ?? proposedAvg ?? existingMinHr;
    if (lowerBound !== null && proposedMax < lowerBound) {
      skippedInconsistent.push('最高心率低于已有最低/平均心率，已跳过');
      proposedMax = null;
    }
  }

  if (proposedAvg !== null) {
    fill.avg_heart_rate_bpm = proposedAvg;
    previewRows.push({
      field: 'avg_heart_rate_bpm',
      label: '平均心率',
      previewValue: `${proposedAvg} bpm`,
      rawValue: proposedAvg,
    });
  }
  if (proposedMax !== null) {
    fill.max_heart_rate_bpm = proposedMax;
    previewRows.push({
      field: 'max_heart_rate_bpm',
      label: '最高心率',
      previewValue: `${proposedMax} bpm`,
      rawValue: proposedMax,
    });
  }

  return {
    fill,
    previewRows,
    protectedRows,
    skippedInconsistent,
    hasFillable: previewRows.length > 0,
  };
}

export function activityHasMissingHealthFields(
  activity: Pick<
    Activity,
    'distance_m' | 'has_route' | 'calories_kcal' | 'steps' | 'avg_heart_rate_bpm' | 'max_heart_rate_bpm'
  >,
): boolean {
  const existingDist = parseMetric(activity.distance_m) ?? 0;
  return (
    (!activity.has_route && existingDist <= 0) ||
    activity.calories_kcal == null ||
    activity.steps == null ||
    activity.avg_heart_rate_bpm == null ||
    activity.max_heart_rate_bpm == null
  );
}
