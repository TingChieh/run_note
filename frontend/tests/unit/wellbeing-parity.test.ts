import { describe, expect, it } from 'vitest';
import type { HealthDailySummaryRow } from '#lib/api/health-sync.ts';
import { sideEffectPlan, stockChangeText, type Medication } from '#lib/api/wellbeing.ts';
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
      ['距离', '5.2 km'],
      ['睡眠时长', '7 小时 25 分'],
      ['体重', '61.5 kg'],
    ]);
    expect(deviceMetrics({ ...empty, distance_m: 5000 }).map((m) => [m.label, m.value])).toEqual([
      ['距离', '5.0 km'],
    ]);
    expect(deviceHeadline(row)).toBe('步数 0 步 · 睡眠时长 7 小时 25 分');
  });

  it('heads a day without steps, sleep or resting heart rate with what it has', () => {
    expect(deviceHeadline({ ...empty, weight_kg: 60, body_fat_pct: 18.2, vo2_max_ml_kg_min: 50 })).toBe(
      '最大摄氧量 50 mL/kg/min · 体重 60 kg',
    );
  });
});

describe('stockChangeText', () => {
  const med: Medication = {
    id: '00000000-0000-4000-8000-000000000001',
    name: '甲药',
    count_unit: '颗',
    pills_per_box: 28,
    strength_amount: null,
    strength_unit: null,
    default_pills: 1,
    regimen: 'scheduled',
    side_effects: [],
    dose_count: 1,
    last_taken_at: null,
    stock: null,
  };

  it("words the server's before and after, not the page's copy of the stock", () => {
    // The page's own copy (stock: null) is ignored: before and after come from the response.
    expect(stockChangeText('restock', { medication: med, before: 27, after: 55 })).toBe(
      '已补货：甲药 原有 0 盒 27 颗（共 27 颗），现有 1 盒 27 颗（共 55 颗）',
    );
    expect(stockChangeText('count', { medication: med, before: null, after: 0 })).toBe(
      '已盘点：甲药 原有 还没有记录库存，现有 已用完（0 颗）',
    );
  });

  it('shows a count below zero as it is, and a medicine without a box size in plain units', () => {
    expect(stockChangeText('count', { medication: med, before: -2, after: 10 })).toBe(
      '已盘点：甲药 原有 -2 颗，现有 0 盒 10 颗（共 10 颗）',
    );
    const loose = { ...med, pills_per_box: null, count_unit: '片' };
    expect(stockChangeText('restock', { medication: loose, before: 3.5, after: 13.5 })).toBe(
      '已补货：甲药 原有 3.5 片，现有 13.5 片',
    );
  });
});
