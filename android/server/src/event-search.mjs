import { setTimeout as delay } from 'node:timers/promises';
import { createHash } from 'node:crypto';
import { addressKey, feedArticle } from './news-feed.mjs';

const segmenter = new Intl.Segmenter('zh', { granularity: 'word' });
const normalize = s => s.normalize('NFKC').toLowerCase();
const aliases = [
  ['大选', '选举', 'election', 'elections', 'vote', 'votes', 'voting'],
  ['地震', 'earthquake', 'quake'], ['洪水', 'flood', 'floods', 'flooding'],
  ['停火', 'ceasefire'], ['关税', 'tariff', 'tariffs'], ['发射', 'launch', 'launches'],
  ['调查', 'investigation', 'probe'], ['罢工', 'strike', 'strikes'],
  ['峰会', 'summit'], ['改革', 'reform', 'overhaul'], ['课程', 'curriculum']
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
function match(article, terms) {
  const title = normalize(article.title);
  const text = title + ' ' + normalize(article.summary || '');
  const vocabulary = new Set(words(text));
  const titleWords = new Set(words(title));
  const matches = (word, s, set) => set.has(word) || ((word.includes(' ') || /\p{Script=Han}/u.test(word)) && s.includes(word));
  let score = 0;
  for (const group of terms) {
    if (group.some(w => matches(w, title, titleWords))) score += 2;
    else if (group.some(w => matches(w, text, vocabulary))) score++;
    else return null;
  }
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
  const selected = [], rest = [], names = new Set();
  for (const hit of best) {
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
  return { version: 1, query: job.query, complete: job.done === job.total, done: job.done, total: job.total,
    unavailable: job.failed, cachedFeeds: job.cached, engines: job.engines, publisherCount: publishers.size,
    articles, views };
}

export function eventSearch({ sources, response, reader, engines, now }) {
  const jobs = new Map();
  return async function* search(params) {
    const q = params.get('q')?.trim();
    if (params.size !== 1 || !q || q.length > 100 || /[\x00-\x1f\x7f]/.test(q)) {
      throw Object.assign(new Error('请输入 1 至 100 字的事件关键词'), { status: 400 });
    }
    const key = normalize(q);
    let job = jobs.get(key);
    if (!job || now() - job.created > 120_000) {
      const terms = queryTerms(q);
      if (!terms.length) throw Object.assign(new Error('请补充人名、地点或事件关键词'), { status: 400 });
      if ([...jobs.values()].filter(j => !j.finished).length >= 4) throw Object.assign(new Error('搜索较多，请稍后重试'), { status: 429 });
      job = { query: q, terms, created: now(), done: 0, hits: [], engines: [], failed: 0, cached: 0 };
      jobs.set(key, job);
      if (jobs.size > 24) {
        const oldest = [...jobs].find(([, j]) => j.finished);
        if (oldest) jobs.delete(oldest[0]);
      }
      job.ready = sources().then(catalog => {
        job.catalog = catalog;
        const tasks = [];
        function collect(articles, via) {
          const hits = articles.filter(a => a.title && a.link).map(a => match({ ...a, via }, terms)).filter(Boolean);
          job.hits.push(...hits.sort((a, b) => b.score - a.score).slice(0, 50));
        }
        for (const source of catalog.values()) tasks.push(async () => {
          const { feed, stale } = await response(source);
          if (stale) job.cached++;
          collect(feed.rows.map(row => feedArticle(source, row)), '媒体订阅');
        });
        for (const engine of engines) {
          const status = { name: engine.name, state: engine.disabled ? 'disabled' : 'pending', count: 0 };
          job.engines.push(status);
          if (!engine.disabled) tasks.push(async () => {
            try {
              const rows = await engine.read(q);
              collect(rows, engine.name);
              status.state = 'ok';
              status.count = rows.length;
            } catch (error) { status.state = 'failed'; throw error; }
          });
        }
        job.total = tasks.length;
        job.finishedWork = Promise.all(tasks.map(async task => {
          try { await task(); } catch { job.failed++; } finally { job.done++; }
        })).then(() => { job.finished = true; });
      }).catch(error => { jobs.delete(key); throw error; });
    }
    await job.ready;
    let revision = -1;
    while (true) {
      if (revision !== job.done) {
        revision = job.done;
        yield { ...render(job, job.catalog, reader), query: q, revision };
      }
      if (revision === job.total) break;
      await Promise.race([job.finishedWork, delay(160)]);
    }
  };
}
