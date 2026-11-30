// Layout nodes refer only to rows that survived source binding. No model-authored body text or URLs.
export function searchView(spec, rows) {
  const labels = new Set(rows.map(row => row.label));
  const title = value => typeof value === 'string' ? value.trim().slice(0, 64) : '';

  let budget = 64;
  function read(node, depth) {
    if (!node || depth > 5 || --budget < 0) return null;
    if (['fact', 'sources'].includes(node.type) && labels.has(node.row)) {
      const row = rows.find(r => r.label === node.row);
      const subject = title(node.subject);
      if (subject && !row.cells.some(cell => cell.subject === subject)) return null;
      const questions = Array.isArray(node.questions) ? node.questions.map(title).filter(Boolean).slice(0, 2) : [];
      return { type: node.type, row: node.row, subject, title: title(node.title), questions };
    }
    if (node.type === 'bars') {
      const row = rows.find(row => row.label === node.row);
      const unit = title(node.unit);
      if (!row || !unit || !Array.isArray(node.values) || node.values.length !== row.cells.length) return null;
      const bars = row.cells.map(cell => {
        const mark = node.values.find(v => v?.subject === cell.subject);
        if (!mark || !Number.isFinite(mark.value) || mark.value < 0) return null;
        const measures = cell.text.normalize('NFKC').matchAll(/(\d+(?:\.\d+)?)\s*([\p{L}%°]+)/gu);
        return [...measures].some(([, value, u]) => Number(value) === mark.value && u === unit)
          ? { type: 'fact', row: row.label, subject: cell.subject, value: mark.value } : null;
      });
      if (bars.length < 2 || bars.some(bar => !bar) || !bars.some(bar => bar.value > 0)) return null;
      return { type: 'bars', title: title(node.title) || row.label, unit, children: bars };
    }
    if (node.type === 'sequence') {
      const members = [...new Set(Array.isArray(node.rows) ? node.rows : [])].filter(label => labels.has(label)).sort();
      if (!members.length) return null;
      return { type: 'sequence', rows: members, title: title(node.title) };
    }
    if (!['group', 'beside', 'choose'].includes(node.type) || !Array.isArray(node.children)) return null;
    const children = node.children.slice(0, node.type === 'beside' ? 3 : 14).flatMap(child => {
      const parsed = read(child, depth + 1);
      return parsed ? [parsed] : [];
    });
    if (!children.length) return null;
    return { type: node.type, title: title(node.title), children };
  }
  return read(spec, 0);
}
