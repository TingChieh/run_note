/**
 * Section ids of the 数据说明 page (/guide): every explanation of how figures are counted, how maps work and who sees
 * what lives there, and pages link to the matching section through GuideLink instead of carrying their own notes.
 */
export const GUIDE_SECTIONS = [
  { id: 'statistics', label: '跑步统计' },
  { id: 'activity', label: '单次跑步' },
  { id: 'map', label: '地图与足迹' },
  { id: 'exploration', label: '城市探索' },
  { id: 'strength', label: '力量训练' },
  { id: 'recording', label: '实时记录' },
  { id: 'visibility', label: '展示与隐私' },
  { id: 'health', label: '设备健康数据' },
  { id: 'wellbeing', label: '身心健康' },
  { id: 'offline', label: '离线缓存' },
  { id: 'accounts', label: '账号管理' },
] as const;

export type GuideSection = (typeof GUIDE_SECTIONS)[number]['id'];
