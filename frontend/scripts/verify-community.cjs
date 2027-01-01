const {spawn,execFileSync}=require('node:child_process');
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const {randomUUID,randomBytes}=require('node:crypto');const {chromium}=require('playwright');
const cwd=path.resolve(__dirname,'..'),port=Number(process.env.E2E_COMMUNITY_PORT||5185),base='http://127.0.0.1:'+port;
const evidence=path.join(cwd,'.e2e-artifacts/community-main-aligned');fs.mkdirSync(evidence,{recursive:true});
const config=path.join(evidence,'preview.config.mts');fs.writeFileSync(config,'import config from "../../vite.config.ts";\nexport default {...config,cacheDir:'+JSON.stringify(path.join(evidence,'.vite-cache'))+',server:{...config.server,host:"127.0.0.1",port:'+port+',strictPort:true}};');
const prefix='cweb_'+Date.now().toString(36)+'_'+randomBytes(2).toString('hex'),names=[prefix+'_owner',prefix+'_other',prefix+'_quota'];
const password='Community!'+randomBytes(12).toString('hex'),topic='日常'+randomBytes(4).toString('hex'),results=[],pageErrors=[];let currentKind="real-dependency-guard";
let child,browser,owner,guest,other,api;let ownerToken,otherToken,quotaToken,postId;
const mysql=process.env.E2E_MYSQL_CONTAINER||'campus-animal-platform-mysql-core-1';
function sql(q){return execFileSync('docker',['exec','-i',...(process.env.E2E_MYSQL_DATABASE?['-e','MYSQL_DATABASE='+process.env.E2E_MYSQL_DATABASE]:[]),mysql,'sh','-c','MYSQL_PWD="$MYSQL_PASSWORD" exec mysql -u"$MYSQL_USER" "$MYSQL_DATABASE" --default-character-set=utf8mb4 --batch --skip-column-names'],{input:q,encoding:'utf8',windowsHide:true}).trim()}
async function check(name,fn){try{await fn();results.push({name,kind:currentKind,passed:true});console.log('PASS',name)}catch(e){results.push({name,kind:currentKind,passed:false,error:e.message.slice(0,600)});throw e}}
async function request(method,uri,status,{token,body,key}={}){
 const response=await api.fetch(base+'/api/v1'+uri,{method,headers:{...(token?{Authorization:'Bearer '+token}:{}),...(body?{'Content-Type':'application/json'}:{}),...(key?{'Idempotency-Key':key}:{})},...(body?{data:JSON.stringify(body)}:{})});
 const text=await response.text();assert.equal(response.status(),status,uri+' '+text.slice(0,200));return text?JSON.parse(text):null;
}
async function go(page,uri){await page.evaluate(async uri=>{const {default:router}=await import('/src/router/index.ts');await router.push(uri)},uri)}
async function snap(page,name){await page.screenshot({path:evidence+'/'+name+'.png',fullPage:true})}
(async()=>{
 child=spawn(process.execPath,['node_modules/vite/bin/vite.js','--config',config],{cwd,env:{...process.env,VITE_USE_MOCKS:'false'},windowsHide:true,stdio:['ignore','pipe','pipe']});
 await new Promise((resolve,reject)=>{const timer=setTimeout(()=>reject(Error('Vite startup timeout')),20000);child.stdout.on('data',data=>{if(String(data).includes('Local:')){clearTimeout(timer);resolve()}});child.stderr.on('data',data=>process.stderr.write(data));child.on('exit',code=>{clearTimeout(timer);reject(Error('Vite exit '+code))})});
 const edge='C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe';browser=await chromium.launch({headless:true,executablePath:process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE||(fs.existsSync(edge)?edge:undefined)});
 owner=await browser.newPage({viewport:{width:1440,height:1000}});guest=await browser.newPage({viewport:{width:1440,height:1000}});api=owner.request;
 for(const page of [owner,guest]){page.setDefaultTimeout(15000);page.on('pageerror',e=>pageErrors.push(e.message))}
 let actorId;
 await check('真实后端声明依赖缺失，不开放无动物发布',async()=>{
  const cap=await request('GET','/community/posts/capabilities',200);assert.equal(cap.publicText,false);assert.equal(cap.communityImages,false);assert.deepEqual(cap.referenceTypes,[]);
  actorId=(await request('POST','/auth/register',201,{body:{username:names[0],nickname:'社区验收临时账号',password}})).id;
  ownerToken=(await request('POST','/auth/login',200,{body:{username:names[0],password}})).accessToken;
  const missing={postType:'UPDATE',content:'按main必须关联动物',topics:[],mediaIds:[],visibility:'PUBLIC'};
  await request('POST','/community/posts',400,{token:ownerToken,body:missing,key:randomUUID()});
  await request('POST','/community/posts',503,{token:ownerToken,body:{...missing,animalId:1000001},key:randomUUID()});
  await request('PUT','/community/animal-follows/1000001',503,{token:ownerToken});
  assert.equal(sql('SELECT COUNT(*) FROM community_posts WHERE author_id='+actorId+';'),'0');
 });
 await check('真实匿名与关注筛选授权',async()=>{
  await request('GET','/community/posts?followedAnimals=true',401);await request('GET','/community/reference-options?type=ANIMAL',401);
  await guest.goto(base+'/community');await guest.getByRole('heading',{name:'校园社区',exact:true}).waitFor();await guest.getByRole('link',{name:'＋ 分享日常',exact:true}).click();await guest.waitForURL(u=>u.pathname==='/login');
 });
 await check('真实页面在动物/媒体未接通时禁用发布和上传',async()=>{
  await owner.goto(base+'/login');await owner.getByLabel('用户名').fill(names[0]);await owner.getByLabel('密码',{exact:true}).fill(password);await owner.getByRole('button',{name:'登录',exact:true}).click();await owner.waitForURL(u=>u.pathname==='/workspace');await go(owner,'/community/new');
  await owner.getByText('关联动物服务尚未接通，暂时无法发布。',{exact:true}).waitFor();assert.equal(await owner.getByRole('button',{name:'发布分享',exact:true}).isDisabled(),true);assert.equal(await owner.getByLabel('上传社区图片').isDisabled(),true);await snap(owner,'01-real-dependency-guard');
 });
 // The remaining cases intercept ONLY this browser page. They prove C's interface/UI behavior,
 // NOT B/D integration. No contract fixture is installed in the production application.
 currentKind='contract-double';
 let fixturePost,forceConflict=false,lastCreate,lastEdit,lastList,uploadPurpose,following=[];
 const cap={publicText:true,communityImages:true,referenceTypes:['ANIMAL','RESCUE','ADOPTION'],visibilities:['PUBLIC'],adoptionDiary:false,maxContentLength:5000,publishPerMinute:5};
 const page=(items,u)=>({items,page:Number(u.searchParams.get('page')||0),size:Number(u.searchParams.get('size')||12),total:items.length});
 await owner.route('**/api/v1/**',async route=>{
  const req=route.request(),u=new URL(req.url()),uri=u.pathname.replace('/api/v1',''),method=req.method();
  const answer=(status,data)=>route.fulfill({status,contentType:'application/json',body:JSON.stringify(data)});
  if(uri==='/media'&&method==='POST'){uploadPurpose=req.postData();return answer(201,{id:901,status:'READY'})}
  if(uri==='/media/901')return route.fulfill({status:200,contentType:'image/png',body:Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jBM0AAAAASUVORK5CYII=','base64')});
  if(!uri.startsWith('/community'))return route.continue();
  if(uri.endsWith('/capabilities'))return answer(200,cap);
  if(uri==='/community/reference-options'){const type=u.searchParams.get('type');return answer(200,page([{type,id:type==='ANIMAL'?1000001:type==='RESCUE'?7:8,animalId:1000001,label:type==='ANIMAL'?'阳光小橘':type==='RESCUE'?'公开救助摘要':'公开领养摘要'}],u))}
  if(uri==='/community/animal-follows')return answer(200,page(following,u));
  if(uri.startsWith('/community/animal-follows/')){following=method==='PUT'?[{animalId:1000001,createdAt:new Date().toISOString()}]:[];return answer(200,{animalId:1000001,followed:method==='PUT'})}
  if(uri==='/community/posts'&&method==='POST'){
   lastCreate=req.postDataJSON();fixturePost={...lastCreate,id:501,authorId:actorId,status:'VISIBLE',version:0,referenceType:lastCreate.rescueEventId?'RESCUE':'ANIMAL',referenceId:lastCreate.rescueEventId||lastCreate.animalId,createdAt:new Date().toISOString(),updatedAt:new Date().toISOString()};return answer(201,{id:501});
  }
  if(uri==='/community/posts'){lastList=u;return answer(200,page(fixturePost&&fixturePost.status==='VISIBLE'&&(!u.searchParams.get('followedAnimals')||u.searchParams.get('followedAnimals')==='false'||following.length)?[fixturePost]:[],u))}
  if(uri==='/community/posts/501/history')return answer(200,page([{action:'EDIT',content:fixturePost.content,topics:fixturePost.topics,mediaIds:fixturePost.mediaIds,status:fixturePost.status,version:fixturePost.version,createdAt:fixturePost.updatedAt}],u));
  if(uri==='/community/posts/501'&&method==='PUT'){
   if(forceConflict)return answer(409,{code:'STATE_CONFLICT',message:'动态已被修改，请刷新',requestId:'contract-conflict'});
   lastEdit=req.postDataJSON();fixturePost={...fixturePost,...lastEdit,version:fixturePost.version+1,referenceType:lastEdit.clearExtraReference?'ANIMAL':fixturePost.referenceType,referenceId:lastEdit.clearExtraReference?lastEdit.animalId:fixturePost.referenceId};return answer(200,{id:501,status:'VISIBLE',version:fixturePost.version});
  }
  if(uri==='/community/posts/501'&&method==='DELETE'){fixturePost.status='DELETED';return answer(200,{id:501,status:'DELETED',version:fixturePost.version+1})}
  if(uri==='/community/posts/501')return answer(200,fixturePost);
  return answer(404,{code:'NOT_FOUND',message:'契约夹具未配置',requestId:'contract-fixture'});
 });
 await check('契约页面：必选动物、真实字段的图片和救助关联提交',async()=>{
  await go(owner,'/community');await go(owner,'/community/new');await owner.getByLabel('关联动物',{exact:true}).selectOption('1000001');await owner.getByLabel('补充关联',{exact:false}).selectOption('RESCUE');await owner.getByLabel('救助事件',{exact:true}).selectOption('7');await owner.getByLabel('分享内容').fill(prefix+' 温暖日常');
  await owner.getByLabel('上传社区图片').setInputFiles({name:'cat.png',mimeType:'image/png',buffer:Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jBM0AAAAASUVORK5CYII=','base64')});await owner.getByRole('button',{name:'移除图片 901',exact:true}).waitFor();await owner.getByRole('button',{name:'发布分享',exact:true}).click();await owner.waitForURL(u=>u.pathname==='/community/501');
  assert.equal(String(lastCreate.animalId),'1000001');assert.equal(String(lastCreate.rescueEventId),'7');assert.deepEqual(lastCreate.mediaIds,[901]);assert.ok(uploadPurpose.includes('COMMUNITY_POST'));await snap(owner,'02-contract-post-detail');
 });
 await check('契约页面：编辑保留原关联、移除图片并取消补充关联',async()=>{
  await owner.getByRole('link',{name:'编辑分享',exact:true}).click();await owner.getByLabel('救助事件',{exact:true}).waitFor();assert.equal(await owner.getByLabel('救助事件',{exact:true}).inputValue(),'7');await owner.getByLabel('补充关联',{exact:false}).selectOption('NONE');await owner.getByRole('button',{name:'移除图片 901',exact:true}).click();await owner.getByLabel('分享内容').fill(prefix+' 已编辑');await owner.getByRole('button',{name:'保存修改',exact:true}).click();await owner.waitForURL(u=>u.pathname==='/community/501');assert.deepEqual(lastEdit.mediaIds,[]);assert.equal(lastEdit.clearExtraReference,true);assert.equal(lastEdit.version,0);
 });
 await check('契约页面：409停止重试并要求重新加载',async()=>{
  await owner.getByRole('link',{name:'编辑分享',exact:true}).click();await owner.getByLabel('分享内容').fill(prefix+' 冲突编辑');forceConflict=true;await owner.getByRole('button',{name:'保存修改',exact:true}).click();await owner.getByRole('button',{name:'重新加载后再编辑',exact:true}).waitFor();assert.equal(await owner.getByRole('button',{name:'保存修改',exact:true}).isDisabled(),true);await snap(owner,'03-contract-conflict');forceConflict=false;
 });
 await check('契约页面：关注与取消关注、只看关注筛选',async()=>{
  await go(owner,'/community/follows');await owner.getByLabel('关注动物',{exact:true}).selectOption('1000001');await owner.getByRole('button',{name:'关注动物',exact:true}).click();await owner.getByRole('button',{name:'取消关注',exact:true}).waitFor();await go(owner,'/community');await owner.getByLabel('只看关注动物').check();await owner.getByRole('link',{name:'查看分享 →',exact:true}).waitFor();assert.equal(lastList.searchParams.get('followedAnimals'),'true');await go(owner,'/community/follows');await owner.getByRole('button',{name:'取消关注',exact:true}).click();await owner.getByText('暂时没有关注的动物',{exact:true}).waitFor();
 });
 await check('契约页面：375px发布、关注和信息流无横向溢出',async()=>{
  await owner.setViewportSize({width:375,height:860});for(const [uri,name] of [['/community/new','04-contract-mobile-editor'],['/community/follows','05-contract-mobile-follows'],['/community','06-contract-mobile-feed']]){await go(owner,uri);await owner.waitForTimeout(200);assert.ok(await owner.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),uri);await snap(owner,name)}assert.deepEqual(pageErrors,[]);
 });
})().catch(e=>{console.error(e.stack);process.exitCode=1}).finally(async()=>{
 if(browser)await browser.close();if(child)child.kill();
 try{const list=names.map(n=>"'"+n+"'").join(',');const ids=sql('SELECT id FROM users WHERE username IN ('+list+');').split('\n').filter(Boolean).join(',');if(ids)sql('START TRANSACTION; DELETE FROM animal_follows WHERE user_id IN ('+ids+'); DELETE FROM community_post_history WHERE post_id IN (SELECT id FROM community_posts WHERE author_id IN ('+ids+')); DELETE FROM community_posts WHERE author_id IN ('+ids+'); DELETE FROM audit_logs WHERE operator_id IN ('+ids+'); DELETE FROM notification_outbox WHERE recipient_id IN ('+ids+'); DELETE FROM idempotency_records WHERE user_id IN ('+ids+'); DELETE FROM auth_sessions WHERE user_id IN ('+ids+'); DELETE FROM user_roles WHERE user_id IN ('+ids+'); DELETE FROM users WHERE username IN ('+list+'); COMMIT;');console.log('CLEANUP temporary test account removed')}catch(e){console.error('CLEANUP FAILED',e.message.slice(0,200));process.exitCode=1}
 fs.writeFileSync(evidence+'/results.json',JSON.stringify({timestamp:new Date().toISOString(),specBaseline:'28b57c470fbe7a2507b6edac3d3936c366127ac3',scopeIssue:51,productionMocks:false,externalIntegrationCompleted:false,note:'Real backend dependency guards and isolated browser contract doubles are reported separately. No claim of B/D real integration.',results,pageErrors},null,2));console.log('RESULT',results.filter(r=>r.passed).length+'/'+results.length);
});
