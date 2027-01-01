const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { validatePlan, evaluate, dependencyBlock, updateBody, sync } = require('./sync-issue-state.cjs');

function task(number, dependsOn = []) {
  const code = `UC01-${String(number).padStart(2, '0')}`;
  return { number, code, title: `[${code}] Task ${number}`, dependsOn, owner: 'A', phase: 'MVP' };
}
const planOf = issues => ({ schemaVersion: 1, repository: 'owner/repo', issues });
const open = number => ({ number, title: 'Original', body: 'User notes\n- [ ] Manual checklist', state: 'open', state_reason: null, labels: [{ name: 'bug' }] });
const completed = number => ({ ...open(number), state: 'closed', state_reason: 'completed' });

test('all prerequisites must be completed, including no-prerequisite tasks', () => {
  const byNumber = new Map([[1, completed(1)], [2, open(2)]]);
  assert.deepEqual(evaluate(task(3, [1, 2]), open(3), byNumber), { status: 'blocked', waiting: [2] });
  byNumber.set(2, completed(2));
  assert.equal(evaluate(task(3, [1, 2]), open(3), byNumber).status, 'ready');
  assert.equal(evaluate(task(4), open(4), byNumber).status, 'ready');
});

test('reopened, cancelled, unknown and missing prerequisites fail closed', () => {
  for (const predecessor of [open(1), { ...completed(1), state_reason: 'not_planned' }, { ...completed(1), state_reason: null }, undefined]) {
    const byNumber = new Map([[1, predecessor]]);
    assert.equal(evaluate(task(2, [1]), open(2), byNumber).status, 'blocked');
  }
  assert.equal(evaluate(task(2, [1]), completed(2), new Map()).status, null);
});

test('configuration rejects cycles, missing references and duplicate task codes', () => {
  assert.throws(() => validatePlan(planOf([task(1, [2]), task(2, [1])]), 'owner/repo'), /cycle/);
  assert.throws(() => validatePlan(planOf([task(1, [9])]), 'owner/repo'), /Unknown/);
  assert.throws(() => validatePlan(planOf([task(1), { ...task(2), code: task(1).code }]), 'owner/repo'), /Invalid/);
  assert.throws(() => validatePlan(planOf([task(1)]), 'another/repo'), /mismatch/);
});

test('managed body preserves user notes and is idempotent', () => {
  const original = open(1).body;
  const block = dependencyBlock(task(2, [1]), new Map([[1, open(1)]]));
  const first = updateBody(original, block);
  assert.ok(first.endsWith(original));
  assert.equal(updateBody(first, block), first);
  const changed = dependencyBlock(task(2, [1]), new Map([[1, completed(1)]]));
  assert.match(updateBody(first, changed), /\[x\] #1/);
  assert.ok(updateBody(first, changed).endsWith(original));
  assert.throws(() => updateBody('<!-- managed-issue-dependencies:start -->', block), /Incomplete/);
});

function fakeGitHub(initial) {
  const issues = structuredClone(initial);
  const labels = [{ name: 'bug' }];
  const writes = [];
  const find = number => issues.find(issue => issue.number === number);
  const github = {
    paginate: async method => (await method()).data,
    rest: { issues: {
      listForRepo: async () => ({ data: issues }),
      listLabelsForRepo: async () => ({ data: labels }),
      createLabel: async data => { labels.push(data); writes.push(['createLabel', data.name]); },
      removeLabel: async data => {
        const issue = find(data.issue_number);
        issue.labels = issue.labels.filter(label => label.name !== data.name);
        writes.push(['removeLabel', data.issue_number, data.name]);
      },
      addLabels: async data => {
        find(data.issue_number).labels.push(...data.labels.map(name => ({ name })));
        writes.push(['addLabels', data.issue_number, ...data.labels]);
      },
      update: async data => {
        Object.assign(find(data.issue_number), { title: data.title, body: data.body });
        writes.push(['update', data.issue_number]);
      },
    } },
  };
  return { github, issues, writes };
}

test('sync transitions blocked to ready and back, preserves other labels and notes', async () => {
  const environment = fakeGitHub([open(1), open(2)]);
  const parameters = { github: environment.github, context: { repo: { owner: 'owner', repo: 'repo' } }, core: { info() {} }, plan: planOf([task(1), task(2, [1])]) };
  await sync(parameters);
  assert.deepEqual(environment.issues[1].labels.map(x => x.name).sort(), ['blocked', 'bug']);
  const firstWrites = environment.writes.length;
  await sync(parameters);
  assert.equal(environment.writes.length, firstWrites, 'second identical sync must perform no writes');
  Object.assign(environment.issues[0], { state: 'closed', state_reason: 'completed' });
  await sync(parameters);
  assert.deepEqual(environment.issues[1].labels.map(x => x.name).sort(), ['bug', 'ready']);
  assert.deepEqual(environment.issues[0].labels.map(x => x.name), ['bug']);
  Object.assign(environment.issues[0], { state: 'open', state_reason: null });
  await sync(parameters);
  assert.deepEqual(environment.issues[1].labels.map(x => x.name).sort(), ['blocked', 'bug']);
  assert.ok(environment.issues[1].body.endsWith(open(2).body));
});

test('sync ignores pull requests/unmanaged issues and aborts before writes for missing tasks', async () => {
  const environment = fakeGitHub([open(1), { ...open(2), pull_request: { url: 'pr' } }, open(3)]);
  await assert.rejects(sync({ github: environment.github, context: { repo: { owner: 'owner', repo: 'repo' } }, core: { info() {} }, plan: planOf([task(1), task(2)]) }), /Missing issue #2/);
  assert.equal(environment.writes.length, 0);
  await sync({ github: environment.github, context: { repo: { owner: 'owner', repo: 'repo' } }, core: { info() {} }, plan: planOf([task(1)]) });
  assert.equal(environment.issues[2].title, 'Original');
  assert.equal(environment.issues[1].title, 'Original');
});

test('actual repository plan contains unique codes, valid acyclic dependencies and all task issues', () => {
  const plan = JSON.parse(fs.readFileSync(path.join(__dirname, '..', 'issue-plan.json'), 'utf8'));
  const entries = validatePlan(plan, 'ttbhh892/2026SoftwareEngineering');
  assert.equal(entries.size, 50);
  assert.equal(plan.issues.filter(issue => issue.kind === 'task').length, 45);
  assert.equal(entries.get(59).title, '[UC01-01] 个人资料编辑、头像与私密联系方式');
  for (let number = 14; number <= 59; number++) assert.ok(entries.has(number));
  for (const number of [76, 77, 78, 79]) assert.ok(entries.has(number));
  for (const number of [76, 77, 78, 79]) assert.ok(entries.get(51).dependsOn.includes(number));
});
