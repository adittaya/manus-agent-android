import { createServer } from 'http';
import { execSync } from 'child_process';
import { writeFileSync } from 'fs';
import { executeTool, initBrowser } from './tools.js';

const PORT = 3001;
let lastScreenshot = null;

function takeScreenshot() {
  try {
    const buf = execSync(
      'import -window root /tmp/manus_screen.jpeg 2>&1 && base64 /tmp/manus_screen.jpeg',
      { timeout: 5000, encoding: 'utf-8', shell: '/bin/bash' }
    );
    return buf.trim();
  } catch {
    try {
      const buf = execSync('xwd -root | convert xwd:- jpeg:- | base64', {
        timeout: 5000, encoding: 'utf-8', shell: '/bin/bash',
      });
      return buf.trim();
    } catch {
      return null;
    }
  }
}

function onScreenshot(screenshot) {
  if (screenshot) lastScreenshot = screenshot;
  else {
    const s = takeScreenshot();
    if (s) lastScreenshot = s;
  }
}

const server = createServer(async (req, res) => {
  const corsHeaders = {
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type',
  };

  if (req.method === 'OPTIONS') {
    res.writeHead(204, corsHeaders);
    res.end();
    return;
  }

  const url = new URL(req.url, `http://localhost:${PORT}`);

  if (req.method === 'GET' && url.pathname === '/health') {
    res.writeHead(200, { 'Content-Type': 'application/json', ...corsHeaders });
    res.end(JSON.stringify({ status: 'ok' }));
    return;
  }

  if (req.method === 'GET' && url.pathname === '/screenshot') {
    const s = takeScreenshot() || lastScreenshot;
    res.writeHead(200, { 'Content-Type': 'application/json', ...corsHeaders });
    res.end(JSON.stringify({ screenshot: s }));
    return;
  }

  if (req.method === 'POST' && url.pathname === '/execute') {
    let body = '';
    for await (const chunk of req) body += chunk;
    try {
      const { action, params } = JSON.parse(body);
      const result = await executeTool(action, params || {}, onScreenshot);
      // Always include the latest screenshot so the frontend gets live display updates
      const screenshot = lastScreenshot || takeScreenshot();
      res.writeHead(200, { 'Content-Type': 'application/json', ...corsHeaders });
      res.end(JSON.stringify({ ...result, screenshot }));
    } catch (err) {
      res.writeHead(400, { 'Content-Type': 'application/json', ...corsHeaders });
      res.end(JSON.stringify({ success: false, output: `Parse error: ${err.message}` }));
    }
    return;
  }

  res.writeHead(404, corsHeaders);
  res.end('Not found');
});

server.listen(PORT, () => {
  console.log(`Manus sandbox server running on port ${PORT}`);
  initBrowser();
});
