import { dashboardDistance } from '#lib/api/dashboard-format.ts';
import type { HealthDailySummaryRow } from '#lib/api/health-sync.ts';
import { hoursText } from '#lib/api/wellbeing.ts';

export interface DeviceMetric {
  key: keyof HealthDailySummaryRow;
  label: string;
  value: string;
}

const whole = (value: number) => value.toLocaleString('zh-CN', { maximumFractionDigits: 0 });
const decimal = (value: number) => value.toLocaleString('zh-CN', { maximumFractionDigits: 2 });
const duration = (minutes: number) => hoursText(minutes / 60);
const bpm = (value: number) => `${whole(value)} bpm`;

/** Every metric the opt-in upload can carry, in reading order. */
const METRICS: [keyof HealthDailySummaryRow, string, (value: number) => string][] = [
  ['steps', '步数', (v) => `${whole(v)} 步`],
  ['distance_m', '距离', (v) => dashboardDistance(v)],
  ['active_calories_kcal', '活动热量', (v) => `${whole(v)} kcal`],
  ['avg_heart_rate_bpm', '平均心率', bpm],
  ['min_heart_rate_bpm', '最低心率', bpm],
  ['max_heart_rate_bpm', '最高心率', bpm],
  ['resting_heart_rate_bpm', '静息心率', bpm],
  ['sleep_minutes', '睡眠时长', duration],
  ['sleep_deep_minutes', '深睡', duration],
  ['sleep_light_minutes', '浅睡', duration],
  ['sleep_rem_minutes', '快速眼动（REM）', duration],
  ['sleep_awake_in_bed_minutes', '卧床清醒', duration],
  ['sleep_awake_minutes', '清醒', duration],
  ['hrv_rmssd_ms', '心率变异性（HRV）', (v) => `${decimal(v)} ms`],
  ['oxygen_saturation_pct', '血氧饱和度', (v) => `${decimal(v)} %`],
  ['vo2_max_ml_kg_min', '最大摄氧量', (v) => `${decimal(v)} mL/kg/min`],
  ['weight_kg', '体重', (v) => `${decimal(v)} kg`],
  ['body_fat_pct', '体脂率', (v) => `${decimal(v)} %`],
];

/** Only what was uploaded for the day: a missing metric is left out, while a stored 0 is a real value. */
export function deviceMetrics(row: HealthDailySummaryRow): DeviceMetric[] {
  return METRICS.flatMap(([key, label, format]) => {
    const value = row[key];
    return value === null ? [] : [{ key, label, value: format(Number(value)) }];
  });
}

/** The few figures that identify a collapsed day. */
export function deviceHeadline(row: HealthDailySummaryRow): string {
  const metrics = deviceMetrics(row);
  const lead = metrics.filter(
    (m) => m.key === 'steps' || m.key === 'sleep_minutes' || m.key === 'resting_heart_rate_bpm',
  );
  return (lead.length ? lead : metrics.slice(0, 2)).map((m) => `${m.label} ${m.value}`).join(' · ');
}
