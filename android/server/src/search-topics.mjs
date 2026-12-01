import { addressKey } from './news-feed.mjs';
import { checkUrl } from './news-sources.mjs';

const hour = 3600000;
const refreshInterval = 5 * 60000;
const retryInterval = 60000;
const maximumTopics = 9;
const categories = {
  headlines: '要闻', current: '时事', trade: '贸易', society: '社会', humanities: '文化', military: '军事',
  science: '科技', health: '健康', diplomacy: '外交', environment: '环境', education: '教育', energy: '能源', transport: '交通'
};

const beijingDay = time => new Date(time + 8 * hour).toISOString().slice(0, 10);
const recent = (topic, now) => topic.date >= beijingDay(now - 48 * hour) && topic.date <= beijingDay(now);
const publishedTime = topic => topic.publishedAt ?? topic.date + 'T00:00:00+08:00';
const titleKey = title => title.normalize('NFKC').toLowerCase().replace(/[^\p{L}\p{N}]/gu, '');

export async function feedTopics(newsSources, now) {
  const { articles, sources, unavailable, cached, requestedSourceCount } =
    await newsSources.news(new URLSearchParams(), { includeReaderIds: false });
  if (unavailable.length + cached.length >= requestedSourceCount) throw new Error('当前没有可用的热点订阅源');

  const staleSources = new Set(cached.map(source => source.id));
  const sourceCategories = new Map(sources.map(source => [source.id, source.category]));
  const topics = [];
  for (const article of articles) {
    const time = Date.parse(article.time);
    if (article.timeKind !== 'published' || !Number.isFinite(time) || time > now || staleSources.has(article.sourceId)) continue;
    const date = beijingDay(time);
    if (!recent({ date }, now)) continue;
    let url;
    try { url = checkUrl(article.link, true); } catch { continue; }
    url.hash = '';
    const title = article.title.slice(0, 300);
    const subject = title.slice(0, 160);
    topics.push({
      headline: title.slice(0, 90), category: categories[sourceCategories.get(article.sourceId)] ?? '资讯',
      question: `“${subject}”报道了什么？`, hint: `“${subject}”有哪些值得关注的后续进展？`,
      date, publishedAt: new Date(time).toISOString(), title, url: url.href, quote: article.summary,
      status: 'feed', reason: '摘要来自新闻源，可打开原文阅读。'
    });
  }
  return topics;
}

function edition(fresh, previous, now) {
  const urls = new Set();
  const titles = new Set();
  const savedUrls = new Map(previous.map(topic => [addressKey(topic.url), topic.url]));
  // Prefer the current feed entry when it replaces a cached copy of the same article.
  const unique = [];
  for (const topic of [...fresh, ...previous]) {
    if (!recent(topic, now)) continue;
    const url = addressKey(topic.url);
    const title = titleKey(topic.title);
    if (urls.has(url) || titles.has(title)) continue;
    urls.add(url);
    titles.add(title);
    unique.push({ ...topic, url: savedUrls.get(url) ?? topic.url });
  }
  return unique.sort((a, b) => Date.parse(publishedTime(b)) - Date.parse(publishedTime(a)) ||
    a.url.localeCompare(b.url)).slice(0, maximumTopics);
}

export class TopicDesk {
  pending = null;
  nextRefreshAt = 0;
  unavailable = false;
  controller = new AbortController();

  constructor(store, readTopics, clock = Date.now) {
    this.store = store;
    this.readTopics = readTopics;
    this.clock = clock;
    store.db.exec('CREATE TABLE IF NOT EXISTS search_topics(id INTEGER PRIMARY KEY CHECK(id=1), generated INTEGER NOT NULL, items TEXT NOT NULL)');
  }

  record() {
    return this.store.prepare('SELECT generated,items FROM search_topics WHERE id=1').get();
  }

  lead(question) {
    const now = this.clock();
    const record = this.record();
    const topic = record && JSON.parse(record.items).find(t => (t.status === 'feed' || t.status === 'matched') &&
      recent(t, now) && (t.question === question || t.hint === question));
    if (!topic) return null;
    const { title, url, quote, date, status } = topic;
    return { title, url, quote, date, ...(status === 'feed' ? { kind: 'feed' } : {}) };
  }

  snapshot() {
    const now = this.clock();
    const record = this.record();
    const previous = record ? JSON.parse(record.items) : [];
    const topics = previous.filter(topic => recent(topic, now));
    const signal = this.controller.signal;
    if (!signal.aborted && !this.pending && now >= this.nextRefreshAt) {
      this.pending = Promise.resolve().then(() => this.readTopics(now)).then(fresh => {
        signal.throwIfAborted();
        const completedAt = this.clock();
        const items = JSON.stringify(edition(fresh, previous, completedAt));
        if (items !== (record?.items ?? '[]')) {
          this.store.prepare('INSERT OR REPLACE INTO search_topics VALUES(1,?,?)').run(completedAt, items);
        }
        this.nextRefreshAt = completedAt + refreshInterval;
        this.unavailable = false;
      }).catch(error => {
        if (signal.aborted) return;
        console.warn('热点更新失败：' + error.message);
        this.nextRefreshAt = this.clock() + retryInterval;
        this.unavailable = true;
      }).finally(() => { this.pending = null; });
    }
    return { state: this.pending ? 'refreshing' : this.unavailable ? 'unavailable' : 'ready',
      generatedAt: topics.length ? record.generated : null, topics };
  }

  async close() { this.controller.abort(); await this.pending; }
}
