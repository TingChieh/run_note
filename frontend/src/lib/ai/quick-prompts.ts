export interface QuickPrompt {
  id: string;
  label: string;
  prompt: string;
  tools: readonly string[];
}

/** Curated starter prompts mapped to the server's read-only training, health and wellbeing tools. */
export const QUICK_PROMPTS: readonly QuickPrompt[] = [
  {
    id: 'recent-trend',
    label: '近 4 周趋势与建议',
    prompt: '总结我最近 4 周的跑步趋势，并给下周一点保守建议',
    tools: ['get_running_trends', 'get_running_summary'],
  },
  {
    id: 'yoy-compare',
    label: '今年 vs 去年同期',
    prompt: '今年到目前为止和去年同期比，跑量和配速有什么变化？',
    tools: ['compare_periods'],
  },
  {
    id: 'personal-bests',
    label: '5K / 10K 最佳成绩',
    prompt: '看看我的 5K 和 10K 最佳成绩，以及最近进步情况',
    tools: ['get_personal_records'],
  },
  {
    id: 'strength-balance',
    label: '力量训练复盘',
    prompt: '回顾我最近 4 周的力量训练，各部位的训练量是否均衡？',
    tools: ['get_strength_summary'],
  },
  {
    id: 'week-plan',
    label: '结合恢复排下周',
    prompt: '结合我最近两周的训练、睡眠和身心状态，帮我排一下下周的训练',
    tools: ['get_running_summary', 'get_strength_summary', 'get_daily_health', 'get_wellbeing'],
  },
  {
    id: 'streaks-goals',
    label: '连续记录与目标',
    prompt: '我最近的连续跑步记录和跑量目标完成进度怎么样？',
    tools: ['get_streaks_and_goals'],
  },
];
