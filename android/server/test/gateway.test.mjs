import { test } from 'node:test';
import assert from 'node:assert/strict';
import { EventEmitter } from 'node:events';
import { link, mkdir, mkdtemp, rm, symlink, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { tmpdir } from 'node:os';
import { Gateway } from '../src/gateway.mjs';
import { Store } from '../src/store.mjs';
import { TaskQueue } from '../src/task-queue.mjs';
import { newsTranslation } from '../src/news-translation.mjs';
class Fake extends EventEmitter {
  calls = []; replies = []; process = {}; count = 0;
  async start() {}
  async rpc(method, params) {
    this.calls.push({ method, params });
    if (method === 'model/list') return { data: [
      { id: 'fast', model: 'fast', displayName: 'Fast', isDefault: true },
      { id: 'deep-picker', model: 'deep', displayName: 'Deep' },
      { model: 'internal', displayName: 'Internal', hidden: true },
    ], nextCursor: null };
    if (method === 'thread/start') return { thread: { id: 'thread-' + ++this.count } };
    if (method === 'turn/start') return { turn: { id: 'turn-1' } };
    if (method === 'turn/interrupt') this.emit('notification', { method: 'turn/completed', params: { threadId: params.threadId, turn: { status: 'interrupted' } } });
    return {};
  }
  reply(id, result) { this.replies.push({ id, result }); }
  send(m) { this.replies.push(m); }
  close() {}
}
async function fixture(t, options = {}) {
  const codex = new Fake(); const store = options.store ?? new Store(':memory:');
  const g = new Gateway({ codex, store, token: 'test-token-123456789012345678901234567890', cwd: '/test/work', ...options });
  await new Promise(r => g.http.listen(0, '127.0.0.1', r)); t.after(() => g.close());
  const call = async (path, body, extra = {}, method = body === undefined ? 'GET' : 'POST') => {
    const r = await fetch(`http://127.0.0.1:${g.http.address().port}${path}`, { method, headers: { Authorization: 'Bearer ' + g.token, ...extra }, body: body === undefined ? undefined : JSON.stringify(body) });
    return { status: r.status, body: await r.json() };
  };
  return { g, codex, store, call };
}
const tick = () => new Promise(resolve => setImmediate(resolve));
test('queue orders by priority then arrival, respects approvals, and deduplicates after dispatch', async t => {
  const { call, store, codex } = await fixture(t);
  const a = (await call('/v1/threads', {})).body.thread.id;
  const b = (await call('/v1/threads', {})).body.thread.id;
  const post = (id, body) => call('/v1/threads/' + id + '/messages', body);
  const job = n => ({ requestId: 'queue-request-' + n, text: '任务 ' + n, enqueue: true });
  await post(a, { requestId: 'running-request', text: '前置任务' });
  const remote = store.thread(a).codexId;
  const finish = id => codex.emit('notification', { method: 'turn/completed', params: {
    threadId: store.thread(id).codexId, turn: { status: 'completed', id: 'turn-1' },
  } });
  for (const n of [1, 2, 3]) assert.equal((await post(b, job(n))).body.receipt.state, 'queued');
  assert.equal((await post(b, job(1))).body.duplicate, true);
  assert.equal((await post(b, { ...job(1), text: '冲突' })).status, 409);
  assert.equal(store.messages(b).length, 0);
  assert.equal((await call('/v1/threads/' + b, undefined, {}, 'DELETE')).status, 409);
  assert.deepEqual((await call('/v1/threads/cleanup', { projectId: 'default' })).body.deleted, []);
  const edit = priority => call('/v1/task-queue', { action: 'priority', requestId: job(3).requestId, priority });
  assert.equal((await edit(10)).status, 400);
  assert.deepEqual((await edit(2)).body.items.map(r => r.preview), ['任务 3', '任务 1', '任务 2']);
  codex.emit('request', { id: 7, method: 'item/commandExecution/requestApproval', params: { threadId: remote } });
  await tick();
  assert.equal(store.activeThread().status, 'approval');
  assert.equal(store.messages(b).length, 0);
  finish(a); await tick();
  assert.equal((await edit(0)).status, 409);
  assert.equal((await post(b, job(3))).body.receipt.state, 'accepted');
  finish(b); await tick(); finish(b); await tick();
  assert.deepEqual(codex.calls.filter(c => c.method === 'turn/start').map(c => c.params.input[0].text),
    ['前置任务', '任务 3', '任务 1', '任务 2']);
  assert.equal((await call('/v1/threads')).body.taskQueue.items.length, 0);
});
test('interruption holds queued work and resume checks the exact interrupted conversation', async t => {
  const { call, codex, store } = await fixture(t);
  const id = (await call('/v1/threads', {})).body.thread.id;
  const base = '/v1/threads/' + id;
  await call(base + '/messages', { requestId: 'initial-request', text: '第一步' });
  const remote = store.thread(id).codexId;
  const next = { requestId: 'queued-request', text: '下一步', enqueue: true };
  await call(base + '/messages', next);
  await call(base + '/cancel', { expectedTurnId: 'turn-1' });
  const expectedUpdated = store.thread(id).updated;
  assert.equal((await call('/v1/threads')).body.taskQueue.paused, true);
  assert.equal((await call(base + '/resume', { requestId: 'resume-request', expectedUpdated: expectedUpdated - 1 })).status, 409);
  codex.emit('disconnected');
  const body = { requestId: 'resume-request', expectedUpdated };
  assert.equal((await call(base + '/resume', body)).body.thread.status, 'running');
  assert.equal((await call(base + '/resume', body)).status, 409);
  assert.equal(codex.calls.find(c => c.method === 'thread/resume').params.threadId, remote);
  assert.match(codex.calls.filter(c => c.method === 'turn/start').at(-1).params.input[0].text, /不要重复/);
  assert.equal((await call('/v1/task-queue', { action: 'remove', requestId: next.requestId })).body.items.length, 0);
  assert.equal((await call(base + '/messages', next)).body.receipt.state, 'cancelled');
  assert.equal(codex.calls.filter(c => c.method === 'turn/start').length, 2);
});
test('queue restart requires explicit continuation and preserves images without re-enqueueing', async t => {
  const directory = await mkdtemp(join(tmpdir(), 'queue-'));
  const path = join(directory, 'test.db');
  const first = new Store(path);
  first.create('abc', '测试', 'default');
  first.attachment('upload', 'abc', '/test/image.png', 'image/png');
  const { createHash } = await import('node:crypto');
  const hash = createHash('sha256').update(JSON.stringify(['default', 'abc', '有图', '', ['upload']])).digest('hex');
  new TaskQueue(first).enqueue('abc', { requestId: 'persist-request', text: '有图', attachmentIds: ['upload'] }, hash, '/test/work');
  first.close();
  const { call, store, codex } = await fixture(t, { store: new Store(path) });
  t.after(() => rm(directory, { force: true, recursive: true }));
  const queue = (await call('/v1/threads')).body.taskQueue;
  assert.equal(queue.paused, true);
  assert.equal(queue.items[0].images, 1);
  assert.equal(codex.calls.length, 0);
  await call('/v1/task-queue', { action: 'continue' });
  await tick();
  assert.equal(store.request('persist-request').state, 'accepted');
  assert.equal(codex.calls.find(c => c.method === 'turn/start').params.input[1].path, '/test/image.png');
});
test('assistant defaults new threads while legacy workspaces and the selected model survive resume', async t => {
  const { call, store, codex } = await fixture(t, { projects: [
    { id: 'site', name: 'Website', path: '/test/site' },
    { id: 'ops', name: 'Operations', path: '/test/ops' },
    { id: 'cloud-assistant', name: '云端助理', path: '/test/assistant' },
  ] });
  store.create('old-chat', '旧会话');
  assert.equal((await call('/v1/projects')).body.defaultProjectId, 'cloud-assistant');
  assert.deepEqual((await call('/v1/threads?projectId=site')).body.threads.map(row => row.id), ['old-chat']);
  assert.deepEqual((await call('/v1/models')).body.models, [
    { id: 'fast', name: 'Fast', default: true }, { id: 'deep', name: 'Deep', default: false },
  ]);
  assert.equal((await call('/v1/models', undefined, { 'x-workbench-ingress': 'web' })).status, 404);
  assert.equal((await call('/v1/threads', { model: 'internal' })).status, 400);
  const { id, model, projectId } = (await call('/v1/threads', { model: 'fast' })).body.thread;
  assert.deepEqual([model, projectId], ['fast', 'cloud-assistant']);
  const messages = `/v1/threads/${id}/messages`;
  const settings = `/v1/threads/${id}/model`;
  const first = await call(messages, { text: '你好', requestId: 'request-model-01' });
  assert.equal(first.status, 200);
  assert.equal(codex.calls.find(call => call.method === 'thread/start').params.cwd, '/test/assistant');
  assert.equal(codex.calls.find(call => call.method === 'turn/start').params.model, 'fast');
  assert.equal((await call(settings, { model: 'deep' })).status, 409);
  const remoteId = store.thread(id).codexId;
  codex.emit('notification', { method: 'turn/completed', params: { threadId: remoteId, turn: { status: 'completed' } } });
  assert.equal((await call(settings, { model: 'deep-picker' })).status, 400);
  assert.equal((await call(settings, { model: 'deep' })).body.thread.model, 'deep');
  assert.equal((await call(messages, { text: '你好', requestId: 'request-model-01' })).body.duplicate, true);
  assert.equal(codex.calls.filter(call => call.method === 'turn/start').length, 1);
  codex.emit('disconnected');
  assert.equal((await call(messages, { text: '继续', requestId: 'request-model-02' })).status, 200);
  assert.deepEqual(codex.calls.filter(call => call.method === 'turn/start').map(call => call.params.model), ['fast', 'deep']);
  const resumed = codex.calls.find(call => call.method === 'thread/resume').params;
  assert.deepEqual([resumed.threadId, resumed.cwd, resumed.model], [remoteId, '/test/assistant', 'deep']);
  assert.equal((await call(`/v1/threads/${id}`)).body.thread.model, 'deep');
});
test('cleanup is project-scoped and deletion respects live tasks and removes history', async t => {
  const { call, store, codex } = await fixture(t, {
    projects: [{ id: 'a', name: 'A', path: '/test/a' }, { id: 'b', name: 'B', path: '/test/b' }]
  });
  const empty = (await call('/v1/threads', { projectId: 'a' })).body.thread.id;
  const other = (await call('/v1/threads', { projectId: 'b' })).body.thread.id;
  const chat = (await call('/v1/threads', { projectId: 'a' })).body.thread.id;
  await call(`/v1/threads/${chat}/messages`, { text: '检查', requestId: 'request-delete-1' });
  assert.deepEqual((await call('/v1/threads')).body.projectsWithEmptyThreads, ['a', 'b']);
  assert.deepEqual((await call('/v1/threads/cleanup', { projectId: 'a' })).body.deleted, [empty]);
  assert.deepEqual((await call('/v1/threads')).body.projectsWithEmptyThreads, ['b']);
  assert.equal((await call(`/v1/threads/${other}`)).status, 200);
  const remove = () => call(`/v1/threads/${chat}`, undefined, {}, 'DELETE');
  assert.equal((await remove()).status, 409);
  const remoteId = store.thread(chat).codexId;
  codex.emit('notification', { method: 'turn/completed', params: { threadId: remoteId, turn: { status: 'completed' } } });
  assert.equal((await remove()).status, 200);
  assert.equal((await remove()).status, 200);
  assert.equal((await call(`/v1/threads/${chat}`)).status, 404);
  assert.equal(store.local(remoteId), undefined);
  assert.equal(store.messages(chat).length, 0);
  assert.equal(store.request('request-delete-1'), undefined);
});
test('authentication, origin and unknown thread are rejected', async t => {
  const { call } = await fixture(t);
  assert.equal((await call('/v1/threads', undefined, { Authorization: 'Bearer wrong' })).status, 401);
  assert.equal((await call('/v1/threads', undefined, { Origin: 'https://evil.test' })).status, 403);
  assert.equal((await call('/v1/threads/not-ours')).status, 404);
});
test('only a completed assistant reply can serve a local image within its workspace or Codex thread', async t => {
  const root = await mkdtemp(join(tmpdir(), 'workbench-images-'));
  t.after(() => rm(root, { recursive: true, force: true }));
  const workspace = join(root, 'assistant');
  const generatedImagesRoot = join(root, '.codex', 'generated_images');
  const codexId = '01a28b66-fa6d-7c83-9c85-a13d9f970001';
  const otherId = '01a28b66-fa6d-7c83-9c85-a13d9f970002';
  const generated = join(generatedImagesRoot, codexId, 'generated.png');
  const otherImage = join(generatedImagesRoot, otherId, 'other.png');
  const outside = join(root, 'outside.png');
  const avatar = join(workspace, '我的 头像.png');
  const bytes = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVQIHWP4z8DwHwAFgAI/ScLbtAAAAABJRU5ErkJggg==', 'base64');
  await Promise.all([workspace, join(workspace, '.git'), join(generatedImagesRoot, codexId), join(generatedImagesRoot, otherId)]
    .map(path => mkdir(path, { recursive: true })));
  await Promise.all([avatar, generated, otherImage, outside, join(workspace, '.git', 'hidden.png')].map(path => writeFile(path, bytes)));
  await writeFile(join(workspace, 'bad.png'), 'image extension only');
  await Promise.all([
    symlink(outside, join(workspace, 'symlink.png')),
    symlink(root, join(workspace, 'redirect')),
    link(outside, join(workspace, 'hardlink.png')),
  ]);

  const ssh = 'SSH test';
  const { g, store } = await fixture(t, {
    cwd: workspace, generatedImagesRoot,
    sshMobile: req => req.headers.authorization === ssh ? 'test-device' : null,
  });
  store.create('chat', '头像');
  store.remote('chat', codexId);
  store.create('other', '另一会话');
  const relative = './' + encodeURIComponent('我的 头像.png');
  store.message('chat', 'reply', 'assistant', [
    `[头像](<${avatar}>)`, `[相对路径](${relative})`, `![生成图](sandbox:${generated})`,
    ...[outside, otherImage, 'symlink.png', 'redirect/outside.png', 'hardlink.png', '.git/hidden.png',
      '%2e%2e/outside.png', 'bad.png', 'missing.png', 'https://example.test/image.png'].map(path => `[图片](${path})`),
  ].join('\n'));
  store.message('chat', 'user', 'user', `[图](${relative})`);
  store.message('chat', 'pending', 'assistant', `[图](${relative})`, 'running');
  const get = (path, { thread = 'chat', message = 'reply', authorization = ssh } = {}) =>
    fetch(`http://127.0.0.1:${g.http.address().port}/v1/threads/${thread}/image?` +
      new URLSearchParams({ messageId: message, link: path }), { headers: { Authorization: authorization } });
  for (const path of [avatar, relative, 'sandbox:' + generated]) {
    const response = await get(path);
    assert.equal(response.status, 200);
    assert.equal(response.headers.get('content-type'), 'image/png');
    assert.match(response.headers.get('cache-control'), /no-store/);
    assert.deepEqual(Buffer.from(await response.arrayBuffer()), bytes);
  }
  assert.equal((await get(relative, { authorization: 'Bearer ' + g.token })).status, 401);
  assert.equal((await get(relative, { thread: 'other' })).status, 404);
  assert.equal((await get(relative, { message: 'user' })).status, 404);
  assert.equal((await get(relative, { message: 'pending' })).status, 404);
  for (const path of [outside, otherImage, 'symlink.png', 'redirect/outside.png', 'hardlink.png', '.git/hidden.png',
    '%2e%2e/outside.png', 'missing.png', 'https://example.test/image.png', '我的 头像.png']) {
    assert.equal((await get(path)).status, 404, path);
  }
  assert.equal((await get('bad.png')).status, 415);
});
test('GitHub build results are read-only and restricted to an authorized SSH session', async t => {
  const result = { runs: [], fetchedAt: 1700000000000, stale: false };
  let reads = 0;
  const { call } = await fixture(t, {
    sshMobile: req => req.headers.authorization === 'SSH test' ? 'test-device' : null,
    readBuildStatus: async () => { reads++; return result; },
  });
  const auth = { Authorization: 'SSH test' };
  assert.equal((await call('/v1/builds')).status, 401);
  assert.equal((await call('/v1/builds', undefined, { ...auth, 'x-workbench-ingress': 'web' })).status, 404);
  assert.equal((await call('/v1/builds?repo=other', undefined, auth)).status, 400);
  assert.equal((await call('/v1/builds', {}, auth)).status, 404);
  assert.equal(reads, 0);
  assert.deepEqual(await call('/v1/builds', undefined, auth), { status: 200, body: result });
  assert.equal(reads, 1);
});
test('build dispatch, source selection and run logs are restricted to the SSH API', async t => {
  const requestId = 'da282caa-a522-49bc-8b48-4a62dce39c5a';
  const input = { requestId, branch: 'topic/new' };
  const { call } = await fixture(t, {
    sshMobile: req => req.headers.authorization === 'SSH test' ? 'test-device' : null,
    builds: { sources: async branch => ({ branch }), start: async value => value,
      get: async id => ({ id }), log: async (id, job) => ({ id, job }) },
  });
  const auth = { Authorization: 'SSH test' };
  const route = '/v1/builds/requests/' + requestId;
  assert.equal((await call('/v1/builds', input)).status, 401);
  assert.equal((await call('/v1/builds', input, { ...auth, 'x-workbench-ingress': 'web' })).status, 404);
  assert.equal((await call('/v1/builds/sources?repo=other', undefined, auth)).status, 400);
  assert.deepEqual((await call('/v1/builds/sources?branch=topic%2Fnew', undefined, auth)).body, { branch: 'topic/new' });
  assert.deepEqual((await call('/v1/builds', input, auth)).body, input);
  assert.deepEqual((await call(route, undefined, auth)).body, { id: requestId });
  assert.deepEqual((await call(route + '/logs/89', undefined, auth)).body, { id: requestId, job: 89 });
  assert.equal((await call(route + '/logs/89')).status, 401);
});
test('live rates require SSH mobile authorization and reject client-supplied destinations', async t => {
  const route = '/v1/server-data/exchange-rates';
  const sample = { base: 'USD', provider: 'Coinbase', fetchedAt: '2026-11-23T05:00:00.000Z', rates: { USD: '1' }, stale: false };
  const refreshes = [];
  const { call } = await fixture(t, {
    sshMobile: req => req.headers.authorization === 'SSH test' ? 'test-device' : null,
    readExchangeRates: async ({ refresh }) => { refreshes.push(refresh); return sample; }
  });
  const auth = { Authorization: 'SSH test' };
  assert.equal((await call(route)).status, 401);
  assert.equal((await call(route, undefined, { ...auth, Origin: 'https://example.test' })).status, 403);
  assert.equal((await call(route, undefined, { ...auth, 'x-workbench-ingress': 'web' })).status, 404);
  assert.equal((await call(route + '?url=https://example.test', undefined, auth)).status, 400);
  assert.equal((await call(route + '?refresh=2', undefined, auth)).status, 400);
  assert.equal((await call(route + '?refresh=1&refresh=1', undefined, auth)).status, 400);
  assert.equal((await call(route, {}, auth)).status, 404);
  assert.equal(refreshes.length, 0);
  assert.deepEqual(await call(route, undefined, auth), { status: 200, body: sample });
  assert.deepEqual(await call(route + '?refresh=1', undefined, auth), { status: 200, body: sample });
  assert.deepEqual(refreshes, [false, true]);
});

test('news translation requires SSH authorization and bounds the translation request', async t => {
  const route = '/v1/server-data/news/translate';
  const auth = { Authorization: 'SSH test' };
  const calls = [];
  const { call } = await fixture(t, {
    sshMobile: req => req.headers.authorization === 'SSH test' ? 'test-device' : null,
    translateNews: newsTranslation({ translate: async (target, texts) => {
      calls.push([target, texts]);
      return ['贸易新闻', '出口与进口'];
    } })
  });
  const article = { source: 'en', target: 'zh', title: 'Trade news', summary: 'Exports and imports' };
  assert.equal((await call(route, article)).status, 401);
  assert.equal((await call(route, article, { ...auth, 'x-workbench-ingress': 'web' })).status, 404);
  assert.equal((await call(route + '?host=example.test', article, auth)).status, 400);
  for (const bad of [{ target: '../models' }, { title: 'x'.repeat(513) }, { source: 'es' }, { url: 'https://example.test' }]) {
    assert.equal((await call(route, { ...article, ...bad }, auth)).status, 400);
  }
  assert.deepEqual(await call(route, article, auth), { status: 200, body: { target: 'zh', title: '贸易新闻', summary: '出口与进口' } });
  assert.equal((await call(route, article, auth)).status, 200);
  assert.deepEqual(calls, [['zh', [article.title, article.summary]]]);
});

test('article reader accepts only a single article identifier and an authorized SSH session', async t => {
  const route = '/v1/server-data/news/article';
  const auth = { Authorization: 'SSH test' };
  const id = 'b'.repeat(64);
  const { call } = await fixture(t, {
    sshMobile: req => req.headers.authorization === 'SSH test' ? 'test-device' : null,
    newsSources: { article: async selected => { assert.equal(selected, id); return { id, blocks: [] }; } }
  });
  assert.equal((await call(route + '?id=' + id)).status, 401);
  assert.equal((await call(route + '?id=' + id, undefined, { ...auth, 'x-workbench-ingress': 'web' })).status, 404);
  assert.equal((await call(route + '?url=https://example.test', undefined, auth)).status, 400);
  assert.equal((await call(route + '?id=' + id + '&id=' + id, undefined, auth)).status, 400);
  assert.deepEqual(await call(route + '?id=' + id, undefined, auth), { status: 200, body: { id, blocks: [] } });
});

test('automatic news translation batches share the single-article cache and preserve article order', async t => {
  const legacy = '/v1/server-data/news/translate';
  const route = legacy + '-batch';
  const auth = { Authorization: 'SSH test' };
  const calls = [];
  const { call } = await fixture(t, {
    sshMobile: req => req.headers.authorization === 'SSH test' ? 'test-device' : null,
    translateNews: newsTranslation({ translate: async (target, texts) => {
      calls.push([target, texts]);
      return texts.map(text => target + ' ' + text);
    } })
  });
  const first = { title: 'First article', summary: 'Article summary' };
  const second = { title: 'Second article' };
  const language = { source: 'en', target: 'zh' };
  const input = { ...language, articles: [first, second, first] };
  assert.equal((await call(route, input)).status, 401);
  assert.equal((await call(route, input, { ...auth, 'x-workbench-ingress': 'web' })).status, 404);
  assert.equal((await call(route, { ...input, articles: [first, first, first, first] }, auth)).status, 400);
  assert.equal((await call(route, { ...input, articles: [{ ...first, url: 'https://example.test' }] }, auth)).status, 400);
  const response = await call(route, input, auth);
  assert.equal(response.status, 200);
  const translatedFirst = { title: 'zh First article', summary: 'zh Article summary' };
  assert.deepEqual(response.body, {
    target: 'zh', articles: [translatedFirst, { title: 'zh Second article', summary: '' }, translatedFirst]
  });
  assert.deepEqual((await call(legacy, { ...language, ...first }, auth)).body, { ...translatedFirst, target: 'zh' });
  await call(route, input, auth);
  assert.deepEqual(calls, [['zh', [first.title, first.summary, second.title]]]);
  await call(route, { ...input, target: 'ja' }, auth);
  assert.equal(calls.at(-1)[0], 'ja');
  assert.equal(calls.length, 2);
});
test('retired server data endpoints return 404 for authorized SSH sessions', async t => {
  const auth = { Authorization: 'SSH test' };
  const { call } = await fixture(t, { sshMobile: req => req.headers.authorization === auth.Authorization ? 'test-device' : null });
  for (const path of ['resources', 'resources/usgs-earthquakes?period=day', 'ecb-rates',
    'world-bank/countries', 'world-bank/trade?country=CHN&year=2025']) {
    assert.equal((await call('/v1/server-data/' + path, undefined, auth)).status, 404);
  }
});

test('aggregated news is restricted to the authenticated SSH transport', async t => {
  const auth = { Authorization: 'SSH test' };
  const { call } = await fixture(t, {
    sshMobile: req => req.headers.authorization === auth.Authorization ? 'test-device' : null,
    newsSources: { news: async query => ({ query: Object.fromEntries(query) }) }
  });
  const path = '/v1/server-data/news?q=trade&source=wto-trade-news';
  assert.equal((await call(path)).status, 401);
  assert.equal((await call(path, undefined, { ...auth, 'x-workbench-ingress': 'web' })).status, 404);
  assert.deepEqual(await call(path, undefined, auth), { status: 200, body: { query: { q: 'trade', source: 'wto-trade-news' } } });
});
test('manual overview refresh bypasses the cache and shares an in-flight collection', async t => {
  const { g, call } = await fixture(t);
  let collections = 0;
  let pending;
  let markEntered;
  g.collectStatus = async () => {
    collections++;
    if (pending) { markEntered(); await pending; }
    return g.statusCache = { timestamp: Date.now(), collections };
  };
  assert.equal((await call('/v1/status')).body.collections, 1);
  assert.equal((await call('/v1/status')).body.collections, 1);
  let complete;
  pending = new Promise(resolve => { complete = resolve; });
  const entered = new Promise(resolve => { markEntered = resolve; });
  const first = call('/v1/status?refresh=1');
  await entered;
  const second = g.status(true);
  complete();
  assert.deepEqual((await first).body, await second);
  assert.equal(g.metrics.snapshot().counters.statusCoalesced, 1);
  assert.equal(collections, 2);
  assert.equal((await call('/v1/status?refresh=1', undefined, { Authorization: 'Bearer wrong' })).status, 401);
});
test('overview keeps bounded recent state changes, including a recovered service', async t => {
  const { store } = await fixture(t);
  const now = Date.now();
  const sample = (state, time) => store.observeOverviewServices([{ name: 'ssh', state }], time);
  assert.deepEqual(sample('active', now), []);
  assert.deepEqual(sample('failed', now + 1).map(row => ({ ...row })), [{ name: 'ssh', state: 'failed', observedAt: now + 1 }]);
  assert.equal(sample('failed', now + 2).length, 1);
  assert.equal(sample('active', now + 3).length, 1);
  assert.deepEqual(sample('inactive', now + 4).map(row => row.state), ['inactive', 'failed']);
  for (let i = 0; i < 105; i++) {
    sample('active', now + 5 + i * 2);
    sample('failed', now + 6 + i * 2);
  }
  assert.equal(sample('active', now + 220).length, 6);
  assert.equal(store.prepare('SELECT COUNT(*) AS total FROM overview_incidents').get().total, 100);
  assert.deepEqual(sample('active', now + 86_400_500), []);
});
test('the workbench API accepts the local SSH path and rejects requests from web ingress', async t => {
  const sshMobile = req => req.headers.authorization === 'Bearer mobile-fixture' ? 'mobile' : null;
  const { call } = await fixture(t, { sshMobile });
  const mobile = { Authorization: 'Bearer mobile-fixture' };
  assert.equal((await call('/v1/threads', undefined, mobile)).status, 200);
  assert.equal((await call('/v1/threads', undefined, { ...mobile, 'x-workbench-ingress': 'web' })).status, 404);
  assert.equal((await call('/internal/workstation-devices/codes', {}, mobile)).status, 404);
});
test('history filters across unloaded pages and scopes pagination to the same search', async t => {
  const { call, store } = await fixture(t, { projects: [
    { id: 'default', name: '常规', path: '/test/default' },
    { id: 'archive', name: '历史', path: '/test/old', archived: true },
  ] });
  for (const id of ['old-a', 'old-b', 'wrong-status']) {
    store.create(id, 'ÉTAT 磁盘 50%_&');
    if (id !== 'wrong-status') store.state(id, 'failed');
  }
  store.create('wrong-project', 'ÉTAT 磁盘 50%_&');
  store.project('wrong-project', 'archive');
  store.state('wrong-project', 'failed');
  store.prepare("UPDATE threads SET updated=1 WHERE title LIKE '%磁盘%'").run();
  for (let i = 0; i < 45; i++) store.create(`new-${i}`, `较新的会话 ${i}`);
  const initial = (await call('/v1/threads?limit=40')).body;
  assert.equal(initial.threads.length, 40);
  assert.equal(initial.threads.some(({ id }) => id.startsWith('old-')), false);
  const search = '/v1/threads?limit=1&q=' + encodeURIComponent('état 磁盘 50%_&') + '&projectId=default&status=failed';
  const first = (await call(search)).body;
  assert.equal(first.searchSupported, true);
  assert.deepEqual(first.threads.map(({ id }) => id), ['old-b']);
  assert.equal(first.hasMore, true);
  const second = (await call(search + '&before=' + first.nextBefore)).body;
  assert.deepEqual(second.threads.map(({ id }) => id), ['old-a']);
  assert.equal(second.hasMore, false);
  assert.equal((await call(search.replace('default', 'archive') + '&before=' + first.nextBefore)).status, 400);
  assert.deepEqual((await call(search.replace('default', 'archive'))).body.threads.map(({ id }) => id), ['wrong-project']);
  assert.deepEqual((await call('/v1/threads?q=' + encodeURIComponent('找不到的标题'))).body.threads, []);
  assert.equal((await call('/v1/threads?status=invalid')).status, 400);
});
test('archived workspaces preserve history and are skipped for new conversations', async t => {
  const { call, store } = await fixture(t, {
    projects: [{ id: 'default', name: 'Archived', path: '/test/old', archived: true },
      { id: 'ops', name: 'Operations', path: '/test/ops' }]
  });
  store.create('legacy-chat', '旧会话');
  store.message('legacy-chat', 'old-message', 'user', '旧消息');
  assert.equal((await call('/v1/threads/legacy-chat')).body.messages[0].text, '旧消息');
  assert.equal((await call('/v1/threads/legacy-chat/messages', { text: '继续', requestId: 'request-archived' })).status, 409);
  assert.equal((await call('/v1/threads', { projectId: 'default' })).status, 400);
  assert.equal((await call('/v1/threads', {})).body.thread.projectId, 'ops');
  assert.deepEqual((await call('/v1/threads')).body.projectsWithEmptyThreads, ['ops']);
});
test('single task limit, idempotency, stream persistence and cancellation', async t => {
  const { call, codex } = await fixture(t);
  const a = (await call('/v1/threads', { title: '检查' })).body.thread.id;
  const b = (await call('/v1/threads', {})).body.thread.id;
  const msg = { text: '只读检查', requestId: 'request-12345678' };
  assert.equal((await call(`/v1/threads/${a}/messages`, msg)).status, 200);
  assert.equal((await call(`/v1/threads/${a}/messages`, msg)).body.duplicate, true);
  assert.equal((await call(`/v1/threads/${b}/messages`, { ...msg, requestId: 'request-87654321' })).status, 409);
  assert.equal(codex.calls.filter(c => c.method === 'turn/start').length, 1);
  codex.emit('notification', { method: 'item/agentMessage/delta', params: { threadId: a, itemId: 'assistant-1', delta: '检查完成' } });
  assert.equal((await call(`/v1/threads/${a}`)).body.messages.at(-1).text, '检查完成');
  await call(`/v1/threads/${a}/cancel`, {});
  assert.equal((await call(`/v1/threads/${a}`)).body.thread.status, 'interrupted');
});
test('steer is bound to the current turn, deduplicated, and leaves the normal turn intact', async t => {
  const { call, codex, store } = await fixture(t);
  const id = (await call('/v1/threads', {})).body.thread.id;
  const base = '/v1/threads/' + id;
  const body = { requestId: 'steer-request-001', expectedTurnId: 'turn-1', text: '仅检查，不做修改' };
  assert.equal((await call('/v1/threads')).body.supportsSteer, true);
  assert.equal((await call(base + '/steer', body)).status, 409);
  await call(base + '/messages', { requestId: 'ordinary-request-1', text: '请检查项目' });
  assert.equal((await call(base + '/steer', { ...body, checkOnly: true })).body.state, 'missing');
  assert.equal((await call(base + '/steer', { ...body, checkOnly: 'true' })).status, 400);
  assert.equal((await call(base + '/steer', { ...body, text: ' ' })).status, 400);
  assert.equal((await call(base + '/steer', { ...body, expectedTurnId: 'stale' })).status, 409);
  assert.equal((await call(base + '/cancel', { expectedTurnId: 'stale' })).status, 409);
  const original = codex.rpc.bind(codex);
  let count = 0;
  codex.rpc = async (method, args) => {
    if (method !== 'turn/steer') return original(method, args);
    count++;
    assert.equal(args.threadId, store.thread(id).codexId);
    assert.equal(args.clientUserMessageId, body.requestId);
    assert.equal(args.input[0].text, body.text);
    return { turnId: args.expectedTurnId };
  };
  assert.equal((await call(base + '/steer', body)).body.state, 'accepted');
  assert.equal((await call(base + '/steer', body)).body.state, 'accepted');
  assert.equal((await call(base + '/steer', { ...body, text: '不同内容' })).status, 409);
  assert.equal(count, 1);
  assert.equal(store.messages(id).filter(m => m.text === body.text).length, 1);
  assert.equal(store.thread(id).status, 'running');
  store.state(id, 'approval', 'turn-1');
  assert.equal((await call(base + '/steer', { ...body, requestId: 'another-request-1' })).status, 409);
  assert.equal(count, 1);
  assert.equal((await call(base + '/cancel', { expectedTurnId: 'turn-1' })).body.thread.status, 'interrupted');
});
test('stop only terminates outstanding commands from the exact turn and checks for survivors', async t => {
  const { call, codex, store } = await fixture(t);
  const id = (await call('/v1/threads', {})).body.thread.id;
  const path = '/v1/threads/' + id;
  await call(path + '/messages', { requestId: 'stop-terminal-001', text: '只读检查' });
  const threadId = store.thread(id).codexId;
  const start = (turnId, itemId, processId) => codex.emit('notification', {
    method: 'item/started', params: { threadId, turnId, item: {
      type: 'commandExecution', id: itemId, processId, command: 'sleep 45', status: 'inProgress',
    } },
  });
  start('turn-1', 'own', '123');
  start('turn-1', 'changed', '789');
  start('prior', 'old', '456');
  const stopped = [];
  const reaped = [];
  codex.stopTerminalChildren = async (thread, item) => reaped.push([thread, item]);
  let listed = 0;
  const original = codex.rpc.bind(codex);
  codex.rpc = async (method, params) => {
    assert.equal(params.threadId, threadId);
    if (method === 'thread/backgroundTerminals/list') {
      if (!params.cursor) return { data: [{ itemId: 'old', processId: '456' }], nextCursor: 'next' };
      listed++;
      const data = [{ itemId: 'changed', processId: '999' }];
      if (!stopped.length) data.push({ itemId: 'own', processId: '123' });
      return { data };
    }
    if (method === 'thread/backgroundTerminals/terminate') {
      stopped.push(params.processId);
      return { terminated: true };
    }
    return original(method, params);
  };
  assert.equal((await call(path + '/cancel', { expectedTurnId: 'turn-1' })).status, 200);
  assert.equal(store.thread(id).status, 'interrupted');
  assert.deepEqual(stopped, ['123']);
  assert.deepEqual(reaped, [[threadId, 'own']]);
  assert.equal(listed, 2);
});
test('a lost steer response can be reconciled without sending a second instruction', async t => {
  const { call, codex, store } = await fixture(t);
  const id = (await call('/v1/threads', {})).body.thread.id;
  const base = '/v1/threads/' + id;
  const body = { requestId: 'steer-recovery-1', expectedTurnId: 'turn-1', text: '补充测试' };
  await call(base + '/messages', { requestId: 'ordinary-request-1', text: '检查' });
  let attempts = 0;
  codex.rpc = async method => {
    if (method === 'turn/steer') { attempts++; throw new Error('timeout'); }
    return { data: [{ id: 'turn-1', items: [{ type: 'userMessage', clientId: body.requestId }] }] };
  };
  assert.equal((await call(base + '/steer', body)).body.state, 'unknown');
  store.state(id, 'idle');
  assert.equal((await call(base + '/steer', { ...body, checkOnly: true })).body.state, 'accepted');
  assert.equal(store.thread(id).status, 'idle');
  assert.equal(attempts, 1);
});
test('approvals remain pending until explicit per-request answer; cannot replay', async t => {
  const { call, codex } = await fixture(t);
  const id = (await call('/v1/threads', {})).body.thread.id;
  await call(`/v1/threads/${id}/messages`, { text: '检查', requestId: 'request-12345678' });
  codex.emit('request', { id: 5, method: 'item/commandExecution/requestApproval', params: { threadId: id, command: 'example', reason: 'test' } });
  const s = (await call(`/v1/threads/${id}`)).body;
  assert.equal(s.thread.status, 'approval'); assert.equal(codex.replies.length, 0);
  assert.deepEqual((await call('/v1/threads?include=approvals')).body.approvals, s.approvals);
  assert.deepEqual((await call('/v1/threads')).body.approvals, s.approvals);
  assert.equal(Object.hasOwn((await call('/v1/threads?limit=1&include=approvals')).body, 'approvals'), false);
  assert.equal((await call('/v1/approvals/' + s.approvals[0].id, { decision: 'acceptForSession' })).status, 400);
  assert.equal((await call('/v1/approvals/' + s.approvals[0].id, { decision: 'decline' })).status, 200);
  assert.deepEqual(codex.replies[0], { id: 5, result: { decision: 'decline' } });
  assert.equal((await call('/v1/approvals/' + s.approvals[0].id, { decision: 'accept' })).status, 409);
});
test('a submission receipt is scoped to its thread and survives failed execution and message pagination', async t => {
  const { call, codex, store } = await fixture(t);
  const id = (await call('/v1/threads', { title: '检查服务' })).body.thread.id;
  const other = (await call('/v1/threads', {})).body.thread.id;
  const requestId = 'request-receipt-01';
  const receiptUrl = thread => `/v1/threads/${thread}/updates?limit=1&requestId=${requestId}`;
  assert.equal((await call(receiptUrl(id))).body.receipt.state, 'missing');
  assert.equal((await call(`/v1/threads/${id}/messages`, { text: '检查', requestId })).body.receipt.state, 'accepted');
  const remoteId = store.thread(id).codexId;
  store.message(id, 'latest-output', 'assistant', '检查失败');
  codex.emit('notification', { method: 'turn/completed', params: { threadId: remoteId, turn: { status: 'failed' } } });
  const update = (await call(receiptUrl(id))).body;
  assert.deepEqual(update.receipt, { requestId, state: 'accepted' });
  assert.equal(update.thread.status, 'failed');
  assert.deepEqual(update.messages.map(message => message.id), ['latest-output']);
  assert.equal((await call(receiptUrl(other))).body.receipt.state, 'missing');
  assert.equal((await call(`/v1/threads/${id}/updates?requestId=invalid`)).status, 400);
  assert.deepEqual((await call('/v1/threads')).body.recentResults.map(thread => [thread.id, thread.status]), [[id, 'failed']]);
  assert.equal((await call(`/v1/threads/${id}/messages`, { text: '检查', requestId })).body.duplicate, true);
  assert.equal(codex.calls.filter(call => call.method === 'turn/start').length, 1);
});
test('a duplicate cannot clear a draft when the original start has no confirmed receipt', async t => {
  const { call, g, store } = await fixture(t);
  const id = (await call('/v1/threads', {})).body.thread.id;
  const requestId = 'request-pending-01';
  store.beginRequest(requestId, id);
  g.startingRequestId = requestId;
  const path = `/v1/threads/${id}/messages`;
  assert.equal((await call(path, { text: '检查', requestId })).body.receipt.state, 'starting');
  g.startingRequestId = null;
  assert.equal((await call(path, { text: '检查', requestId })).body.receipt.state, 'unknown');
});
test('a lost start reply is reconciled by client message ID without re-executing the turn', async t => {
  const { call, codex, store } = await fixture(t);
  const id = (await call('/v1/threads', {})).body.thread.id;
  const path = `/v1/threads/${id}/messages`;
  const requestId = 'receipt-network-loss';
  const send = { requestId, text: '检查状态' };
  const original = codex.rpc.bind(codex);
  let starts = 0, showRecord = false;
  codex.rpc = async (method, args) => {
    if (method === 'turn/start') {
      starts++;
      assert.equal(args.clientUserMessageId, requestId);
      throw new Error('连接中断');
    }
    if (method === 'thread/turns/list') {
      assert.equal(args.threadId, store.thread(id).codexId);
      if (!args.cursor) return { data: [{ id: 'other', items: [{ type: 'userMessage', clientId: 'other' }] }], nextCursor: 'p2' };
      return { data: showRecord ? [{ id: 'original-turn', items: [{ type: 'userMessage', clientId: requestId }] }] : [] };
    }
    return original(method, args);
  };
  assert.equal((await call(path, send)).body.receipt.state, 'unknown');
  assert.equal((await call(path, { ...send, text: '另一条指令' })).status, 409);
  assert.equal((await call(path, send)).body.receipt.state, 'unknown');
  showRecord = true;
  assert.equal((await call(`/v1/threads/${id}/updates?requestId=${requestId}`)).body.receipt.state, 'accepted');
  assert.equal(store.request(requestId).turnId, 'original-turn');
  assert.equal((await call(path, send)).body.receipt.state, 'accepted');
  assert.equal(starts, 1);
});

test('restart distinguishes preparation from dispatch and reconciles the persisted request', async t => {
  const dir = await mkdtemp(join(tmpdir(), 'workbench-receipts-'));
  const path = join(dir, 'test.db');
  const first = new Store(path);
  try {
    first.create('local-thread', 'Test');
    first.create('unfinished', 'Interrupted command');
    first.state('unfinished', 'running');
    first.message('unfinished', 'cmd', 'command', 'checking', 'running');
    first.message('unfinished', 'done', 'command', 'done', 'completed');
    first.remote('local-thread', 'remote-thread');
    first.beginRequest('prepared-request', 'local-thread', 'initial-hash');
    first.beginRequest('dispatched-request', 'local-thread', 'another-hash');
    first.finishRequest('dispatched-request', 'dispatching');
  } finally {
    first.close();
  }
  const store = new Store(path);
  assert.equal(store.thread('unfinished').status, 'interrupted');
  assert.deepEqual(store.messages('unfinished').map(m => m.status), ['interrupted', 'completed']);
  const { call, codex } = await fixture(t, { store });
  // Node runs after hooks in registration order. Close the gateway's SQLite handle before unlinking its files.
  t.after(() => rm(dir, { recursive: true, force: true }));
  const read = async id => (await call('/v1/threads/local-thread/updates?requestId=' + id)).body.receipt.state;
  assert.equal(await read('prepared-request'), 'failed');
  codex.rpc = async (method, args) => {
    assert.equal(method, 'thread/turns/list');
    assert.equal(args.threadId, 'remote-thread');
    return { data: [{ id: 'persisted-turn', items: [{ type: 'userMessage', clientId: 'dispatched-request' }] }] };
  };
  assert.equal(await read('dispatched-request'), 'accepted');
  assert.equal(store.request('dispatched-request').turnId, 'persisted-turn');
});

test('a completed turn with a lost reply retains its receipt even when history is unavailable', async t => {
  const { call, codex } = await fixture(t);
  const id = (await call('/v1/threads', {})).body.thread.id;
  const original = codex.rpc.bind(codex);
  codex.rpc = async (method, args) => {
    if (method !== 'turn/start') return original(method, args);
    const params = { threadId: args.threadId, turnId: 'turn-confirmed' };
    codex.emit('notification', { method: 'item/started', params: { ...params,
      item: { type: 'userMessage', clientId: args.clientUserMessageId } } });
    codex.emit('notification', { method: 'turn/completed', params: { ...params, turn: { id: params.turnId, status: 'completed' } } });
    throw new Error('回执超时');
  };
  const response = await call(`/v1/threads/${id}/messages`, { requestId: 'receipt-early-finish', text: '读取' });
  assert.equal(response.body.receipt.state, 'accepted');
  assert.equal(response.body.thread.status, 'idle');
});

test('a definite rejection can retry only the original input', async t => {
  const { call, codex } = await fixture(t);
  const id = (await call('/v1/threads', {})).body.thread.id;
  const original = codex.rpc.bind(codex);
  const path = `/v1/threads/${id}/messages`;
  const input = { text: '读取', requestId: 'receipt-invalid-start' };
  codex.rpc = (method, args) => {
    if (method === 'turn/start') throw Object.assign(new Error('invalid params'), { rpcCode: -32602 });
    return original(method, args);
  };
  await call(path, input);
  assert.equal((await call(`/v1/threads/${id}/updates?requestId=${input.requestId}`)).body.receipt.state, 'failed');
  codex.rpc = original;
  assert.equal((await call(path, { ...input, browserContext: { text: 'changed' } })).status, 409);
  assert.equal((await call(path, input)).body.receipt.state, 'accepted');
});

test('user questions require each answer; permission grants require an explicit decision', async t => {
  const { call, codex } = await fixture(t);
  const id = (await call('/v1/threads', {})).body.thread.id;
  codex.emit('request', { id: 8, method: 'item/tool/requestUserInput', params: { threadId: id, questions: [{ id: 'choice', question: '选择？' }] } });
  const a = (await call(`/v1/threads/${id}`)).body.approvals[0];
  assert.equal((await call('/v1/approvals/' + a.id, { answers: {} })).status, 400);
  await call('/v1/approvals/' + a.id, { answers: { choice: '保留' } });
  assert.deepEqual(codex.replies[0].result, { answers: { choice: { answers: ['保留'] } } });
  codex.emit('request', { id: 9, method: 'item/permissions/requestApproval', params: { threadId: id, permissions: { network: { enabled: true }, fileSystem: null } } });
  assert.equal(codex.replies.length, 1);
  const p = (await call(`/v1/threads/${id}`)).body.approvals[0];
  await call('/v1/approvals/' + p.id, { decision: 'accept' });
  assert.deepEqual(codex.replies[1].result, { permissions: { network: { enabled: true } }, scope: 'turn' });
  codex.emit('request', { id: 10, method: 'unknown/request', params: { threadId: id } });
  assert.equal(codex.replies[2].error.code, -32601);
});
test('process loss clears approvals and marks task interrupted', async t => {
  const { call, codex } = await fixture(t);
  const id = (await call('/v1/threads', {})).body.thread.id;
  await call(`/v1/threads/${id}/messages`, { text: '测试', requestId: 'request-12345678' });
  codex.emit('disconnected');
  assert.equal((await call(`/v1/threads/${id}`)).body.thread.status, 'interrupted');
});
test('empty conversations are local until first send, and remote events map to local history', async t => {
  const { call, codex, g, store } = await fixture(t);
  const id = (await call('/v1/threads', {})).body.thread.id;
  assert.equal(codex.calls.length, 0);
  g.loaded.clear(); // Simulate no loaded Codex session after a gateway restart.
  await call(`/v1/threads/${id}/messages`, { text: 'hello', requestId: 'request-persistence' });
  const remoteId = store.thread(id).codexId;
  assert.notEqual(id, remoteId);
  codex.emit('notification', { method: 'item/agentMessage/delta', params: { threadId: remoteId, itemId: 'msg-1', delta: 'persisted reply' } });
  codex.emit('notification', { method: 'turn/completed', params: { threadId: remoteId, turn: { status: 'completed' } } });
  const snapshot = (await call(`/v1/threads/${id}`)).body;
  assert.equal(snapshot.thread.status, 'idle');
  assert.equal(snapshot.messages.at(-1).text, 'persisted reply');
  assert.equal(codex.calls.find(c => c.method === 'turn/start').params.threadId, remoteId);
});
test('a rejected submission can retry its request ID without duplicating the user message', async t => {
  const { call, codex } = await fixture(t);
  const id = (await call('/v1/threads', {})).body.thread.id;
  const rpc = codex.rpc.bind(codex); let first = true;
  codex.rpc = async (method, params) => {
    if (method === 'turn/start' && first) {
      first = false;
      throw Object.assign(new Error('model unavailable'), { rpcCode: -32602 });
    }
    return rpc(method, params);
  };
  const message = { text: 'hello', requestId: 'request-retry-0001' };
  assert.equal((await call(`/v1/threads/${id}/messages`, message)).status, 500);
  assert.equal((await call(`/v1/threads/${id}/messages`, message)).status, 200);
  assert.equal((await call(`/v1/threads/${id}`)).body.messages.length, 1);
});
test('decline maps to cancel when Codex only offers accept/cancel', async t => {
  const { call, codex } = await fixture(t);
  const id = (await call('/v1/threads', {})).body.thread.id;
  codex.emit('request', { id: 20, method: 'item/commandExecution/requestApproval', params: { threadId: id, availableDecisions: ['accept', 'cancel'] } });
  const a = (await call(`/v1/threads/${id}`)).body.approvals[0];
  assert.equal((await call('/v1/approvals/' + a.id, { decision: 'decline' })).status, 200);
  assert.deepEqual(codex.replies[0].result, { decision: 'cancel' });
});


test('project allowlist is enforced and conversation keeps its original cwd', async t => {
  const { call, codex, g } = await fixture(t, {
    projects: [{ id: 'one', name: 'One', path: '/work/one' }, { id: 'two', name: 'Two', path: '/work/two' }],
    sharedWritableRoots: ['/work/two', '/work/shared'],
  });
  assert.equal((await call('/v1/threads', { projectId: '../../etc' })).status, 400);
  const id = (await call('/v1/threads', { projectId: 'two', cwd: '/untrusted' })).body.thread.id;
  await call(`/v1/threads/${id}/messages`, { text: 'inspect', requestId: 'project-request-123', writableRoots: ['/etc'] });
  assert.equal(codex.calls.find(c => c.method === 'thread/start').params.cwd, '/work/two');
  const turn = codex.calls.find(c => c.method === 'turn/start').params;
  assert.deepEqual(turn.sandboxPolicy, { type: 'workspaceWrite', writableRoots: ['/work/two', '/work/shared'], networkAccess: true });
  assert.equal(turn.approvalPolicy, 'on-request');
  assert.equal(turn.approvalsReviewer, 'user');
  codex.emit('notification', { method: 'turn/completed', params: { threadId: g.store.thread(id).codexId, turn: { status: 'completed' } } });
  g.projects = g.projects.filter(p => p.id !== 'two');
  assert.equal((await call(`/v1/threads/${id}/messages`, { text: 'again', requestId: 'project-request-456' })).status, 409);
});

test('retired host and proxy routes are unavailable', async t => {
  const { call } = await fixture(t);
  assert.equal((await call('/v1/hosts')).status, 404);
  assert.equal((await call('/v1/hosts/windows/v1/status')).status, 404);
  assert.equal((await call('/v1/hosts/windows/v1/threads', {})).status, 404);
  assert.equal((await call('/v1/threads')).status, 200);
});

test('server-selected full access applies to new and resumed conversations', async t => {
  const { call, codex, g, store } = await fixture(t, { codexAccess: 'danger-full-access' });
  const id = (await call('/v1/threads', {})).body.thread.id;
  const path = `/v1/threads/${id}/messages`;
  assert.equal((await call(path, { text: 'first', requestId: 'full-access-first' })).status, 200);
  const remoteId = store.thread(id).codexId;
  codex.emit('notification', { method: 'turn/completed', params: { threadId: remoteId, turn: { status: 'completed' } } });
  g.loaded.clear();
  assert.equal((await call(path, { text: 'resume', requestId: 'full-access-resume' })).status, 200);
  for (const method of ['thread/start', 'thread/resume']) {
    const { params } = codex.calls.find(call => call.method === method);
    assert.equal(params.sandbox, 'danger-full-access');
    assert.equal(params.approvalPolicy, 'never');
  }
  const turns = codex.calls.filter(call => call.method === 'turn/start');
  assert.equal(turns.length, 2);
  for (const { params } of turns) {
    assert.deepEqual(params.sandboxPolicy, { type: 'dangerFullAccess' });
    assert.equal(params.approvalPolicy, 'never');
    assert.equal(params.cwd, '/test/work');
  }
});

test('search original reader requires SSH and a URL present in the chosen report', async t => {
  const { call, store } = await fixture(t, { sshMobile: req => req.headers.authorization === 'SSH test' ? 'device' : null });
  const jobId = '22da8910-8945-4e65-9949-477e22991e82';
  store.prepare("INSERT INTO search_jobs(id,question,state,result) VALUES(?,?,'done',?)")
    .run(jobId, 'Question', JSON.stringify({ sources: [{url:'https://example.org/cited'}] }));
  const body = { jobId, url: 'https://example.org/another' };
  assert.equal((await call('/v1/search/article', body)).status, 401);
  assert.equal((await call('/v1/search/article', body, {Authorization:'SSH test'})).status, 404);
  assert.equal((await call('/v1/search/article/image', {url: body.url, key: '0'.repeat(64)},
    {Authorization:'SSH test'})).status, 403);
});
