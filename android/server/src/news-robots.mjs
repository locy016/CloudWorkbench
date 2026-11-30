import { get } from 'node:https';
import robotsParser from 'robots-parser';

function fetchPolicy(url, lookup) {
  return new Promise((resolve, reject) => {
    const req = get(url, { lookup, family: 4, signal: AbortSignal.timeout(3000),
      headers: { 'User-Agent': 'CloudWorkbench/1.0', Accept: 'text/plain' } }, res => {
      if (res.statusCode === 404 || res.statusCode === 410) { res.resume(); resolve(''); return; }
      if (res.statusCode !== 200) { res.destroy(); reject(Error('Policy unavailable')); return; }
      let bytes = 0;
      const chunks = [];
      res.on('error', reject);
      res.on('data', chunk => {
        bytes += chunk.length;
        if (bytes > 512 * 1024) req.destroy(Error('Policy too large'));
        else chunks.push(chunk);
      });
      res.on('end', () => resolve(Buffer.concat(chunks).toString('utf8')));
    });
    req.on('error', reject);
  });
}

export function autoReadPolicy(lookup, now = Date.now, load = fetchPolicy) {
  const cache = new Map();
  return async (link, hosts) => {
    const url = URL.parse(link);
    if (url?.protocol !== 'https:' || url.port || url.username || url.password || !hosts?.includes(url.hostname)) return false;
    let entry = cache.get(url.origin);
    if (!entry || now() - entry.at >= 3600_000) {
      const robots = new URL('/robots.txt', url);
      entry = { at: now(), next: 0, reader: load(robots, lookup).then(text => robotsParser(robots.href, text)).catch(() => null) };
      cache.set(url.origin, entry);
      if (cache.size > 128) cache.delete(cache.keys().next().value);
    }
    const rules = await entry.reader;
    if (!rules || rules.isAllowed(url.href, 'CloudWorkbench') === false || now() < entry.next) return false;
    entry.next = now() + Math.max(2, rules.getCrawlDelay('CloudWorkbench') || 0) * 1000;
    return true;
  };
}
