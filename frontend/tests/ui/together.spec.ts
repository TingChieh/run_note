import { expect, test, type Page } from '@playwright/test';
import { mkdirSync } from 'node:fs';
import { join } from 'node:path';
import { loginRunner } from '../fixtures/activities.ts';
import { installBasemaps } from '../fixtures/basemaps.ts';

test.beforeEach(async ({ page }) => {
  await installBasemaps(page);
});

const runners = [
  { user_id:'00000000-0000-4000-8000-000000000001',avatar_version:null,username:'runner_one',display_name:'合成甲',distance_m:3000,count:1,week_m:3000,month_m:3000,year_m:5000 },
  { user_id:'00000000-0000-4000-8000-000000000002',avatar_version:null,username:'runner_two',display_name:'合成乙',distance_m:4000,count:1,week_m:1000,month_m:4000,year_m:8000 },
];
test('手机地图筛选紧凑且桌面布局保持原样', async ({page}) => {
  const participants = ['小林','阿杰','美玲','志明'].map((display_name, i) => ({...runners[i % 2], user_id:`00000000-0000-4000-8000-00000000000${i+1}`, username:`runner_${i}`, display_name}));
  const tracks = [{username:participants[0].username,activity_id:participants[0].user_id,title:'合成路线',activity_date:'2026-10-01',segment_index:0,geometry:{type:'LineString',coordinates:[[10,10],[10.01,10.01]]}}];
  await page.route('**/api/v1/together?*', route=>route.fulfill({json:{data:{next_cursor:null,tracks_truncated:false,distance_m:7000,count:1,participants,recent:[],tracks},error:null,meta:{request_id:'test'}}}));
  await page.setViewportSize({width:390,height:844});
  await page.goto('/together');
  await expect(page.getByTestId('footprint-map-ready')).toBeVisible({timeout:15000});
  const legend=page.getByRole('region',{name:'选择参与者'});
  const height=async()=> (await legend.boundingBox())!.height;
  console.log(`390px filter height: ${await height()}px; controls height: ${(await page.locator('.map-toolbar').boundingBox())!.height}px`);
  expect(await height()).toBeLessThanOrEqual(60);
  for (const button of await legend.getByRole('button').all()) expect((await button.boundingBox())!.height).toBeGreaterThanOrEqual(40);
  await legend.getByRole('button',{name:'小林'}).click();
  await expect(legend.getByRole('button',{name:'小林'})).toHaveAttribute('aria-pressed','true');
  await page.setViewportSize({width:320,height:844});
  expect(await page.evaluate(()=>document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await page.setViewportSize({width:1280,height:844});
  await expect(legend.locator('.runner-avatar').first()).toBeVisible();
  await expect(legend).toHaveCSS('flex-wrap','wrap');
});

test('访客可切换排行和地图参与者', async ({page}) => {
  await page.route('**/api/v1/together?*', route=>route.fulfill({json:{data:{next_cursor:null,tracks_truncated:false,distance_m:7000,count:2,participants:runners,recent:[],tracks:[{username:'runner_one',activity_id:'00000000-0000-4000-8000-000000000001',title:'合成路线',activity_date:'2026-10-01',segment_index:0,geometry:{type:'LineString',coordinates:[[10,10],[10.01,10.01]]}}]},error:null,meta:{request_id:'test'}}}));
  await page.goto('/together');
  await expect(page.getByRole('heading',{name:'一起跑步'})).toBeVisible();
  await expect(page.getByText('本周我们一起跑了 7.00 公里')).toBeVisible();
  const ranking=page.locator('section').filter({has:page.getByRole('heading',{name:'里程排行榜'})});
  await expect(ranking.locator('li').first()).toContainText('合成甲');
  await expect(ranking.getByRole('link',{name:'合成甲'})).toHaveAttribute('href','/p/runner_one/dashboard');
  await page.getByRole('button',{name:'本月'}).click();
  await expect(ranking.locator('li').first()).toContainText('合成乙');
  await expect(page.getByTestId('footprint-map-ready')).toBeVisible({timeout:15000});
  const legend=page.getByRole('region',{name:'选择参与者'});
  const map=page.getByTestId('footprint-map-ready');
  expect((await legend.boundingBox())!.y).toBeGreaterThan((await map.boundingBox())!.y);
  await page.getByRole('button',{name:'合成乙'}).click();
  await expect(page.getByText('全部可显示记录（1）', {exact:false})).toBeVisible();
  await expect(page.getByText('该跑者在此时段暂无路线，地图仍显示全部足迹。')).toBeVisible();
  await expect(page.getByRole('button',{name:'合成乙'})).toHaveAttribute('aria-pressed','true');
  await expect(ranking.locator('progress').first()).toHaveAttribute('value','100');
  await page.setViewportSize({width:320,height:700});
  await expect(legend).toHaveCSS('flex-wrap','nowrap');
  await expect(ranking.locator('progress').first()).toHaveCSS('appearance','none');
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBeTruthy();
  const mapBox=await page.getByTestId('footprint-map-ready').boundingBox();
  expect(mapBox && mapBox.height).toBeGreaterThan(200);
});


test('重叠轨迹选择跑者时突出其颜色并保留其他记录', async ({page}) => {
  await page.emulateMedia({reducedMotion:'reduce'});
  const tracks=runners.map(runner=>({username:runner.username,activity_id:runner.user_id,title:runner.display_name,activity_date:'2026-10-01',segment_index:0,geometry:{type:'LineString',coordinates:[[10,10],[10.02,10.02]]}}));
  const recent=runners.map(runner=>({id:runner.user_id,username:runner.username,display_name:runner.display_name,title:runner.display_name,activity_date:'2026-10-01',distance_m:3000,category:'',tags:[],temporal_quality:'complete',avg_pace_seconds_per_km:330,elapsed_seconds:1800,timer_seconds:null,avg_heart_rate_bpm:null,geometry:[]}));
  await page.route('**/api/v1/together?*', route=>route.fulfill({json:{data:{next_cursor:null,tracks_truncated:false,distance_m:7000,count:2,participants:runners,recent,tracks},error:null,meta:{request_id:'test'}}}));
  await page.goto('/together');
  const map=page.getByTestId('footprint-map-ready');
  await expect(map).toBeVisible({timeout:15000});
  const color=await page.getByLabel('合成甲排行进度').evaluate(el=>(el as HTMLElement).style.getPropertyValue('--runner-color'));
  const countColor=async()=>{
    const png=await map.locator('canvas').screenshot();
    return page.evaluate(async ({imageData,color})=>{
      const image=new Image(); image.src=`data:image/png;base64,${imageData}`; await image.decode();
      const canvas=document.createElement('canvas'); canvas.width=image.width; canvas.height=image.height;
      const context=canvas.getContext('2d')!; context.drawImage(image,0,0);
      const pixels=context.getImageData(0,0,canvas.width,canvas.height).data;
      const rgb=[1,3,5].map(i=>parseInt(color.slice(i,i+2),16)); let count=0;
      for(let i=0;i<pixels.length;i+=4) if(rgb.every((value,j)=>Math.abs(pixels[i+j]-value)<12)) count++;
      return count;
    },{imageData:png.toString('base64'),color});
  };
  const before=await countColor();
  await page.getByRole('button',{name:'合成甲'}).click();
  await expect(page.getByText('全部可显示记录（2）', {exact:false})).toBeVisible();
  await expect.poll(countColor).toBeGreaterThan(before+50);
  await page.getByRole('button',{name:'全部',exact:true}).click();
  await expect.poll(countColor).toBeLessThan(before+50);
  await page.locator('#together-feed .card-link').first().click();
  await expect.poll(countColor).toBeGreaterThan(before+50);
  await expect(page.locator('#together-feed .card-link').first()).toHaveAttribute('aria-current','true');
  await page.locator('#together-feed .card-link').first().click();
  await expect.poll(countColor).toBeLessThan(before+50);
});


test('设置只保存改动的开关', async ({page}) => {
  await loginRunner(page);
  await page.goto('/settings/preferences');
  const toggle = page.getByRole('switch',{name:'加入一起跑步'});
  await expect(toggle).toBeEnabled();
  await expect(toggle).toHaveAttribute('aria-checked','false');
  await expect(page.getByText('需管理员开启')).toHaveCount(0);
  await page.goto('/admin/users');
  const permission = page.getByRole('switch',{name:'一起跑步 晨跑者'});
  await permission.click();
  await expect(permission).toHaveAttribute('aria-checked','true');
  await page.goto('/settings/preferences');
  // The administrator's switch and this one are the same switch.
  await expect(toggle).toHaveAttribute('aria-checked','true');
  let patch: unknown;
  page.on('request', request => { if(request.method()==='PATCH' && request.url().endsWith('/api/v1/me')) patch=request.postDataJSON(); });
  await toggle.click();
  await page.getByRole('button',{name:'保存隐私与功能设置'}).click();
  await expect.poll(()=>patch).toEqual({together_enabled:false});
  await page.goto('/admin/users');
  await expect(page.getByRole('switch',{name:'一起跑步 晨跑者'})).toHaveAttribute('aria-checked','false');
});


test('手机深色模式可从导航进入', async ({page}) => {
  await page.setViewportSize({width:390,height:844});
  await page.addInitScript(() => localStorage.setItem('runnote-theme','dark'));
  await page.goto('/dashboard');
  await expect(page.locator('header')).toHaveAttribute('data-auth-ready','true');
  await page.getByRole('navigation',{name:'底部导航'}).getByRole('link',{name:'探索',exact:true}).click();
  await page.getByRole('navigation',{name:'探索分区'}).getByRole('link',{name:'一起跑步'}).click();
  await expect(page).toHaveURL(/\/together$/);
  await expect(page.getByRole('navigation',{name:'底部导航'}).getByRole('link',{name:'探索',exact:true})).toHaveAttribute('aria-current','true');
  await expect(page.getByRole('heading',{name:'一起跑步'})).toBeVisible();
});


test('分段控件和跳转链接保持正确焦点，目标面板默认收起', async ({page}) => {
  await page.route('**/api/v1/together?*', route=>route.fulfill({json:{data:{next_cursor:null,tracks_truncated:false,distance_m:3000,count:1,participants:runners,recent:[],tracks:[]},error:null,meta:{request_id:'test'}}}));
  await page.goto('/together');
  await expect(page.getByRole('heading',{name:'一起跑步'})).toBeVisible();
  const skip=page.getByRole('link',{name:'跳转到主要内容'});
  await page.getByRole('button',{name:'本月'}).click();
  await expect(skip).not.toBeInViewport();
  await expect(page.locator('.goal-container .anchored-panel')).toBeHidden();
  await page.setViewportSize({width:390,height:844});
  await page.setViewportSize({width:1280,height:800});
  await expect(page.locator('.goal-container .anchored-panel')).toBeHidden();
  await page.keyboard.press('Tab');
  await page.goto('/settings');
  await expect(skip).not.toBeInViewport();
});

test('手机动态使用时间线且点击后跳转链接保持隐藏', async ({page}) => {
  await page.setViewportSize({width:390,height:844});
  await page.route('**/api/v1/together?*', route=>route.fulfill({json:{data:{next_cursor:null,tracks_truncated:false,distance_m:3000,count:1,participants:runners,recent:[{id:'00000000-0000-4000-8000-000000000001',username:'runner_one',display_name:'合成甲',title:'跑步',activity_date:'2026-10-01',distance_m:3000,category:'',tags:[],temporal_quality:'complete',avg_pace_seconds_per_km:330,elapsed_seconds:1800,timer_seconds:null,avg_heart_rate_bpm:null,geometry:[]}],tracks:[]},error:null,meta:{request_id:'test'}}}));
  await page.goto('/together');
  const recent=page.locator('#together-feed');
  await expect(recent.locator('.activity-card')).toContainText('合成甲');
  await expect(recent.locator('.activity-card')).not.toContainText('未识别城市');
  await expect(recent.locator('.card-link')).toHaveAttribute('href','/p/runner_one/activities/00000000-0000-4000-8000-000000000001');
  await page.getByRole('button',{name:'本月'}).click();
  await expect(page.locator('.skip-link')).toHaveCSS('opacity','0');
  await page.goto('/together');
  await page.keyboard.press('Tab');
  await expect(page.locator('.skip-link')).toBeFocused();
  await expect(page.locator('.skip-link')).toHaveCSS('opacity','1');
});


test('访客在无人加入时看到简短空状态', async ({page}) => {
  await page.goto('/together');
  await expect(page.getByText('还没有人加入', {exact:true})).toBeVisible();
  await expect(page.getByText('在设置里打开『一起跑步』就能加入')).toHaveCount(0);
  await expect(page.locator('.together-stack').getByRole('link',{name:'去设置里加入'})).toHaveCount(0);
  await expect(page.getByRole('heading',{name:'里程排行榜'})).toHaveCount(0);
  await expect(page.getByRole('heading',{name:'一起跑过的地方'})).toHaveCount(0);
  await expect(page.getByRole('heading',{name:'最近动态'})).toHaveCount(0);
  await expect(page.getByRole('button',{name:'全部',exact:true})).toHaveCount(0);
});

test('已登录用户在无人加入时看到设置指引', async ({page}) => {
  await loginRunner(page);
  await page.goto('/together');
  await expect(page.getByText('还没有人加入一起跑步', {exact:true})).toBeVisible();
  await expect(page.getByText('在设置里打开『一起跑步』就能加入', {exact:true})).toBeVisible();
  await expect(page.locator('.together-stack').getByRole('link',{name:'去设置里加入'})).toHaveAttribute('href','/settings/preferences');
});

test('从桌面切到手机时设置页改用底部导航', async ({page}) => {
  await loginRunner(page);
  await page.setViewportSize({width:1280,height:800});
  await page.goto('/settings');
  await page.setViewportSize({width:390,height:844});
  await expect(page.locator('#app-navigation')).toBeHidden();
  await expect(page.getByRole('button',{name:'打开导航'})).toHaveCount(0);
  await expect(page.getByRole('navigation',{name:'底部导航'}).getByRole('link',{name:'我的',exact:true})).toHaveAttribute('aria-current','page');
});


test('已登录但未加入时空状态提供设置入口', async ({page}) => {
  await loginRunner(page);
  await page.goto('/together');
  await expect(page.getByRole('link',{name:'去设置里加入'})).toHaveAttribute('href','/settings/preferences');
  await expect(page.getByRole('heading',{name:'里程排行榜'})).toHaveCount(0);
});


test('单人单条记录的摘要、排行、地图和动态完整显示', async ({page}) => {
  await page.emulateMedia({ reducedMotion:'reduce' });
  const coordinates = Array.from({length:49}, (_, i) => [10 + Math.sin(i * Math.PI / 24) * .001, 10 + Math.cos(i * Math.PI / 24) * .001]);
  await page.route('**/api/v1/together?*', route=>route.fulfill({json:{data:{next_cursor:null,tracks_truncated:false,distance_m:3000,count:1,participants:[runners[0]],recent:[{id:runners[0].user_id,username:'runner_one',display_name:'合成甲',title:'合成路线',activity_date:'2026-10-01',distance_m:3000,category:'',tags:[],temporal_quality:'complete',avg_pace_seconds_per_km:330,elapsed_seconds:1800,timer_seconds:null,avg_heart_rate_bpm:null,geometry:[]}],tracks:[{username:'runner_one',activity_id:runners[0].user_id,title:'合成路线',activity_date:'2026-10-01',segment_index:0,geometry:{type:'LineString',coordinates}}]},error:null,meta:{request_id:'test'}}}));
  await page.goto('/together');
  await expect(page.getByText('本周我们一起跑了 3.00 公里')).toBeVisible();
  await expect(page.getByText('1 人 · 1 次')).toBeVisible();
  const ranking=page.locator('section').filter({has:page.getByRole('heading',{name:'里程排行榜'})});
  await expect(ranking.locator('li')).toHaveCount(1);
  await expect(ranking.locator('li')).toContainText('3.00 km');
  await expect(ranking.locator('.runner-avatar')).toHaveText('合');
  await expect(ranking.locator('progress')).toHaveAttribute('value','100');
  const legend=page.getByRole('region',{name:'选择参与者'});
  await expect(legend.getByRole('button',{name:'合成甲'}).locator('.runner-avatar')).toHaveText('合');
  await expect(page.getByTestId('footprint-map-ready')).toBeVisible({timeout:15000});
  await expect(page.locator('#together-feed .activity-card').getByText('合成甲', {exact:false})).toBeVisible();
  await expect(page.getByText('全部可显示记录（1）', {exact:false})).toBeVisible();
  for (const width of [1440,390]) {
    await page.setViewportSize({width,height:900});
    await expect.poll(() => page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await expect(page.getByTestId('footprint-map-ready')).toBeVisible();
    await expect.poll(async () => {
      const color=await ranking.locator('progress').evaluate(el=>el.style.getPropertyValue('--runner-color'));
      const png=await page.locator('.maplibregl-canvas').screenshot();
      return page.evaluate(async ({imageData, color}) => {
        const image=new Image(); image.src=`data:image/png;base64,${imageData}`; await image.decode();
        const canvas=document.createElement('canvas'); canvas.width=image.width; canvas.height=image.height;
        const context=canvas.getContext('2d')!; context.drawImage(image,0,0);
        const pixels=context.getImageData(0,0,canvas.width,canvas.height).data;
        const rgb=[1,3,5].map(i=>parseInt(color.slice(i,i+2),16));
        const background=[pixels[0],pixels[1],pixels[2]];
        const expected=rgb.map((value,i)=>value*.8+background[i]*.2);
        let left=canvas.width,right=-1,top=canvas.height,bottom=-1;
        for(let y=0;y<canvas.height;y++) for(let x=0;x<canvas.width;x++) {
          const offset=(y*canvas.width+x)*4;
          if(expected.every((value,i)=>Math.abs(pixels[offset+i]-value)<12)) { left=Math.min(left,x); right=Math.max(right,x); top=Math.min(top,y); bottom=Math.max(bottom,y); }
        }
        return Math.max((right-left)/canvas.width,(bottom-top)/canvas.height);
      }, {imageData:png.toString('base64'),color});
    }).toBeGreaterThan(.4);
  }
});

test('周期更新摘要且地址栏保持干净，动态不变', async ({page}) => {
  await page.route('**/api/v1/together?*', route => {
    const period = new URL(route.request().url()).searchParams.get('period');
    const distance = period === 'year' ? 13000 : period === 'month' ? 7000 : 4000;
    return route.fulfill({json:{data:{next_cursor:null,tracks_truncated:false,distance_m:distance,count:2,participants:runners,recent:[{id:runners[0].user_id,username:'runner_one',display_name:'合成甲',title:'跑步',activity_date:'2026-10-01',distance_m:3000,category:'',tags:[],temporal_quality:'complete',avg_pace_seconds_per_km:330,elapsed_seconds:1800,timer_seconds:null,avg_heart_rate_bpm:null,geometry:[]}],tracks:[]},error:null,meta:{request_id:'test'}}});
  });
  await page.goto('/together');
  const recent = page.locator('#together-feed');
  await expect(page.getByText('本周我们一起跑了 4.00 公里')).toBeVisible();
  await page.getByRole('button',{name:'本月'}).click();
  await expect(page).toHaveURL(/\/together$/);
  await expect(page.getByText('本月我们一起跑了 7.00 公里')).toBeVisible();
  await page.getByRole('button',{name:'今年'}).click();
  await expect(page).toHaveURL(/\/together$/);
  await expect(page.getByText('今年我们一起跑了 13.00 公里')).toBeVisible();
  await expect(recent.locator('.activity-card')).toContainText('合成甲');
});

test('动态分页失败可重试，追加去重并在末页隐藏按钮', async ({page}) => {
  await page.emulateMedia({reducedMotion:'reduce'});
  await page.setViewportSize({width:320,height:800});
  const record = {id:runners[0].user_id,username:'runner_one',display_name:'合成甲',title:'跑步',activity_date:'2026-10-01',distance_m:3000,category:'',tags:[],temporal_quality:'complete',avg_pace_seconds_per_km:null,elapsed_seconds:null,timer_seconds:null,avg_heart_rate_bpm:null,geometry:[]};
  await page.route('**/api/v1/together?*', route=>route.fulfill({json:{data:{distance_m:3000,count:1,participants:[runners[0]],recent:[record],tracks:[],next_cursor:'cursor',tracks_truncated:true},error:null,meta:{request_id:'test'}}}));
  let attempts=0;
  await page.route('**/api/v1/together/feed?*', route=>{ attempts++; return attempts===1 ? route.fulfill({status:503,json:{error:{code:'FAILED'}}}) : route.fulfill({json:{data:{items:[record,{...record,id:runners[1].user_id,activity_date:'2026-09-30'}],next_cursor:null},error:null,meta:{request_id:'test'}}}); });
  await page.goto('/together');
  await expect(page.getByText('仅显示最近 500 条轨迹')).toBeVisible();
  const recent=page.locator('#together-feed');
  await recent.getByRole('button',{name:'加载更多'}).click();
  await expect(recent.getByRole('alert')).toBeVisible();
  await recent.getByRole('button',{name:'重试'}).click();
  await expect(recent.locator('.activity-card')).toHaveCount(2);
  await expect(recent.locator('.timeline-month')).toHaveCount(2);
  await expect(recent.getByRole('button',{name:'加载更多'})).toHaveCount(0);
  await expect(recent.locator('.activity-card').first()).toBeVisible();
  expect(await page.evaluate(()=>document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});

test('轨迹未截断时不显示截断提示', async ({page}) => {
  await page.route('**/api/v1/together?*', route=>route.fulfill({json:{data:{distance_m:0,count:0,participants:[runners[0]],recent:[],tracks:[],next_cursor:null,tracks_truncated:false},error:null,meta:{request_id:'test'}}}));
  await page.goto('/together');
  await expect(page.getByRole('heading',{name:'一起跑过的地方'})).toBeVisible();
  await expect(page.getByText('仅显示最近 500 条轨迹')).toHaveCount(0);
});

test('动态选择、地图详情和手机布局', async ({page}) => {
  await page.setViewportSize({width:1440,height:900});
  const record = {id:runners[0].user_id,username:'runner_one',display_name:'合成甲',title:'晨跑',activity_date:'2026-10-01',distance_m:3000,category:'慢跑',tags:['公园'],temporal_quality:'complete',avg_pace_seconds_per_km:330,elapsed_seconds:990,timer_seconds:null,avg_heart_rate_bpm:120,geometry:[{type:'LineString',coordinates:[[10,10],[10.01,10.01]]}]};
  const second = {...record,id:runners[1].user_id,username:'runner_two',display_name:'合成乙',title:'夜跑'};
  await page.route('**/api/v1/together?*', route => route.fulfill({json:{data:{distance_m:7000,count:2,participants:runners,recent:[record,second],tracks:[],next_cursor:null,tracks_truncated:false},error:null,meta:{request_id:'test'}}}));
  await page.goto('/together');
  const feed=page.locator('#together-feed'), map=page.locator('#together-map');
  await expect(page.getByTestId('footprint-map-ready')).toBeVisible({timeout:15000});
  expect(Math.abs((await feed.locator('.activity-card').first().boundingBox())!.y - (await map.boundingBox())!.y)).toBeLessThanOrEqual(2);
  await expect(map).toHaveCSS('position','sticky');
  await feed.locator('.card-link').nth(1).click();
  await expect(page.getByTestId('together-map-info')).toContainText('夜跑');
  await expect(page.getByTestId('together-map-info')).toBeVisible();
  await expect(page.getByTestId('together-map-info')).toHaveCSS('opacity','1');
  expect((await page.getByTestId('together-map-info').boundingBox())!.width).toBeGreaterThanOrEqual(200);
  await expect(page.getByTestId('together-map-info').getByRole('link')).toHaveCount(0);
  await expect(page.getByTestId('map-detail-link')).toHaveAttribute('href',`/p/runner_two/activities/${second.id}`);
  expect((await page.getByTestId('map-detail-link').boundingBox())!.y).toBeLessThan((await page.locator('.map-frame').boundingBox())!.y);
  await expect(feed.getByRole('button',{name:/编辑|删除|分享|导出/})).toHaveCount(0);
  await feed.locator('.card-link').nth(1).click();
  await expect(page.getByTestId('together-map-info')).toHaveCount(0);
  await expect(page.getByTestId('map-detail-link')).toHaveCount(0);
  await page.setViewportSize({width:320,height:700});
  expect((await map.boundingBox())!.y).toBeLessThan((await feed.locator('.activity-card').first().boundingBox())!.y);
  // Phone widths open a record in a bottom sheet instead of scrolling back up to the map.
  await feed.locator('.card-link').first().scrollIntoViewIfNeeded();
  const scrollBefore=await page.evaluate(()=>scrollY);
  await feed.locator('.card-link').first().click();
  const sheet=page.getByTestId('together-record-sheet');
  await expect(sheet).toBeVisible();
  await expect(sheet).toContainText('晨跑');
  await expect(sheet.getByRole('link',{name:'查看完整详情 →'})).toHaveAttribute('href',`/p/runner_one/activities/${record.id}`);
  await expect(page.getByTestId('together-map-info')).toHaveCount(0);
  expect(await page.evaluate(()=>document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await page.keyboard.press('Escape');
  await expect(sheet).toHaveCount(0);
  await expect(feed.locator('.card-link').first()).toBeFocused();
  expect(Math.abs(await page.evaluate(()=>scrollY)-scrollBefore)).toBeLessThan(2);
  await feed.locator('.card-link').nth(1).click();
  await expect(sheet).toContainText('夜跑');
  await page.mouse.click(10,10);
  await expect(sheet).toHaveCount(0);
  await feed.locator('.card-link').first().click();
  await expect(sheet).toBeVisible();
  await page.setViewportSize({width:1440,height:900});
  await expect(sheet).toHaveCount(0);
});

test('桌面与手机来回切换时地图尺寸保持一致，不随滚动位置变化', async ({page}) => {
  const recent = Array.from({length:12},(_,i)=>({id:`00000000-0000-4000-8000-0000000001${String(i).padStart(2,'0')}`,username:'runner_one',display_name:'合成甲',title:`跑${i}`,activity_date:'2026-10-02',distance_m:5000,category:'',tags:[],temporal_quality:'complete',avg_pace_seconds_per_km:330,elapsed_seconds:1800,timer_seconds:null,avg_heart_rate_bpm:null,geometry:[{type:'LineString',coordinates:[[10,10],[10.01,10.01]]}]}));
  await page.route('**/api/v1/together?*', route=>route.fulfill({json:{data:{distance_m:5000,count:12,participants:runners,recent,tracks:[],next_cursor:null,tracks_truncated:false},error:null,meta:{request_id:'test'}}}));
  const height=async()=>{ await page.waitForTimeout(300); return Math.round((await page.locator('#together-map .map-frame').boundingBox())!.height); };
  await page.setViewportSize({width:1440,height:1000});
  await page.goto('/together');
  await expect(page.getByTestId('footprint-map-ready')).toBeVisible({timeout:15000});
  const desktop=await height();
  await page.evaluate(()=>scrollTo(0,500)); await page.setViewportSize({width:1441,height:1000});
  expect(await height()).toBe(desktop);
  await page.setViewportSize({width:361,height:780});
  const phone=await height();
  expect(phone).toBe(Math.round(780*.45));
  await page.setViewportSize({width:1440,height:1000});
  expect(await height()).toBe(desktop);
  await page.evaluate(()=>scrollTo(0,0)); await page.setViewportSize({width:361,height:780});
  expect(await height()).toBe(phone);
});

test('选择动态时在合并地图显示详情并可重置', async ({page}) => {
  const record = {id:runners[0].user_id,username:'runner_one',display_name:'合成甲',title:'晨跑',activity_date:'2026-10-01',distance_m:3000,category:'',tags:[],temporal_quality:'complete',avg_pace_seconds_per_km:330,elapsed_seconds:1800,timer_seconds:null,avg_heart_rate_bpm:null,geometry:[{type:'LineString',coordinates:[[10,10],[10.01,10.01]]}]};
  await page.route('**/api/v1/together?*', route => route.fulfill({json:{data:{distance_m:3000,count:1,participants:runners,recent:[record],tracks:[],next_cursor:null,tracks_truncated:false},error:null,meta:{request_id:'test'}}}));
  await page.goto('/together');
  await page.locator('#together-feed .card-link').first().click();
  await expect(page.getByTestId('together-map-info')).toContainText('晨跑');
  await page.getByRole('button',{name:'回到全部足迹'}).click();
  await expect(page.getByTestId('together-map-info')).toHaveCount(0);
});

test('选中记录保留其他轨迹与当前缩放', async ({page}) => {
  await page.emulateMedia({reducedMotion:'reduce'});
  const tracks = runners.map((runner,i)=>({username:runner.username,activity_id:runner.user_id,title:runner.display_name,activity_date:'2026-10-01',segment_index:0,geometry:{type:'LineString',coordinates:i ? [[10,10.02],[10.02,10.02]] : [[10,10],[10.02,10]]}}));
  const recent = runners.map(runner=>({id:runner.user_id,username:runner.username,display_name:runner.display_name,title:runner.display_name,activity_date:'2026-10-01',distance_m:3000,category:'',tags:[],temporal_quality:'complete',avg_pace_seconds_per_km:330,elapsed_seconds:1800,timer_seconds:null,avg_heart_rate_bpm:null,geometry:[]}));
  await page.route('**/api/v1/together?*', route=>route.fulfill({json:{data:{next_cursor:null,tracks_truncated:false,distance_m:7000,count:2,participants:runners,recent,tracks},error:null,meta:{request_id:'test'}}}));
  await page.goto('/together');
  const canvas=page.locator('.maplibregl-canvas');
  await expect(page.getByTestId('footprint-map-ready')).toBeVisible({timeout:15000});
  await page.getByLabel('缩小地图').click();
  const before=await canvas.screenshot();
  await page.locator('#together-feed .card-link').first().click();
  const after=await canvas.screenshot();
  const difference=await page.evaluate(async ({a,b})=>{
    const pixels=async (src:string)=>{const image=new Image();image.src=`data:image/png;base64,${src}`;await image.decode();const c=document.createElement('canvas');c.width=image.width;c.height=image.height;const ctx=c.getContext('2d')!;ctx.drawImage(image,0,0);return {data:ctx.getImageData(0,0,c.width,c.height).data,width:c.width,height:c.height};};
    const x=await pixels(a),y=await pixels(b);let changed=0;
    for(let row=Math.floor(x.height*.15);row<Math.floor(x.height*.4);row++) for(let col=Math.floor(x.width*.2);col<Math.floor(x.width*.8);col++){const i=(row*x.width+col)*4;if(Math.abs(x.data[i]-y.data[i])+Math.abs(x.data[i+1]-y.data[i+1])+Math.abs(x.data[i+2]-y.data[i+2])>30)changed++;}
    return changed;
  },{a:before.toString('base64'),b:after.toString('base64')});
  expect(difference).toBeLessThan(100);
});

test('地图信息卡不遮挡版权署名', async ({page}) => {
  await page.emulateMedia({reducedMotion:'reduce'});
  const record = {id:runners[0].user_id,username:'runner_one',display_name:'合成甲',title:'晨跑晨跑晨跑晨跑晨跑',activity_date:'2026-10-01',distance_m:3000,category:'慢跑',tags:['公园'],temporal_quality:'complete',avg_pace_seconds_per_km:330,elapsed_seconds:990,timer_seconds:null,avg_heart_rate_bpm:120,geometry:[{type:'LineString',coordinates:[[10,10],[10.01,10.01]]}]};
  await page.route('**/api/v1/together?*', route => route.fulfill({json:{data:{distance_m:3000,count:1,participants:runners,recent:[record],tracks:[],next_cursor:null,tracks_truncated:false},error:null,meta:{request_id:'test'}}}));
  for (const width of [960, 1100, 1440]) {
    await page.setViewportSize({width,height:900});
    await page.goto('/together');
    await expect(page.getByTestId('footprint-map-ready')).toBeVisible({timeout:15000});
    await page.locator('#together-feed .card-link').first().click();
    const info = page.getByTestId('together-map-info'), attribution = page.locator('.maplibregl-ctrl-attrib');
    await expect(info).toBeVisible();
    await expect(attribution).toBeVisible();
    for (const expanded of [true, false]) {
      if (await attribution.evaluate(el => el.classList.contains('maplibregl-compact-show')) !== expanded) await page.locator('.maplibregl-ctrl-attrib-button').click();
      await expect.poll(async () => {
        const card = (await info.boundingBox())!, credit = (await attribution.boundingBox())!;
        return credit.y - (card.y + card.height);
      }, {message:`${width}px ${expanded ? '展开' : '收起'}时署名与信息卡的间距`}).toBeGreaterThanOrEqual(0);
    }
  }
});

test('选中记录的路线在当前视图里只是个小点时，地图缩放到该路线', async ({page}) => {
  await page.emulateMedia({reducedMotion:'reduce'});
  const track = (runner: typeof runners[number], id: string, coordinates: number[][]) => ({username:runner.username,activity_id:id,title:'路线',activity_date:'2026-10-01',segment_index:0,geometry:{type:'LineString',coordinates}});
  const far = track(runners[0], '10000000-0000-4000-8000-000000000001', [[10,10],[12,12]]);
  const near = track(runners[1], runners[1].user_id, [[11,11],[11.01,11.005]]);
  const record = {id:runners[1].user_id,username:'runner_two',display_name:'合成乙',title:'小路线',activity_date:'2026-10-01',distance_m:1000,category:'',tags:[],temporal_quality:'complete',avg_pace_seconds_per_km:330,elapsed_seconds:330,timer_seconds:null,avg_heart_rate_bpm:null,geometry:[near.geometry]};
  await page.route('**/api/v1/together?*', route=>route.fulfill({json:{data:{next_cursor:null,tracks_truncated:false,distance_m:5000,count:2,participants:runners,recent:[record],tracks:[far,near]},error:null,meta:{request_id:'test'}}}));
  await page.goto('/together');
  const canvas=page.locator('.maplibregl-canvas');
  await expect(page.getByTestId('footprint-map-ready')).toBeVisible({timeout:15000});
  const color=await page.locator('.legend .dot').nth(1).evaluate(el=>getComputedStyle(el).backgroundColor);
  await page.locator('#together-feed .card-link').first().click();
  await expect(page.getByTestId('together-map-info')).toBeVisible();
  await page.waitForTimeout(600);
  const after=await canvas.screenshot();
  const onRoute=await page.evaluate(async ({src,rgb})=>{
    const [r,g,b]=rgb.match(/\d+/g)!.map(Number);
    const image=new Image();image.src=`data:image/png;base64,${src}`;await image.decode();
    const c=document.createElement('canvas');c.width=image.width;c.height=image.height;const ctx=c.getContext('2d')!;ctx.drawImage(image,0,0);
    const data=ctx.getImageData(0,0,c.width,c.height).data;let count=0;
    for(let i=0;i<data.length;i+=4) if(Math.abs(data[i]-r)+Math.abs(data[i+1]-g)+Math.abs(data[i+2]-b)<24) count++;
    return count;
  },{src:after.toString('base64'),rgb:color});
  // Zoomed in, the selected route is a long line in the runner's colour; left tiny it is a few dozen pixels.
  expect(onRoute).toBeGreaterThan(800);
});

// ---- Receipt-first together map (item 194 slice 8) ----

const csrf = { Origin: 'http://127.0.0.1:5191', 'X-CSRF-Token': 'ui-csrf' };
const crew = [
  { user_id:'00000000-0000-4000-8000-000000000011',avatar_version:null,username:'crew_lin',display_name:'小林',distance_m:21400,count:3,week_m:21400,month_m:52600,year_m:812300 },
  { user_id:'00000000-0000-4000-8000-000000000012',avatar_version:null,username:'crew_jie',display_name:'阿杰',distance_m:15200,count:2,week_m:15200,month_m:61800,year_m:640100 },
  { user_id:'00000000-0000-4000-8000-000000000013',avatar_version:null,username:'crew_mei',display_name:'美玲',distance_m:8100,count:1,week_m:8100,month_m:30200,year_m:402000 },
  { user_id:'00000000-0000-4000-8000-000000000014',avatar_version:null,username:'crew_ming',display_name:'志明',distance_m:0,count:0,week_m:0,month_m:12000,year_m:98000 },
];
const loop = (lng: number, lat: number, size: number) => Array.from({length:25}, (_, i) => [lng + Math.cos(i * Math.PI / 12) * size, lat + Math.sin(i * Math.PI / 12) * size * .7]);
const crewRecent = [
  { id:'00000000-0000-4000-8000-000000000101', person:crew[0], title:'滨江晨跑', date:'2026-10-03', m:10400, s:3380, pace:325, hr:148, at:[120.0,30.0,.012] },
  { id:'00000000-0000-4000-8000-000000000102', person:crew[1], title:'公园间歇', date:'2026-10-02', m:8200, s:2460, pace:300, hr:162, at:[120.03,30.01,.008] },
  { id:'00000000-0000-4000-8000-000000000103', person:crew[0], title:'环湖慢跑', date:'2026-10-01', m:11000, s:3960, pace:360, hr:null, at:[120.01,29.98,.015] },
  { id:'00000000-0000-4000-8000-000000000104', person:crew[2], title:'夜跑', date:'2026-10-01', m:8100, s:2835, pace:350, hr:139, at:[119.98,30.02,.01] },
  { id:'00000000-0000-4000-8000-000000000105', person:crew[1], title:'长距离拉练', date:'2026-09-28', m:7000, s:2310, pace:330, hr:151, at:[120.05,29.99,.009] },
].map(r => ({ id:r.id, username:r.person.username, display_name:r.person.display_name, title:r.title, activity_date:r.date, distance_m:r.m, category:'', tags:[], temporal_quality:'complete', avg_pace_seconds_per_km:r.pace, elapsed_seconds:r.s, timer_seconds:null, avg_heart_rate_bpm:r.hr, geometry:[{type:'LineString',coordinates:loop(r.at[0], r.at[1], r.at[2])}] }));
const crewTracks = crewRecent.map(r => ({ username:r.username, activity_id:r.id, title:r.title, activity_date:r.activity_date, segment_index:0, geometry:r.geometry[0] }));
const crewData = (period = 'week') => ({ next_cursor:null, tracks_truncated:false, distance_m: period === 'year' ? 1952400 : period === 'month' ? 156600 : 44700, count:5, participants:crew, recent:crewRecent, tracks:crewTracks });
async function crewFixture(page: Page) {
  await page.route('**/api/v1/together?*', route => route.fulfill({json:{data:crewData(new URL(route.request().url()).searchParams.get('period') ?? 'week'),error:null,meta:{request_id:'test'}}}));
}
async function capture(page: Page, name: string, fullPage = false) {
  const outDir = process.env.RUNNOTE_TOGETHER_SCREENSHOTS;
  if (!outDir) return;
  mkdirSync(outDir, { recursive: true });
  await page.screenshot({ path: join(outDir, `${name}.png`), fullPage, animations: 'disabled' });
}
function watchErrors(page: Page) {
  const errors: string[] = [];
  page.on('pageerror', error => errors.push(error.message));
  page.on('console', message => { if (message.type() === 'error') errors.push(message.text()); });
  return errors;
}
const noOverflow = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth);

test('Receipt-first 一起跑步在四种视口与深浅主题下完整且不横向溢出', async ({ page }) => {
  test.setTimeout(180_000);
  const errors = watchErrors(page);
  await crewFixture(page);
  await page.goto('/together');
  for (const [width, height] of [[1440, 900], [768, 1024], [390, 844], [320, 568]] as const) {
    for (const theme of ['light', 'dark'] as const) {
      await page.setViewportSize({ width, height });
      await page.emulateMedia({ colorScheme: theme, reducedMotion: 'reduce', forcedColors: 'none' });
      await page.evaluate(value => localStorage.setItem('runnote-theme', value), theme);
      await page.goto('/together');
      await expect(page.locator('html')).toHaveAttribute('data-theme', theme);
      const receipt = page.getByTestId('together-receipt');
      await expect(receipt).toBeVisible();
      await expect(receipt.locator('.page-header')).toContainText('一起跑步');
      await expect(page.getByTestId('together-ranking').locator('li')).toHaveCount(4);
      await expect(page.locator('#together-feed .activity-timeline.ledger .activity-card')).toHaveCount(5);
      await expect(page.getByTestId('footprint-map-ready')).toBeVisible({ timeout: 15000 });
      await expect(page.getByTestId('together-colophon')).toContainText('一起跑步档案');
      expect(await noOverflow(page), `/together overflow at ${width}x${height} ${theme}`).toBe(true);
      // The map-first shell stays reachable: on phones the map and its runner filter come before the feed.
      if (width < 960) expect((await page.locator('#together-map').boundingBox())!.y).toBeLessThan((await page.locator('#together-feed .activity-card').first().boundingBox())!.y);
      await capture(page, `after-together-${width}-${theme}`);
      if (width === 1440) await capture(page, `after-together-${width}-${theme}-full`, true);
      if (width === 1440) {
        await page.locator('#together-feed .card-link').first().click();
        await expect(page.getByTestId('together-map-info')).toContainText('滨江晨跑');
        await page.getByTestId('together-map-info').scrollIntoViewIfNeeded();
        await capture(page, `after-together-selected-${width}-${theme}`);
      }
      if (width === 390) {
        await page.locator('#together-feed .card-link').nth(1).click();
        await expect(page.getByTestId('together-record-sheet')).toContainText('公园间歇');
        expect(await noOverflow(page)).toBe(true);
        await capture(page, `after-together-sheet-${width}-${theme}`);
        await page.keyboard.press('Escape');
        await expect(page.getByTestId('together-record-sheet')).toHaveCount(0);
      }
    }
  }
  expect(errors).toEqual([]);
});

test('Receipt-first 桌面纸面、票头、玻璃边界与键盘焦点', async ({ page }) => {
  const errors = watchErrors(page);
  await crewFixture(page);
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto('/together');
  for (const theme of ['light', 'dark'] as const) {
    await page.emulateMedia({ colorScheme: theme, forcedColors: 'none' });
    await page.evaluate(value => localStorage.setItem('runnote-theme', value), theme);
    await page.goto('/together');
    const receipt = page.getByTestId('together-receipt');
    await expect(page.getByTestId('footprint-map-ready')).toBeVisible({ timeout: 15000 });
    await expect(receipt.locator('.binder-holes')).toBeVisible();
    await expect(receipt.locator('.serrated-edge')).toBeVisible();
    await expect(receipt.locator('.perforated-divider.is-notched')).toHaveCount(2);
    await expect(page.getByTestId('together-leader-stamp')).toHaveText('领跑');
    const surfaces = await page.evaluate(() => {
      const shell = document.querySelector('.sport-theme.app-shell, .public-shell');
      const paper = document.querySelector('[data-testid="together-receipt"] .receipt-paper');
      const header = document.querySelector('.receipt-together .page-header');
      return {
        deskBg: shell ? getComputedStyle(shell).backgroundColor : '',
        paperBg: paper ? getComputedStyle(paper).backgroundColor : '',
        headerBg: header ? getComputedStyle(header).backgroundColor : '',
        headerBlur: header ? getComputedStyle(header).backdropFilter : '',
        paperBlur: paper ? getComputedStyle(paper).backdropFilter : '',
        contentGlass: [...document.querySelectorAll('.receipt-together :is(.rn-glass-control, .liquid-glass)')].filter(el => !el.closest('[data-glass-overlay]')).length,
      };
    });
    expect(surfaces.deskBg).not.toBe(surfaces.paperBg);
    expect(surfaces.headerBg).not.toBe(surfaces.paperBg);
    expect(surfaces.headerBlur).toBe('none');
    expect(surfaces.paperBlur).toBe('none');
    expect(surfaces.contentGlass).toBe(0);
    // Liquid Glass stays on the map's floating controls only.
    await expect(page.locator('#together-map [data-glass-overlay] .basemap-picker > button')).toHaveClass(/rn-glass-control/);
    for (const label of await page.locator('.receipt-together .section-eyebrow').allInnerTexts()) expect(label.trim()).not.toMatch(/^\d{2}\s*·/);

    await page.locator('#together-feed .card-link').first().click();
    const info = page.getByTestId('together-map-info');
    await expect(info).toContainText('10.4');
    const slip = await info.evaluate(el => ({ blur: getComputedStyle(el).backdropFilter, bg: getComputedStyle(el).backgroundColor }));
    expect(slip.blur).toBe('none');
    expect(slip.bg).toBe(surfaces.paperBg);
    await page.getByRole('button', { name: '回到全部足迹' }).click();
    await expect(info).toHaveCount(0);
  }

  // Keyboard: period tabs, runner filter and feed rows are reachable with visible focus and >= 44px targets.
  await page.emulateMedia({ colorScheme: 'light', forcedColors: 'none' });
  await page.evaluate(() => localStorage.setItem('runnote-theme', 'light'));
  await page.goto('/together');
  await expect(page.getByTestId('footprint-map-ready')).toBeVisible({ timeout: 15000 });
  const month = page.getByRole('group', { name: '排行榜时间' }).getByRole('button', { name: '本月' });
  await month.focus();
  await page.keyboard.press('Enter');
  await expect(month).toHaveAttribute('aria-pressed', 'true');
  await expect(page.getByTestId('together-ranking').locator('li').first()).toContainText('阿杰');
  await expect(page.getByTestId('together-colophon')).toContainText('本月');
  await page.keyboard.press('Shift+Tab');
  const week = page.getByRole('group', { name: '排行榜时间' }).getByRole('button', { name: '本周' });
  await expect(week).toBeFocused();
  expect(await week.evaluate(el => getComputedStyle(el).outlineStyle)).not.toBe('none');
  const legend = page.getByRole('region', { name: '选择参与者' });
  for (const target of [...await page.getByRole('group', { name: '排行榜时间' }).getByRole('button').all(), ...await legend.getByRole('button').all(), ...await page.getByTestId('together-ranking').getByRole('link').all()])
    expect((await target.boundingBox())!.height, await target.innerText()).toBeGreaterThanOrEqual(44);
  const jie = legend.getByRole('button', { name: '阿杰' });
  await jie.focus();
  await page.keyboard.press('Space');
  await expect(jie).toHaveAttribute('aria-pressed', 'true');
  await expect(legend.getByRole('button', { name: '全部' })).toHaveAttribute('aria-pressed', 'false');
  const firstRow = page.locator('#together-feed .card-link').first();
  await firstRow.focus();
  expect(await firstRow.evaluate(el => getComputedStyle(el).outlineStyle)).not.toBe('none');
  await page.keyboard.press('Enter');
  await expect(page.getByTestId('together-map-info')).toContainText('滨江晨跑');
  await expect(jie).toHaveAttribute('aria-pressed', 'false');
  await expect(page.locator('#together-feed .timeline-list > li.is-current')).toHaveCount(1);
  await page.keyboard.press('Enter');
  await expect(page.getByTestId('together-map-info')).toHaveCount(0);
  expect(errors).toEqual([]);
});

test('Receipt-first 读取中、失败重试、空状态、强制色与 320×568 极端数据', async ({ page }) => {
  const errors = watchErrors(page);
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.emulateMedia({ colorScheme: 'light', forcedColors: 'none' });

  // Loading keeps the receipt sheet and ticket cap; no colophon until data arrives.
  let release!: () => void;
  const pending = new Promise<void>(resolve => { release = resolve; });
  let attempts = 0;
  await page.route('**/api/v1/together?*', async route => {
    attempts++;
    if (attempts === 1) { await pending; return route.fulfill({ status: 503, json: { data: null, error: { code: 'TOGETHER_UNAVAILABLE', message: '一起跑步暂时不可用' }, meta: { request_id: 'test' } } }); }
    return route.fulfill({ json: { data: crewData(), error: null, meta: { request_id: 'test' } } });
  });
  await page.goto('/together');
  await expect(page.getByTestId('together-receipt')).toBeVisible();
  await expect(page.getByTestId('page-skeleton')).toBeVisible();
  await expect(page.getByTestId('together-colophon')).toHaveCount(0);
  await capture(page, 'state-together-loading-1440-light');
  release();
  const failure = page.getByTestId('together-error');
  await expect(failure.getByRole('alert')).toBeVisible();
  await expect(page.getByTestId('together-receipt').locator('.page-header')).toContainText('一起跑步');
  await capture(page, 'state-together-error-1440-light');
  await failure.getByRole('button', { name: '重试' }).click();
  await expect(failure).toHaveCount(0);
  await expect(page.getByTestId('together-ranking').locator('li')).toHaveCount(4);
  await expect(page.getByTestId('footprint-map-ready')).toBeVisible({ timeout: 15000 });
  await page.unrouteAll({ behavior: 'ignoreErrors' });

  // Visitor empty state inside the receipt.
  await page.goto('/together');
  await expect(page.getByTestId('together-empty')).toContainText('还没有人加入');
  await expect(page.getByTestId('together-colophon')).toHaveCount(0);
  await capture(page, 'state-together-empty-1440-light');

  // Forced colors keep sheet and slip boundaries, filter state and zero overflow.
  await crewFixture(page);
  await page.emulateMedia({ colorScheme: 'light', forcedColors: 'active' });
  await page.goto('/together');
  await expect(page.getByTestId('footprint-map-ready')).toBeVisible({ timeout: 15000 });
  await page.getByRole('region', { name: '选择参与者' }).getByRole('button', { name: '小林' }).click();
  const pressed = await page.getByRole('region', { name: '选择参与者' }).getByRole('button', { name: '小林' }).evaluate(el => getComputedStyle(el).backgroundColor);
  const idle = await page.getByRole('region', { name: '选择参与者' }).getByRole('button', { name: '阿杰' }).evaluate(el => getComputedStyle(el).backgroundColor);
  expect(pressed).not.toBe(idle);
  await page.locator('#together-feed .card-link').first().click();
  await expect(page.getByTestId('together-map-info')).toBeVisible();
  expect(await page.getByTestId('together-map-info').evaluate(el => getComputedStyle(el).borderTopStyle)).toBe('solid');
  expect(await noOverflow(page)).toBe(true);
  await capture(page, 'state-together-forced-colors-1440');
  await page.setViewportSize({ width: 390, height: 844 });
  await page.locator('#together-feed .card-link').nth(1).click();
  await expect(page.getByTestId('together-record-sheet')).toBeVisible();
  expect(await page.getByTestId('together-record-sheet').evaluate(el => getComputedStyle(el).borderTopStyle)).toBe('solid');
  await capture(page, 'state-together-forced-colors-390-sheet');
  await page.keyboard.press('Escape');

  // Extreme values: long names and titles, huge distances, many runners at 320×568.
  await page.emulateMedia({ colorScheme: 'light', forcedColors: 'none' });
  const longName = '超长显示名称的合成跑者用于检查窄屏换行与截断表现';
  const many = Array.from({ length: 9 }, (_, i) => ({ ...crew[i % 4], user_id: `00000000-0000-4000-8000-0000000002${String(i).padStart(2, '0')}`, username: `extreme_${i}`, display_name: i === 0 ? longName : `跑者${i}号`, week_m: 9876543 - i * 1000 }));
  const extremeRecent = crewRecent.map((item, i) => ({ ...item, id: `00000000-0000-4000-8000-0000000003${String(i).padStart(2, '0')}`, username: many[i].username, display_name: many[i].display_name, title: `${longName}的周末超长距离训练记录`, distance_m: 123456.7 }));
  await page.unrouteAll({ behavior: 'ignoreErrors' });
  await page.route('**/api/v1/together?*', route => route.fulfill({ json: { data: { ...crewData(), distance_m: 98765432.1, count: 99999, participants: many, recent: extremeRecent, tracks: crewTracks.map((t, i) => ({ ...t, username: many[i].username, activity_id: extremeRecent[i].id })), next_cursor: 'more', tracks_truncated: true }, error: null, meta: { request_id: 'test' } } }));
  await page.setViewportSize({ width: 320, height: 568 });
  await page.goto('/together');
  await expect(page.getByTestId('footprint-map-ready')).toBeVisible({ timeout: 15000 });
  await expect(page.getByText('仅显示最近 500 条轨迹')).toBeVisible();
  await expect(page.locator('#together-feed').getByRole('button', { name: '加载更多' })).toBeVisible();
  await expect(page.getByTestId('together-ranking').getByRole('link', { name: longName })).toBeVisible();
  expect(await noOverflow(page)).toBe(true);
  const legendBox = (await page.getByRole('region', { name: '选择参与者' }).boundingBox())!;
  expect(legendBox.height).toBeLessThanOrEqual(60);
  await capture(page, 'state-together-extreme-320-light');
  await capture(page, 'state-together-extreme-320-light-full', true);
  // The only console error is the browser's log line for the deliberate 503 above.
  expect(errors.filter(message => !message.includes('status of 503'))).toEqual([]);
});

test('Receipt-first 普通成员的空状态指向本人工作区设置，跑者链接保持公开展示路径', async ({ page, browser }) => {
  await loginRunner(page);
  const username = `ui_together_${Date.now().toString(36)}`;
  const password = 'Synthetic-member-password-2026';
  const created = await page.request.post('/api/v1/admin/users', { headers: csrf, data: { email: `${username}@example.com`, username, display_name: '一起跑成员', timezone: 'Asia/Shanghai', password, is_active: true, showcase_enabled: false } });
  expect(created.status()).toBe(201);
  const context = await browser.newContext();
  const member = await context.newPage();
  await installBasemaps(member);
  await member.goto('/admin?next=%2Fworkspace%2Fsettings');
  await member.getByLabel('邮箱', { exact: true }).fill(`${username}@example.com`);
  await member.getByLabel('密码', { exact: true }).fill(password);
  await member.getByRole('button', { name: '登录', exact: true }).click();
  await expect(member).toHaveURL(/\/workspace\/settings$/);
  await member.goto('/together');
  await expect(member.getByTestId('together-receipt')).toBeVisible();
  await expect(member.locator('.together-stack').getByRole('link', { name: '去设置里加入' })).toHaveAttribute('href', '/workspace/settings/preferences');
  await capture(member, 'state-together-workspace-empty-1440-light');
  // Shared data is identical for every viewer: ranking and feed always link to the runner's public showcase.
  await crewFixture(member);
  await member.goto('/together');
  await expect(member.getByTestId('together-ranking').getByRole('link', { name: '阿杰' })).toHaveAttribute('href', '/p/crew_jie/dashboard');
  await expect(member.locator('#together-feed .card-link').first()).toHaveAttribute('href', `/p/crew_lin/activities/${crewRecent[0].id}`);
  await capture(member, 'state-together-workspace-1440-light');
  await context.close();
});
