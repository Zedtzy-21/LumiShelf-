import express from 'express';
import cors from 'cors';
import dotenv from 'dotenv';
import { createClient } from '@supabase/supabase-js';
import { GoogleGenAI, Type } from '@google/genai';

dotenv.config();

const app = express();
const PORT = process.env.PORT || 3001;

// Disable Express fingerprinting and apply baseline HTTP security headers.
app.disable('x-powered-by');
const frontendOrigins = (process.env.FRONTEND_URL || '')
  .split(',')
  .map((origin) => {
    try {
      return new URL(origin.trim()).origin;
    } catch {
      return null;
    }
  })
  .filter(Boolean);

function isAllowedOrigin(origin) {
  if (!origin) return true;
  if (
    origin === 'http://localhost:5173'
    || origin === 'https://lumishelf-web.wasmer.app'
    || frontendOrigins.includes(origin)
  ) return true;
  return /^https:\/\/lumishelf(?:-[a-z0-9-]+)?\.wasmer\.app$/i.test(origin);
}

app.use((req, res, next) => {
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('X-Frame-Options', 'DENY');
  res.setHeader('Referrer-Policy', 'strict-origin-when-cross-origin');
  res.setHeader('Permissions-Policy', 'camera=(), microphone=(), geolocation=()');
  next();
});

app.use(cors({
  origin(origin, callback) {
    if (isAllowedOrigin(origin)) return callback(null, true);
    return callback(new Error('CORS origin denied'));
  },
  methods: ['GET', 'POST', 'PUT', 'DELETE', 'OPTIONS'],
  allowedHeaders: ['Content-Type', 'Authorization', 'x-device-id'],
  optionsSuccessStatus: 204
}));
app.use(express.json({ limit: '1mb' }));

function sendInternalError(res, error, context) {
  console.error(`[${context}]`, error);
  return res.status(500).json({ error: 'An unexpected server error occurred.' });
}

/**
 * Lightweight in-memory fixed-window rate limiter.
 * Uses Express's resolved client IP (req.ip), not an untrusted raw
 * X-Forwarded-For header. If deployed behind a trusted reverse proxy,
 * configure app.set('trust proxy', <trusted hop count>) explicitly.
 */
function createRateLimiter({ windowMs, maxRequests, keyPrefix, message }) {
  const hits = new Map();

  const cleanupTimer = setInterval(() => {
    const now = Date.now();
    for (const [key, entry] of hits.entries()) {
      if (now >= entry.resetAt) hits.delete(key);
    }
  }, Math.min(windowMs, 60_000));
  cleanupTimer.unref?.();

  return (req, res, next) => {
    const clientIp = req.ip || req.socket?.remoteAddress || 'unknown';
    const bucketKey = `${keyPrefix}:${clientIp}`;
    const now = Date.now();

    let record = hits.get(bucketKey);
    if (!record || now >= record.resetAt) {
      record = { count: 0, resetAt: now + windowMs };
    }

    record.count += 1;
    hits.set(bucketKey, record);

    const remaining = Math.max(0, maxRequests - record.count);
    res.setHeader('X-RateLimit-Limit', String(maxRequests));
    res.setHeader('X-RateLimit-Remaining', String(remaining));

    if (record.count > maxRequests) {
      const retryAfterSec = Math.max(1, Math.ceil((record.resetAt - now) / 1000));
      res.setHeader('Retry-After', String(retryAfterSec));
      return res.status(429).json({
        error: message || 'Too many requests. Please slow down and try again shortly.',
        retryAfterSeconds: retryAfterSec
      });
    }

    return next();
  };
}

const aiChatRateLimiter = createRateLimiter({
  windowMs: 60 * 1000,
  maxRequests: 25,
  keyPrefix: 'ai_chat',
  message: 'Lumi AI rate limit reached (25 requests/min). Please wait a moment before asking again.'
});

const authRateLimiter = createRateLimiter({
  windowMs: 10 * 60 * 1000,
  maxRequests: 20,
  keyPrefix: 'auth',
  message: 'Too many authentication requests. Please wait before trying again.'
});

const downloadRateLimiter = createRateLimiter({
  windowMs: 60 * 1000,
  maxRequests: 15,
  keyPrefix: 'book_download',
  message: 'Download rate limit reached (15 requests/min). Please wait a moment and try again.'
});

app.use('/api/ai', aiChatRateLimiter);
app.use('/api/auth', authRateLimiter);

console.log("Loaded URL:", process.env.SUPABASE_URL);
console.log("Loaded Key:", process.env.SUPABASE_ANON_KEY ? "EXISTS" : "MISSING");

const supabase = createClient(
  process.env.SUPABASE_URL,
  process.env.SUPABASE_SERVICE_ROLE_KEY
);

// Download limits
const LIMITS = { guest: 5, user: 10 };

// Verify Supabase access token and populate req.user
app.use(async (req, res, next) => {
  const authorization = req.headers.authorization || '';
  const match = authorization.match(/^Bearer\s+(.+)$/i);

  if (!match) {
    req.user = null;
    return next();
  }

  try {
    const { data, error } = await supabase.auth.getUser(match[1]);

    if (error || !data?.user) {
      return res.status(401).json({
        error: 'Invalid or expired access token'
      });
    }

    req.user = data.user;
    next();
  } catch (err) {
    return res.status(401).json({
      error: 'Could not verify access token'
    });
  }
});

// Health Check
app.get(['/health', '/api/health'], async (req, res) => {
  const startedAt = Date.now();
  const { error } = await supabase
    .from('books')
    .select('id', { head: true, count: 'exact' })
    .limit(1);

  if (error) console.error('[Health Check] Database probe failed:', error.message);
  const database = error ? 'unavailable' : 'ok';
  return res.status(error ? 503 : 200).json({
    status: error ? 'degraded' : 'ok',
    app: 'LumiShelf API',
    version: process.env.API_BUILD_VERSION || '2026-12-03.1',
    routes: {
      favorites: [
        'GET /api/favorites',
        'POST /api/favorites',
        'POST /api/favorites/:bookId',
        'DELETE /api/favorites/:bookId'
      ]
    },
    checks: { database },
    responseTimeMs: Date.now() - startedAt
  });
});

// Fetch Categories from Supabase
app.get('/api/categories', async (req, res) => {
  try {
    const { data, error } = await supabase
      .from('categories')
      .select('*');

    if (error) throw error;

    res.json(data);
  } catch (err) {
    return sendInternalError(res, err, 'GET /api/categories');
  }
});

// Fetch Books from Supabase
app.get('/api/books', async (req, res) => {
  const { category, q } = req.query;
  const limit = Math.min(Number(req.query.limit) || 24, 100);
  const offset = Math.max(Number(req.query.offset) || 0, 0);

  let query = supabase
    .from('books')
    .select('*, categories(name, slug)')
    .order('popularity', { ascending: false })
    .order('title')
    .range(offset, offset + limit - 1);

  if (category) {
    query = query.eq('category_id', category);
  }

  if (q) {
    const safe = String(q).replace(/[,()]/g, ' ');
    query = query.or(`title.ilike.%${safe}%,author.ilike.%${safe}%`);
  }

  const { data, error } = await query;

  if (error) {
    return sendInternalError(res, error, 'GET /api/books');
  }

  res.json(data);
});

// Total number of books
app.get('/api/stats', async (req, res) => {
  const { count } = await supabase
    .from('books')
    .select('*', { count: 'exact', head: true });

  res.json({ books: count });
});

// Only logged-in users can use favorites
function requireUser(req, res, next) {
  if (!req.user) {
    return res.status(401).json({ error: 'Please log in' });
  }

  next();
}

app.get('/api/favorites', requireUser, async (req, res) => {
  const { data, error } = await supabase
    .from('favorites')
    .select('created_at, books(*, categories(name, slug))')
    .eq('user_id', req.user.id)
    .order('created_at', { ascending: false });

  if (error) {
    return sendInternalError(res, error, 'GET /api/favorites');
  }

  res.json((data || []).map((favorite) => favorite.books));
});

app.get('/api/reading-progress', requireUser, async (req, res) => {
  const { data: progress, error } = await supabase
    .from('reading_progress')
    .select('book_id, last_chapter, progress_percent, updated_at')
    .eq('user_id', req.user.id)
    .order('updated_at', { ascending: false })
    .limit(1)
    .maybeSingle();

  if (error) return sendInternalError(res, error, 'GET /api/reading-progress');
  if (!progress) return res.json({ progress: null, book: null });

  const { data: book, error: bookError } = await supabase
    .from('books')
    .select('id, title, author, category_id, categories(name, slug), cover_url, gutenberg_id')
    .eq('id', progress.book_id)
    .maybeSingle();

  if (bookError) return sendInternalError(res, bookError, 'GET /api/reading-progress book lookup');
  return res.json({ progress, book });
});

app.put('/api/reading-progress/:bookId', requireUser, async (req, res) => {
  const { data: book, error: bookError } = await supabase
    .from('books')
    .select('id')
    .eq('id', req.params.bookId)
    .maybeSingle();

  if (bookError) {
    if (bookError.code === '22P02') return res.status(400).json({ error: 'Invalid book id' });
    return sendInternalError(res, bookError, 'PUT /api/reading-progress book lookup');
  }
  if (!book) return res.status(404).json({ error: 'Book not found' });

  const { data, error } = await supabase
    .from('reading_progress')
    .upsert({
      user_id: req.user.id,
      book_id: book.id,
      last_chapter: 1,
      progress_percent: 0,
      updated_at: new Date().toISOString()
    }, { onConflict: 'user_id,book_id' })
    .select('book_id, last_chapter, progress_percent, updated_at')
    .single();

  if (error) return sendInternalError(res, error, 'PUT /api/reading-progress');
  return res.json({ progress: data });
});

app.post('/api/favorites', requireUser, async (req, res) => {
  const bookId = String(req.body?.book_id || req.body?.bookId || '').trim();
  if (!bookId) {
    return res.status(400).json({ error: 'book_id is required' });
  }

  const { data: book, error: bookError } = await supabase
    .from('books')
    .select('id')
    .eq('id', bookId)
    .maybeSingle();

  if (bookError) {
    if (bookError.code === '22P02') return res.status(400).json({ error: 'Invalid book id' });
    return sendInternalError(res, bookError, 'POST /api/favorites book lookup');
  }
  if (!book) {
    return res.status(404).json({ error: 'Book not found' });
  }

  const { error } = await supabase
    .from('favorites')
    .upsert(
      {
        user_id: req.user.id,
        book_id: book.id
      },
      { onConflict: 'user_id,book_id' }
    );

  if (error) {
    return sendInternalError(res, error, 'POST /api/favorites');
  }

  res.json({ saved: true });
});

app.post('/api/favorites/:bookId', requireUser, async (req, res) => {
  const bookId = String(req.params.bookId || '').trim();
  if (!bookId) return res.status(400).json({ error: 'book_id is required' });

  const { data: book, error: bookError } = await supabase
    .from('books')
    .select('id')
    .eq('id', bookId)
    .maybeSingle();

  if (bookError) {
    if (bookError.code === '22P02') return res.status(400).json({ error: 'Invalid book id' });
    return sendInternalError(res, bookError, 'POST /api/favorites/:bookId book lookup');
  }
  if (!book) return res.status(404).json({ error: 'Book not found' });

  const { error } = await supabase
    .from('favorites')
    .upsert(
      {
        user_id: req.user.id,
        book_id: book.id
      },
      { onConflict: 'user_id,book_id' }
    );

  if (error) {
    return sendInternalError(res, error, 'POST /api/favorites/:bookId');
  }

  res.json({ saved: true });
});

app.delete('/api/favorites/:bookId', requireUser, async (req, res) => {
  const { error } = await supabase
    .from('favorites')
    .delete()
    .eq('user_id', req.user.id)
    .eq('book_id', req.params.bookId);

  if (error) {
    return sendInternalError(res, error, 'DELETE /api/favorites/:bookId');
  }

  res.json({ saved: false });
});


// Book Preview: Free Chapter 1 Glimpse
const BROWSER_HEADERS = {
  'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36',
  'Accept': 'text/plain,text/html;q=0.9,*/*;q=0.8',
  'Accept-Language': 'en-US,en;q=0.9',
};

const TEXT_SCAN_CHARS = 300000;

// Streams a file and stops after enough characters
async function streamHead(url, maxChars, signal) {
  const res = await fetch(url, {
    headers: BROWSER_HEADERS,
    signal,
    redirect: 'follow'
  });

  if (!res.ok) throw new Error(`HTTP ${res.status}`);

  const reader = res.body.getReader();
  const decoder = new TextDecoder('utf-8');
  let text = '';

  try {
    while (text.length < maxChars) {
      const { done, value } = await reader.read();

      if (done) break;

      text += decoder.decode(value, { stream: true });
    }
  } finally {
    reader.cancel().catch(() => {});
  }

  return text;
}

// Tries each Gutenberg source
async function fetchBookText(gid) {
  const sources = [
    `https://www.gutenberg.org/cache/epub/${gid}/pg${gid}.txt`,
    `https://www.gutenberg.org/files/${gid}/${gid}-0.txt`,
    `https://www.gutenberg.org/files/${gid}/${gid}.txt`,
    `https://gutenberg.pglaf.org/cache/epub/${gid}/pg${gid}.txt`,
    `https://gutenberg.pglaf.org/files/${gid}/${gid}-0.txt`,
    `https://gutenberg.pglaf.org/files/${gid}/${gid}.txt`
  ];

  const deadline = AbortSignal.timeout(22000);
  let lastErr = new Error('No source worked');

  for (const url of sources) {
    if (deadline.aborted) break;

    try {
      const signal = AbortSignal.any([
        deadline,
        AbortSignal.timeout(8000)
      ]);

      const text = await streamHead(url, TEXT_SCAN_CHARS, signal);

      if (text.length > 500) return text;

      lastErr = new Error('Empty response');
    } catch (err) {
      lastErr = err;

      console.log(
        `  preview source failed (${new URL(url).host}): ${err.message}`
      );
    }
  }

  throw lastErr;
}

function normalizeChapterParagraphs(text) {
  return String(text || '')
    .replace(/\r\n?/g, '\n')
    .split(/\n[ \t]*\n+/)
    .map((paragraph) => paragraph.replace(/[ \t]*\n[ \t]*/g, ' ').replace(/\s+/g, ' ').trim())
    .filter(Boolean);
}

function extractChapterOne(raw, maxChars = 3000) {
  let text = raw
    .replace(/^\uFEFF/, '')
    .replace(/\r\n?/g, '\n');

  // Remove everything before START marker
  const marker = text.match(
    /\*\*\*\s*START OF (?:THE|THIS) PROJECT GUTENBERG EBOOK[\s\S]*?\*\*\*/i
  );

  if (marker) {
    text = text.slice(marker.index + marker[0].length);
  }

  const endMarker = text.match(
    /\*\*\*\s*END OF (?:THE|THIS) PROJECT GUTENBERG EBOOK[\s\S]*/i
  );
  if (endMarker && typeof endMarker.index === 'number') {
    text = text.slice(0, endMarker.index);
  }
  text = text.trim();

  const chapterOne = /^[ \t]*(?:chapter|book|part|letter|stave|canto)[ \t]+(?:1|i|one|the first)\b[^\n]*$/gim;
  const nextChapter = /^[ \t]*(?:chapter|book|part|letter|stave|canto)[ \t]+(?:2|ii|two|the second)\b[^\n]*$/im;

  for (const heading of text.matchAll(chapterOne)) {
    const bodyStart = heading.index + heading[0].length;
    const remainder = text.slice(bodyStart);
    const next = nextChapter.exec(remainder);
    const section = next ? remainder.slice(0, next.index) : remainder;
    const paragraphs = normalizeChapterParagraphs(section)
      .filter((paragraph) => paragraph.length >= 80);
    const candidate = paragraphs.join('\n\n');
    const sentenceCount = (candidate.match(/[.!?]["'’)]?(?:\s|$)/g) || []).length;

    // Contents pages repeat chapter headings but have no sustained prose body.
    if (candidate.length >= 700 && (sentenceCount >= 3 || candidate.length >= 1500)) {
      return sliceAtParagraph(candidate, maxChars);
    }
  }

  // Some older editions omit a numbered chapter heading; skip front matter and
  // use the first sustained narrative paragraphs after the Gutenberg marker.
  const openingParagraphs = normalizeChapterParagraphs(text)
    .filter((paragraph) => paragraph.length >= 250);
  const opening = openingParagraphs.join('\n\n');
  return sliceAtParagraph(opening, maxChars);
}

function sliceAtParagraph(text, maxChars) {
  if (text.length <= maxChars) return text.trim();
  const excerpt = text.slice(0, maxChars);
  const paragraphBreak = excerpt.lastIndexOf('\n\n');
  return (paragraphBreak > Math.min(1200, maxChars * 0.55)
    ? excerpt.slice(0, paragraphBreak)
    : excerpt).trim();
}

function buildPreview(raw) {
  return extractChapterOne(raw, 3000);
}

app.get('/api/books/:id/preview', async (req, res) => {
  const countWords = (t) =>
    t.split(/\s+/).filter(Boolean).length;

  try {
    const { data: book, error } = await supabase
      .from('books')
      .select('id, title, author, gutenberg_id, preview_text')
      .eq('id', req.params.id)
      .single();

    if (error || !book) {
      console.error('Preview lookup error:', error?.message);

      const missingColumn = /preview_text/i.test(
        error?.message || ''
      );

      return res
        .status(missingColumn ? 500 : 404)
        .json({
          error: missingColumn
            ? 'Database is missing the preview_text column'
            : 'Book not found'
        });
    }

    // Use saved preview if available
    if (book.preview_text?.trim()) {
      const previewText = extractChapterOne(book.preview_text, 3000)
        || book.preview_text.trim().slice(0, 3000);
      if (previewText !== book.preview_text.trim()) {
        const { error: saveErr } = await supabase
          .from('books')
          .update({ preview_text: previewText })
          .eq('id', book.id);
        if (saveErr) console.warn('Could not update cleaned preview:', saveErr.message);
      }

      return res.json({
        id: book.id,
        title: book.title,
        author: book.author,
        previewText,
        wordCountEstimate: countWords(previewText)
      });
    }

    if (!book.gutenberg_id) {
      return res.status(404).json({
        error: 'No preview available for this title'
      });
    }

    // Fetch Gutenberg content
    const previewText = buildPreview(
      await fetchBookText(book.gutenberg_id)
    );

    if (previewText.length < 200) {
      throw new Error('Preview text too short');
    }

    // Save preview in database
    const { error: saveErr } = await supabase
      .from('books')
      .update({ preview_text: previewText })
      .eq('id', book.id);

    if (saveErr) {
      console.error('Could not save preview:', saveErr.message);
    }

    res.json({
      id: book.id,
      title: book.title,
      author: book.author,
      previewText,
      wordCountEstimate: countWords(previewText)
    });
  } catch (err) {
    console.error('Preview error:', err.name, '-', err.message);

    res.status(502).json({
      error: 'Preview text is temporarily unavailable for this title.'
    });
  }
});
// RELIABLE MULTI-MIRROR BOOK READER
// GET /api/books/:id/read

// In-memory cache for recently opened books. This is a performance cache only;
// the durable excerpt cache remains in the Supabase books.preview_text column.
const readCache = new Map();
const READ_CACHE_MAX_ENTRIES = 50;
const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const GUTENBERG_HOSTS = new Set([
  'gutenberg.org',
  'www.gutenberg.org',
  'gutenberg.pglaf.org',
  'www.gutenberg.pglaf.org'
]);

function getSafeGutenbergSourceUrl(value) {
  try {
    const url = new URL(String(value || ''));
    return url.protocol === 'https:' && GUTENBERG_HOSTS.has(url.hostname.toLowerCase())
      ? url.toString()
      : null;
  } catch {
    return null;
  }
}

const BROWSER_FETCH_HEADERS = {
  'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36',
  Accept: 'text/plain,text/html;q=0.9,*/*;q=0.8',
  'Accept-Language': 'en-US,en;q=0.9'
};

/** Convert an HTML Gutenberg mirror into readable plain text. */
function stripHtmlToReadableText(html) {
  const namedEntities = {
    amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: ' ',
    rsquo: '’', lsquo: '‘', rdquo: '”', ldquo: '“',
    mdash: '—', ndash: '–', hellip: '…'
  };

  return String(html)
    .replace(/<head[\s\S]*?<\/head>/gi, '')
    .replace(/<style[\s\S]*?<\/style>/gi, '')
    .replace(/<script[\s\S]*?<\/script>/gi, '')
    .replace(/<\/(?:p|div|h[1-6]|li|tr|blockquote|section|article)>|<br\s*\/?\s*>/gi, '\n\n')
    .replace(/<[^>]+>/g, ' ')
    .replace(/&#x([0-9a-f]+);/gi, (_, hex) => {
      const codePoint = Number.parseInt(hex, 16);
      return Number.isFinite(codePoint) ? String.fromCodePoint(codePoint) : ' ';
    })
    .replace(/&#(\d+);/g, (_, decimal) => {
      const codePoint = Number(decimal);
      return Number.isFinite(codePoint) ? String.fromCodePoint(codePoint) : ' ';
    })
    .replace(/&([a-z]+);/gi, (match, name) => namedEntities[name.toLowerCase()] ?? match)
    .replace(/[ \t]+\n/g, '\n')
    .replace(/\n{3,}/g, '\n\n')
    .trim();
}

/** Remove Project Gutenberg boilerplate and return Chapter 1 when present. */
function cleanAndSliceBookText(rawText, isHtml = false, maxChars = 25000) {
  const text = isHtml ? stripHtmlToReadableText(rawText) : String(rawText || '');
  return extractChapterOne(text, Math.min(maxChars, 3000));
}

/** Fetch only the first part of a mirror response, with a per-mirror timeout. */
async function fetchStreamedExcerpt(url, charLimit = 45000) {
  const response = await fetch(url, {
    headers: BROWSER_FETCH_HEADERS,
    signal: AbortSignal.timeout(12000),
    redirect: 'follow'
  });

  if (!response.ok) {
    throw new Error(`HTTP ${response.status} from ${url}`);
  }

  const contentType = response.headers.get('content-type') || '';
  const isHtml = contentType.includes('text/html') || /\.html(?:$|\?)/i.test(url);

  if (!response.body) {
    const fullText = await response.text();
    if (/Temporarily Down for Maintenance/i.test(fullText)) {
      throw new Error('Mirror returned maintenance notice');
    }
    return { text: fullText.slice(0, charLimit), isHtml };
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder('utf-8', { fatal: false });
  let collected = '';

  try {
    while (collected.length < charLimit) {
      const { done, value } = await reader.read();
      if (done) break;
      collected += decoder.decode(value, { stream: true });

      if (/Temporarily Down for Maintenance/i.test(collected)) {
        throw new Error('Mirror returned maintenance notice');
      }
    }
    collected += decoder.decode();
  } finally {
    await reader.cancel().catch(() => {});
  }

  if (/Temporarily Down for Maintenance/i.test(collected)) {
    throw new Error('Mirror returned maintenance notice');
  }

  return { text: collected.slice(0, charLimit), isHtml };
}

app.get('/api/books/:id/read', async (req, res) => {
  try {
    const requestedId = String(req.params.id || '').trim();
    const isUuid = UUID_PATTERN.test(requestedId);
    const numericId = /^\d+$/.test(requestedId) ? Number(requestedId) : null;
    if (!isUuid && (!Number.isSafeInteger(numericId) || numericId <= 0)) {
      return res.status(400).json({ error: 'Invalid book ID.' });
    }

    // 1. Check in-memory cache.
    if (readCache.has(requestedId)) {
      return res.json(readCache.get(requestedId));
    }

    // 2. Resolve database IDs and legacy numeric Gutenberg IDs.
    let { data: book, error } = await supabase
      .from('books')
      .select('*, categories(name, slug)')
      .eq('id', requestedId)
      .maybeSingle();

    if (error && numericId !== null) {
      const lookup = await supabase
        .from('books')
        .select('*, categories(name, slug)')
        .eq('gutenberg_id', numericId)
        .maybeSingle();
      book = lookup.data;
      error = lookup.error;
    } else if (!error && !book && numericId !== null) {
      const lookup = await supabase
        .from('books')
        .select('*, categories(name, slug)')
        .eq('gutenberg_id', numericId)
        .maybeSingle();
      book = lookup.data;
      error = lookup.error;
    }

    if (error) throw error;
    if (!book) {
      return res.status(404).json({ error: 'Book not found in catalog.' });
    }

    const sourceUrl = getSafeGutenbergSourceUrl(book.source_url);
    const sourceGutenbergId = sourceUrl?.match(/\/(?:ebooks|files|cache\/epub)\/(\d+)(?:\/|$)/i)?.[1];
    const gid = Number(book.gutenberg_id) || Number(sourceGutenbergId) || null;
    const categoryName = book.categories?.name || 'Classic Literature';
    const fallbackMirrorUrl = sourceUrl || (gid
      ? `https://www.gutenberg.org/ebooks/${gid}`
      : (book.download_url || null));

    let cleanContent = '';
    let shouldCachePreview = false;

    const storedChapter = [
      book.chapter_text,
      book.chapter_1_text,
      book.chapter1_text
    ].find((text) => typeof text === 'string' && text.trim());
    if (storedChapter) {
      cleanContent = extractChapterOne(storedChapter, 3000) || storedChapter.trim().slice(0, 3000);
    }

    // 3. Try the book's trusted source URL and independent Project Gutenberg mirrors.
    if (!cleanContent && (gid || sourceUrl)) {
      const sourceExcerptUrl = sourceUrl && /\.(?:txt|html)(?:$|\?)/i.test(sourceUrl)
        ? [sourceUrl]
        : [];
      const mirrorUrls = [...new Set([...sourceExcerptUrl, ...(gid ? [
        `https://www.gutenberg.org/cache/epub/${gid}/pg${gid}.txt`,
        `https://www.gutenberg.org/files/${gid}/${gid}-0.txt`,
        `https://www.gutenberg.org/files/${gid}/${gid}.txt`,
        `https://gutenberg.pglaf.org/cache/epub/${gid}/pg${gid}.txt`,
        `https://gutenberg.pglaf.org/files/${gid}/${gid}-0.txt`,
        `https://gutenberg.pglaf.org/files/${gid}/${gid}.txt`,
        `https://gutenberg.pglaf.org/cache/epub/${gid}/pg${gid}.html`
      ] : [])])];

      for (const mirrorUrl of mirrorUrls) {
        try {
          const { text: mirrorText, isHtml } = await fetchStreamedExcerpt(mirrorUrl, 300000);
          const candidate = cleanAndSliceBookText(mirrorText, isHtml, 3000);
          if (candidate.length > 300) {
            cleanContent = candidate;
            shouldCachePreview = true;
            break;
          }
          throw new Error('Mirror returned too little readable book text');
        } catch (mirrorErr) {
          console.warn(`[Book Reader Mirror Skip] ${mirrorUrl}: ${mirrorErr.message}`);
        }
      }
    }

    // 4. Fall back to the excerpt already stored in Supabase.
    if (!cleanContent && book.preview_text?.trim().length > 50) {
      cleanContent = extractChapterOne(book.preview_text, 3000) || book.preview_text.trim().slice(0, 3000);
    }

    // 5. Keep newly added catalog books readable even without chapter text or a source.
    if (!cleanContent) {
      const metadata = [
        `By ${book.author || 'Unknown author'}`,
        `Category: ${categoryName}`,
        book.published_year ? `Published: ${book.published_year}` : null
      ].filter(Boolean).join('\n');
      const description = String(book.description || '').trim();
      cleanContent = `${book.title}\n${metadata}\n\nChapter 1 — Book Preview\n\n${description || 'This title is in the LumiShelf catalog, but a chapter excerpt is not available yet. Use the book source link for the complete edition.'}`;
    } else if (shouldCachePreview && book.preview_text?.trim() !== cleanContent) {
      // Persist a bounded excerpt for future reads; report but do not fail on cache errors.
      const { error: updateErr } = await supabase
        .from('books')
        .update({ preview_text: cleanContent })
        .eq('id', book.id);

      if (updateErr) {
        console.warn('[Book Reader Cache Save Warning]:', updateErr.message);
      }
    }

    const payload = {
      id: book.id,
      title: book.title,
      author: book.author,
      category: categoryName,
      content: cleanContent,
      fallbackMirrorUrl
    };

    readCache.set(requestedId, payload);
    if (readCache.size > READ_CACHE_MAX_ENTRIES) {
      const oldestKey = readCache.keys().next().value;
      if (oldestKey !== undefined) readCache.delete(oldestKey);
    }

    return res.json(payload);
  } catch (err) {
    console.error('[GET /api/books/:id/read Error]:', err);
    return res.status(500).json({
      error: 'Unable to load book content right now.'
    });
  }
});

// Role Based Download Quotas + Admin API

const ADMIN_EMAILS = (process.env.ADMIN_EMAILS || '')
  .split(',')
  .map((s) => s.trim().toLowerCase())
  .filter(Boolean);

// Determine user role from verified login
async function getRole(user) {
  if (!user) return 'guest';

  if (ADMIN_EMAILS.includes((user.email || '').toLowerCase())) {
    return 'admin';
  }

  const { data } = await supabase
    .from('profiles')
    .select('role')
    .eq('id', user.id)
    .maybeSingle();

  return data?.role === 'admin' ? 'admin' : 'user';
}

// Get download quota
async function getQuota(req) {
  const role = await getRole(req.user);
  const deviceId = req.headers['x-device-id'];

  if (role === 'guest' && !deviceId) {
    return {
      role,
      used: 0,
      limit: LIMITS.guest,
      remaining: LIMITS.guest,
      unlimited: false
    };
  }

  let q = supabase
    .from('downloads')
    .select('*', { count: 'exact', head: true });

  q = req.user
    ? q.eq('user_id', req.user.id)
    : q.eq('device_id', deviceId);

  const { count } = await q;

  const used = count ?? 0;

  if (role === 'admin') {
    return {
      role,
      used,
      limit: null,
      remaining: null,
      unlimited: true
    };
  }

  const limit = role === 'user'
    ? LIMITS.user
    : LIMITS.guest;

  return {
    role,
    used,
    limit,
    remaining: Math.max(0, limit - used),
    unlimited: false
  };
}

// Quota status
app.get(
  ['/api/usage', '/api/user/quota'],
  async (req, res) => {
    try {
      const q = await getQuota(req);

      res.json({
        used: q.used,
        limit: q.limit,
        remaining: q.remaining,
        role: q.role,
        mode: q.role === 'guest' ? 'guest' : 'user'
      });
    } catch (err) {
      return sendInternalError(res, err, 'GET /api/user/quota');
    }
  }
);

// Download route
app.post('/api/books/:id/download', downloadRateLimiter, async (req, res) => {
  try {
    const deviceId = req.headers['x-device-id'];

    if (!req.user && !deviceId) {
      return res.status(400).json({
        error: 'Guests must send an x-device-id header'
      });
    }

    const q = await getQuota(req);

    if (!q.unlimited && q.used >= q.limit) {
      return res.status(403).json({
        error: 'Download limit reached',
        used: q.used,
        limit: q.limit,
        remaining: 0,
        role: q.role
      });
    }

    const { data: book } = await supabase
      .from('books')
      .select('id, title, download_url')
      .eq('id', req.params.id)
      .single();

    if (!book) {
      return res.status(404).json({
        error: 'Book not found'
      });
    }

    const { error: downloadErr } = await supabase
      .from('downloads')
      .insert({
        user_id: req.user ? req.user.id : null,
        device_id: req.user ? null : deviceId,
        book_id: book.id
      });

    if (downloadErr) {
      return sendInternalError(res, downloadErr, 'POST /api/books/:id/download audit');
    }

    const used = q.used + 1;

    res.json({
      title: book.title,
      download_url: book.download_url,
      used,
      limit: q.limit,
      remaining: q.unlimited
        ? null
        : Math.max(0, q.limit - used),
      role: q.role
    });
  } catch (err) {
    return sendInternalError(res, err, 'POST /api/books/:id/download');
  }
});


// Admin API

async function requireAdmin(req, res, next) {
  if (!req.user) {
    return res.status(401).json({
      error: 'Please log in'
    });
  }

  if ((await getRole(req.user)) !== 'admin') {
    return res.status(403).json({
      error: 'Forbidden: admins only'
    });
  }

  next();
}

const isHttp = (u) => /^https?:\/\/\S+$/i.test(u || '');

// Resolve category ID
async function resolveCategoryId(value) {
  if (
    value === undefined ||
    value === null ||
    value === ''
  ) {
    return null;
  }

  if (/^\d+$/.test(String(value))) {
    return Number(value);
  }

  for (const column of ['name', 'slug']) {
    const { data } = await supabase
      .from('categories')
      .select('id')
      .ilike(column, String(value))
      .limit(1)
      .maybeSingle();

    if (data) return data.id;
  }

  return null;
}

// Validate and map admin form fields
async function cleanBookInput(body = {}, isNew) {
  const f = {};

  if (isNew || body.title !== undefined) {
    const title = String(body.title ?? '')
      .trim()
      .slice(0, 200);

    if (!title) {
      return { error: 'Title is required' };
    }

    f.title = title;
  }

  if (isNew || body.author !== undefined) {
    const author = String(body.author ?? '')
      .trim()
      .slice(0, 150);

    if (!author) {
      return { error: 'Author is required' };
    }

    f.author = author;
  }

  if (body.category !== undefined) {
    f.category_id = await resolveCategoryId(body.category);
  }

  if (body.popularity !== undefined) {
    const p = Number.parseInt(body.popularity, 10);

    f.popularity = Number.isFinite(p) && p >= 0
      ? p
      : 0;
  }

  if (body.published_year !== undefined) {
    if (body.published_year === '' || body.published_year === null) {
      f.published_year = null;
    } else {
      const year = Number(body.published_year);
      if (!Number.isInteger(year) || year < 1 || year > 3000) {
        return { error: 'published_year must be a year between 1 and 3000' };
      }
      f.published_year = year;
    }
  }

  if (body.description !== undefined) {
    f.description = String(body.description ?? '').trim().slice(0, 2000);
  }

  for (const [key, column] of [
    ['cover_url', 'cover_url'],
    ['epub_url', 'download_url']
  ]) {
    const raw = String(body[key] ?? '').trim();

    if (raw) {
      if (!isHttp(raw)) {
        return {
          error: `${key} must start with http:// or https://`
        };
      }

      f[column] = raw;
    }
  }

  return { fields: f };
}

// Admin analytics
app.get('/api/admin/analytics', requireAdmin, async (req, res) => {
  const { data, error } = await supabase.rpc('admin_analytics');

  if (error) {
    return sendInternalError(res, error, 'GET /api/admin/analytics');
  }

  let topBooks = data.topBooks || [];
  let topBooksBasis = 'downloads';

  if (topBooks.length === 0) {
    const { data: pop } = await supabase
      .from('books')
      .select('id, title, author, cover_url, popularity')
      .order('popularity', { ascending: false })
      .limit(5);

    topBooks = (pop || []).map((b) => ({
      ...b,
      downloads: 0
    }));

    topBooksBasis = 'popularity';
  }

  res.json({
    ...data,
    topBooks,
    topBooksBasis
  });
});

// Get all books for admin
app.get('/api/admin/books', requireAdmin, async (req, res) => {
  const { data, error } = await supabase
    .from('books')
    .select('id, title, author, cover_url, download_url, gutenberg_id, popularity, published_year, description, category_id, categories(name, slug)')
    .order('title')
    .range(0, 999);

  if (error) {
    return sendInternalError(res, error, 'GET /api/admin/books');
  }

  res.json(data);
});

// Add a new book
app.post('/api/admin/books', requireAdmin, async (req, res) => {
  const { fields, error } = await cleanBookInput(req.body, true);

  if (error) {
    return res.status(400).json({ error });
  }

  const gid = Number.parseInt(req.body?.gutenberg_id, 10);

  if (Number.isFinite(gid) && gid > 0) {
    fields.gutenberg_id = gid;

    fields.cover_url ??=
      `https://www.gutenberg.org/cache/epub/${gid}/pg${gid}.cover.medium.jpg`;

    fields.download_url ??=
      `https://www.gutenberg.org/ebooks/${gid}.epub3.images`;

    fields.source_url =
      `https://www.gutenberg.org/ebooks/${gid}`;

    fields.source_name = 'Project Gutenberg';
  }

  if (!fields.download_url) {
    return res.status(400).json({
      error: 'Provide an EPUB URL or a Gutenberg ID'
    });
  }

  fields.language ??= 'en';
  fields.license ??= 'Public Domain';
  fields.source_name ??= 'Admin upload';
  fields.popularity ??= 0;

  const { data, error: dbErr } = await supabase
    .from('books')
    .insert(fields)
    .select('*, categories(name, slug)')
    .single();

  if (dbErr) {
    const duplicate = dbErr.code === '23505';
    if (!duplicate) return sendInternalError(res, dbErr, 'POST /api/admin/books');
    return res.status(409).json({ error: 'A book with that Gutenberg ID already exists' });
  }

  res.status(201).json(data);
});

// Update a book
app.put('/api/admin/books/:id', requireAdmin, async (req, res) => {
  const { fields, error } = await cleanBookInput(req.body, false);

  if (error) {
    return res.status(400).json({ error });
  }

  if (Object.keys(fields).length === 0) {
    return res.status(400).json({
      error: 'Nothing to update'
    });
  }

  const { data, error: dbErr } = await supabase
    .from('books')
    .update(fields)
    .eq('id', req.params.id)
    .select('*, categories(name, slug)');

  if (dbErr) {
    return sendInternalError(res, dbErr, 'PUT /api/admin/books/:id');
  }

  if (!data?.length) {
    return res.status(404).json({
      error: 'Book not found'
    });
  }

  res.json(data[0]);
});

// Delete a book
app.delete('/api/admin/books/:id', requireAdmin, async (req, res) => {
  const { data, error } = await supabase
    .from('books')
    .delete()
    .eq('id', req.params.id)
    .select('id, title');

  if (error) {
    return sendInternalError(res, error, 'DELETE /api/admin/books/:id');
  }

  if (!data?.length) {
    return res.status(404).json({
      error: 'Book not found'
    });
  }

  res.json({
    deleted: true,
    id: data[0].id,
    title: data[0].title
  });
});

// LUMI AI — FAST AGENTIC ASSISTANT
// Shared endpoint for the React web app and Android application.

/** Lazily initialize Gemini so other API routes can start without an API key. */
let lumiAiClient;
function getGeminiClient() {
  const apiKey = (process.env.GEMINI_API_KEY || '')
    .replace(/^['"]|['"]$/g, '')
    .trim();

  if (!apiKey) {
    throw new Error('GEMINI_API_KEY is missing or empty in backend/.env');
  }

  if (!lumiAiClient) {
    lumiAiClient = new GoogleGenAI({ apiKey });
  }
  return lumiAiClient;
}

const LUMI_SYSTEM_INSTRUCTION = `
You are Lumi AI, the intelligent assistant for LumiShelf, a modern digital library.
Help users discover, compare, and save books from the real LumiShelf database quickly and accurately.

STRICT RULES:
1. ZERO HALLUCINATION: Never invent books. Use search_books, get_book_details, or compare_books to ground book information in the actual database.
2. SAVE CONFIRMATION: When a user asks to save a book, use prepare_save_confirmation to identify the exact catalog title, then confirm the title, author, and available synopsis and offer to save it or read Chapter 1 first. Never save a book automatically.
3. GUEST PROTECTION: Saving requires a signed-in Reader account; explain this when a Guest chooses to save.
4. CATALOG ACCURACY: Do not claim a book is available to download unless its record has an authorized download URL.
5. CLEAN FORMATTING: Do not use headings with # symbols, dash bullets, asterisk bullets, or horizontal dividers. Use numbered items with blank lines between items. Use **double asterisks** only around book titles, author names, and key labels such as Category: or Why read it:.
6. Be concise, warm, scholarly, and helpful.
`.trim();

const lumiToolDeclarations = [
  {
    functionDeclarations: [
      {
        name: 'search_books',
        description: 'Search the LumiShelf catalog by title, author, or category. Use an empty query or popular for popular books.',
        parameters: {
          type: Type.OBJECT,
          properties: {
            query: {
              type: Type.STRING,
              description: 'Search keyword for title, author, or category. Use an empty string for popular books.'
            },
            category: {
              type: Type.STRING,
              description: 'Optional category name or slug, such as Science, Philosophy, or Fiction.'
            },
            limit: {
              type: Type.INTEGER,
              description: 'Maximum books to return, default 5 and maximum 10.'
            }
          },
          required: ['query']
        }
      },
      {
        name: 'get_book_details',
        description: 'Get metadata and the opening excerpt for a book by its LumiShelf database ID.',
        parameters: {
          type: Type.OBJECT,
          properties: {
            book_id: {
              type: Type.STRING,
              description: 'Database ID of the book (UUID or numeric ID).'
            }
          },
          required: ['book_id']
        }
      },
      {
        name: 'compare_books',
        description: 'Compare two or more books by their numeric LumiShelf database IDs.',
        parameters: {
          type: Type.OBJECT,
          properties: {
            book_ids: {
              type: Type.ARRAY,
              items: { type: Type.STRING },
              description: 'Array of database book IDs (UUIDs or numeric IDs) to compare.'
            }
          },
          required: ['book_ids']
        }
      },
      {
        name: 'prepare_save_confirmation',
        description: 'Resolve a book title or known book_id for the user to confirm saving or reading first. This tool never saves the book.',
        parameters: {
          type: Type.OBJECT,
          properties: {
            book_id: {
              type: Type.STRING,
              description: 'Database ID of the book (UUID or numeric ID), when already known.'
            },
            title: {
              type: Type.STRING,
              description: 'Book title to identify for save confirmation, such as Anna Karenina.'
            }
          }
        }
      }
    ]
  }
];

async function findLumiCategories(value) {
  const safe = String(value || '').replace(/[,%()]/g, ' ').trim();
  if (!safe) return [];

  const { data, error } = await supabase
    .from('categories')
    .select('id, name, slug')
    .or(`name.ilike.%${safe}%,slug.ilike.%${safe}%`)
    .limit(10);

  if (error) throw error;
  return data || [];
}

function extractSaveIntent(message) {
  const text = String(message || '').trim().replace(/[.!?]+$/, '');
  const putMatch = text.match(/^(?:(?:please|can you|could you)\s+)?put\s+(.+?)\s+(?:in|on|into)\s+(?:my\s+)?(?:library|shelf)$/i);
  const actionMatch = text.match(/^(?:(?:(?:yes|sure|okay|ok|please)\s*,?\s*)*)(?:hey lumi[, ]+\s*)?(?:i(?:'d| would)? like to (?:save|add)|i want to (?:save|add)|can you (?:save|add)|could you (?:save|add)|please (?:save|add)|save|add|bookmark)\s+(.+?)(?:\s+(?:to|in|into|on)\s+(?:my\s+)?(?:library|shelf))?$/i);
  const query = (putMatch?.[1] || actionMatch?.[1] || '').trim().replace(/^["'“”‘’]+|["'“”‘’]+$/g, '');
  return query || null;
}

function normalizeSaveQuery(value) {
  return String(value || '')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, ' ')
    .trim();
}

function stringSimilarity(left, right) {
  if (!left || !right) return 0;
  if (left === right) return 1;
  const previous = Array.from({ length: right.length + 1 }, (_, index) => index);
  for (let row = 1; row <= left.length; row += 1) {
    let diagonal = previous[0];
    previous[0] = row;
    for (let column = 1; column <= right.length; column += 1) {
      const above = previous[column];
      previous[column] = Math.min(
        previous[column] + 1,
        previous[column - 1] + 1,
        diagonal + (left[row - 1] === right[column - 1] ? 0 : 1)
      );
      diagonal = above;
    }
  }
  return 1 - previous[right.length] / Math.max(left.length, right.length);
}

function scoreSaveBookMatch(query, book) {
  const queryParts = query.split(/\s+by\s+/i).map(normalizeSaveQuery).filter(Boolean);
  const title = normalizeSaveQuery(book.title);
  const author = normalizeSaveQuery(book.author);
  const candidates = [title, author, `${title} ${author}`.trim()];
  return Math.max(...queryParts.flatMap((part) => candidates.map((candidate) => {
    const queryWords = new Set(part.split(' '));
    const candidateWords = new Set(candidate.split(' '));
    const sharedWords = [...queryWords].filter((word) => candidateWords.has(word)).length;
    const tokenScore = sharedWords / Math.max(queryWords.size, candidateWords.size, 1);
    const partialScore = part.length >= 4 && candidate.length >= 4
      && (candidate.includes(part) || part.includes(candidate))
      ? 0.9
      : 0;
    return Math.max(stringSimilarity(part, candidate), tokenScore, partialScore);
  })));
}

async function findCatalogBookForSave(titleQuery, bookId = '') {
  const selectFields = 'id, title, author, description, published_year, popularity';
  const normalizedId = String(bookId || '').trim();
  if (normalizedId) {
    let { data, error } = await supabase
      .from('books')
      .select(selectFields)
      .eq('id', normalizedId)
      .maybeSingle();
    const numericId = /^\d+$/.test(normalizedId) ? Number(normalizedId) : null;
    if ((!data || error) && numericId !== null) {
      const lookup = await supabase
        .from('books')
        .select(selectFields)
        .eq('gutenberg_id', numericId)
        .maybeSingle();
      data = lookup.data;
      error = lookup.error;
    }
    if (error) throw error;
    return { book: data || null, matches: [] };
  }

  const query = String(titleQuery || '').trim();
  if (!query) return { book: null, matches: [] };
  const catalog = [];
  const pageSize = 1000;
  for (let offset = 0; ; offset += pageSize) {
    const { data, error } = await supabase
      .from('books')
      .select(selectFields)
      .order('title')
      .range(offset, offset + pageSize - 1);
    if (error) throw error;
    catalog.push(...(data || []));
    if ((data || []).length < pageSize) break;
  }

  const ranked = catalog
    .map((book) => ({ book, score: scoreSaveBookMatch(query, book) }))
    .filter((entry) => entry.score >= 0.42)
    .sort((left, right) => right.score - left.score || Number(right.book.popularity || 0) - Number(left.book.popularity || 0));
  if (!ranked.length) return { book: null, matches: [] };
  if (ranked.length > 1 && ranked[1].score >= 0.42 && ranked[0].score - ranked[1].score < 0.04) {
    return { book: null, matches: ranked.slice(0, 5).map((entry) => entry.book) };
  }
  return { book: ranked[0].book, matches: [] };
}

async function executeLumiTool(name, args, stateFlags) {
  console.log(`[Lumi AI Tool] -> ${name}(${JSON.stringify(args)})`);

  try {
    // TOOL 1: Search actual books and their related categories.
    if (name === 'search_books') {
      const rawQuery = String(args?.query || '').trim();
      const category = String(args?.category || '').trim();
      const limit = Math.min(Math.max(Number(args?.limit) || 5, 1), 10);
      const selectFields = 'id, title, author, category_id, popularity, published_year, description, gutenberg_id, preview_text, download_url, categories(name, slug)';

      let categoryIds = [];
      if (category) {
        const matches = await findLumiCategories(category);
        categoryIds = matches.map((item) => item.id);
        if (!categoryIds.length) {
          return { count: 0, books: [], message: 'No matching category exists in LumiShelf.' };
        }
      }

      const broadTerms = ['', 'all', 'books', 'popular', 'trending', 'recommend', 'any'];
      const isBroadSearch = broadTerms.includes(rawQuery.toLowerCase());
      let results = [];

      if (isBroadSearch) {
        let query = supabase
          .from('books')
          .select(selectFields)
          .order('popularity', { ascending: false })
          .order('title')
          .limit(limit);
        if (categoryIds.length) query = query.in('category_id', categoryIds);

        const { data, error } = await query;
        if (error) throw error;
        results = data || [];
      } else {
        const safe = rawQuery.replace(/[,%()_*]/g, ' ').trim();
        let query = supabase
          .from('books')
          .select(selectFields)
          .or(`title.ilike.%${safe}%,author.ilike.%${safe}%`)
          .order('popularity', { ascending: false })
          .limit(limit);
        if (categoryIds.length) query = query.in('category_id', categoryIds);

        const { data, error } = await query;
        if (error) throw error;
        results = data || [];

        // Also interpret a search phrase as a category name/slug.
        if (!categoryIds.length) {
          const matchingCategories = await findLumiCategories(safe);
          const matchingIds = matchingCategories.map((item) => item.id);
          if (matchingIds.length) {
            const { data: categoryBooks, error: categoryError } = await supabase
              .from('books')
              .select(selectFields)
              .in('category_id', matchingIds)
              .order('popularity', { ascending: false })
              .limit(limit);
            if (categoryError) throw categoryError;
            results = [...results, ...(categoryBooks || [])];
          }
        }
      }

      const uniqueBooks = [...new Map(results.map((book) => [book.id, book])).values()].slice(0, limit);
      if (stateFlags.comparisonRequested && uniqueBooks.length >= 2 && !stateFlags.comparisonBooks) {
        stateFlags.comparisonBooks = uniqueBooks;
      }
      return {
        count: uniqueBooks.length,
        books: uniqueBooks.map((book) => ({
          ...book,
          category: book.categories?.name || 'Uncategorized'
        }))
      };
    }

    // TOOL 2: Get detailed metadata and preview text.
    if (name === 'get_book_details') {
      const bookId = String(args?.book_id ?? '').trim();
      const isUuid = UUID_PATTERN.test(bookId);
      const numericId = /^\d+$/.test(bookId) ? Number(bookId) : null;
      if (!isUuid && (!Number.isSafeInteger(numericId) || numericId <= 0)) return { error: 'Invalid book_id.' };

      let { data, error } = await supabase
        .from('books')
        .select('id, title, author, category_id, popularity, published_year, description, gutenberg_id, preview_text, download_url, categories(name, slug)')
        .eq('id', bookId)
        .maybeSingle();
      if ((error || !data) && numericId !== null) {
        const lookup = await supabase
          .from('books')
          .select('id, title, author, category_id, popularity, published_year, description, gutenberg_id, preview_text, download_url, categories(name, slug)')
          .eq('gutenberg_id', numericId)
          .maybeSingle();
        data = lookup.data;
        error = lookup.error;
      }
      if (error) throw error;
      if (!data) return { error: `Book ID ${bookId} was not found in LumiShelf.` };

      return {
        id: data.id,
        title: data.title,
        author: data.author,
        category: data.categories?.name || 'Uncategorized',
        popularity: data.popularity,
        published_year: data.published_year,
        description: data.description,
        gutenberg_id: data.gutenberg_id,
        has_download: Boolean(data.download_url),
        opening_excerpt: data.preview_text
          ? data.preview_text.slice(0, 600)
          : 'Opening excerpt not yet cached for this title.'
      };
    }

    // TOOL 3: Compare books using their actual database records.
    if (name === 'compare_books') {
      const bookIds = Array.isArray(args?.book_ids)
        ? [...new Set(args.book_ids.map((id) => String(id).trim()).filter((id) => {
          const numeric = /^\d+$/.test(id) ? Number(id) : null;
          return UUID_PATTERN.test(id)
            || (Number.isSafeInteger(numeric) && numeric > 0);
        }))]
        : [];
      if (bookIds.length < 2) return { error: 'Provide at least two valid book IDs to compare.' };

      let { data, error } = await supabase
        .from('books')
        .select('id, title, author, category_id, popularity, published_year, description, gutenberg_id, preview_text, categories(name, slug)')
        .in('id', bookIds);
      if ((error || !data?.length) && bookIds.every((id) => /^\d+$/.test(id))) {
        const lookup = await supabase
          .from('books')
          .select('id, title, author, category_id, popularity, published_year, description, gutenberg_id, preview_text, categories(name, slug)')
          .in('gutenberg_id', bookIds.map(Number));
        data = lookup.data;
        error = lookup.error;
      }
      if (error) throw error;

      const books = (data || []).map((book) => ({
        id: book.id,
        title: book.title,
        author: book.author,
        category: book.categories?.name || 'Uncategorized',
        popularity: book.popularity,
        published_year: book.published_year,
        description: book.description,
        gutenberg_id: book.gutenberg_id,
        opening_excerpt: book.preview_text
          ? book.preview_text.slice(0, 400)
          : 'No opening excerpt cached.'
      }));
      if ((data || []).length >= 2) {
        stateFlags.comparisonBooks = data;
      }
      return { compared_count: books.length, books };
    }

    // TOOL 4: Resolve a catalog title for explicit user confirmation.
    if (name === 'prepare_save_confirmation') {
      const bookId = String(args?.book_id ?? '').trim();
      const numericId = /^\d+$/.test(bookId) ? Number(bookId) : null;
      const titleQuery = String(args?.title || '').trim();
      if (!bookId && !titleQuery) {
        return { error: 'Provide either a valid book_id or a book title.' };
      }
      if (bookId && !UUID_PATTERN.test(bookId) && (!Number.isSafeInteger(numericId) || numericId <= 0)) {
        return { error: 'Invalid book_id.' };
      }

      const { book: targetBook, matches } = await findCatalogBookForSave(titleQuery, bookId);
      if (matches.length) {
        return {
          status: 'NEEDS_CLARIFICATION',
          matches: matches.map(({ id, title, author }) => ({ id, title, author }))
        };
      }
      if (!targetBook) {
        return { status: 'NOT_FOUND', error: `No matching book was found for ${titleQuery || `ID ${bookId}`} in LumiShelf.` };
      }

      stateFlags.saveConfirmation = targetBook;
      return {
        status: 'CONFIRMATION_REQUIRED',
        book: targetBook,
        message: `Ask whether the user wants to save ${targetBook.title} by ${targetBook.author} now or read Chapter 1 first.`
      };
    }

    return { error: `Unknown tool: ${name}` };
  } catch (err) {
    console.error(`[Lumi AI Tool Error] ${name}:`, err.message);
    return { error: 'The catalog request could not be completed.' };
  }
}

function formatComparisonFallback(books) {
  const distinctBooks = [...new Map((books || []).map((book) => [book.id, book])).values()].slice(0, 4);
  if (distinctBooks.length < 2) return '';

  const entries = distinctBooks.map((book, index) => {
    const category = book.categories?.name || book.category || 'Uncategorized';
    const popularity = Number(book.popularity || 0).toLocaleString();
    const published = book.published_year || 'Year unknown';
    return `${index + 1}. **${book.title}** — ${book.author}\nCategory: ${category} • Published ${published} • Popularity: ${popularity}`;
  });
  return `Here’s a side-by-side comparison of popular LumiShelf titles:\n\n${entries.join('\n\n')}\n\nThese catalog picks offer different reading experiences; choose by the subject and style that appeal to you most.`;
}

// AI health endpoint: reports readiness without exposing configuration values.
app.get('/api/ai/health', (req, res) => {
  const cleanKey = (process.env.GEMINI_API_KEY || '')
    .replace(/^['"]|['"]$/g, '')
    .trim();

  res.json({
    status: 'ok',
    agent: 'Lumi AI',
    hasApiKey: Boolean(cleanKey)
  });
});


// SHARED AGENTIC AI ENDPOINT FOR REACT WEB AND ANDROID

// Models are tried in order; the first one that works is remembered.
const LUMI_MODELS = [
  {
    model: 'gemini-2.5-flash',
    config: {
      thinkingConfig: { thinkingBudget: 0 },
      temperature: 0.25
    }
  },
  {
    model: 'gemini-3.5-flash-lite',
    config: {
      thinkingConfig: { thinkingLevel: 'minimal' }
    }
  }
];

let lumiModelIndex = 0;

const MODEL_UNAVAILABLE =
  /not found|404|permission|403|no longer available|not supported|has not been used/i;


// GEMINI MODEL GENERATION WITH AUTOMATIC FALLBACK
async function lumiGenerate(ai, contents, withTools = true) {
  let lastErr;

  for (let i = lumiModelIndex; i < LUMI_MODELS.length; i += 1) {
    const { model, config } = LUMI_MODELS[i];

    try {
      const response = await ai.models.generateContent({
        model,
        contents,
        config: {
          ...config,
          systemInstruction: LUMI_SYSTEM_INSTRUCTION,
          ...(withTools ? { tools: lumiToolDeclarations } : {}),
          maxOutputTokens: 650
        }
      });

      return response;

    } catch (err) {
      lastErr = err;

      console.warn(`[Lumi AI] ${model} failed: ${err.message}`);

      // Remember the switch only when the model itself is unavailable.
      if (
        MODEL_UNAVAILABLE.test(err.message) &&
        i === lumiModelIndex &&
        i < LUMI_MODELS.length - 1
      ) {
        lumiModelIndex = i + 1;

        console.warn(
          `[Lumi AI] Now using ${LUMI_MODELS[lumiModelIndex].model} for all requests.`
        );
      }
    }
  }

  throw lastErr;
}


// LUMI AI CHAT ROUTE
app.post('/api/ai/chat', async (req, res) => {
  const startedAt = Date.now();

  try {
    const { message, history = [] } = req.body || {};

    // Validate incoming message.
    if (typeof message !== 'string' || !message.trim()) {
      return res.status(400).json({
        error: 'Message text is required.'
      });
    }

    const saveQuery = extractSaveIntent(message);
    if (saveQuery) {
      const { book, matches } = await findCatalogBookForSave(saveQuery);
      if (matches.length) {
        return res.json({
          reply: `I found several possible catalog matches for “${saveQuery}”. Please specify the title or author you mean.`,
          toolsUsed: ['prepare_save_confirmation'],
          action: 'choose_book',
          matches: matches.map(({ id, title, author }) => ({ id, title, author })),
          awaitingConfirmation: false
        });
      }
      if (book) {
        const context = String(book.description || '').trim();
        const summary = context
          ? ` ${context.slice(0, 500)}`
          : ' I do not have a synopsis for this catalog entry yet, but I can still open its Chapter 1 preview.';
        const reply = `I found **${book.title}** by **${book.author}**.${summary} Would you like to save it to your library, or read Chapter 1 first?`;
        console.log(`[Lumi AI] resolved save request for ${book.id} in ${Date.now() - startedAt}ms`);
        return res.json({
          reply,
          toolsUsed: ['prepare_save_confirmation'],
          action: 'confirm_save_book',
          book,
          libraryUpdated: false,
          authRequired: false,
          awaitingConfirmation: true,
          saveConfirmation: book
        });
      }
    }

    let aiPrompt = message.trim().slice(0, 4000);
    if (/\b(?:my library|saved books|favorite books)\b/i.test(message)) {
      if (req.user) {
        const { data: favorites, error: favoriteError } = await supabase
          .from('favorites')
          .select('books(title, author)')
          .eq('user_id', req.user.id)
          .limit(30);
        if (favoriteError) throw favoriteError;

        const savedTitles = (favorites || [])
          .map((favorite) => Array.isArray(favorite.books) ? favorite.books[0] : favorite.books)
          .filter(Boolean)
          .map((book) => `${book.title} by ${book.author}`);
        const librarySummary = savedTitles.length
          ? savedTitles.join('; ')
          : 'This reader has not saved any books yet.';
        aiPrompt += `\n\nPrivate library context for this signed-in reader: ${librarySummary}. Use this only to personalize the recommendation.`;
      } else {
        aiPrompt += '\n\nThe reader is a guest and has no account library context. Offer a general catalog recommendation and mention that signing in enables personalized library recommendations.';
      }
    }

    const ai = getGeminiClient();

    // Keep only the latest six conversation turns.
    const safeHistory = Array.isArray(history) ? history.slice(-6) : [];
    const contents = [];

    for (const turn of safeHistory) {
      if (turn?.text && (turn.role === 'user' || turn.role === 'model')) {
        contents.push({
          role: turn.role,
          parts: [
            { text: String(turn.text).slice(0, 4000) }
          ]
        });
      }
    }

    // Add the latest user message.
    contents.push({
      role: 'user',
      parts: [
        { text: aiPrompt }
      ]
    });

    const executedToolNames = [];

    const stateFlags = {
      libraryUpdated: false,
      authRequired: false,
      saveConfirmation: null,
      comparisonBooks: null,
      comparisonRequested: /\bcompare|comparison|side[- ]by[- ]side\b/i.test(message)
    };

    let finalText = '';
    let endedOnToolCall = false;

    const MAX_AGENT_STEPS = 4;

    // AGENT TOOL-CALLING LOOP
    for (let step = 0; step < MAX_AGENT_STEPS; step += 1) {
      const response = await lumiGenerate(ai, contents);
      const functionCalls = response.functionCalls || [];

      // Gemini returned a normal text response.
      if (!functionCalls.length) {
        finalText = String(response.text || '').trim();
        endedOnToolCall = false;
        break;
      }

      endedOnToolCall = true;

      // Preserve Gemini's original model response and thought signatures.
      const modelContent = response.candidates?.[0]?.content;

      if (modelContent) {
        contents.push({
          role: modelContent.role || 'model',
          parts: modelContent.parts || []
        });
      }

      // Execute all requested tools concurrently.
      const functionResponseParts = await Promise.all(
        functionCalls.map(async (call) => {
          executedToolNames.push(call.name);

          const toolResult = await executeLumiTool(
            call.name,
            call.args || {},
            stateFlags
          );

          return {
            functionResponse: {
              name: call.name,
              response: toolResult
            }
          };
        })
      );

      // Send tool results back to Gemini.
      contents.push({
        role: 'user',
        parts: functionResponseParts
      });
    }

    // FINAL RESPONSE AFTER TOOL EXECUTION
    if (!finalText && endedOnToolCall) {
      const wrapUp = await lumiGenerate(ai, contents, false);
      finalText = String(wrapUp.text || '').trim();
    }

    if (stateFlags.saveConfirmation) {
      const { title, author, description } = stateFlags.saveConfirmation;
      const summary = String(description || '').trim();
      finalText = `I found **${title}** by **${author}**.${summary ? ` ${summary.slice(0, 500)}` : ' I do not have a synopsis for this catalog entry yet, but I can still open its Chapter 1 preview.'} Would you like to save it to your library, or read Chapter 1 first?`;
    }

    if ((!finalText || /I checked the LumiShelf catalog\. What would you like to explore next\?/i.test(finalText)) && stateFlags.comparisonBooks) {
      finalText = formatComparisonFallback(stateFlags.comparisonBooks);
    }

    if (!finalText) {
      finalText =
        'I checked the LumiShelf catalog. What would you like to explore next?';
    }

    // Log response details.
    console.log(
      `[Lumi AI] replied in ${Date.now() - startedAt}ms ` +
      `(${LUMI_MODELS[lumiModelIndex].model}, tools: ${executedToolNames.join(', ') || 'none'})`
    );

    // Return response to React Web and Android.
    return res.json({
      reply: finalText,
      toolsUsed: [...new Set(executedToolNames)],
      action: stateFlags.saveConfirmation ? 'confirm_save_book' : null,
      book: stateFlags.saveConfirmation,
      libraryUpdated: stateFlags.libraryUpdated,
      authRequired: stateFlags.authRequired,
      awaitingConfirmation: Boolean(stateFlags.saveConfirmation),
      saveConfirmation: stateFlags.saveConfirmation
    });

  } catch (err) {
    console.error('[Lumi AI Endpoint Error]:', err);

    return res.status(500).json({
      error: 'Lumi AI encountered an error processing your request.'
    });
  }
});


// START LUMISHELF BACKEND SERVER
app.use((err, req, res, next) => {
  if (res.headersSent) return next(err);
  if (err?.message === 'CORS origin denied') {
    return res.status(403).json({ error: 'Origin not allowed' });
  }
  return sendInternalError(res, err, 'Unhandled API error');
});

app.listen(PORT, () => {
  console.log(`LumiShelf Backend running on http://localhost:${PORT}`);
  console.log('Lumi AI Agent ready: GET /api/ai/health & POST /api/ai/chat');
  console.log('Book Reader ready: GET /api/books/:id/read');
  console.log('Security headers, CORS allowlist, and API rate limits active.');
});
