const names = { compare: '横向比较', travel: '行程规划', learn: '概念学习', tools: '工具与清单',
  media: '影像探索', event: '事件追踪', explore: '主题探索' };
const openPattern = /开源|开放源代码|open[- ]source|github\.com/i;
function fragments(article) {
  const raw = article.summary?.trim() || article.title;
  return (raw.match(/[^。！？!?\n]+[。！？!?]?/gu) || [raw]).flatMap(line =>
    line.split(/(?<=[.])\s+(?=[A-Z])/)).map(s => s.trim()).filter(Boolean).slice(0, 4);
}

// All visible assertions resolve to a literal span of a single source. Plans contain only component types and references.
export function searchCanvas(plan, articles, topicGroups, now) {
  const evidence = [], byArticle = new Map();
  for (const a of articles) {
    const refs = fragments(a).map((text, i) => {
      const id = a.id + '.' + i;
      evidence.push({ id, source_id: a.id, text, field: a.summary ? (a.kind === 'document' ? '正文节选' : '来源摘要') : '原始标题' });
      return id;
    });
    for (const [index, text] of (a.passages ?? []).entries()) {
      const id = a.id + '.body' + index;
      evidence.push({ id, source_id: a.id, text, field: '原文段落' });
      refs.push(id);
    }
    byArticle.set(a.id, refs);
  }
  const first = a => byArticle.get(a.id)[0];
  const quality = a => (a.kind === 'document' ? 5 : 0) + (a.sourceId ? 3 : 0) + (a.summary ? 2 : 0) +
    (a.time && now - Date.parse(a.time) < 30 * 86400_000 ? 1 : 0);
  const ranked = [...articles].sort((a, b) => quality(b) - quality(a));
  const diverse = ranked.filter((a, i) => ranked.findIndex(other => other.publisher === a.publisher) === i);
  const blocks = [];
  const cells = rows => rows.filter(c => c.refs.length);
  function block(id, kind, title, entries) {
    const result = cells(entries);
    if (result.length) blocks.push({ id, kind, title, cells: result });
  }
  const subjectCells = plan.subjects.map(label => {
    const exact = a => a.title.toLowerCase() === label.toLowerCase();
    const matches = ranked.filter(a => exact(a) || a.subject === label || a.title.toLowerCase().includes(label.toLowerCase()));
    matches.sort((a, b) => Number(exact(b)) - Number(exact(a)));
    return { label, refs: matches.slice(0, 3).map(first) };
  });
  if (plan.intent === 'compare') block('matrix', 'matrix', '对象对比', subjectCells);
  const matrix = blocks.find(b => b.id === 'matrix');
  if (matrix) {
    const byId = new Map(evidence.map(e => [e.id, e]));
    matrix.rows = [['基本说明', null], ['结构与原理', /结构|原理|材料|电解质|材料|mechanism|structure|consists/i],
      ['应用与用途', /应用|用于|用途|适用|用於|used (?:in|for)|application/i],
      ['成本与限制', /成本|价格|限制|风险|缺点|風險|cost|limitation|risk/i]].map(([label, pattern]) => {
      const values = {};
      for (const cell of matrix.cells) {
        const candidates = cell.refs.flatMap(ref => byArticle.get(byId.get(ref).source_id));
        const ref = pattern ? candidates.find(id => pattern.test(byId.get(id).text)) : candidates[0];
        if (ref) values[cell.label] = ref;
      }
      return { label, values };
    }).filter(row => Object.keys(row.values).length);
  }
  if (plan.intent === 'travel') block('guide', 'steps', '行程准备', [
    { label: '目的地概况', refs: ranked.filter(a => a.kind === 'document').slice(0, 2).map(first) },
    { label: '交通与路线', refs: ranked.filter(a => /交通|路线|train|route|transport|rail/i.test(a.title + a.summary)).slice(0, 3).map(first) },
    { label: '景点与活动', refs: ranked.filter(a => /景点|游览|参观|景区|visit|museum|attraction/i.test(a.title + a.summary)).slice(0, 3).map(first) }]);
  if (plan.intent === 'tools') block('check', 'steps', '待核对清单', ranked.slice(0, 8).map(a => ({ label: a.title, refs: [first(a)] })));
  if (plan.intent === 'media') block('media', 'explorer', '影像与出处', ranked.filter(a => a.via.includes('Wikimedia Commons')).map(a => ({ label: a.title, refs: [first(a)] })));
  if (plan.intent === 'learn') block('concept', 'explorer', '概念与应用', ranked.filter(a => a.kind === 'document').slice(0, 5)
    .map(a => ({ label: a.title, refs: byArticle.get(a.id) })));
  if (plan.intent !== 'event') block('topics', 'explorer', '相关议题', topicGroups.slice(0, 8).map(group =>
    ({ label: group[0].title, refs: group.slice(0, 3).map(first) })));
  // Surface comparable numeric wording for verification without inferring which source is correct.
  const measures = new Map();
  for (const item of evidence) {
    const article = articles.find(a => a.id === item.source_id);
    if (!article.time || plan.intent !== 'event') continue;
    for (const m of item.text.matchAll(/(投票率|得票率|同比增长|turnout)\s*(?:为|约为|为约|was|of|at|:|：)?\s*(\d+(?:\.\d+)?)\s*[%％]/gi)) {
      const key = article.time.slice(0, 10) + ' · ' + m[1].toLowerCase();
      if (!measures.has(key)) measures.set(key, []);
      measures.get(key).push({ value: Number(m[2]), publisher: article.publisher, ref: item.id });
    }
  }
  const differences = [...measures].filter(([, rows]) => rows.some(a => rows.some(b =>
    a.value !== b.value && a.publisher !== b.publisher)));
  block('differences', 'matrix', '不同来源的数值待核对', differences.map(([label, rows]) => ({ label, refs: rows.map(r => r.ref) })));
  block('angles', 'matrix', '来源视角', diverse.slice(0, 8).map(a => ({ label: a.publisher,
    refs: [first(a), ...byArticle.get(a.id).filter(id => id.includes('.body')).slice(0, 1)] })));
  const dated = articles.filter(a => a.time && a.timeKind === 'published');
  block('time', 'timeline', '按时间浏览', [...new Set(dated.map(a => a.time.slice(0, 10)))].slice(0, 10).map(label =>
    ({ label, refs: dated.filter(a => a.time.startsWith(label)).slice(0, 5).map(first) })));
  const days = [...new Set(dated.map(a => a.time.slice(0, 10)))].slice(0, 10);
  if (days.length > 1) block('coverage', 'chart', '本页资料发布时间分布', days.reverse().map(label =>
    ({ label, refs: dated.filter(a => a.time.startsWith(label)).map(first) })));
  const lead = plan.intent === 'compare' ? subjectCells.flatMap(c => c.refs.slice(0, 1)) : diverse.slice(0, 2).map(first);
  return { intent: plan.intent, title: names[plan.intent], queries: plan.queries, evidence, lead, blocks,
    openSourceIds: articles.filter(a => openPattern.test(a.title + ' ' + a.summary + ' ' + a.link)).map(a => a.id) };
}
