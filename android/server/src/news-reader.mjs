import { createHash } from 'node:crypto';
import { get } from 'node:https';
import { Readability } from '@mozilla/readability';
import { parseHTML } from 'linkedom';
import { decodeResource } from './resource-formats.mjs';

const maxPageBytes = 2 * 1024 * 1024;
const maxText = 80_000;
const maxBlocks = 500;
const referenceLifetime = 3 * 60 * 60 * 1000;
const cacheLifetime = 15 * 60 * 1000;
const blockKinds = new Map([
  ['P', 'paragraph'], ['H2', 'heading'], ['H3', 'heading'], ['H4', 'heading'], ['H5', 'heading'],
  ['H6', 'heading'], ['LI', 'bullet'], ['BLOCKQUOTE', 'quote'], ['PRE', 'paragraph'], ['DT', 'heading'], ['DD', 'paragraph'],
  ['TR', 'paragraph']
]);
const text = value => value?.replace(/\s+/g, ' ').trim() ?? '';
const fail = (status, message) => Object.assign(new Error(message), { status });
const unavailable = readReason => Object.assign(fail(503, '来源暂未提供可读取的正文'), { readReason });

function articleUrl(value, hosts, base) {
  try {
    const url = new URL(value, base);
    if (url.protocol === 'https:' && !url.port && !url.username && !url.password && hosts.includes(url.hostname)) {
      url.hash = '';
      return url;
    }
  } catch {}
  return null;
}

export async function readerImage(bytes) {
  if (bytes.length <= 1024 * 1024) return bytes;
  const { default: sharp } = await import('sharp');
  return sharp(bytes, { limitInputPixels: 80_000_000 }).autoOrient()
    .resize({ width: 1800, height: 2400, fit: 'inside', withoutEnlargement: true })
    .webp({ quality: 82, effort: 2 }).toBuffer();
}

export async function readPage(url, { hosts, lookup, json = false, image = false, location = false, redirectUrl }) {
  const signal = AbortSignal.timeout(image ? 30_000 : 8_000);
  const types = image ? ['image/jpeg', 'image/png', 'image/gif', 'image/webp', 'image/avif'] : json ? ['application/json'] : ['text/html', 'application/xhtml+xml'];
  for (let redirects = 0; redirects <= 2; redirects++) {
    const response = await new Promise((resolve, reject) => {
      get(url, { lookup, family: 4, autoSelectFamily: false, agent: false, signal,
        headers: { Accept: types.join(', '), 'Accept-Encoding': 'identity', 'User-Agent': 'CloudWorkbench/1.0' }
      }, resolve).on('error', reject);
    });
    if ([301, 302, 303, 307, 308].includes(response.statusCode)) {
      response.destroy();
      if (!response.headers.location) throw unavailable('网页要求跳转，但未返回目标地址。');
      url = redirectUrl ? redirectUrl(new URL(response.headers.location, url).href) : articleUrl(response.headers.location, hosts, url);
      if (!url) throw unavailable('网页跳转到了允许读取的来源范围之外。');
      continue;
    }
    const type = response.headers['content-type'] ?? '';
    if (response.statusCode !== 200 || !types.includes(type.split(';')[0].trim().toLowerCase())) {
      response.destroy();
      throw unavailable(response.statusCode !== 200 ? `来源网站返回 HTTP ${response.statusCode}。` : '该地址返回的内容不是可核验的 HTML 网页。');
    }
    const chunks = [];
    let size = 0;
    for await (const chunk of response) {
      size += chunk.length;
      if (image && size > 24 * 1024 * 1024) throw unavailable('配图超过 24 MiB。');
      if (!image && size > maxPageBytes) throw unavailable('网页超过单次读取的 2 MiB 上限。');
      chunks.push(chunk);
    }
    const bytes = Buffer.concat(chunks);
    if (image) return readerImage(bytes);
    const charset = !json && !/;\s*charset\s*=/i.test(type)
      ? /<meta\b[^>]*\bcharset\s*=\s*["']?([\w.-]+)/i.exec(bytes.subarray(0, 8_192).toString('latin1'))?.[1]
      : null;
    const content = decodeResource(bytes, charset ? `${type}; charset=${charset}` : type, json ? 'json' : 'html');
    return location ? { content, url } : content;
  }
  throw unavailable('网页连续跳转，超过读取上限。');
}

function articleWords(value) {
  return new Set(value.normalize('NFKC').toLowerCase().match(/[\p{L}\p{N}]+/gu) ?? []);
}

function titleMatches(expected, actual) {
  const tokens = [...articleWords(expected)];
  const present = articleWords(actual);
  return tokens.length > 0 && tokens.filter(token => present.has(token)).length >= Math.ceil(tokens.length * 0.65);
}

function articleImage(node, base) {
  const width = Number.parseInt(node.getAttribute('width'), 10);
  const height = Number.parseInt(node.getAttribute('height'), 10);
  if ((width > 0 && width <= 2) || (height > 0 && height <= 2)) return null;
  const srcset = element => (element?.getAttribute('data-srcset') || element?.getAttribute('srcset') || '')
    .split(',').map(entry => entry.trim().split(/\s+/)).filter(([url]) => url && !url.startsWith('data:'))
    .sort((a, b) => Math.abs((parseInt(a[1]) || 1) - 900) - Math.abs((parseInt(b[1]) || 1) - 900))
    .map(([url]) => url);
  const picture = node.parentElement?.tagName === 'PICTURE' ? node.parentElement : null;
  const candidates = [node.getAttribute('data-src'), node.getAttribute('data-original'), node.getAttribute('data-lazy-src'),
    ...srcset(node), ...srcset(picture?.querySelector('source')), node.getAttribute('src')];
  for (const candidate of candidates.filter(Boolean)) {
    try {
      const url = new URL(candidate, base);
      if (url.protocol !== 'https:' || url.username || url.password || url.port || url.href.length > 3500 || /\.svgz?$/i.test(url.pathname)) continue;
      url.hash = '';
      return { kind: 'image', text: text(node.getAttribute('alt')).slice(0, 400), url: url.href,
        ...(width > 0 && height > 0 ? { aspect: width / height } : {}) };
    } catch {}
  }
  return null;
}

function* readableBlocks(container, base, block = { kind: null, value: '' }) {
  for (const node of container.childNodes) {
    if (node.nodeType === 3) { if (block.kind) block.value += node.textContent; continue; }
    if (node.nodeType !== 1) continue;
    const tag = node.tagName;
    if (tag === 'BR') { block.value += ' '; continue; }
    if (base && tag === 'IMG') {
      const image = articleImage(node, base);
      if (image) {
        if (text(block.value)) yield { kind: block.kind, text: text(block.value) };
        block.value = '';
        yield image;
      }
      continue;
    }
    const kind = base && (tag === 'FIGCAPTION' || node.matches('.picinfo,.wp-caption-text,.image-caption,.photo-caption'))
      ? 'caption' : blockKinds.get(tag);
    if (!kind) {
      yield* readableBlocks(node, base, block);
      continue;
    }
    const before = text(block.value);
    if (before) yield { kind: block.kind, text: before };
    block.value = '';
    if (tag === 'TR') {
      const cells = [...node.querySelectorAll('th,td')].map(cell => text(cell.textContent)).filter(Boolean);
      if (cells.length) yield { kind, text: cells.join(' · ') };
    } else {
      const nested = { kind: tag === 'P' && ['bullet', 'quote', 'caption'].includes(block.kind) ? block.kind : kind, value: '' };
      yield* readableBlocks(node, base, nested);
      const after = text(nested.value);
      if (after) yield { kind: nested.kind, text: after };
    }
  }
}

function extractBlocks(container, base) {
  let chars = 0;
  let truncated = false;
  const blocks = [];
  let images = 0;
  for (const row of readableBlocks(container, base)) {
    const { kind, text: value } = row;
    if (kind === 'image' && ++images > 32) continue;
    if (blocks.length === maxBlocks || chars === maxText) {
      truncated = true;
      break;
    }
    const remaining = maxText - chars;
    const end = /[\ud800-\udbff]/.test(value[remaining - 1] ?? '') ? remaining - 1 : remaining;
    if (end > 0) blocks.push({ ...row, text: value.slice(0, end) });
    chars += Math.min(remaining, value.length);
    if (value.length > remaining) {
      truncated = true;
      break;
    }
  }
  return chars >= 80 && blocks.some(block => !['image', 'heading', 'caption'].includes(block.kind)) ? { blocks, truncated } : null;
}

const cleanup = 'script,style,noscript,template,nav,aside,footer,form,iframe,svg,[hidden],[aria-hidden="true"],' +
  '.share-links,.social-share,.gem-c-share-links,.field--name-field-social-media';

function cleanDocument(document, base) {
  document.querySelectorAll(cleanup).forEach(node => node.remove());
  if (base) document.querySelectorAll('button,[role="button"],.articleTopBtnBox,.lineAd,.storeicon,.advertisement,.ad-container')
    .forEach(node => node.remove());
}

function bodyFromHtml(html, expectedTitle, trustedTitle = null, base = null) {
  const { document } = parseHTML(html);
  const titles = [trustedTitle, document.querySelector('meta[property="og:title"]')?.getAttribute('content'),
    document.querySelector('h1')?.textContent, document.title].map(text);
  if (expectedTitle != null && !titles.some(title => titleMatches(expectedTitle, title))) throw unavailable();
  cleanDocument(document, base);
  if (trustedTitle) return extractBlocks(document);
  const primary = document.querySelector('.govuk-govspeak, .field--name-body, #contentarea, .ecl-editorial-article');
  if (base && !primary) {
    const article = document.querySelector('article');
    if (article?.querySelector('img')) {
      const extracted = extractBlocks(article, base);
      if (extracted) return extracted;
    }
  }
  if (primary) {
    const extracted = extractBlocks(primary, base);
    if (extracted) return extracted;
  }
  const article = new Readability(document, { maxElemsToParse: 12_000, charThreshold: 80 }).parse();
  if (!article?.content) return null;
  const cleaned = parseHTML(article.content).document;
  cleanDocument(cleaned, base);
  return extractBlocks(cleaned, base);
}

export async function readCitation(url, { lookup, load = readPage, withImages = false }) {
  const loaded = await load(url, { hosts: [url.hostname], lookup, location: true });
  const html = typeof loaded === 'string' ? loaded : loaded.content;
  const { document } = parseHTML(html);
  const title = text(document.querySelector('h1')?.textContent || document.title);
  let base = withImages ? loaded.url || url : null;
  const declaredBase = document.querySelector('base[href]')?.getAttribute('href');
  if (base && declaredBase) { try { base = new URL(declaredBase, base); } catch {} }
  let content = bodyFromHtml(html, null, null, base);
  if (!content) {
    cleanDocument(document, base);
    content = extractBlocks(document.querySelector('article,main') ?? document.body, base);
  }
  if (!content) throw unavailable('未能从网页提取可阅读的正文。');
  const sample = content.blocks.slice(0, 12).map(b => b.text).join(' ');
  const declared = document.documentElement?.getAttribute('lang')?.toLowerCase().split(/[-_]/)[0];
  const language = declared || (/\b(?:the|with|from|which|this|that|and|are)\b/gi.test(sample) &&
    !/[\u3400-\u9fff]{4}/u.test(sample) ? 'en' : null);
  return { ...content, title, language };
}

function commissionDocument(url) {
  if (url.hostname !== 'ec.europa.eu') return null;
  const match = /^\/commission\/presscorner\/detail\/([a-z]{2})\/([a-z]{2,12})_(\d{2})_(\d+)\/?$/i.exec(url.pathname);
  if (!match) return null;
  const [, language, kind, year, number] = match;
  const reference = `${kind.toUpperCase()}/${year}/${number}`;
  const api = new URL('https://ec.europa.eu/commission/presscorner/api/documents');
  api.search = new URLSearchParams({ reference, language }).toString();
  return { api, reference };
}

export function newsReader({ lookup, getArticlePage = readPage, now = Date.now } = {}) {
  const references = new Map();
  const cache = new Map();
  const pending = new Map();

  return {
    remember(article, source) {
      const url = article.link && source && articleUrl(article.link, source.readerHosts);
      if (!url) return null;
      if (['www.bbc.co.uk', 'www.bbc.com'].includes(url.hostname) && url.pathname.startsWith('/news/videos/')) return null;
      const id = createHash('sha256').update(article.sourceId).update('\0').update(url.href).digest('hex');
      references.delete(id);
      references.set(id, { ...article, storedAt: now() });
      if (references.size > 640) references.delete(references.keys().next().value);
      return id;
    },
    async read(id, catalog) {
      if (!/^[0-9a-f]{64}$/.test(id ?? '')) throw fail(400, '资讯标识无效');
      const article = references.get(id);
      const source = article && catalog.get(article.sourceId);
      const url = source && articleUrl(article.link, source.readerHosts);
      if (!url || now() - article.storedAt > referenceLifetime) throw fail(404, '请刷新资讯后重新打开正文');
      const saved = cache.get(id);
      if (saved && now() - saved.createdAt < cacheLifetime) return saved.value;
      if (pending.has(id)) return pending.get(id);
      if (pending.size >= 4) throw fail(429, '正文读取请求较多，请稍后重试');
      const load = (async () => {
        const hosts = source.readerHosts;
        const commission = commissionDocument(url);
        let content;
        if (commission) {
          const document = await getArticlePage(commission.api, { hosts, lookup, json: true });
          const language = document.docuLanguageResource;
          if (document.refCd !== commission.reference || typeof language?.htmlContent !== 'string' ||
              typeof language.title !== 'string') throw unavailable();
          content = bodyFromHtml(language.htmlContent, article.title, language.title);
          if (content && typeof language.language === 'string') {
            content.language = language.language.toLowerCase().split(/[-_]/)[0];
          }
        } else {
          const html = await getArticlePage(url, { hosts, lookup });
          content = bodyFromHtml(html, article.title);
          const language = /<html\b[^>]*\blang\s*=\s*['"]?([a-z]{2,3})(?=['"\s>_-])/i.exec(html.slice(0, 8_192))?.[1];
          if (content && language) content.language = language.toLowerCase();
        }
        if (!content) throw unavailable();
        const value = { id, ...content };
        cache.delete(id);
        cache.set(id, { createdAt: now(), value });
        if (cache.size > 32) cache.delete(cache.keys().next().value);
        return value;
      })().catch(() => { throw unavailable(); }).finally(() => { pending.delete(id); });
      pending.set(id, load);
      return load;
    }
  };
}
