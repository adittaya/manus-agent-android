import { execSync } from 'child_process';
import { writeFileSync, readFileSync, existsSync, mkdirSync } from 'fs';
import { tmpdir } from 'os';
import { join, dirname } from 'path';
import { randomUUID } from 'crypto';

function stripHtml(html) {
  return html
    .replace(/<script[^>]*>[\s\S]*?<\/script>/gi, '')
    .replace(/<style[^>]*>[\s\S]*?<\/style>/gi, '')
    .replace(/<nav[^>]*>[\s\S]*?<\/nav>/gi, '')
    .replace(/<footer[^>]*>[\s\S]*?<\/footer>/gi, '')
    .replace(/<header[^>]*>[\s\S]*?<\/header>/gi, '')
    .replace(/<[^>]+>/g, ' ')
    .replace(/&amp;/g, '&')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&#x27;/g, "'")
    .replace(/&#x2F;/g, '/')
    .replace(/\s+/g, ' ')
    .trim();
}

function extractTitle(html) {
  const m = html.match(/<title[^>]*>(.*?)<\/title>/i);
  return m ? m[1].trim() : 'No title';
}

export async function initBrowser() {}

export async function executeTool(action, params, screenshotFn) {
  switch (action) {
    case 'browse': return await browse(params);
    case 'python': return await python(params, screenshotFn);
    case 'bash': return await bashCommand(params, screenshotFn);
    case 'read': return await readFile(params);
    case 'write': return await writeFile(params);
    case 'think': return { success: true, output: 'Thinking step completed.' };
    case 'done': return { success: true, output: 'Task complete.' };
    default: return { success: false, output: `Unknown action: ${action}` };
  }
}

async function browse({ url }) {
  try {
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 15000);

    const res = await fetch(url, {
      signal: controller.signal,
      headers: { 'User-Agent': 'Mozilla/5.0 (compatible; ManusAgent/1.0)' },
      redirect: 'follow',
    });
    clearTimeout(timeout);

    const html = await res.text();
    const title = extractTitle(html);
    const text = stripHtml(html);

    return {
      success: true,
      output: `Title: ${title}\n\nPage content:\n${text.slice(0, 6000)}`,
    };
  } catch (err) {
    return { success: false, output: `Browse error: ${err.message}` };
  }
}

async function python({ code }, screenshotFn) {
  const file = join(tmpdir(), `manus_${randomUUID().slice(0, 8)}.py`);
  writeFileSync(file, code);
  try {
    const output = execSync(`python3 ${file} 2>&1`, {
      timeout: 30000,
      encoding: 'utf-8',
      maxBuffer: 10 * 1024 * 1024,
    });
    if (screenshotFn) screenshotFn(null);
    return { success: true, output: output.trim() };
  } catch (err) {
    return { success: false, output: `Python error:\n${err.stderr || err.message}` };
  }
}

async function bashCommand({ command }, screenshotFn) {
  try {
    const output = execSync(command, {
      timeout: 30000,
      encoding: 'utf-8',
      maxBuffer: 10 * 1024 * 1024,
      shell: '/bin/sh',
    });
    if (screenshotFn) screenshotFn(null);
    return { success: true, output: output.trim() };
  } catch (err) {
    return { success: false, output: `Command error (exit ${err.status}):\n${err.stderr || err.message}` };
  }
}

async function readFile({ path }) {
  try {
    const content = readFileSync(path, 'utf-8');
    return { success: true, output: content };
  } catch (err) {
    return { success: false, output: `Read error: ${err.message}` };
  }
}

async function writeFile({ path, content }) {
  try {
    const dir = dirname(path);
    if (!existsSync(dir)) mkdirSync(dir, { recursive: true });
    writeFileSync(path, content, 'utf-8');
    return { success: true, output: `Written ${content.length} bytes to ${path}` };
  } catch (err) {
    return { success: false, output: `Write error: ${err.message}` };
  }
}
