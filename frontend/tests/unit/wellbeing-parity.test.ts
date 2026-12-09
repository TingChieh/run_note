import { describe, expect, it } from 'vitest';
import type { HealthDailySummaryRow } from '#lib/api/health-sync.ts';
import { sideEffectPlan } from '#lib/api/wellbeing.ts';
import { deviceHeadline, deviceMetrics } from '#lib/components/wellbeing-device-metrics.ts';

describe('sideEffectPlan', () => {
  const rows = (...names: string[]) => names.map((symptom, index) => ({ id: String(index), symptom }));

  it('removes what is no longer ticked and adds only the new names', () => {
    expect(sideEffectPlan(rows('头晕', '恶心'), ['恶心', '头痛'])).toEqual({
      remove: [{ id: '0', symptom: '头晕' }],
      add: ['头痛'],
    });
  });

  it('writes nothing for names the server already has, in any case', () => {
    expect(sideEffectPlan(rows('Tinnitus'), ['tinnitus'])).toEqual({ remove: [], add: [] });
  });

  it('never adds the same name twice', () => {
    expect(sideEffectPlan([], ['Nausea', 'nausea', 'Nausea']).add).toEqual(['Nausea']);
  });
});

const empty: HealthDailySummaryRow = {
  id: '00000000-0000-4000-8000-000000000001',
  summary_date: '2026-11-28',
  timezone: 'Asia/Shanghai',
  steps: null,
  distance_m: null,
  active_calories_kcal: null,
  avg_heart_rate_bpm: null,
  min_heart_rate_bpm: null,
  max_heart_rate_bpm: null,
  resting_heart_rate_bpm: null,
  sleep_minutes: null,
  sleep_awake_minutes: null,
  sleep_awake_in_bed_minutes: null,
  sleep_light_minutes: null,
  sleep_deep_minutes: null,
  sleep_rem_minutes: null,
  hrv_rmssd_ms: null,
  oxygen_saturation_pct: null,
  vo2_max_ml_kg_min: null,
  weight_kg: null,
  body_fat_pct: null,
  updated_at: '2026-11-28T09:00:00+08:00',
};

describe('uploaded daily health summaries', () => {
  it('lists nothing for metrics that were not uploaded', () => {
    expect(deviceMetrics(empty)).toEqual([]);
    expect(deviceHeadline(empty)).toBe('');
  });

  it('keeps a stored zero and formats decimals sent as strings', () => {
    const row = { ...empty, steps: 0, distance_m: '5230.00', sleep_minutes: 445, weight_kg: '61.50' };
    expect(deviceMetrics(row).map((m) => [m.label, m.value])).toEqual([
      ['步数', '0 步'],
      ['距离', '5.23 km'],
      ['睡眠时长', '7 小时 25 分'],
      ['体重', '61.5 kg'],
    ]);
    expect(deviceHeadline(row)).toBe('步数 0 步 · 睡眠时长 7 小时 25 分');
  });

  it('heads a day without steps, sleep or resting heart rate with what it has', () => {
    expect(deviceHeadline({ ...empty, weight_kg: 60, body_fat_pct: 18.2, vo2_max_ml_kg_min: 50 })).toBe(
      '最大摄氧量 50 mL/kg/min · 体重 60 kg',
    );
  });
});
