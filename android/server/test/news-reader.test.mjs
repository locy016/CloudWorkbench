import assert from 'node:assert/strict';
import { test } from 'node:test';
import { newsSourceCatalog } from '../src/news-sources.mjs';

const title = 'Trade delegations announce final agreement';
const paragraph = 'Trade delegates released the final agreement today. It includes separate chapters on tariffs, ' +
  'customs procedures, digital trade and cooperation between the participating authorities.';
const rss = (link, headline = title) => '<rss version="2.0"><channel><item>' +
  '<title>' + headline + '</title><link>' + link + '</link></item></channel></rss>';

test('full-text reader only fetches a registered article and returns ordered text blocks', async () => {
  const calls = [];
  const link = 'https://www.wto.org/news/release';
  const catalog = newsSourceCatalog({
    getResource: async () => rss(link),
    getArticlePage: async (url, options) => {
      calls.push(url.href);
      assert.deepEqual(options.hosts, ['www.wto.org']);
      return '<html><head><title>' + title + '</title></head><body><main><div id="contentarea">' +
        '<p>' + paragraph + '</p><h2>Implementation</h2><ul><li>Measures begin next year.</li></ul>' +
        '<script>externalTracker()</script><p hidden>Hidden tracking marker</p></div></main></body></html>';
    }
  });
  await assert.rejects(catalog.article(link), { status: 400 });
  await assert.rejects(catalog.article('a'.repeat(64)), { status: 404 });
  const approved = await catalog.news(new URLSearchParams({ source: 'wto-trade-news' }));
  const id = approved.articles[0].readerId;
  assert.match(id, /^[a-f0-9]{64}$/);
  const result = await catalog.article(id);
  assert.equal(result.id, id);
  assert.deepEqual(result.blocks, [
    { kind: 'paragraph', text: paragraph }, { kind: 'heading', text: 'Implementation' },
    { kind: 'bullet', text: 'Measures begin next year.' }
  ]);
  assert.equal(result.truncated, false);
  assert.deepEqual(await catalog.article(id), result);
  assert.deepEqual(calls, [link]);

  const unapproved = await catalog.news(new URLSearchParams({ source: 'un-geneva-headlines' }));
  assert.equal(unapproved.articles[0].readerId, null);
});

test('European Commission web shell is resolved through its publishing API', async () => {
  const catalog = newsSourceCatalog({
    getResource: async () => rss('https://ec.europa.eu/commission/presscorner/detail/en/statement_26_2557'),
    getArticlePage: async (url, options) => {
      assert.equal(url.origin + url.pathname, 'https://ec.europa.eu/commission/presscorner/api/documents');
      assert.deepEqual(Object.fromEntries(url.searchParams), { reference: 'STATEMENT/26/2557', language: 'en' });
      assert.equal(options.json, true);
      return {
        refCd: 'STATEMENT/26/2557',
        docuLanguageResource: { title, htmlContent: '<p>' + paragraph + '</p><p>Second paragraph.</p>' }
      };
    }
  });
  const result = await catalog.news(new URLSearchParams({ source: 'eu-commission-briefings' }));
  const body = await catalog.article(result.articles[0].readerId);
  assert.deepEqual(body.blocks.map(block => block.text), [paragraph, 'Second paragraph.']);
});

test('full text retains nested list and quote paragraphs and the article ending', async () => {
  const catalog = newsSourceCatalog({
    getResource: async () => rss('https://www.wto.org/news/release'),
    getArticlePage: async () => '<html lang="en"><head><title>' + title + '</title></head><body><div id="contentarea">' +
      '<p>' + paragraph + '</p><ul><li>First item<ul><li>Nested item</li></ul>Continued item</li></ul>' +
      '<blockquote><p>First line<br>second line</p><p>Second paragraph of the quote</p></blockquote>' +
      '<h6>Conclusion</h6><p>The last line.</p></div></body></html>'
  });
  const feed = await catalog.news(new URLSearchParams({ source: 'wto-trade-news' }));
  const body = await catalog.article(feed.articles[0].readerId);
  assert.deepEqual(body.blocks, [
    { kind: 'paragraph', text: paragraph },
    { kind: 'bullet', text: 'First item' },
    { kind: 'bullet', text: 'Nested item' },
    { kind: 'bullet', text: 'Continued item' },
    { kind: 'quote', text: 'First line second line' },
    { kind: 'quote', text: 'Second paragraph of the quote' },
    { kind: 'heading', text: 'Conclusion' },
    { kind: 'paragraph', text: 'The last line.' }
  ]);
  assert.equal(body.truncated, false);
});

test('a malformed EIA detail URL produces no reading or original link', async () => {
  const catalog = newsSourceCatalog({ getResource: async () => rss('https://www.eia.gov/todayinenergy/detail.php?id=') });
  const feed = await catalog.news(new URLSearchParams({ source: 'eia-energy-analysis' }));
  assert.equal(feed.articles[0].link, null);
  assert.equal(feed.articles[0].readerId, null);
});

test('search reader extracts cited HTML as text without a news catalog entry', async () => {
  const { readCitation } = await import('../src/news-reader.mjs');
  const url = new URL('https://example.org/doc');
  const body = await readCitation(url, { load: async (address, { hosts }) => {
    assert.equal(address, url);
    assert.deepEqual(hosts, [url.hostname]);
    return '<html lang="en"><head><title>Document</title></head><body><main><h1>Original title</h1><p>' +
      'This is the source paragraph with its original wording. '.repeat(6) +
      '</p><script>hidden script</script></main></body></html>';
  } });
  assert.equal(body.title, 'Original title');
  assert.equal(body.language, 'en');
  assert.ok(body.blocks.some(block => block.text.includes('source paragraph')));
  assert.ok(body.blocks.every(block => !block.text.includes('hidden script')));
});

test('citation images preserve inline position, captions, redirected base and lazy sources', async () => {
  const { readCitation } = await import('../src/news-reader.mjs');
  const url = new URL('https://example.org/old');
  const load = async () => ({ url: new URL('https://example.org/articles/a/'), content:
    '<html><head><base href="../media/"></head><body><article><p>' + paragraph +
    '<img src="data:image/png," data-src="scene.jpg" width="600" height="400" alt="Launch">After photo</p>' +
    '<figure><picture><source srcset="second.webp 900w"><img></picture><figcaption><p>Credit</p></figcaption></figure>' +
    '<div class="picinfo">Agency credit</div><div class="lineAd"><img src="ad.png"></div><button><img src="ui.png"></button><img src="tracker.png" width="1"><img src="http://invalid.test/a"></article></body></html>' });
  const body = await readCitation(url, { load, withImages: true });
  assert.deepEqual(body.blocks.map(b => b.kind), ['paragraph', 'image', 'paragraph', 'image', 'caption', 'caption']);
  assert.deepEqual(body.blocks[1], { kind: 'image', text: 'Launch', url: 'https://example.org/articles/media/scene.jpg', aspect: 1.5 });
  assert.equal(body.blocks[3].url, 'https://example.org/articles/media/second.webp');
  assert.equal(body.blocks.at(-2).text, 'Credit');
  assert.equal(body.blocks.at(-1).text, 'Agency credit');
  const legacy = await readCitation(url, { load });
  assert.ok(legacy.blocks.every(b => b.kind !== 'image'));
});

test('large source photographs return a bounded tablet rendition and small images retain their original bytes', async () => {
  const { default: sharp } = await import('sharp');
  const { readerImage } = await import('../src/news-reader.mjs');
  const small = await sharp({ create: { width: 20, height: 12, channels: 3, background: 'blue' } }).png().toBuffer();
  assert.equal(await readerImage(small), small);
  const large = await sharp({ create: { width: 2500, height: 1000, channels: 3, background: 'blue' } })
    .png({ compressionLevel: 0 }).toBuffer();
  assert.ok(large.length > 1024 * 1024);
  const resized = await readerImage(large);
  const info = await sharp(resized).metadata();
  assert.deepEqual([info.format, info.width, info.height], ['webp', 1800, 720]);
  assert.ok(resized.length < large.length);
});
