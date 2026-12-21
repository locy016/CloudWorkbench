import { constants } from 'node:fs';
import { open, readlink, realpath } from 'node:fs/promises';
import { extname, isAbsolute, relative, resolve, sep } from 'node:path';

const maximum = 12 * 1024 * 1024;
const markdownImageLink = /!?\[([^\[\]\r\n]*)\]\([ \t]*(?:<([^<>\r\n]+)>|([^\s<>()]+))[ \t]*\)/g;
const codexThreadId = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const formats = {
  '.png': ['image/png', bytes => bytes.subarray(0, 8).toString('hex') === '89504e470d0a1a0a'],
  '.jpg': ['image/jpeg', bytes => bytes.subarray(0, 3).toString('hex') === 'ffd8ff'],
  '.jpeg': ['image/jpeg', bytes => bytes.subarray(0, 3).toString('hex') === 'ffd8ff'],
  '.webp': ['image/webp', bytes => bytes.toString('ascii', 0, 4) === 'RIFF' && bytes.toString('ascii', 8, 12) === 'WEBP'],
};
const failure = (status, message) => Object.assign(new Error(message), { status });
const missing = () => failure(404, '此会话图片不存在或已移走');

function localImagePath(link) {
  let path;
  try { path = decodeURIComponent(link.replace(/^sandbox:(?=\/)/, '')); }
  catch { return null; }
  path = path.replace(/^\.\//, '');
  if (!path || path.startsWith('//') || /[:\\?#\p{Cc}]/u.test(path) ||
      path.split('/').includes('..') || !Object.hasOwn(formats, extname(path).toLowerCase())) return null;
  return path;
}

function imageLocation(path, roots, workspace) {
  const candidate = isAbsolute(path) ? resolve(path) : workspace && resolve(workspace, path);
  if (!candidate) return null;
  return roots.find(root => {
    const parts = relative(root, candidate).split(sep);
    return parts.every(part => part && !part.startsWith('.'));
  }) ? candidate : null;
}

export async function conversationImage({ text, link, workspace, codexId, generatedImagesRoot }) {
  if (!text || ![...text.matchAll(markdownImageLink)].some(match => (match[2] ?? match[3]) === link)) throw missing();
  const path = localImagePath(link);
  const roots = [
    workspace && resolve(workspace),
    generatedImagesRoot && codexThreadId.test(codexId ?? '') && resolve(generatedImagesRoot, codexId),
  ].filter(Boolean);
  const candidate = path && imageLocation(path, roots, workspace);
  if (!candidate) throw missing();

  let file;
  try {
    if (await realpath(candidate) !== candidate) throw missing();
    file = await open(candidate, constants.O_RDONLY | constants.O_NOFOLLOW | constants.O_NONBLOCK);
    // Verify the opened file as well, in case a parent was moved between lookup and open.
    if (await readlink(`/proc/self/fd/${file.fd}`) !== candidate) throw missing();
    const info = await file.stat();
    if (!info.isFile() || info.nlink !== 1) throw missing();
    if (info.size > maximum) throw failure(413, '图片超过 12 MB，无法预览或下载');
    const bytes = Buffer.alloc(info.size);
    const { bytesRead } = await file.read({ buffer: bytes, position: 0 });
    const after = await file.stat();
    if (bytesRead !== info.size || after.size !== info.size || after.mtimeMs !== info.mtimeMs) throw missing();
    const [mime, matches] = formats[extname(candidate).toLowerCase()];
    if (!matches(bytes)) throw failure(415, '图片内容与文件格式不符');
    return { mime, bytes };
  } catch (error) {
    if (error.status) throw error;
    if (['ENOENT', 'ENOTDIR', 'ELOOP', 'EACCES', 'EPERM'].includes(error.code)) throw missing();
    throw failure(503, '暂时无法读取会话图片，请重试');
  } finally { await file?.close(); }
}
