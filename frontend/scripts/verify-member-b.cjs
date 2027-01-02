const assert = require('node:assert/strict')
const { execFileSync } = require('node:child_process')
const { randomInt, randomUUID } = require('node:crypto')
const fs = require('node:fs/promises')
const path = require('node:path')
const { chromium, request } = require('playwright')

const root = path.resolve(__dirname, '..')
const evidence = path.join(root, '.e2e-artifacts', 'member-b-76-77-40', process.env.E2E_BROWSER_NAME || 'chromium')
const frontend = 'http://127.0.0.1:15192'
const backend = 'http://127.0.0.1:18092'
const prefix = 'be2e_' + randomUUID().slice(0, 8)
const password = 'LocalAcceptance!' + randomUUID()
const results = []
const pageErrors = []

// Accounts are registered through the API. SQL only grants fixture roles and creates fixture animals
// in the isolated browser database. All acceptance actions use the real application.
function sql(statement) {
  assert.ok(process.env.E2E_MYSQL_EXECUTABLE, 'Set E2E_MYSQL_EXECUTABLE for the isolated browser database')
  execFileSync(process.env.E2E_MYSQL_EXECUTABLE, [
    '--no-defaults', '-h', '127.0.0.1', '-P', '13392', '-u', 'campus_test',
    '--default-character-set=utf8mb4', 'campus_browser'
  ], { input: statement, windowsHide: true, env: { ...process.env, MYSQL_PWD: process.env.E2E_MYSQL_PASSWORD } })
}

async function call(api, method, route, status, data, token) {
  const headers = { 'Idempotency-Key': randomUUID() }
  if (token) headers.Authorization = 'Bearer ' + token
  const response = await api.fetch('/api/v1' + route, { method, data, headers })
  assert.equal(response.status(), status, route + ' ' + await response.text())
  return response.json()
}

async function register(api, name, role, capability) {
  const username = prefix + '_' + name
  const body = { username, password, nickname: name }
  const { id } = await call(api, 'POST', '/auth/register', 201, body)
  if (role) sql('INSERT INTO user_roles(user_id,role_id) SELECT ' + id + ",id FROM roles WHERE code='" + role + "';")
  if (capability) sql('INSERT INTO volunteer_capabilities(user_id,capability) VALUES (' + id + ",'" + capability + "');")
  const { accessToken } = await call(api, 'POST', '/auth/login', 200, body)
  return { id, username, accessToken }
}

async function login(browser, actor, viewport) {
  const page = await browser.newPage({ viewport })
  page.setDefaultTimeout(12000)
  page.on('pageerror', error => pageErrors.push(error.message))
  await page.goto(frontend + '/login')
  await page.getByLabel('用户名').fill(actor.username)
  await page.getByLabel('密码', { exact: true }).fill(password)
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await page.waitForURL('**/workspace')
  return page
}

const button = (page, name) => page.getByRole('button', { name, exact: true })
const pick = (page, name) => page.getByLabel(name, { exact: true })
const content = page => page.getByRole('textbox', { name: /分享内容/ })

async function selectReference(page, label, query, id) {
  await pick(page, '搜索' + label).fill(String(query))
  await pick(page, '搜索' + label).press('Enter')
  await pick(page, label).locator('option[value="' + id + '"]').waitFor({ state: 'attached' })
  await pick(page, label).selectOption(String(id))
}

async function screenshot(page, name) {
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'Horizontal overflow in ' + name)
  await page.screenshot({ path: path.join(evidence, name + '.png'), fullPage: true })
}

async function check(name, run) {
  try {
    await run()
    results.push({ name, passed: true })
    console.log('PASS ' + name)
  } catch (error) {
    results.push({ name, passed: false, error: error.message })
    throw error
  }
}

async function run() {
  await fs.mkdir(evidence, { recursive: true })
  process.env.VITE_USE_MOCKS = 'false'
  const { createServer } = await import('vite')
  const server = await createServer({
    root,
    server: { host: '127.0.0.1', port: 15192, strictPort: true, proxy: { '/api': { target: backend, changeOrigin: true } } },
  })
  let browser
  let api
  try {
    await server.listen()
    browser = await chromium.launch({ executablePath: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE })
    api = await request.newContext({ baseURL: frontend })
    const author = await register(api, 'author')
    const owner = await register(api, 'owner', 'VOLUNTEER', 'TRANSPORT')
    const volunteer = await register(api, 'helper', 'VOLUNTEER', 'TRANSPORT')
    const admin = await register(api, 'admin', 'ADMIN')
    const area = randomInt(10000000, 90000000)
    const animal = randomInt(100000000, 900000000)
    sql("INSERT INTO activity_areas (id,public_name) VALUES (" + area + ",'验收区域'); INSERT INTO animals(id,area_id,display_name,species,appearance,status,created_at,updated_at) VALUES (" +
      animal + ',' + area + ",'" + prefix + "公开动物','CAT','fixture','NORMAL',NOW(3),NOW(3));")
    const event = await call(api, 'POST', '/rescue-cases', 201, {
      animalId: animal, urgency: 'HIGH', summary: 'fixture-private-summary'
    }, owner.accessToken)
    const community = await login(browser, author, { width: 1360, height: 900 })

    await check('#76 real animal picker, publish, follow, filter and unfollow', async () => {
      await community.goto(frontend + '/community/new')
      await selectReference(community, '关联动物', prefix, animal)
      await content(community).fill(prefix + ' 公开动物分享')
      await button(community, '发布分享').click()
      await community.waitForURL(/\/community\/\d+$/)
      const post = community.url().split('/').at(-1)
      const detail = await call(api, 'GET', '/community/posts/' + post, 200)
      assert.equal(detail.referenceType, 'ANIMAL')
      assert.equal(String(detail.animalId), String(animal))
      await community.goto(frontend + '/community/follows')
      await selectReference(community, '关注动物', prefix, animal)
      await button(community, '关注动物').click()
      await button(community, '取消关注').waitFor()
      await call(api, 'PUT', '/community/animal-follows/' + animal, 200, undefined, author.accessToken)
      assert.equal((await call(api, 'GET', '/community/animal-follows', 200, undefined, author.accessToken)).total, 1)
      await community.goto(frontend + '/community')
      const filtered = community.waitForResponse(response => response.url().includes('followedAnimals=true') && response.ok())
      await pick(community, '只看关注动物').check()
      await filtered
      await community.getByText(prefix + ' 公开动物分享', { exact: true }).waitFor()
      await screenshot(community, '01-76-followed-feed')
      await community.goto(frontend + '/community/follows')
      await button(community, '取消关注').click()
      await community.getByText('暂时没有关注的动物', { exact: true }).waitFor()
    })

    await check('#77 real rescue picker, publish, edit and clear association on mobile', async () => {
      await community.setViewportSize({ width: 375, height: 860 })
      await community.goto(frontend + '/community/new')
      await selectReference(community, '关联动物', prefix, animal)
      await community.getByLabel('补充关联').selectOption('RESCUE')
      await selectReference(community, '救助事件', event.id, event.id)
      await content(community).fill(prefix + ' 救助分享')
      await screenshot(community, '02-77-mobile-editor')
      await button(community, '发布分享').click()
      await community.waitForURL(/\/community\/\d+$/)
      const post = community.url().split('/').at(-1)
      const read = () => call(api, 'GET', '/community/posts/' + post, 200)
      assert.equal(String((await read()).referenceId), String(event.id))
      assert.doesNotMatch(await community.locator('main').innerText(), /fixture-private-summary/)
      await community.getByRole('link', { name: '编辑分享', exact: true }).click()
      await content(community).fill(prefix + ' 已编辑救助分享')
      await button(community, '保存修改').click()
      await community.waitForURL('**/community/' + post)
      assert.equal((await read()).referenceType, 'RESCUE')
      await community.getByRole('link', { name: '编辑分享', exact: true }).click()
      await community.getByLabel('补充关联').selectOption('NONE')
      await button(community, '保存修改').click()
      await community.waitForURL('**/community/' + post)
      assert.equal((await read()).referenceType, 'ANIMAL')
    })

    await check('#40 create, claim, start, leave, assign, resume and reload on mobile', async () => {
      const ownerPage = await login(browser, owner, { width: 1360, height: 900 })
      const volunteerPage = await login(browser, volunteer, { width: 375, height: 860 })
      const adminPage = await login(browser, admin, { width: 1360, height: 900 })
      const casePage = frontend + '/rescue/cases/' + event.id
      const taskBoard = page => page.getByRole('region', { name: '救助子任务' })
      await ownerPage.goto(casePage)
      const deadline = new Date(Date.now() + 86400000)
      const local = new Date(deadline.getTime() - deadline.getTimezoneOffset() * 60000).toISOString().slice(0, 16)
      await pick(ownerPage, '截止时间').fill(local)
      await ownerPage.getByLabel('任务目标', { exact: false }).fill('仅授权任务人员可见的演示目标')
      await button(ownerPage, '创建子任务').click()
      await ownerPage.getByText('子任务已创建', { exact: true }).waitFor()
      await volunteerPage.goto(casePage)
      await button(volunteerPage, '认领任务').click()
      await volunteerPage.getByText('已加入子任务', { exact: true }).waitFor()
      await button(volunteerPage, '开始执行').click()
      await pick(volunteerPage, '操作说明').fill('已到集合点')
      await button(volunteerPage, '确认开始执行').click()
      await taskBoard(volunteerPage).getByRole('heading', { name: '运输 · 执行中' }).waitFor()
      await button(volunteerPage, '退出任务').click()
      await pick(volunteerPage, '操作说明').fill('演示退出原因')
      await button(volunteerPage, '确认退出任务').click()
      await taskBoard(volunteerPage).getByRole('heading', { name: '运输 · 已暂停' }).waitFor()
      await volunteerPage.reload()
      await pick(volunteerPage, '我参与过的任务').check()
      await button(volunteerPage, '任务详情与参与历史').click()
      await taskBoard(volunteerPage).getByText(/退出 · 演示退出原因/).waitFor()
      assert.equal(await taskBoard(volunteerPage).getByText('仅授权任务人员可见的演示目标', { exact: true }).count(), 0)
      await screenshot(volunteerPage, '03-40-mobile-own-history')
      await adminPage.goto(casePage)
      await button(adminPage, '安排接手').click()
      await pick(adminPage, '接手志愿者编号').fill(String(owner.id))
      await pick(adminPage, '操作说明').fill('由事件负责人接手')
      await button(adminPage, '确认安排接手').click()
      await adminPage.getByText('接手人已安排，任务仍处于暂停状态', { exact: true }).waitFor()
      await screenshot(adminPage, '04-40-admin-assignment')
      await button(adminPage, '恢复执行').click()
      await pick(adminPage, '操作说明').fill('接手人就绪')
      await button(adminPage, '确认恢复执行').click()
      await taskBoard(adminPage).getByRole('heading', { name: '运输 · 执行中' }).waitFor()
      await adminPage.reload()
      await taskBoard(adminPage).getByRole('heading', { name: '运输 · 执行中' }).waitFor()
    })
    await check('#43 real resource request, approval, pickup, return and history after reload', async () => {
      const applicantPage = await login(browser, owner, { width: 375, height: 860 })
      const reviewerPage = await login(browser, admin, { width: 1360, height: 900 })
      const casePage = frontend + '/rescue/cases/' + event.id
      const panel = page => page.getByRole('region', { name: '救助资源' })
      await applicantPage.goto(casePage)
      await panel(applicantPage).getByRole('combobox').selectOption('CAGE')
      await pick(applicantPage, '资源用途或费用说明').fill('借用一件转运笼具')
      await button(applicantPage, '提交资源申请').click()
      await applicantPage.getByText('资源申请已提交', { exact: true }).waitFor()
      await reviewerPage.goto(casePage)
      await button(reviewerPage, '资源详情与记录').click()
      await button(reviewerPage, '批准').click()
      await pick(reviewerPage, '资源操作说明').fill('批准一件')
      await button(reviewerPage, '确认批准').click()
      await panel(reviewerPage).getByRole('heading', { name: '笼具 · 已批准' }).waitFor()
      await applicantPage.reload()
      await button(applicantPage, '资源详情与记录').click()
      await button(applicantPage, '领用').click()
      await pick(applicantPage, '资源操作说明').fill('笼具已领用')
      await button(applicantPage, '确认领用').click()
      await button(applicantPage, '归还').waitFor()
      await button(applicantPage, '归还').click()
      await pick(applicantPage, '资源操作说明').fill('笼具已清洁并归还')
      await button(applicantPage, '确认归还').click()
      await panel(applicantPage).getByRole('heading', { name: '笼具 · 已结算' }).waitFor()
      await applicantPage.reload()
      await button(applicantPage, '资源详情与记录').click()
      await panel(applicantPage).getByText(/归还 · 1 · 笼具已清洁并归还/).waitFor()
      await screenshot(applicantPage, '05-43-mobile-resource-history')
    })
    assert.deepEqual(pageErrors, [])
  } finally {
    await fs.writeFile(path.join(evidence, 'results.json'), JSON.stringify({ realBackend: true, results, pageErrors }, null, 2) + '\n')
    await api?.dispose()
    await browser?.close()
    await server.close()
  }
}
run().catch(error => { console.error(error); process.exitCode = 1 })
