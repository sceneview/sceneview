/** Visual QA with the installed Google Chrome and a Python static server.
 * Usage: node tools/qa-site-v2.cjs /absolute/path/to/node_modules/playwright
 * Outputs screenshots, browser console and JSON to ignored qa-captures/.
 * No package installation, commits, deploys or device access.
 */
const fs = require('node:fs');
const path = require('node:path');
const {spawn, execFileSync} = require('node:child_process');
const {once} = require('node:events');
const assert = require('node:assert/strict');
const root = path.resolve(__dirname, '..'), output = path.join(root, 'qa-captures');
const reports = [], consoleEntries = [];
const pages = [['home','/'],['playground','/playground.html'],['docs','/docs.html'],['production','/production.html'],['sponsors','/sponsors.html']];
const cases = pages.flatMap(([name, route]) => ['dark','light'].flatMap(theme => [[1440,900],[390,844]].map(([width,height]) => ({name,route,theme,width,height}))));
const freeGiB = () => Number(execFileSync('df',['-Pk','/'],{encoding:'utf8'}).trim().split('\n').at(-1).trim().split(/\s+/)[3]) / 1024 / 1024;
let browser, server, madeLink = false;
const link = path.join(root,'website-static/web-demo');
const summaryPath = path.join(output,'results.json');
function isAnalyticsURL(value) {
  try {
    const host = new URL(value).hostname.toLowerCase();
    return ['google-analytics.com','googletagmanager.com','analytics.google.com'].some(domain => host === domain || host.endsWith('.'+domain));
  } catch { return false; }
}
async function monitorRequests(page, key, errors, blockedAnalytics, entries = consoleEntries) {
  // Abort only analytics hosts. Keep every other console/HTTP/network failure fatal.
  await page.route(url => isAnalyticsURL(url.href), async route => {
    const request = route.request();
    blockedAnalytics.push({url:request.url(),method:request.method()});
    await route.abort('blockedbyclient');
  });
  page.on('console', message => {
    const url = message.location().url;
    const blocked = isAnalyticsURL(url);
    entries.push({case:key,type:message.type(),text:message.text(),url,...(blocked ? {category:'blocked-analytics'} : {})});
    if (message.type()==='error' && !blocked) errors.push(message.text());
  });
  page.on('pageerror', error => { entries.push({case:key,type:'pageerror',text:error.message}); errors.push(error.message); });
  page.on('response', response => { if(response.status()>=400) errors.push(`HTTP ${response.status()} ${response.url()}`); });
  page.on('requestfailed', request => {
    if (!isAnalyticsURL(request.url())) errors.push(`${request.failure()?.errorText || 'Request failed'} ${request.url()}`);
  });
}
async function checkSceneLayout(page) {
  const layout = await page.evaluate(() => {
    const stage = document.querySelector('[data-viewer]');
    const canvas = stage.querySelector('canvas').getBoundingClientRect();
    const dock = stage.querySelector('.scene-dock').getBoundingClientRect();
    const credit = stage.querySelector('.stage-bottom').getBoundingClientRect();
    return {canvasBottom:canvas.bottom,canvasHeight:canvas.height,dockTop:dock.top,dockBottom:dock.bottom,creditTop:credit.top,viewport:innerWidth};
  });
  assert.ok(layout.canvasHeight > 0, 'Canvas needs a positive height');
  assert.ok(layout.canvasBottom <= layout.dockTop, 'Canvas overlaps the scene dock');
  assert.ok(layout.dockBottom <= layout.creditTop, 'Scene dock overlaps the model credit');
  if (layout.viewport <= 700) assert.ok(Math.abs(layout.canvasHeight - 440) < 1, 'Mobile canvas must be 440px tall');
  return layout;
}
async function main() {
  if (freeGiB() < 6) throw new Error('Stopped: less than 6 GiB free.');
  const {chromium} = require(process.argv[2] || 'playwright');
  if (!fs.existsSync(link)) { fs.symlinkSync('../samples/web-demo/site', link, 'dir'); madeLink = true; }
  server = spawn('python3',['-m','http.server','8776','--bind','127.0.0.1','--directory',path.join(root,'website-static')],{stdio:['ignore','pipe','pipe']});
  const serverLog = fs.createWriteStream(path.join(output,'http.log'));
  server.stdout.pipe(serverLog); server.stderr.pipe(serverLog);
  const origin = 'http://127.0.0.1:8776';
  for (let attempt=0; attempt<40; attempt++) {
    if (server.exitCode !== null) throw new Error('The QA HTTP server could not start.');
    try { if ((await fetch(origin)).ok) break; } catch {}
    await new Promise(resolve=>setTimeout(resolve,100));
  }
  browser = await chromium.launch({
    executablePath:process.env.CHROME_PATH || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
    headless:true, args:['--headless=new','--disable-gpu=false','--hide-scrollbars','--enable-logging=stderr','--v=0'],
    env:{...process.env,CHROME_LOG_FILE:path.join(output,'chrome.log')}
  });
  for (const scenario of cases) {
    if (freeGiB() < 6) throw new Error('Stopped: less than 6 GiB free.');
    const {name,route,theme,width,height} = scenario;
    const key = `${name}-${width}x${height}-${theme}`;
    const page = await browser.newPage({viewport:{width,height},deviceScaleFactor:1,colorScheme:theme});
    const errors = [], blockedAnalytics = [];
    const report = {...scenario,status:'running',errors,blockedAnalytics}; reports.push(report);
    try {
      await monitorRequests(page,key,errors,blockedAnalytics);
      await page.goto(origin+route+'?theme='+theme);
      await page.evaluate(()=>document.fonts.ready);
      if (name==='home' || name==='playground') await page.waitForSelector('[data-loaded="true"]',{timeout:45000});
      report.layout = await page.evaluate(()=>({viewport:innerWidth,scrollWidth:document.documentElement.scrollWidth,theme:document.documentElement.dataset.theme}));
      assert.equal(report.layout.scrollWidth, width, 'Page has horizontal overflow');
      assert.equal(report.layout.theme, theme);
      if (name==='home' || name==='playground') report.sceneLayout = await checkSceneLayout(page);
      await page.screenshot({path:path.join(output,key+'.png')});
      await page.screenshot({path:path.join(output,key+'-full.png'),fullPage:true});
      if (name==='home') {
        await page.locator('[data-action="motion"]').click();
        if (width===1440 && theme==='dark') {
          report.relight = [];
          for (const preset of ['neutral','studio','circuit','daylight']) {
            await page.locator(`button[data-environment="${preset}"]`).click();
            await page.waitForFunction(preset=>document.querySelector('[data-viewer]').dataset.relightLoaded===preset,preset);
            assert.equal(await page.locator(`button[data-environment="${preset}"]`).getAttribute('aria-pressed'),'true');
            await page.waitForTimeout(150);
            await page.screenshot({path:path.join(output,`${key}-relight-${preset}.png`)});
            report.relight.push(preset);
          }
          await page.locator('button[data-environment="neutral"]').click();
          await page.waitForFunction(()=>document.querySelector('[data-viewer]').dataset.relightLoaded==='neutral');
        }
        for (let phase=0;phase<8;phase++) {
          await page.evaluate(phase=>{
            const sv=window.__spatial.viewer, animator=sv._animator;
            animator.applyAnimation(0,animator.getAnimationDuration(0)*phase/8);
            animator.updateBoneMatrices(); sv.requestRender();
          },phase);
          await page.waitForTimeout(150);
          await page.locator('canvas').screenshot({path:path.join(output,`${key}-frame-${phase}.png`)});
        }
      }
      if (name==='home' || name==='playground') {
        await page.setViewportSize({width:width===390?1440:390,height:height===844?900:844});
        await page.waitForTimeout(200);
        assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth),width===390?1440:390);
        report.resizedSceneLayout = await checkSceneLayout(page);
        await page.setViewportSize({width,height});
        await page.waitForTimeout(200);
      }
      if (name==='playground') {
        await page.locator('#model-file').setInputFiles(path.join(root,'website-static/models/printed-icosahedron.3mf'));
        await page.waitForFunction(()=>document.querySelector('[data-viewer]').classList.contains('is-ready') && document.querySelector('#model-choice').value==='custom');
        await page.screenshot({path:path.join(output,key+'-local-3mf.png')});
      }
      report.errors = errors;
      assert.equal(errors.length,0,'Browser console or network errors');
      report.status='captured'; // A person must still review the PNGs.
    } catch(error) { report.status='failed'; report.error=error.message; }
    finally { await page.close(); }
    fs.writeFileSync(summaryPath,JSON.stringify({reports,consoleEntries},null,2));
  }
}
module.exports = {isAnalyticsURL, monitorRequests};
if (require.main === module) {
fs.mkdirSync(output, {recursive:true});
main().catch(error=>{
  fs.writeFileSync(path.join(output,'launch-error.log'),error.stack || String(error));
  for(const scenario of cases) if(!reports.some(r=>JSON.stringify(r.route)===JSON.stringify(scenario.route)&&r.theme===scenario.theme&&r.width===scenario.width)) reports.push({...scenario,status:'blocked',error:error.message});
  process.exitCode=1;
}).finally(async()=>{
  if(browser) await browser.close();
  if(server && server.exitCode === null) { server.kill('SIGTERM'); await once(server,'exit'); }
  if(madeLink) fs.unlinkSync(link);
  fs.writeFileSync(summaryPath,JSON.stringify({reports,consoleEntries},null,2));
  const counts = reports.reduce((out,r)=>(out[r.status]=(out[r.status]||0)+1,out),{});
  console.log(JSON.stringify(counts));
  if(reports.some(r=>r.status!=='captured')) process.exitCode=1;
});
}
