const {spawn,execFileSync}=require('node:child_process');
const fs=require('node:fs');const path=require('node:path');const assert=require('node:assert/strict');const {randomBytes,randomUUID}=require('node:crypto');
const {chromium}=require('playwright');
const cwd=path.resolve(__dirname,'..'),port=Number(process.env.E2E_PORT||5184),base='http://127.0.0.1:'+port;
const apiTarget=process.env.E2E_API_TARGET||'http://localhost:8080';
const mysqlContainer=process.env.E2E_MYSQL_CONTAINER||'campus-animal-platform-mysql-core-1';
const minioContainer=process.env.E2E_MINIO_CONTAINER||'campus-animal-platform-minio-1';
const evidence=path.resolve(process.env.E2E_EVIDENCE_DIR||path.join(cwd,'.e2e-artifacts/latest'));fs.mkdirSync(evidence,{recursive:true});
const configPath=path.join(evidence,'preview.config.mts');
const configImport=path.relative(evidence,path.join(cwd,'vite.config.ts')).replaceAll('\\','/');
fs.writeFileSync(configPath,`import config from ${JSON.stringify(configImport.startsWith('.')?configImport:'./'+configImport)};
export default {...config,cacheDir:${JSON.stringify(path.join(evidence,'.vite-cache'))},server:{...config.server,host:"127.0.0.1",port:${port},strictPort:true,proxy:{...config.server.proxy,"/api":{...config.server.proxy["/api"],target:${JSON.stringify(apiTarget)}}}}};`);
const prefix='weball_'+Date.now().toString(36)+'_'+randomBytes(2).toString('hex');
const names=[prefix+'_user',prefix+'_admin',prefix+'_other'];const password='E2e!'+randomBytes(12).toString('hex');
const area=(BigInt(Date.now())*1000000n+BigInt(parseInt(randomBytes(2).toString('hex'),16))).toString();
const animalId=(BigInt(area)+1n).toString();const results=[],errors=[],blockers=[];let child,browser,user,admin,guest,api;let userId,userToken,adminToken,otherToken;const clues={};
function sql(statement){return execFileSync('docker',['exec','-i',...(process.env.E2E_MYSQL_DATABASE?['-e','MYSQL_DATABASE='+process.env.E2E_MYSQL_DATABASE]:[]),mysqlContainer,'sh','-c','MYSQL_PWD="$MYSQL_PASSWORD" exec mysql -u"$MYSQL_USER" "$MYSQL_DATABASE" --default-character-set=utf8mb4 --batch --skip-column-names'],{input:statement,encoding:'utf8',windowsHide:true}).trim()}
function decode(text){return text?JSON.parse(text,(_key,v,ctx)=>typeof v==='number'&&Number.isInteger(v)&&!Number.isSafeInteger(v)?ctx.source:v):null}
async function request(path,expected,{token,method='GET',body,key}={}){
 const response=await api.fetch(base+'/api/v1'+path,{method,headers:{'X-Request-Id':randomUUID(),...(token?{Authorization:'Bearer '+token}:{}),...(body?{'Content-Type':'application/json'}:{}),...(key?{'Idempotency-Key':key}:{})},...(body?{data:typeof body==='string'?body:JSON.stringify(body)}:{})});
 const text=await response.text();assert.equal(response.status(),expected,path+' '+text.slice(0,250));return decode(text)
}
async function check(name,fn,kind='real'){try{await fn();results.push({name,kind,passed:true});console.log('PASS',name)}catch(e){results.push({name,kind,passed:false,error:e.message.slice(0,600)});throw e}}
async function go(page,path){await page.evaluate(async path=>{const {default:router}=await import('/src/router/index.ts');await router.push(path)},path)}
async function logIn(page,name){await page.goto(base+'/login');await page.getByLabel('用户名').fill(name);await page.getByLabel('密码',{exact:true}).fill(password);await page.getByRole('button',{name:'登录',exact:true}).click();await page.waitForURL(u=>u.pathname==='/workspace')}
async function snap(page,name){await page.screenshot({path:evidence+'/'+name+'.png',fullPage:true})}
async function selectClue(page,id){await Promise.all([page.waitForResponse(r=>r.url().endsWith('/animal-clues/'+id)&&r.request().method()==='GET'),page.locator('.clue-list-row').filter({hasText:prefix+' '+Object.keys(clues).find(k=>clues[k].id===id)}).click()]);await page.locator('.review-decision-form').waitFor()}
async function submitReview(page){const response=page.waitForResponse(r=>r.url().includes('/animal-clues/')&&r.request().method()==='POST');await page.getByRole('button',{name:'保存核实决定',exact:true}).click();assert.equal((await response).status(),200);await page.locator('.review-decision-form').waitFor({state:'hidden'})}
function clueBody(appearance,mediaIds=[]){return '{"areaId":'+area+',"appearance":'+JSON.stringify(appearance)+',"foundAt":'+JSON.stringify(new Date(Date.now()-60000).toISOString())+',"mediaIds":['+mediaIds.join(',')+']}' }
(async()=>{
 child=spawn(process.execPath,['node_modules/vite/bin/vite.js','--config',configPath],{cwd,env:{...process.env,VITE_USE_MOCKS:'false'},windowsHide:true,stdio:['ignore','pipe','pipe']});
 await new Promise((resolve,reject)=>{const t=setTimeout(()=>reject(Error('Vite startup timeout')),20000);child.stdout.on('data',b=>{if(String(b).includes('Local:')){clearTimeout(t);resolve()}});child.stderr.on('data',b=>process.stderr.write(b));child.on('exit',c=>{clearTimeout(t);reject(Error('Vite exit '+c))})});
 browser=await chromium.launch({executablePath:process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE||(fs.existsSync('C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe')?'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe':undefined),headless:true});
 user=await browser.newPage({viewport:{width:1440,height:1000}});admin=await browser.newPage({viewport:{width:1440,height:1000}});guest=await browser.newPage({viewport:{width:1440,height:1000}});api=user.request;
 for(const page of [user,admin,guest]){page.setDefaultTimeout(14000);page.on('pageerror',e=>errors.push(e.message))}
 await check('真实账号与临时区域、公开动物夹具初始化',async()=>{
  for(const name of names)await request('/auth/register',201,{method:'POST',body:{username:name,nickname:'页面联调测试',password}});
  userToken=(await request('/auth/login',200,{method:'POST',body:{username:names[0],password}})).accessToken;userId=String((await request('/auth/me',200,{token:userToken})).userId);
  otherToken=(await request('/auth/login',200,{method:'POST',body:{username:names[2],password}})).accessToken;
  sql("INSERT INTO user_roles(user_id,role_id) SELECT u.id,r.id FROM users u JOIN roles r ON r.code='ADMIN' WHERE u.username='"+names[1]+"'; INSERT INTO activity_areas(id,public_name,geofence_ciphertext,privacy_level) VALUES("+area+",'联调模糊区域','private-location-canary',1);");
  for(let i=1;i<=14;i++)sql("INSERT INTO animals(id,area_id,display_name,species,appearance,status,created_at,updated_at) VALUES("+(BigInt(area)+BigInt(i))+","+area+",'联调小猫"+i+"','CAT','橘白短毛，尾尖有白色斑纹','NORMAL',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP);");
  for(const [i,status]of [[20,'ARCHIVED'],[21,'DECEASED']])sql("INSERT INTO animals(id,area_id,display_name,species,appearance,status,created_at,updated_at) VALUES("+(BigInt(area)+BigInt(i))+","+area+",'不可公开测试','CAT','private-animal-canary','"+status+"',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP);");
  adminToken=(await request('/auth/login',200,{method:'POST',body:{username:names[1],password}})).accessToken;
 });
 await check('#25 匿名公开列表、分页、状态筛选',async()=>{
  await guest.goto(base+'/animals');
  await go(guest,'/animals');await guest.locator('.animal-card').first().waitFor();assert.equal(await guest.getByText('private-animal-canary').count(),0);assert.equal(await guest.getByText('private-location-canary').count(),0);await guest.getByRole('button',{name:'下一页',exact:true}).click();await guest.getByText(/第 2 页/).waitFor();
  await guest.getByLabel('当前状态').selectOption('ADOPTABLE');await guest.getByText('暂时没有符合条件的档案').waitFor();await guest.getByLabel('当前状态').selectOption('NORMAL');await guest.locator('.animal-card').first().waitFor();await snap(guest,'02-animals');
 });
 await check('公开详情精确int64路由、刷新与404错误页面',async()=>{
  await guest.goto(base+'/animals/'+animalId);await guest.getByRole('heading',{name:'联调小猫1',exact:true}).waitFor();await guest.reload();await guest.getByRole('heading',{name:'联调小猫1',exact:true}).waitFor();await snap(guest,'03-animal-detail');
  await guest.goto(base+'/animals/9223372036854775807');await guest.getByRole('alert').waitFor();await guest.goto(base+'/animals/'+animalId);
 });
 await check('普通用户无审核入口、直接访问审核页被拦截',async()=>{
  await logIn(user,names[0]);assert.equal(await user.getByRole('link',{name:'最终批准',exact:true}).count(),0);await go(user,'/reviews/clues');await user.waitForURL(u=>u.pathname==='/workspace');await request('/animal-clues?view=VERIFICATION',403,{token:userToken});await request('/animal-clues?view=PENDING_APPROVAL',403,{token:userToken});await request('/admin/volunteer-applications',403,{token:userToken});await go(user,'/admin/volunteer-applications');await user.waitForURL(u=>u.pathname==='/workspace');await go(user,'/admin/clues');await user.waitForURL(u=>u.pathname==='/workspace');await snap(user,'04-workspace');
 });
 await check('#25 真实公开区域接口与线索表单可用',async()=>{
  const publicAreas=await request('/activity-areas',200);assert.ok(publicAreas.some(a=>String(a.id)===area));assert.ok(publicAreas.every(a=>Object.keys(a).every(k=>['id','publicName'].includes(k))));
  await go(user,'/clues/new');await user.getByLabel('发现区域').selectOption(area);assert.equal(await user.getByRole('button',{name:'提交线索',exact:true}).isDisabled(),false);await snap(user,'05-real-area');
 });
 let mediaId;
 await check('#25 真实上传组件、格式反馈与私密预览',async()=>{
  const input=user.getByLabel('上传线索图片');
  await input.setInputFiles({name:'not-image.svg',mimeType:'image/svg+xml',buffer:Buffer.from('<svg/>')});await user.getByRole('alert').filter({hasText:'请选择 JPG 或 PNG'}).waitFor();
  const bad=user.waitForResponse(r=>r.url().endsWith('/media')&&r.request().method()==='POST');await input.setInputFiles({name:'bad.png',mimeType:'image/png',buffer:Buffer.from('not actually png')});assert.equal((await bad).status(),422);await user.getByRole('alert').filter({hasText:'请求编号'}).waitFor();
  const png=await user.evaluate(()=>{const c=document.createElement('canvas');c.width=16;c.height=16;const x=c.getContext('2d');x.fillStyle='#f5d77b';x.fillRect(0,0,16,16);return c.toDataURL('image/png').split(',')[1]});
  const uploaded=user.waitForResponse(r=>r.url().endsWith('/media')&&r.request().method()==='POST');await input.setInputFiles({name:'photo.png',mimeType:'image/png',buffer:Buffer.from(png,'base64')});const response=await uploaded;assert.equal(response.status(),201);mediaId=String(decode(await response.text()).id);await user.locator('.private-image img').waitFor();assert.ok(await user.locator('.private-image img').evaluate(e=>e.complete&&e.naturalWidth>0));await snap(user,'06-clue-upload');
  await request('/media/'+mediaId,404,{token:otherToken});await request('/media/'+mediaId,404);
 });
 await check('#25 无替身：真实区域、上传、带图提交与本人详情',async()=>{
  await user.getByLabel('外观与现场情况').fill(prefix+' image');const response=user.waitForResponse(r=>r.url().endsWith('/animal-clues')&&r.request().method()==='POST');await user.getByRole('button',{name:'提交线索',exact:true}).click();const r=await response;assert.equal(r.status(),201);clues.image=decode(await r.text());await user.waitForURL(u=>u.pathname==='/clues');await user.locator('.private-image img').waitFor();assert.equal(sql('SELECT COUNT(*) FROM media_bindings WHERE media_id='+mediaId+' AND target_id='+clues.image.id+';'),'1');await snap(user,'22-real-image-submission');
 });
 await check('真实本人线索列表、详情、刷新与他人访问404',async()=>{
  for(const name of ['new','link','more','reject','expire','return'])clues[name]=await request('/animal-clues',201,{method:'POST',token:userToken,body:clueBody(prefix+' '+name),key:randomUUID()});
  await go(user,'/clues');await user.getByRole('button',{name:'刷新',exact:true}).click();await user.locator('.clue-list-row').filter({hasText:prefix+' new'}).click();await user.locator('.compact-details').waitFor();await user.reload();await user.locator('.clue-list-row').first().waitFor();await snap(user,'07-my-clues');await request('/animal-clues/'+clues.new.id,404,{token:otherToken});
 });
 await check('志愿申请、管理员拒绝、本人重提与批准后资格生效',async()=>{
  await go(user,'/volunteer/apply');await user.getByRole('checkbox',{name:/日常喂养/}).check();await user.getByLabel('申请说明',{exact:true}).fill(prefix+' 每周三可参与');await user.getByRole('button',{name:'提交志愿者申请 →',exact:true}).click();await user.getByRole('heading',{name:'申请已提交',exact:true}).waitFor();await snap(user,'08-volunteer-pending');
  await logIn(admin,names[1]);await go(admin,'/admin/volunteer-applications');await admin.locator('.review-item').filter({hasText:userId}).getByRole('button',{name:'查看并审核 →'}).click();await admin.getByRole('radio',{name:'拒绝申请'}).check();await admin.getByLabel('审核说明').fill('请补充可参与的时间');await admin.getByRole('button',{name:'确认拒绝',exact:true}).click();await admin.getByText('申请已拒绝，申请人可查看审核意见后重新申请。').waitFor();
  await user.getByRole('button',{name:'刷新申请状态',exact:true}).click();await user.getByRole('heading',{name:'请调整后重新申请',exact:true}).waitFor();await user.getByLabel('申请说明',{exact:true}).fill(prefix+' 每周三和周五下午可参与');await user.getByRole('button',{name:'重新提交申请 →',exact:true}).click();await user.getByRole('heading',{name:'申请已提交',exact:true}).waitFor();
  await admin.getByRole('button',{name:'刷新',exact:true}).click();await admin.locator('.review-item').filter({hasText:userId}).getByRole('button',{name:'查看并审核 →'}).click();await admin.getByLabel('审核说明').fill('可参与时段已核实');await snap(admin,'09-volunteer-review');await admin.getByRole('button',{name:'确认通过',exact:true}).click();await admin.getByText('申请已通过，对应志愿者资格已生效。').waitFor();
  await user.getByRole('button',{name:'刷新申请状态',exact:true}).click();await user.getByRole('heading',{name:'志愿者资格已生效',exact:true}).waitFor();await user.getByRole('link',{name:'线索核实',exact:true}).waitFor();
 });
 await check('#26 资格审核旧版本409：刷新确认且只写一次',async()=>{
  const otherId=String((await request('/auth/me',200,{token:otherToken})).userId);
  const application=await request('/volunteer-applications',201,{method:'POST',token:otherToken,body:{capabilities:['FEEDING'],reason:prefix+' qualification conflict'}});
  await request('/admin/volunteer-applications/'+application.id+'/review',403,{method:'POST',token:otherToken,body:{decision:'APPROVE',reason:'not authorized',version:0}});
  await go(admin,'/admin/volunteer-applications');await admin.getByRole('button',{name:'刷新',exact:true}).click();await admin.locator('.review-item').filter({hasText:'申请人 #'+otherId}).getByRole('button',{name:'查看并审核 →'}).click();await admin.getByLabel('审核说明').fill('界面仍保留旧版本');await admin.setViewportSize({width:375,height:812});assert.equal(await admin.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false,'mobile qualification detail overflow');await snap(admin,'28-mobile-qualification-detail');await admin.setViewportSize({width:1440,height:1000});
  await request('/admin/volunteer-applications/'+application.id+'/review',200,{method:'POST',token:adminToken,body:{decision:'REJECT',reason:'另一请求已审核',version:0}});
  let writes=0;const counter=req=>{if(req.method()==='POST'&&req.url().endsWith('/volunteer-applications/'+application.id+'/review'))writes++};admin.on('request',counter);
  const [conflict]=await Promise.all([admin.waitForResponse(r=>r.request().method()==='POST'&&r.url().endsWith('/volunteer-applications/'+application.id+'/review')),admin.getByRole('button',{name:'确认通过',exact:true}).click()]);assert.equal(conflict.status(),409);await admin.getByText('该申请已被处理或版本发生变化。列表已刷新，请重新选择，不会自动重试审核。',{exact:true}).waitFor();assert.equal(writes,1);admin.off('request',counter);await admin.getByRole('heading',{name:'暂时没有待审核申请',exact:true}).waitFor();await snap(admin,'25-volunteer-version-conflict');
 });
 await check('#26 审核队列读取失败可重试，不伪造业务成功',async()=>{
  await admin.route('**/api/v1/animal-clues*',route=>{
   const url=new URL(route.request().url());if(route.request().method()==='GET'&&url.pathname.endsWith('/animal-clues')&&url.searchParams.get('view')==='PENDING_APPROVAL')return route.fulfill({status:503,contentType:'application/json',body:JSON.stringify({code:'SERVICE_UNAVAILABLE',message:'验收：列表响应暂不可用',requestId:'issue26-list-response-fault'})});return route.continue();
  },{times:1});
  await go(admin,'/admin/clues');await admin.getByRole('alert').filter({hasText:'issue26-list-response-fault'}).waitFor();await snap(admin,'26-review-list-retry');
  const [response]=await Promise.all([admin.waitForResponse(r=>r.request().method()==='GET'&&new URL(r.url()).pathname.endsWith('/animal-clues')),admin.getByRole('button',{name:'重新加载',exact:true}).click()]);assert.equal(response.status(),200);await admin.getByRole('alert').waitFor({state:'hidden'});
 },'real-network-fault');
 await check('#26 附件读取失败阻止批准，恢复真实请求后可继续',async()=>{
  await go(user,'/reviews/clues');await selectClue(user,clues.image.id);await user.getByLabel('处理说明').fill('联调生成图片，核实为测试夹具');await submitReview(user);
  await admin.route('**/api/v1/media/'+mediaId,route=>route.fulfill({status:404,contentType:'application/json',body:JSON.stringify({code:'NOT_FOUND',message:'验收：附件响应不可用',requestId:'issue26-image-response-fault'})}),{times:1});
  await go(admin,'/admin/clues');await admin.getByRole('button',{name:'刷新',exact:true}).click();await selectClue(admin,clues.image.id);await admin.getByText('图片暂不可查看',{exact:true}).waitFor();assert.equal(await admin.getByRole('button',{name:'确认批准',exact:true}).isDisabled(),true);assert.equal((await request('/animal-clues/'+clues.image.id,200,{token:userToken})).status,'PENDING_APPROVAL');await snap(admin,'27-unreadable-image-protection');
  await admin.getByRole('button',{name:'关闭线索详情',exact:true}).click();await selectClue(admin,clues.image.id);await admin.locator('.private-image img').waitFor();assert.equal(await admin.getByRole('button',{name:'确认批准',exact:true}).isDisabled(),false);
 },'real-network-fault');
 await check('#26 真实带图审核、管理员批准及公开图片读取',async()=>{
  const mediaResponse=await api.get(base+'/api/v1/media/'+mediaId,{headers:{Authorization:'Bearer '+adminToken}});
  if(mediaResponse.status()!==200){assert.equal(mediaResponse.status(),404);await admin.getByText('图片暂不可查看',{exact:true}).waitFor();assert.equal(await admin.getByRole('button',{name:'确认批准',exact:true}).isDisabled(),true);blockers.push({issue:26,dependency:28,code:'REVIEWER_MEDIA_404',detail:'待批准线索的有权管理员无法读取附件，返回404；需D与B提供按业务对象授权读取'});await snap(admin,'23-review-image-blocked');}
  else {
   await admin.locator('.private-image img').waitFor();await snap(admin,'23-review-image-visible');
   await admin.getByLabel('动物种类').selectOption('CAT');await admin.getByLabel('档案名称').fill(prefix+' 图片档案');await admin.setViewportSize({width:375,height:812});assert.equal(await admin.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false,'mobile final approval detail overflow');await snap(admin,'29-mobile-final-approval');await admin.setViewportSize({width:1440,height:1000});
   const approved=admin.waitForResponse(r=>r.url().endsWith('/approve')&&r.request().method()==='POST');await admin.getByRole('button',{name:'确认批准',exact:true}).click();assert.equal((await approved).status(),200);
   assert.equal((await request('/animal-clues/'+clues.image.id,200,{token:userToken})).status,'CREATED_ANIMAL');
   const publicImage=await api.get(base+'/api/v1/media/'+mediaId);assert.equal(publicImage.status(),200);assert.ok((publicImage.headers()['content-type']||'').startsWith('image/'));await snap(admin,'24-image-approved');
  }
 });
 await check('志愿者新建建议与管理员批准建档分离',async()=>{
  await go(user,'/reviews/clues');await selectClue(user,clues.new.id);await user.getByLabel('处理说明').fill('已现场确认');await snap(user,'10-clue-review');await submitReview(user);assert.equal((await request('/animal-clues/'+clues.new.id,200,{token:userToken})).status,'PENDING_APPROVAL');
  await request('/admin/animal-clues/'+clues.new.id+'/approve',403,{method:'POST',token:userToken,body:{decision:'APPROVE_CREATE_ANIMAL',version:1,species:'CAT'}});
  await go(admin,'/admin/clues');await admin.getByRole('button',{name:'刷新',exact:true}).click();await selectClue(admin,clues.new.id);await admin.getByRole('button',{name:'确认批准',exact:true}).click();await admin.getByRole('alert').filter({hasText:'请明确选择动物种类'}).waitFor();await admin.getByLabel('动物种类').selectOption('CAT');await admin.getByRole('alert').filter({hasText:'请明确选择动物种类'}).waitFor({state:'hidden'});await admin.getByLabel('档案名称').fill(prefix+' 新档案');await snap(admin,'11-clue-approval');
  const response=admin.waitForResponse(r=>r.url().endsWith('/approve')&&r.request().method()==='POST');await admin.getByRole('button',{name:'确认批准',exact:true}).click();assert.equal((await response).status(),200);const current=await request('/animal-clues/'+clues.new.id,200,{token:userToken});assert.equal(current.status,'CREATED_ANIMAL');assert.equal((await request('/animals/'+current.animalId,200)).displayName,prefix+' 新档案');
 });
 await check('关联目标分页选择、精确int64提交与批准关联',async()=>{
  await user.getByRole('button',{name:'刷新',exact:true}).click();await selectClue(user,clues.link.id);await user.getByLabel('核实决定').selectOption('RECOMMEND_LINK_ANIMAL');const radio=user.locator('.target-option input').first();await radio.waitFor();const target=await radio.getAttribute('value');await radio.check();await submitReview(user);
  const before=await request('/animal-clues/'+clues.link.id,200,{token:userToken});assert.equal(String(before.targetAnimalId),target);
  await admin.getByRole('button',{name:'刷新',exact:true}).click();await selectClue(admin,clues.link.id);const response=admin.waitForResponse(r=>r.url().endsWith('/approve')&&r.request().method()==='POST');await admin.getByRole('button',{name:'确认批准',exact:true}).click();assert.equal((await response).status(),200);assert.equal(String((await request('/animal-clues/'+clues.link.id,200,{token:userToken})).animalId),target);
 });
 await check('补充、拒绝、失效三种核实分支及原因校验',async()=>{
  for(const [name,decision,status]of [['more','REQUEST_MORE_INFO','PENDING_SUPPLEMENT'],['reject','REJECT','REJECTED'],['expire','MARK_EXPIRED','EXPIRED']]){
   await user.getByRole('button',{name:'刷新',exact:true}).click();await selectClue(user,clues[name].id);await user.getByLabel('核实决定').selectOption(decision);await user.getByRole('button',{name:'保存核实决定',exact:true}).click();await user.getByRole('alert').filter({hasText:'请填写处理原因'}).waitFor();await user.getByLabel('处理说明').fill('现场核实处理原因');await submitReview(user);assert.equal((await request('/animal-clues/'+clues[name].id,200,{token:userToken})).status,status);
  }
 });
 await check('管理员退回与过期版本409不自动重放',async()=>{
  await user.getByRole('button',{name:'刷新',exact:true}).click();await selectClue(user,clues.return.id);await submitReview(user);await admin.getByRole('button',{name:'刷新',exact:true}).click();await selectClue(admin,clues.return.id);
  const current=await request('/animal-clues/'+clues.return.id,200,{token:adminToken});await request('/admin/animal-clues/'+clues.return.id+'/approve',200,{method:'POST',token:adminToken,body:{decision:'RETURN_FOR_REVIEW',reason:'再次核对',version:current.version}});
  let writes=0;const counter=r=>{if(r.url().includes('/approve')&&r.method()==='POST')writes++};admin.on('request',counter);await admin.getByLabel('动物种类').selectOption('CAT');const response=admin.waitForResponse(r=>r.url().endsWith('/approve')&&r.request().method()==='POST');await admin.getByRole('button',{name:'确认批准',exact:true}).click();assert.equal((await response).status(),409);await admin.getByText('记录已发生变化。列表已刷新，请重新选择并确认，不会自动重试。').waitFor();assert.equal(writes,1);admin.off('request',counter);await snap(admin,'12-version-conflict');
  await user.getByRole('button',{name:'刷新',exact:true}).click();await selectClue(user,clues.return.id);await user.getByLabel('核实决定').selectOption('REJECT');await user.getByLabel('处理说明').fill('再次核实后不满足建档条件');await submitReview(user);
 });
 await check('#25 真实区域与写入：响应丢失后幂等重试',async()=>{
  await go(user,'/clues/new');await user.getByLabel('发现区域').selectOption(area);await user.getByLabel('外观与现场情况').fill(prefix+' retry');let firstKey;let firstId;
  await user.route('**/api/v1/animal-clues',async route=>{if(route.request().method()!=='POST')return route.continue();firstKey=route.request().headers()['idempotency-key'];const response=await route.fetch();assert.equal(response.status(),201);firstId=String(decode(await response.text()).id);await route.abort('failed')},{times:1});
  await user.getByRole('button',{name:'提交线索',exact:true}).click();await user.getByRole('alert').waitFor();const response=user.waitForResponse(r=>r.url().endsWith('/animal-clues')&&r.request().method()==='POST');await user.getByRole('button',{name:'提交线索',exact:true}).click();const retried=await response;assert.equal(retried.status(),201);assert.equal(retried.request().headers()['idempotency-key'],firstKey);assert.equal(String(decode(await retried.text()).id),firstId);await user.waitForURL(u=>u.pathname==='/clues');assert.equal(sql("SELECT COUNT(*) FROM animal_clues WHERE reporter_id="+userId+" AND appearance='"+prefix+" retry';"),'1');await snap(user,'13-clue-submitted');
 },'real-network-fault');
 await check('375px主要页面无横向溢出、无脚本异常',async()=>{
  await user.setViewportSize({width:375,height:812});
  for(const [path,name]of [['/workspace','15-mobile-workspace'],['/volunteer/apply','16-mobile-volunteer'],['/clues','17-mobile-clues'],['/clues/new','18-mobile-create'],['/reviews/clues','19-mobile-review']]){await go(user,path);await user.locator('h1').waitFor();assert.equal(await user.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false,path+' overflow');await snap(user,name)}
  await guest.setViewportSize({width:375,height:812});await go(guest,'/animals');await guest.locator('.animal-card').first().waitFor();assert.equal(await guest.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false);await snap(guest,'21-mobile-animals');assert.deepEqual(errors,[]);
 });
})().catch(async e=>{console.error('FAIL',e.message.slice(0,900));process.exitCode=1;for(const [name,page]of [['user',user],['admin',admin],['guest',guest]])if(page){console.log(name,page.url(),(await page.locator('body').innerText().catch(()=>'' )).slice(-1400));await snap(page,'failure-'+name).catch(()=>{})}}).finally(async()=>{
 if(browser)await browser.close();if(child)child.kill();
 try{
  const list=names.map(n=>"'"+n+"'").join(',');const ids='SELECT id FROM users WHERE username IN ('+list+')';
  const keys=sql('SELECT object_key FROM media_files WHERE owner_id IN ('+ids+');').split('\n').filter(Boolean);
  for(const key of keys)execFileSync('docker',['exec',minioContainer,'sh','-c','mc alias set e2e http://localhost:9000 "$MINIO_ROOT_USER" "$MINIO_ROOT_PASSWORD" >/dev/null && mc rm "e2e/campus-media/$1"','sh',key],{stdio:'pipe',windowsHide:true});
  sql('START TRANSACTION; DELETE FROM media_bindings WHERE media_id IN (SELECT id FROM media_files WHERE owner_id IN ('+ids+')); DELETE FROM animal_clue_decisions WHERE clue_id IN (SELECT id FROM animal_clues WHERE reporter_id IN ('+ids+')); DELETE FROM animal_clues WHERE reporter_id IN ('+ids+'); DELETE FROM animals WHERE area_id='+area+'; DELETE FROM activity_areas WHERE id='+area+'; DELETE FROM volunteer_applications WHERE applicant_id IN ('+ids+'); DELETE FROM volunteer_capabilities WHERE user_id IN ('+ids+'); DELETE FROM audit_logs WHERE operator_id IN ('+ids+'); DELETE FROM notification_outbox WHERE recipient_id IN ('+ids+'); DELETE FROM idempotency_records WHERE user_id IN ('+ids+'); DELETE FROM media_files WHERE owner_id IN ('+ids+'); DELETE FROM auth_sessions WHERE user_id IN ('+ids+'); DELETE FROM user_roles WHERE user_id IN ('+ids+'); DELETE FROM users WHERE username IN ('+list+'); COMMIT;');console.log('CLEANUP temporary users, media objects and business fixtures removed');
 }catch(e){console.error('CLEANUP FAILED',e.message.slice(0,250));process.exitCode=1}
 fs.writeFileSync(evidence+'/results.json',JSON.stringify({timestamp:new Date().toISOString(),baseCommit:execFileSync('git',['rev-parse','HEAD'],{cwd,encoding:'utf8',windowsHide:true}).trim(),mainBaseline:execFileSync('git',['rev-parse','origin/main'],{cwd,encoding:'utf8',windowsHide:true}).trim(),mockEnabled:false,apiTarget,scopeIssues:[25,26],blockers,results,pageErrors:errors},null,2));console.log('RESULT',results.filter(r=>r.passed).length+'/'+results.length,'BLOCKERS',blockers.length);if(blockers.length&&!process.exitCode)process.exitCode=2;
});
