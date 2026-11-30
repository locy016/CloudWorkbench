import test from 'node:test';
import assert from 'node:assert/strict';
import { collectPassages, bindResult } from '../src/search.mjs';

const docs = [
  { title: 'Manufacturer A', url: 'https://example.org/a', snippet: 'Up to 20 hours of video playback.' },
  { title: 'Manufacturer B', url: 'https://example.net/b', snippet: 'Up to 22 hours of video playback.' }
];

test('keeps engine evidence and collapses duplicate tracking links', () => {
  const passages = [];
  collectPassages([...docs, { ...docs[0], url: docs[0].url + '?utm_source=test#top' },
    { ...docs[1], url: 'javascript:alert(1)' }], passages);
  assert.equal(passages.length, 2);
  assert.equal(passages[0].quote, docs[0].snippet);
});

test('comparison requires evidence for the measurement on each side', () => {
  const passages = [];
  collectPassages(docs, passages);
  const spec = { kind: 'comparison', subjects: ['A','B'], rows: [{ label: '播放时长', cells: [
    { subject: 'A', text: '最长 20 小时', refs: [1] },
    { subject: 'B', text: '最长 22 小时', refs: [2, 999] }
  ] }] };
  assert.equal(bindResult(spec, passages).rows[0].cells[1].sources[0].url, docs[1].url);
  spec.rows[0].cells[1].refs = [1];
  assert.deepEqual(bindResult(spec, passages).rows, []);
});
