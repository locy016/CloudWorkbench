import test from 'node:test';
import assert from 'node:assert/strict';
import { existsSync, mkdtempSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { discoverWorkspaces, workspaceHeader } from '../src/workspaces.mjs';

test('skip hidden staging directories without reading or initializing their metadata', t => {
  const root = mkdtempSync(join(tmpdir(), 'workspace-'));
  t.after(() => rmSync(root, { recursive: true, force: true }));
  const stage = join(root, '.release.123');
  mkdirSync(stage);
  mkdirSync(join(root, '.cache'));
  writeFileSync(join(root, '.cache', 'README.md'), workspaceHeader('旧发布', '仅供回退', ''));
  mkdirSync(join(root, 'visible.project'));
  assert.deepEqual(discoverWorkspaces(root).map(p => p.id), ['visible.project']);
  assert.equal(existsSync(join(stage, 'README.md')), false);
});

test('discover, initialize, edit and remove a workspace without losing its documentation', t => {
  const root = mkdtempSync(join(tmpdir(), 'workspace-'));
  t.after(() => rmSync(root, { recursive: true, force: true }));
  assert.deepEqual(discoverWorkspaces(root), []);
  const dir = join(root, 'example'), file = join(dir, 'README.md');
  mkdirSync(dir); writeFileSync(join(root, 'ignored.txt'), '');
  assert.equal(discoverWorkspaces(root)[0].id, 'example');
  assert.match(readFileSync(file, 'utf8'), /技能提示词/);
  const initial = '# 示例\n\n已有说明。\n';
  writeFileSync(file, initial);
  assert.equal(discoverWorkspaces(root)[0].name, '示例');
  const generated = readFileSync(file, 'utf8');
  assert.ok(generated.startsWith(initial));
  discoverWorkspaces(root);
  assert.equal(readFileSync(file, 'utf8'), generated);
  writeFileSync(file, initial + workspaceHeader('新名', '新介绍', '核对输入。'));
  const [project] = discoverWorkspaces(root);
  assert.deepEqual([project.name, project.description, project.skillPrompt], ['新名','新介绍','核对输入。']);
  rmSync(dir, { recursive: true });
  assert.deepEqual(discoverWorkspaces(root), []);
});
