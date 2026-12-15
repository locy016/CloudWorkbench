import { constants, openSync, closeSync, readSync, readdirSync, writeSync, fstatSync } from 'node:fs';
import { join } from 'node:path';

const start = '<!-- workbench:workspace -->';
const end = '<!-- /workbench:workspace -->';
const commonPrompt = '先阅读本工作区的 README 和相关项目说明，再结合已有资料处理当前任务。';
const fields = ['名称', '介绍', '技能提示词'];

export function workspaceHeader(name, description, skillPrompt) {
  return [start, '## 工作区信息', '', ...[name, description, skillPrompt].map((v, i) => '- ' + fields[i] + '：' + v), end].join('\n');
}

function readWorkspace(root, id) {
  const path = join(root, id);
  const entry = readdirSync(path, { withFileTypes: true })
    .filter(e => /^readme\.md$/i.test(e.name))
    .sort((a, b) => (a.name === 'README.md' ? -1 : b.name === 'README.md' ? 1 : a.name.localeCompare(b.name)))[0];
  const fallback = { id, path, name: id, description: id + ' 的工作区。', skillPrompt: commonPrompt };
  if (entry && !entry.isFile()) return fallback;
  const file = join(path, entry?.name ?? 'README.md');
  const flags = constants.O_NOFOLLOW | constants.O_NONBLOCK;
  let fd;
  try {
    if (!entry) {
      try {
        fd = openSync(file, flags | constants.O_CREAT | constants.O_EXCL | constants.O_WRONLY, 0o644);
        writeSync(fd, '# ' + id + '\n\n' + workspaceHeader(id, fallback.description, commonPrompt) + '\n');
        return fallback;
      } catch (error) { if (error.code !== 'EEXIST') throw error; }
    }
    fd = openSync(file, flags | constants.O_RDONLY);
    const info = fstatSync(fd);
    if (!info.isFile()) return fallback;
    const block = 32768;
    const read = (offset, length) => {
      const bytes = Buffer.alloc(length);
      return bytes.subarray(0, readSync(fd, bytes, 0, length, offset)).toString('utf8');
    };
    const markdown = info.size <= 2 * block ? read(0, info.size)
      : read(0, block) + '\n' + read(info.size - block, block);
    const name = /^#\s+(.+)$/m.exec(markdown)?.[1].trim() || id;
    const at = markdown.indexOf(start), to = markdown.indexOf(end, at + start.length);
    if (at !== -1 && to !== -1) {
      const values = new Map([...markdown.slice(at + start.length, to).matchAll(/^-\s*(名称|介绍|技能提示词)\s*[：:]\s*(.+)$/gm)]
        .map(([, key, value]) => [key, value.trim()]));
      return { ...fallback, name: values.get('名称') || name, description: values.get('介绍') || fallback.description,
        skillPrompt: values.get('技能提示词') || commonPrompt };
    }
    const description = markdown.split(/\r?\n/).map(line => line.trim())
      .find(line => line && !/^[#|<!*`\[>-]/.test(line))?.slice(0, 250) || fallback.description;
    const project = { ...fallback, name, description };
    if (at !== -1) return project;
    closeSync(fd); fd = undefined;
    try {
      fd = openSync(file, flags | constants.O_WRONLY | constants.O_APPEND);
      if (fstatSync(fd).isFile()) writeSync(fd, '\n\n' + workspaceHeader(name, description, commonPrompt) + '\n');
    } catch (error) { if (!['EACCES','EROFS'].includes(error.code)) throw error; }
    return project;
  } finally { if (fd !== undefined) closeSync(fd); }
}

export function discoverWorkspaces(root) {
  const projects = [];
  for (const entry of readdirSync(root, { withFileTypes: true })) {
    // Ignore staging and metadata directories before readWorkspace can create a README.
    if (!entry.isDirectory() || entry.name.startsWith('.')) continue;
    try { projects.push(readWorkspace(root, entry.name)); }
    catch (error) {
      if (error.code === 'ENOENT' || error.code === 'ENOTDIR') continue;
      if (!['EACCES', 'EROFS', 'ELOOP'].includes(error.code)) throw error;
      projects.push({ id: entry.name, name: entry.name, path: join(root, entry.name), description: '', skillPrompt: '' });
    }
  }
  return projects.sort((a, b) => a.id.localeCompare(b.id, 'en'));
}
