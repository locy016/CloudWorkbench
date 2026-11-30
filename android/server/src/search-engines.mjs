import { isIP } from 'node:net';
import { parseFeed, sourceTime } from './resource-formats.mjs';

function publicLink(value) {
  const url = typeof value === 'string' && value.length <= 4096 && URL.parse(value);
  if (!url || !['http:', 'https:'].includes(url.protocol) || url.username || url.password || url.port ||
      !url.hostname.includes('.') || isIP(url.hostname) || /\.(?:local|localhost|internal)$/i.test(url.hostname)) return null;
  return url;
}

function fromRss(name, url, xml) {
  return parseFeed(xml, 'rss', url).rows.slice(0, 50).flatMap(row => {
    let link = publicLink(row.link);
    if (name === 'Bing 新闻' && link?.hostname === 'www.bing.com' && link.pathname === '/news/apiclick.aspx') {
      link = publicLink(link.searchParams.get('url'));
    }
    if (!link || !row.title || !row.publisher) return [];
    const suffix = ' - ' + row.publisher;
    const title = row.title.endsWith(suffix) ? row.title.slice(0, -suffix.length) : row.title;
    // Google RSS descriptions can contain a list of other stories and headlines.
    return [{ title: title.slice(0, 512), summary: name === 'Google 新闻' ? '' : row.summary.slice(0, 512),
      publisher: row.publisher.replace(/\s+on MSN(?:\.com)?$/i, '').slice(0, 100), link: link.href,
      publisherHost: publicLink(row.publisherSite)?.hostname ?? null, time: row.published, timeKind: row.timeKind }];
  });
}

export async function jsonResults(url, options) {
  const result = await fetch(url, { ...options, redirect: 'error', signal: AbortSignal.timeout(8000) });
  if (!result.ok || !result.headers.get('content-type')?.includes('json')) throw new Error('Search provider unavailable');
  const chunks = [];
  let size = 0;
  for await (const chunk of result.body) {
    size += chunk.length;
    if (size > 1024 * 1024) throw new Error('Search response exceeds limit');
    chunks.push(chunk);
  }
  return JSON.parse(Buffer.concat(chunks).toString('utf8'));
}

function apiArticle(title, snippet, publisher, address, date, timeKind) {
  const link = publicLink(address);
  if (!link || typeof title !== 'string' || !title.trim()) return [];
  const text = value => String(value ?? '').replace(/<[^>]+>/g, '').replace(/\s+/g, ' ').trim();
  const time = sourceTime(date);
  return [{ title: text(title).slice(0, 512), summary: text(snippet).slice(0, 512),
    publisher: (text(publisher) || link.hostname).slice(0, 100), link: link.href, time, timeKind: time && timeKind }];
}

export function knowledgeEngines(plan, getXml, json = jsonResults) {
  const wiki = (query, site) => {
    const lang = /\p{Script=Han}/u.test(query) ? 'zh' : 'en';
    const url = new URL('https://' + lang + '.' + site + '.org/w/api.php');
    url.search = new URLSearchParams({ action: 'query', generator: 'search', gsrsearch: query, gsrlimit: '3',
      prop: 'extracts|info', exintro: '1', explaintext: '1', exlimit: '3', exchars: '650',
      inprop: 'url', variant: 'zh-cn', format: 'json', formatversion: '2' });
    return url;
  };
  const result = [];
  const headers = { Accept: 'application/json', 'User-Agent': 'CloudWorkbench/1.0 (https://github.com/locy016/CloudWorkbench)' };
  for (const subject of plan.subjects.slice(0, 3)) {
    const travel = plan.intent === 'travel';
    const site = travel ? 'wikivoyage' : 'wikipedia';
    const publisher = travel ? '维基导游' : '维基百科';
    result.push({ name: publisher + ' · ' + subject, subject, async read() {
      const data = await json(wiki(subject, site), { headers });
      if (data.error) throw Error('Wiki unavailable');
      return (data.query?.pages ?? []).sort((a, b) => a.index - b.index).flatMap(r =>
        apiArticle(r.title, r.extract, publisher, r.fullurl, null, null).map(a => ({ ...a, kind: 'document' })));
    } });
  }
  const term = plan.subjects.join(' ');
  result.push({ name: 'Bing 网页', async read() {
    const url = new URL('https://www.bing.com/search');
    url.search = new URLSearchParams({ q: term, format: 'rss' });
    return parseFeed(await getXml(url, 'rss'), 'rss', url).rows.slice(0, 10).flatMap(r =>
      apiArticle(r.title, r.summary, publicLink(r.link)?.hostname, r.link, null, null));
  } });
  if (['learn', 'compare', 'explore'].includes(plan.intent)) result.push({ name: 'Crossref', async read() {
    const url = new URL('https://api.crossref.org/works');
    url.search = new URLSearchParams({ 'query.bibliographic': term, rows: '4', select: 'title,URL,published,abstract,publisher' });
    const data = await json(url, { headers });
    return data.message.items.flatMap(r => {
      const parts = r.published?.['date-parts']?.[0];
      const date = parts?.length === 3 ? parts.map((p, i) => String(p).padStart(i ? 2 : 4, '0')).join('-') : null;
      return apiArticle(r.title?.[0], r.abstract, r.publisher, r.URL, date, 'published');
    });
  } });
  if (plan.intent === 'media') result.push({ name: 'Wikimedia Commons', async read() {
    const url = new URL('https://commons.wikimedia.org/w/api.php');
    url.search = new URLSearchParams({ action: 'query', generator: 'search', gsrnamespace: '6',
      gsrsearch: plan.queries.at(-1), gsrlimit: '6', prop: 'info', inprop: 'url', format: 'json', formatversion: '2' });
    const data = await json(url, { headers });
    return (data.query?.pages ?? []).flatMap(r => apiArticle(r.title, '', 'Wikimedia Commons', r.fullurl, null, null));
  } });
  return result;
}

export function searchEngines(getXml, env = process.env, json = jsonResults) {
  return [
    { name: 'Google 新闻', async read(q) {
      const zh = /\p{Script=Han}/u.test(q);
      const url = new URL('https://news.google.com/rss/search');
      url.search = new URLSearchParams({ q, hl: zh ? 'zh-CN' : 'en-US', gl: zh ? 'CN' : 'US', ceid: zh ? 'CN:zh-Hans' : 'US:en' });
      return fromRss(this.name, url, await getXml(url, 'rss'));
    } },
    { name: 'Bing 新闻', async read(q) {
      const url = new URL('https://www.bing.com/news/search');
      url.search = new URLSearchParams({ q, format: 'RSS', setlang: /\p{Script=Han}/u.test(q) ? 'zh-cn' : 'en-us' });
      return fromRss(this.name, url, await getXml(url, 'rss'));
    } },
    { name: '百度搜索', disabled: !env.WORKBENCH_BAIDU_SEARCH_KEY, async read(q) {
      const data = await json('https://qianfan.baidubce.com/v2/ai_search/web_search', { method: 'POST',
        headers: { Authorization: 'Bearer ' + env.WORKBENCH_BAIDU_SEARCH_KEY, 'Content-Type': 'application/json' },
        body: JSON.stringify({ messages: [{ role: 'user', content: q }], search_source: 'baidu_search_v2',
          edition: 'standard', resource_type_filter: [{ type: 'web', top_k: 10 }] }) });
      return data.references.slice(0, 10).flatMap(r => apiArticle(r.title, r.snippet, r.website, r.url, r.date, 'published'));
    } },
    { name: 'Brave Search', disabled: !env.WORKBENCH_BRAVE_SEARCH_KEY, async read(q) {
      const url = new URL('https://api.search.brave.com/res/v1/news/search');
      url.search = new URLSearchParams({ q, count: '15', search_lang: /\p{Script=Han}/u.test(q) ? 'zh-hans' : 'en' });
      const data = await json(url, { headers: { 'X-Subscription-Token': env.WORKBENCH_BRAVE_SEARCH_KEY, Accept: 'application/json' } });
      return data.results.slice(0, 15).flatMap(r => apiArticle(r.title, r.description, r.profile?.name, r.url, r.page_age, 'indexed'));
    } }
  ];
}
