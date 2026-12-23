const fs = require('node:fs');
const path = require('node:path');

const STATUS_LABELS = ['blocked', 'ready'];
const START = '<!-- managed-issue-dependencies:start -->';
const END = '<!-- managed-issue-dependencies:end -->';

function validatePlan(plan, repository) {
  if (plan.schemaVersion !== 1 || plan.repository !== repository || !Array.isArray(plan.issues)) {
    throw new Error('Invalid issue plan or repository mismatch');
  }
  const entries = new Map();
  const codes = new Set();
  for (const task of plan.issues) {
    if (!Number.isSafeInteger(task.number) || task.number <= 0 || entries.has(task.number)
        || !/^UC\d{2}-\d{2}$/.test(task.code) || codes.has(task.code)
        || !task.title.startsWith(`[${task.code}] `) || !Array.isArray(task.dependsOn)
        || new Set(task.dependsOn).size !== task.dependsOn.length) {
      throw new Error(`Invalid or duplicate task: ${task.number}`);
    }
    entries.set(task.number, task);
    codes.add(task.code);
  }
  const visiting = new Set();
  const visited = new Set();
  function visit(number) {
    if (visiting.has(number)) throw new Error(`Dependency cycle at #${number}`);
    if (visited.has(number)) return;
    const task = entries.get(number);
    if (!task) throw new Error(`Unknown dependency #${number}`);
    visiting.add(number);
    for (const dependency of task.dependsOn) visit(dependency);
    visiting.delete(number);
    visited.add(number);
  }
  for (const number of entries.keys()) visit(number);
  return entries;
}

function isComplete(issue) {
  return issue?.state === 'closed' && issue.state_reason === 'completed';
}

function evaluate(task, issue, byNumber) {
  const waiting = task.dependsOn.filter(number => !isComplete(byNumber.get(number)));
  return { status: issue.state === 'open' ? (waiting.length ? 'blocked' : 'ready') : null, waiting };
}

function dependencyBlock(task, byNumber) {
  const lines = [START, '## 自动依赖状态', '',
    `任务编号：\`${task.code}\`；负责人：${task.owner}；阶段：${task.phase}。`, '',
    '以下依赖由 `.github/issue-plan.json` 管理；必须全部以“完成”关闭才解除阻塞。'];
  if (task.dependsOn.length === 0) lines.push('', '无前置任务。');
  for (const number of task.dependsOn) {
    lines.push(`- [${isComplete(byNumber.get(number)) ? 'x' : ' '}] #${number}`);
  }
  lines.push('', '`blocked` 约束真实联调/验收，契约、Fake测试和Mock页面仍可提前开发。', END);
  return lines.join('\n');
}

function updateBody(body, block) {
  body = body || '';
  const start = body.indexOf(START);
  const end = body.indexOf(END);
  if ((start < 0) !== (end < 0) || (start >= 0 && end < start)) {
    throw new Error('Incomplete managed dependency block');
  }
  if (start < 0) return `${block}\n\n${body}`;
  return body.slice(0, start) + block + body.slice(end + END.length);
}

async function sync({ github, context, core, plan }) {
  const { owner, repo } = context.repo;
  validatePlan(plan, `${owner}/${repo}`);
  const issues = await github.paginate(github.rest.issues.listForRepo, { owner, repo, state: 'all', per_page: 100 });
  const byNumber = new Map(issues.filter(issue => !issue.pull_request).map(issue => [issue.number, issue]));
  for (const task of plan.issues) {
    if (!byNumber.has(task.number)) throw new Error(`Missing issue #${task.number}; abort before writes`);
  }
  // Preflight every body before any writes, rather than partially rewriting a corrupt plan.
  const changes = plan.issues.map(task => {
    const issue = byNumber.get(task.number);
    return { task, issue, ...evaluate(task, issue, byNumber), body: updateBody(issue.body, dependencyBlock(task, byNumber)) };
  });
  const labels = await github.paginate(github.rest.issues.listLabelsForRepo, { owner, repo, per_page: 100 });
  for (const definition of [
    { name: 'blocked', color: 'D73A4A', description: 'Waiting for predecessor issues to be completed' },
    { name: 'ready', color: '0E8A16', description: 'All predecessor issues completed; ready for integration' },
  ]) {
    if (!labels.some(label => label.name === definition.name)) {
      try { await github.rest.issues.createLabel({ owner, repo, ...definition }); }
      catch (error) {
        if (error.status !== 422) throw error;
        const latest = await github.paginate(github.rest.issues.listLabelsForRepo, { owner, repo, per_page: 100 });
        if (!latest.some(label => label.name === definition.name)) throw error;
      }
    }
  }
  const report = [];
  for (const { task, issue, status, waiting, body } of changes) {
    const existing = issue.labels.map(label => typeof label === 'string' ? label : label.name);
    // Only add/remove the two managed labels; preserve assignees, milestones and other labels.
    for (const label of STATUS_LABELS) {
      if (label !== status && existing.includes(label)) {
        try { await github.rest.issues.removeLabel({ owner, repo, issue_number: task.number, name: label }); }
        catch (error) { if (error.status !== 404) throw error; }
      }
    }
    if (status && !existing.includes(status)) {
      await github.rest.issues.addLabels({ owner, repo, issue_number: task.number, labels: [status] });
    }
    if (issue.title !== task.title || issue.body !== body) {
      await github.rest.issues.update({ owner, repo, issue_number: task.number, title: task.title, body });
    }
    report.push({ number: task.number, code: task.code, status: status || 'closed', waiting });
    core.info(`#${task.number} ${task.code}: ${status || 'closed'}`);
  }
  if (core.summary) {
    await core.summary.addHeading('Issue dependency synchronization')
      .addTable([['Issue', 'Code', 'State', 'Waiting for'], ...report.map(row => [
        `#${row.number}`, row.code, row.status, row.waiting.map(n => `#${n}`).join(', ') || '—',
      ])]).write();
  }
  return report;
}

// CLI uses the same synchronization code for initial setup and read-only previews.
async function main() {
  const plan = JSON.parse(fs.readFileSync(path.join(__dirname, '..', 'issue-plan.json'), 'utf8'));
  const [owner, repo] = plan.repository.split('/');
  if (!process.env.GITHUB_TOKEN) throw new Error('GITHUB_TOKEN is required');
  async function request(method, route, data = {}) {
    const query = method === 'GET' ? `?${new URLSearchParams(data)}` : '';
    const response = await fetch(`https://api.github.com/repos/${owner}/${repo}/${route}${query}`, {
      method,
      headers: { Authorization: `Bearer ${process.env.GITHUB_TOKEN}`, Accept: 'application/vnd.github+json',
        'Content-Type': 'application/json', 'User-Agent': 'issue-dependency-sync' },
      ...(method === 'GET' ? {} : { body: JSON.stringify(data) }),
    });
    if (!response.ok) {
      const error = new Error(`GitHub ${method} ${route}: HTTP ${response.status}`);
      error.status = response.status;
      throw error;
    }
    return { data: response.status === 204 ? null : await response.json() };
  }
  const github = {
    paginate: async (method, parameters) => {
      const all = [];
      for (let page = 1; ; page++) {
        const { data } = await method({ ...parameters, page });
        all.push(...data);
        if (data.length < parameters.per_page) return all;
      }
    },
    rest: { issues: {
      listForRepo: ({ owner, repo, ...query }) => request('GET', 'issues', query),
      listLabelsForRepo: ({ owner, repo, ...query }) => request('GET', 'labels', query),
      createLabel: ({ owner, repo, ...data }) => request('POST', 'labels', data),
      removeLabel: ({ issue_number, name }) => request('DELETE', `issues/${issue_number}/labels/${encodeURIComponent(name)}`),
      addLabels: ({ issue_number, labels }) => request('POST', `issues/${issue_number}/labels`, { labels }),
      update: ({ issue_number, title, body }) => request('PATCH', `issues/${issue_number}`, { title, body }),
    } },
  };
  if (process.argv.includes('--dry-run')) {
    validatePlan(plan, plan.repository);
    const issues = await github.paginate(github.rest.issues.listForRepo, { owner, repo, state: 'all', per_page: 100 });
    const byNumber = new Map(issues.filter(issue => !issue.pull_request).map(issue => [issue.number, issue]));
    console.log(JSON.stringify(plan.issues.map(task => {
      const issue = byNumber.get(task.number);
      if (!issue) throw new Error(`Missing issue #${task.number}`);
      return { number: task.number, title: task.title, ...evaluate(task, issue, byNumber) };
    }), null, 2));
    return;
  }
  await sync({ github, context: { repo: { owner, repo } }, core: { info: console.log }, plan });
}

module.exports = { validatePlan, isComplete, evaluate, dependencyBlock, updateBody, sync };
if (require.main === module) main().catch(error => { console.error(error.message); process.exitCode = 1; });
