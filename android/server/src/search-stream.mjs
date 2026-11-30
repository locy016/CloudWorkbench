function changedRows(before, after) {
  const previous = new Map(before.map(value => [value.id, JSON.stringify(value)]));
  const ids = after.map(value => value.id);
  const upsert = after.filter(value => previous.get(value.id) !== JSON.stringify(value));
  if (!upsert.length && before.length === after.length && before.every((v, i) => v.id === ids[i])) return null;
  return { order: ids, upsert };
}

export function pageFrame(previous, current) {
  if (!previous) return { ...current, type: 'page' };
  const changed = {}, canvas = {}, tables = {};
  for (const [key, value] of Object.entries(current)) {
    if (!['canvas', 'articles', 'revision', 'complete'].includes(key) && JSON.stringify(previous[key]) !== JSON.stringify(value)) changed[key] = value;
  }
  for (const [key, value] of Object.entries(current.canvas)) {
    if (key !== 'blocks' && key !== 'evidence' && JSON.stringify(previous.canvas[key]) !== JSON.stringify(value)) canvas[key] = value;
  }
  for (const key of ['articles', 'blocks', 'evidence']) {
    const oldRows = key === 'articles' ? previous.articles : previous.canvas[key];
    const rows = key === 'articles' ? current.articles : current.canvas[key];
    const delta = changedRows(oldRows, rows);
    if (delta) tables[key] = delta;
  }
  return { type: 'patch', baseRevision: previous.revision, revision: current.revision, complete: current.complete,
    changed, canvas, tables };
}
