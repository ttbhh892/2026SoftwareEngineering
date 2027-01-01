const {spawn,execFileSync}=require('node:child_process');
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict');
const {randomUUID,randomBytes}=require('node:crypto');const {chromium}=require('playwright');
const cwd=path.resolve(__dirname,'..'),port=Number(process.env.E2E_COMMUNITY_PORT||5185),base='http://127.0.0.1:'+port;
const evidence=path.join(cwd,'.e2e-artifacts/community-latest');fs.mkdirSync(evidence,{recursive:true});
const config=path.join(evidence,'preview.config.mts');fs.writeFileSync(config,'import config from "../../vite.config.ts";\nexport default {...config,cacheDir:'+JSON.stringify(path.join(evidence,'.vite-cache'))+',server:{...config.server,host:"127.0.0.1",port:'+port+',strictPort:true}};');
const prefix='cweb_'+Date.now().toString(36)+'_'+randomBytes(2).toString('hex'),names=[prefix+'_owner',prefix+'_other',prefix+'_quota'];
const password='Community!'+randomBytes(12).toString('hex'),topic='日常'+randomBytes(4).toString('hex'),results=[],pageErrors=[];
let child,browser,owner,guest,other,api;let ownerToken,otherToken,quotaToken,postId;
const mysql=process.env.E2E_MYSQL_CONTAINER||'campus-animal-platform-mysql-core-1';
function sql(q){return execFileSync('docker',['exec','-i',mysql,'sh','-c','MYSQL_PWD="$MYSQL_PASSWORD" exec mysql -u"$MYSQL_USER" "$MYSQL_DATABASE" --default-character-set=utf8mb4 --batch --skip-column-names'],{input:q,encoding:'utf8',windowsHide:true}).trim()}
async function check(name,fn){try{await fn();results.push({name,passed:true});console.log('PASS',name)}catch(e){results.push({name,passed:false,error:e.message.slice(0,600)});throw e}}
async function request(method,uri,status,{token,body,key}={}){
 const response=await api.fetch(base+'/api/v1'+uri,{method,headers:{...(token?{Authorization:'Bearer '+token}:{}),...(body?{'Content-Type':'application/json'}:{}),...(key?{'Idempotency-Key':key}:{})},...(body?{data:JSON.stringify(body)}:{})});
 const text=await response.text();assert.equal(response.status(),status,uri+' '+text.slice(0,200));return text?JSON.parse(text):null;
}
async function go(page,uri){await page.evaluate(async uri=>{const {default:router}=await import('/src/router/index.ts');await router.push(uri)},uri)}
async function snap(page,name){await page.screenshot({path:evidence+'/'+name+'.png',fullPage:true})}
const input=content=>({postType:'UPDATE',content,topics:[topic],mediaIds:[],visibility:'PUBLIC'});
(async()=>{
 child=spawn(process.execPath,['node_modules/vite/bin/vite.js','--config',config],{cwd,env:{...process.env,VITE_USE_MOCKS:'false'},windowsHide:true,stdio:['ignore','pipe','pipe']});
 await new Promise((resolve,reject)=>{const timer=setTimeout(()=>reject(Error('Vite startup timeout')),20000);child.stdout.on('data',data=>{if(String(data).includes('Local:')){clearTimeout(timer);resolve()}});child.stderr.on('data',data=>process.stderr.write(data));child.on('exit',code=>{clearTimeout(timer);reject(Error('Vite exit '+code))})});
 const edge='C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe';browser=await chromium.launch({headless:true,executablePath:process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE||(fs.existsSync(edge)?edge:undefined)});
 owner=await browser.newPage({viewport:{width:1440,height:1000}});guest=await browser.newPage({viewport:{width:1440,height:1000}});other=await browser.newPage({viewport:{width:1440,height:1000}});api=owner.request;
 for(const page of [owner,guest,other]){page.setDefaultTimeout(20000);page.on('pageerror',e=>pageErrors.push(e.message))}
 await check('社区真实账号、公开查询及能力限制',async()=>{
  for(const name of names)await request('POST','/auth/register',201,{body:{username:name,nickname:'社区联调测试',password}});
  ownerToken=(await request('POST','/auth/login',200,{body:{username:names[0],password}})).accessToken;
  otherToken=(await request('POST','/auth/login',200,{body:{username:names[1],password}})).accessToken;
  quotaToken=(await request('POST','/auth/login',200,{body:{username:names[2],password}})).accessToken;
  const cap=await request('GET','/community/posts/capabilities',200);assert.equal(cap.publicText,true);assert.equal(cap.communityImages,false);assert.deepEqual(cap.referenceTypes,[]);
  await guest.goto(base+'/community');await guest.getByRole('heading',{name:'校园社区',exact:true}).waitFor();await snap(guest,'01-community');
 });
 await check('匿名发布入口跳转、真实登录返回表单与必填校验',async()=>{
  await owner.goto(base+'/community');await owner.getByRole('link',{name:'＋ 分享日常',exact:true}).click();await owner.waitForURL(u=>u.pathname==='/login');await owner.getByLabel('用户名').fill(names[0]);await owner.getByLabel('密码',{exact:true}).fill(password);await owner.getByRole('button',{name:'登录',exact:true}).click();await owner.waitForURL(u=>u.pathname==='/community/new');await owner.getByRole('button',{name:'发布分享',exact:true}).click();await owner.getByRole('alert').filter({hasText:'5000'}).waitFor();
 });
 await check('真实发布响应丢失后复用幂等键、不执行正文脚本',async()=>{
  const content=prefix+' 温暖日常 <script>window.__communityInjected=1</script>';await owner.getByLabel('分享内容').fill(content);await owner.getByLabel('话题').fill(topic);
  let firstKey,firstId;
  await owner.route('**/api/v1/community/posts',async route=>{if(route.request().method()!=='POST')return route.continue();firstKey=route.request().headers()['idempotency-key'];const response=await route.fetch();assert.equal(response.status(),201);firstId=(await response.json()).id;await route.abort('failed')},{times:1});
  await owner.getByRole('button',{name:'发布分享',exact:true}).click();await owner.getByRole('alert').waitFor();
  const [response]=await Promise.all([owner.waitForResponse(r=>r.url().endsWith('/community/posts')&&r.request().method()==='POST'),owner.getByRole('button',{name:'发布分享',exact:true}).click()]);
  assert.equal(response.status(),201);postId=(await response.json()).id;assert.equal(postId,firstId);assert.equal(response.request().headers()['idempotency-key'],firstKey);await owner.waitForURL(u=>u.pathname==='/community/'+postId);await owner.getByText(content,{exact:true}).waitFor();assert.equal(await owner.evaluate(()=>window.__communityInjected),undefined);await snap(owner,'02-post-detail');
 });
 await check('公开话题筛选与本人列表、刷新持久化',async()=>{
  await guest.goto(base+'/community/'+postId);await guest.getByText(prefix+' 温暖日常',{exact:false}).waitFor();await guest.locator('.soft-tag').click();await guest.waitForURL(u=>u.pathname==='/community'&&u.searchParams.get('topic')===topic);await guest.locator('.post-card').waitFor();assert.equal(await guest.getByLabel('筛选话题').inputValue(),topic);await snap(guest,'03-feed-with-post');await go(owner,'/community/mine');await owner.locator('.post-card').waitFor();await owner.reload();await owner.locator('.post-card').waitFor();
 });
 await check('旧版本409阻止继续提交、重新加载后编辑与历史',async()=>{
  await go(owner,'/community/'+postId);await owner.getByRole('link',{name:'编辑分享',exact:true}).click();await owner.getByLabel('分享内容').fill(prefix+' 本标签页修改');
  await request('PUT','/community/posts/'+postId,200,{token:ownerToken,body:{content:prefix+' 另一标签页修改',topics:[topic],version:0}});
  const [conflict]=await Promise.all([owner.waitForResponse(r=>r.url().endsWith('/community/posts/'+postId)&&r.request().method()==='PUT'),owner.getByRole('button',{name:'保存修改',exact:true}).click()]);assert.equal(conflict.status(),409);assert.equal(await owner.getByRole('button',{name:'保存修改',exact:true}).isDisabled(),true);await snap(owner,'04-version-conflict');
  await owner.getByRole('button',{name:'重新加载后再编辑',exact:true}).click();await owner.getByLabel('分享内容').fill(prefix+' 确认后的修改');await owner.getByRole('button',{name:'保存修改',exact:true}).click();await owner.waitForURL(u=>u.pathname==='/community/'+postId);await owner.getByText(prefix+' 确认后的修改',{exact:true}).waitFor();assert.equal((await request('GET','/community/posts/'+postId+'/history',200,{token:ownerToken})).total,3);
 });
 await check('越权修改删除、私有历史及未登录本人列表拒绝',async()=>{
  await request('PUT','/community/posts/'+postId,403,{token:otherToken,body:{content:'not owner',topics:[],version:2}});await request('DELETE','/community/posts/'+postId+'?version=2',403,{token:otherToken});await request('GET','/community/posts/'+postId+'/history',404,{token:otherToken});await request('GET','/community/posts?view=MINE',401);await request('POST','/community/posts',401,{body:input('anonymous'),key:randomUUID()});
  await other.goto(base+'/login');await other.getByLabel('用户名').fill(names[1]);await other.getByLabel('密码',{exact:true}).fill(password);await other.getByRole('button',{name:'登录',exact:true}).click();await other.waitForURL(u=>u.pathname==='/workspace');await go(other,'/community/'+postId+'/edit');await other.getByRole('alert').filter({hasText:'只能编辑本人的动态'}).waitFor();
 });
 await check('本人删除后公开列表详情不可读，历史保留',async()=>{
  await owner.getByRole('button',{name:'删除分享',exact:true}).click();await owner.getByRole('dialog').waitFor();await owner.getByRole('button',{name:'确认删除分享',exact:true}).click();await owner.waitForURL(u=>u.pathname==='/community/mine');await owner.getByText('已删除',{exact:true}).waitFor();await request('GET','/community/posts/'+postId,404);assert.equal((await request('GET','/community/posts?topic='+encodeURIComponent(topic),200)).total,0);await owner.getByRole('link',{name:'变更记录',exact:true}).click();await owner.getByRole('heading',{name:'删除分享',exact:true}).waitFor();assert.equal((await request('GET','/community/posts/'+postId+'/history',200,{token:ownerToken})).total,4);await snap(owner,'05-history');
 });
 await check('发布限流429、幂等重放不重复计数',async()=>{
  const firstKey=randomUUID(),body=input(prefix+' quota-0');const first=await request('POST','/community/posts',201,{token:quotaToken,body,key:firstKey});for(let i=1;i<5;i++)await request('POST','/community/posts',201,{token:quotaToken,body:input(prefix+' quota-'+i),key:randomUUID()});await request('POST','/community/posts',429,{token:quotaToken,body:input(prefix+' quota-sixth'),key:randomUUID()});assert.equal((await request('POST','/community/posts',201,{token:quotaToken,body,key:firstKey})).id,first.id);
 });
 await check('媒体、关联、受限范围和领养能力缺失不伪造成功',async()=>{
  for(const patch of [{mediaIds:[123]},{animalId:123},{visibility:'RELATED_VOLUNTEERS'},{postType:'ADOPTION_DIARY'}])await request('POST','/community/posts',503,{token:ownerToken,body:{...input(prefix+' unavailable'),...patch},key:randomUUID()});
 });
 await check('375px社区、发布、本人历史无溢出与脚本异常',async()=>{
  await owner.setViewportSize({width:375,height:812});for(const [uri,name]of [['/community/new','06-mobile-editor'],['/community/mine','07-mobile-mine'],['/community/'+postId+'/history','08-mobile-history']]){await go(owner,uri);await owner.locator('h1').waitFor();assert.equal(await owner.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false,uri);await snap(owner,name)}await guest.setViewportSize({width:375,height:812});await go(guest,'/community');await guest.locator('.post-card').first().waitFor();assert.equal(await guest.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false);await snap(guest,'09-mobile-feed');assert.deepEqual(pageErrors,[]);
 });
})().catch(async e=>{console.error('FAIL',e.message.slice(0,900));process.exitCode=1;for(const [name,page]of [['owner',owner],['guest',guest],['other',other]])if(page){console.log(name,page.url(),(await page.locator('body').innerText().catch(()=>'' )).slice(-1000));await snap(page,'failure-'+name).catch(()=>{})}}).finally(async()=>{
 if(browser)await browser.close();if(child)child.kill();
 try{const list=names.map(n=>"'"+n+"'").join(','),ids='SELECT id FROM users WHERE username IN ('+list+')';sql('START TRANSACTION; DELETE FROM community_post_history WHERE post_id IN (SELECT id FROM community_posts WHERE author_id IN ('+ids+')); DELETE FROM community_posts WHERE author_id IN ('+ids+'); DELETE FROM audit_logs WHERE operator_id IN ('+ids+'); DELETE FROM notification_outbox WHERE recipient_id IN ('+ids+'); DELETE FROM idempotency_records WHERE user_id IN ('+ids+'); DELETE FROM auth_sessions WHERE user_id IN ('+ids+'); DELETE FROM user_roles WHERE user_id IN ('+ids+'); DELETE FROM users WHERE username IN ('+list+'); COMMIT;');console.log('CLEANUP community test accounts, posts, histories and events removed')}catch(e){console.error('CLEANUP FAILED',e.message.slice(0,250));process.exitCode=1}
 fs.writeFileSync(evidence+'/results.json',JSON.stringify({timestamp:new Date().toISOString(),scopeIssue:51,mockEnabled:false,results,pageErrors},null,2));console.log('RESULT',results.filter(r=>r.passed).length+'/'+results.length);
});
