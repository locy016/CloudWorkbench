import { setTimeout as delay } from 'node:timers/promises';
import { createHash, randomUUID } from 'node:crypto';
import { addressKey, feedArticle } from './news-feed.mjs';
import { planSearch } from './query-plan.mjs';
import { searchCanvas } from './search-canvas.mjs';
import { pageFrame } from './search-stream.mjs';

const segmenter = new Intl.Segmenter('zh', { granularity: 'word' });
const normalize = s => s.normalize('NFKC').toLowerCase();
const aliases = [
  ['大选', '选举', 'election', 'elections', 'vote', 'votes', 'voting'],
  ['地震', 'earthquake', 'quake'], ['洪水', 'flood', 'floods', 'flooding'],
  ['停火', 'ceasefire'], ['关税', 'tariff', 'tariffs'], ['发射', 'launch', 'launches'],
  ['调查', 'investigation', 'probe'], ['罢工', 'strike', 'strikes'],
  ['峰会', 'summit'], ['改革', 'reform', 'overhaul'], ['课程', 'curriculum'], ['教育', 'education'], ['能源', 'energy']
];
const regions = ['zh', 'en'].map(locale => new Intl.DisplayNames(locale, { type: 'region', fallback: 'none' }));
for (const first of 'ABCDEFGHIJKLMNOPQRSTUVWXYZ') for (const second of 'ABCDEFGHIJKLMNOPQRSTUVWXYZ') {
  const code = first + second;
  const names = regions.map(display => display.of(code));
  if (names.every(Boolean)) aliases.push(names.map(normalize));
}
const synonyms = new Map(aliases.flatMap(group => group.map(key => [key, group])));
const noise = new Set('a an as at by for from in is of on the to and after new with will that this its has have are says said latest news live 的 与 和 在 最新 报道'.split(' '));
function words(s) {
  const parts = normalize(s).match(/[\p{L}\p{N}]+/gu) ?? [];
  return parts.flatMap(part => /\p{Script=Han}/u.test(part)
    ? [...segmenter.segment(part)].filter(x => x.isWordLike).map(x => x.segment) : [part]);
}
function queryTerms(query) {
  return [...new Set(words(query).filter(w => !noise.has(w)))].map(w => synonyms.get(w) || [w]);
}
function match(article, terms, broad = false) {
  const title = normalize(article.title);
  const text = title + ' ' + normalize(article.summary || '');
  const vocabulary = new Set(words(text));
  const titleWords = new Set(words(title));
  const matches = (word, s, set) => set.has(word) || ((word.includes(' ') || /\p{Script=Han}/u.test(word)) && s.includes(word));
  let score = 0;
  let matched = 0;
  for (const group of terms) {
    if (group.some(w => matches(w, title, titleWords))) score += 2;
    else if (group.some(w => matches(w, text, vocabulary))) score++;
    else continue;
    matched++;
  }
  if (!matched || (broad ? matched < Math.ceil(terms.length / 2) : matched !== terms.length)) return null;
  const context = new Set([...vocabulary].filter(w => !noise.has(w) && w.length >= 2 && !terms.some(g => g.includes(w)))
    .map(w => w.length > 4 ? w.replace(/s$/, '') : w));
  return { article, score, context };
}

function related(seed, hit, termCount) {
  if (seed === hit) return true;
  const distance = Math.abs(Date.parse(seed.article.time) - Date.parse(hit.article.time));
  if (Number.isFinite(distance) && distance > 10 * 86400_000) return false;
  let shared = 0;
  for (const word of hit.context) if (seed.context.has(word)) shared++;
  return shared >= 2 || (termCount >= 2 && shared >= 1 && distance < 4 * 86400_000);
}

function publisherKey(name) {
  const alias = name.match(/(?:^|[（( ])(BBC|NPR|DW|NASA|CNN|Reuters|Associated Press)(?:$|[）) ]|新闻)/i);
  return normalize(alias?.[1] ?? name).replace(/[^\p{L}\p{N}]/gu, '');
}

function render(job, catalog, reader) {
  const byUrl = new Map(), byTitle = new Map(), unique = [];
  // Prefer the publisher's feed (which also supports the in-app reader) over aggregators.
  const sorted = [...job.hits].sort((a, b) => Number(!!b.article.sourceId) - Number(!!a.article.sourceId) ||
    b.score - a.score || (b.article.time ?? '').localeCompare(a.article.time ?? '') || a.article.title.localeCompare(b.article.title));
  for (const hit of sorted) {
    const a = hit.article;
    const url = addressKey(a.link);
    const title = publisherKey(a.publisher) + '/' + normalize(a.title).replace(/[^\p{L}\p{N}]/gu, '');
    const existing = byUrl.get(url) ?? byTitle.get(title);
    const entry = existing ?? { ...hit, via: new Set() };
    entry.via.add(a.via);
    byUrl.set(url, entry);
    byTitle.set(title, entry);
    if (!existing) unique.push(entry);
  }
  const ranked = unique.sort((a, b) => b.score - a.score || (b.article.time ?? '').localeCompare(a.article.time ?? ''));
  // Choose an actual report as the anchor. Each member must independently match it.
  let best = [], bestScore = -1;
  for (const seed of ranked.slice(0, 24)) {
    const group = ranked.filter(hit => related(seed, hit, job.terms.length));
    const publishers = new Set(group.map(hit => publisherKey(hit.article.publisher))).size;
    const score = seed.score + Math.min(publishers, 8) * 2 + Math.min(group.length, 12) / 12;
    if (score > bestScore) { best = group; bestScore = score; }
  }
  const groups = [best];
  if (job.plan && job.plan.intent !== 'event') {
    let remaining = ranked.filter(hit => !best.includes(hit));
    while (remaining.length && groups.length < 8) {
      const group = remaining.filter(hit => related(remaining[0], hit, job.terms.length));
      groups.push(group);
      remaining = remaining.filter(hit => !group.includes(hit));
    }
  }
  const selected = [], rest = [], names = new Set();
  const candidates = groups.length > 1 ? groups.flatMap(g => g.slice(0, 5)).concat(best.slice(5)) : best;
  for (const hit of candidates) {
    const key = publisherKey(hit.article.publisher);
    (names.has(key) ? rest : selected).push(hit);
    names.add(key);
  }
  const articles = selected.concat(rest).slice(0, 32).map(({ article, via }) => {
    const host = new URL(article.link).hostname;
    const source = catalog.get(article.sourceId) ?? [...catalog.values()].find(s => s.readerHosts.includes(host));
    const readerId = source ? reader.remember({ ...article, sourceId: source.id }, source) : null;
    return { ...article, id: createHash('sha256').update(addressKey(article.link)).digest('hex'),
      via: [...via].sort(), readerId };
  }).sort((a, b) => (b.time ?? '').localeCompare(a.time ?? '') || a.title.localeCompare(b.title));
  const timeline = new Map(), publishers = new Map();
  for (const a of articles) {
    const named = publisherKey(a.publisher);
    if (!publishers.has(named)) publishers.set(named, { title: a.publisher, items: [] });
    publishers.get(named).items.push(a.id);
    const day = a.time?.slice(0, 10) ?? '日期未提供';
    if (!timeline.has(day)) timeline.set(day, { title: day, items: [] });
    timeline.get(day).items.push(a.id);
  }
  const views = [];
  if (articles.length) views.push({ id: 'timeline', title: '按时间浏览', groups: [...timeline.values()] });
  if (publishers.size > 1) views.push({ id: 'sources', title: '对照来源', groups: [...publishers.values()] });
  const evidence = [...publishers.values()].slice(0, 3).map(group => {
    const article = articles.find(a => a.id === group.items[0]);
    return { ref: article.id, field: article.summary ? 'summary' : 'title' };
  });
  if (evidence.length) views.push({ id: 'brief', title: '报道摘录', evidence });
  let canvas;
  if (job.plan) {
    const byLink = new Map(articles.map(a => [a.link, a]));
    const topics = groups.map(g => g.map(h => byLink.get(h.article.link)).filter(Boolean)).filter(g => g.length);
    canvas = searchCanvas(job.plan, articles, topics, job.created);
    canvas.planner = job.planner;
    canvas.pageId = job.id;
    canvas.synthesis = job.synthesis ?? { beginner: [], detailed: [] };
    if (job.synthesis?.dimensions.length) {
      const matrix = canvas.blocks.find(b => b.id === 'matrix');
      if (matrix) matrix.rows = job.synthesis.dimensions;
    }
    if (job.plan.layout) canvas.blocks.sort((a, b) =>
      (job.plan.layout.includes(a.id) ? job.plan.layout.indexOf(a.id) : 20) -
      (job.plan.layout.includes(b.id) ? job.plan.layout.indexOf(b.id) : 20));
  }
  return { version: canvas ? 2 : 1, canvas, query: job.query, complete: job.done === job.total, done: job.done, total: job.total,
    unavailable: job.failed, cachedFeeds: job.cached, engines: job.engines, publisherCount: publishers.size,
    articles, views };
}

export function eventSearch({ sources, response, reader, engines, extraEngines = () => [], modelPlan, synthesize, canRead, now }) {
  const jobs = new Map();
  return async function* search(params) {
    const q = params.get('q')?.trim();
    const explore = params.get('mode') === 'explore';
    const parentId = params.get('parent');
    const parent = explore && parentId ? [...jobs.values()].find(j => j.id === parentId) : null;
    if (params.size !== (explore ? 2 + Number(parentId !== null) : 1) || !q || q.length > (explore ? 240 : 100) ||
        (parentId !== null && !/^[a-f0-9-]{36}$/.test(parentId)) || /[\x00-\x1f\x7f]/.test(q)) {
      throw Object.assign(new Error('请输入 1 至 100 字的事件关键词'), { status: 400 });
    }
    const contextQuery = parent ? (parent.query.slice(0, 100) + ' · ' + q).slice(0, 240) : q;
    if (parentId && !parent) throw Object.assign(new Error('上次搜索页面已过期'), { status: 410 });
    const plan = explore ? planSearch(contextQuery) : null;
    const normalized = normalize(q).replace(/[？?。.!！]+$/g, '').trim();
    const equivalent = plan?.intent === 'learn' && (/^什么是/.test(normalized) || /是什么$/.test(normalized));
    const key = explore ? JSON.stringify([parentId, plan.intent, equivalent ? plan.subjects.map(normalize) : normalized]) : normalize(q);
    let job = jobs.get(key);
    if (!job || now() - job.created > 120_000) {
      const terms = queryTerms(plan ? plan.subjects.join(' ') : q);
      if (!terms.length) throw Object.assign(new Error('请补充人名、地点或事件关键词'), { status: 400 });
      if ([...jobs.values()].filter(j => !j.finished).length >= 4) throw Object.assign(new Error('搜索较多，请稍后重试'), { status: 429 });
      job = { id: randomUUID(), query: contextQuery, plan, planner: modelPlan ? 'pending' : 'rules', terms, created: now(),
        done: 0, hits: [], engines: [], failed: 0, cached: 0 };
      if (parent) {
        const followTerms = queryTerms(q);
        job.hits.push(...parent.hits.map(h => match(h.article, followTerms, true)).filter(Boolean).slice(0, 32));
      }
      jobs.set(key, job);
      if (jobs.size > 24) {
        const oldest = [...jobs].find(([, j]) => j.finished);
        if (oldest) jobs.delete(oldest[0]);
      }
      job.ready = sources().then(catalog => {
        job.catalog = catalog;
        const tasks = [];
        function collect(articles, via, subject, searchTerms = terms) {
          const hits = articles.filter(a => a.title && a.link).map(a => match({ ...a, via, subject },
            subject ? queryTerms(subject) : searchTerms, explore && plan.intent !== 'event')).filter(Boolean);
          job.hits.push(...hits.sort((a, b) => b.score - a.score).slice(0, 50));
        }
        const relevantFeeds = [...catalog.values()].filter(s => {
          if (plan?.intent === 'travel') return ['transport', 'humanities', 'headlines'].includes(s.category);
          if (plan?.intent === 'tools' || plan?.intent === 'media') return ['science', 'education', 'headlines'].includes(s.category);
          return true;
        });
        for (const source of relevantFeeds) tasks.push(async () => {
          const { feed, stale } = await response(source);
          if (stale) job.cached++;
          collect(feed.rows.map(row => feedArticle(source, row)), '媒体订阅');
        });
        const providers = explore ? [...engines, ...extraEngines(plan)] : engines;
        for (const engine of providers) {
          const status = { name: engine.name, state: engine.disabled ? 'disabled' : 'pending', count: 0 };
          job.engines.push(status);
          if (!engine.disabled) tasks.push(async () => {
            try {
              const rows = await engine.read(contextQuery);
              collect(rows, engine.name, engine.subject);
              status.state = 'ok';
              status.count = rows.length;
            } catch (error) { status.state = 'failed'; throw error; }
          });
        }
        if (explore && modelPlan) tasks.push(async () => {
          try {
            const refined = await modelPlan(contextQuery);
            job.plan = refined;
            job.planner = 'model';
            const extra = extraEngines(refined).filter(e => !providers.some(p => p.name === e.name));
            const alternatives = refined.queries.filter(v => normalize(v) !== normalize(contextQuery));
            const routes = alternatives.map((query, i) => {
              const targeted = extraEngines({ ...refined, subjects: [query] });
              const route = refined.intent === 'event' ? providers.find(e => e.name === (i % 2 ? 'Bing 新闻' : 'Google 新闻'))
                : targeted.find(e => e.name === (i === 1 && ['compare', 'learn'].includes(refined.intent) ? 'Crossref' : 'Bing 网页'));
              return route && { name: route.name + ' · ' + query, query, read: () => route.read(query) };
            }).filter(Boolean);
            const reads = [...extra.slice(0, 3), ...routes.slice(0, 3)];
            job.total += reads.length;
            await Promise.all(reads.map(async engine => {
              const info = { name: engine.name, state: 'pending', count: 0 };
              job.engines.push(info);
              try {
                const rows = await engine.read(q);
                collect(rows, engine.name, engine.subject, queryTerms(engine.query || contextQuery));
                info.state = 'ok'; info.count = rows.length;
              } catch { info.state = 'failed'; job.failed++; }
              finally { job.done++; }
            }));
          } catch { job.planner = 'rules'; }
        });
        job.total = tasks.length + (explore ? 1 : 0) + (explore && synthesize ? 1 : 0);
        job.finishedWork = Promise.all(tasks.map(async task => {
          try { await task(); } catch { job.failed++; } finally { job.done++; }
        })).then(async () => {
          if (explore) {
            try {
              const candidates = job.hits.filter(h => h.article.sourceId).sort((a, b) => b.score - a.score);
              const selected = candidates.filter((h, i) => candidates.findIndex(o => o.article.publisher === h.article.publisher) === i).slice(0, 2);
              await Promise.allSettled(selected.map(async ({ article }) => {
                const source = catalog.get(article.sourceId);
                if (!await canRead?.(article.link, source.readerHosts)) return;
                const id = reader.remember(article, source);
                if (!id) return;
                const body = await reader.read(id, catalog);
                article.passages = body.blocks.filter(b => b.kind !== 'heading' && b.text.length > 40)
                  .slice(0, 2).map(b => b.text.slice(0, 360));
              }));
            } finally { job.done++; }
            if (synthesize) {
              try { job.synthesis = await synthesize(contextQuery, job.plan, render(job, catalog, reader)); }
              catch { job.synthesis = null; }
              finally { job.done++; }
            }
          }
          job.finished = true;
        });
      }).catch(error => { jobs.delete(key); throw error; });
    }
    await job.ready;
    let revision = -1;
    let previous;
    while (true) {
      if (revision !== job.done) {
        revision = job.done;
        const page = { ...render(job, job.catalog, reader), query: q, revision };
        if (explore) {
          delete page.views;
          const frame = pageFrame(previous, page);
          previous = structuredClone(page);
          yield frame;
        } else yield page;
      }
      if (revision === job.total) break;
      await Promise.race([job.finishedWork, delay(160)]);
    }
  };
}
