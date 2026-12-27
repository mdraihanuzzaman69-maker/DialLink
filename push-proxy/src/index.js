require('dotenv').config();

const crypto = require('crypto');
const fs = require('fs');
const path = require('path');
const express = require('express');
const admin = require('firebase-admin');

const PORT = Number(process.env.PORT || 8088);
const HOST = process.env.HOST || '127.0.0.1';
const PUSH_API_SECRET = process.env.PUSH_API_SECRET || '';
const INTERNAL_WAKE_SECRET = process.env.INTERNAL_WAKE_SECRET || PUSH_API_SECRET;
const TOKEN_STORE_PATH = process.env.TOKEN_STORE_PATH || path.join(__dirname, '..', 'data', 'tokens.json');
const DEFAULT_SIP_DOMAIN = (process.env.DEFAULT_SIP_DOMAIN || 'amarip.net').trim().toLowerCase();

if (!process.env.GOOGLE_APPLICATION_CREDENTIALS) {
  console.warn('[WARN] GOOGLE_APPLICATION_CREDENTIALS is not set; Firebase Admin will try ADC.');
}

admin.initializeApp({
  credential: admin.credential.applicationDefault()
});

// Ensure store directory exists and load persisted sipUser@sipDomain -> tokens[]
const storeDir = path.dirname(TOKEN_STORE_PATH);
fs.mkdirSync(storeDir, { recursive: true });

let tokenStore = {};
function loadStore() {
  try {
    if (fs.existsSync(TOKEN_STORE_PATH)) {
      const parsed = JSON.parse(fs.readFileSync(TOKEN_STORE_PATH, 'utf8'));
      if (parsed && typeof parsed === 'object') tokenStore = parsed;
    }
  } catch (err) {
    console.error('[STORE] Failed to load token store:', err.message);
    tokenStore = {};
  }
}

function saveStoreAtomic() {
  const tmp = `${TOKEN_STORE_PATH}.tmp`;
  fs.writeFileSync(tmp, JSON.stringify(tokenStore, null, 2), { mode: 0o600 });
  fs.renameSync(tmp, TOKEN_STORE_PATH);
}

loadStore();

function normalizeKey(sipUser, sipDomain) {
  const user = String(sipUser || '').trim().toLowerCase();
  const domain = String(sipDomain || DEFAULT_SIP_DOMAIN).trim().toLowerCase();
  if (!user || !/^[a-z0-9._+-]{1,64}$/.test(user)) return null;
  if (!domain || !/^[a-z0-9.-]{1,128}$/.test(domain)) return null;
  return `${user}@${domain}`;
}

function timingSafeBearerCheck(req, expectedSecret) {
  if (!expectedSecret) return false;
  const auth = String(req.headers.authorization || '');
  if (!auth.startsWith('Bearer ')) return false;
  const supplied = Buffer.from(auth.slice(7).trim());
  const expected = Buffer.from(expectedSecret);
  if (supplied.length !== expected.length) return false;
  return crypto.timingSafeEqual(supplied, expected);
}

function requireSecret(expectedSecret) {
  return (req, res, next) => {
    if (!expectedSecret) {
      return res.status(503).json({ error: 'Server auth secret is not configured' });
    }
    if (!timingSafeBearerCheck(req, expectedSecret)) {
      return res.status(401).json({ error: 'Unauthorized' });
    }
    return next();
  };
}

function removeInvalidToken(aorKey, badToken) {
  const list = tokenStore[aorKey];
  if (!Array.isArray(list)) return;
  const next = list.filter((entry) => entry && entry.fcmToken !== badToken);
  if (next.length > 0) tokenStore[aorKey] = next;
  else delete tokenStore[aorKey];
  saveStoreAtomic();
}

async function sendDataPush(aorKey, dataPayload, ttlSeconds = 25) {
  const entries = tokenStore[aorKey];
  if (!Array.isArray(entries) || entries.length === 0) {
    return { sent: 0, reason: 'no_tokens' };
  }

  const stringData = {};
  for (const [k, v] of Object.entries(dataPayload)) {
    stringData[k] = String(v ?? '');
  }

  let sent = 0;
  for (const entry of [...entries]) {
    if (!entry || !entry.fcmToken) continue;
    try {
      await admin.messaging().send({
        token: entry.fcmToken,
        data: stringData,
        android: {
          priority: 'high',
          ttl: ttlSeconds * 1000
        }
      });
      sent++;
    } catch (err) {
      const code = err && err.code ? err.code : '';
      console.error(`[FCM] send failed for ${aorKey}: ${code || err.message}`);
      if (
        code === 'messaging/registration-token-not-registered' ||
        code === 'messaging/invalid-registration-token'
      ) {
        removeInvalidToken(aorKey, entry.fcmToken);
      }
    }
  }
  return { sent };
}

const app = express();
app.use(express.json({ limit: '16kb' }));

app.get('/health', (_req, res) => {
  res.json({
    ok: true,
    registeredAors: Object.keys(tokenStore).length
  });
});

// Called by Dial Sip Android app to register / refresh its FCM token
app.post('/register-push', requireSecret(PUSH_API_SECRET), (req, res) => {
  const { sipUser, sipDomain, fcmToken, appId, appVersion } = req.body || {};
  const aorKey = normalizeKey(sipUser, sipDomain);
  const cleanToken = String(fcmToken || '').trim();

  if (!aorKey) {
    return res.status(400).json({ error: 'Invalid sipUser or sipDomain' });
  }
  if (cleanToken.length < 20 || cleanToken.length > 4096) {
    return res.status(400).json({ error: 'Invalid fcmToken' });
  }

  const existing = Array.isArray(tokenStore[aorKey]) ? tokenStore[aorKey] : [];
  const filtered = existing.filter((e) => e && e.fcmToken !== cleanToken);
  filtered.unshift({
    fcmToken: cleanToken,
    appId: String(appId || '').slice(0, 128),
    appVersion: String(appVersion || '').slice(0, 32),
    updatedAt: Date.now()
  });

  // Keep up to 3 most recent devices per SIP account
  tokenStore[aorKey] = filtered.slice(0, 3);
  saveStoreAtomic();

  return res.json({ ok: true, aor: aorKey, devices: tokenStore[aorKey].length });
});

// Called by Kamailio when an INVITE arrives for a sleeping/offline SIP user
app.post('/wake-call', requireSecret(INTERNAL_WAKE_SECRET), async (req, res) => {
  const { sipUser, sipDomain, callId, callerNumber, callerName, accountLabel } = req.body || {};
  const aorKey = normalizeKey(sipUser, sipDomain);
  if (!aorKey) {
    return res.status(400).json({ error: 'Invalid sipUser or sipDomain' });
  }

  const result = await sendDataPush(
    aorKey,
    {
      type: 'incoming_call',
      call_id: String(callId || '').slice(0, 160),
      caller_number: String(callerNumber || '').slice(0, 64),
      caller_name: String(callerName || '').slice(0, 96),
      account_label: String(accountLabel || 'Dial Sip').slice(0, 48)
    },
    25
  );
  return res.json({ ok: result.sent > 0, ...result });
});

// Called by Kamailio on CANCEL / 487 / timeout so the phone stops ringing immediately
app.post('/cancel-call', requireSecret(INTERNAL_WAKE_SECRET), async (req, res) => {
  const { sipUser, sipDomain, callId, callerNumber, callerName } = req.body || {};
  const aorKey = normalizeKey(sipUser, sipDomain);
  if (!aorKey) {
    return res.status(400).json({ error: 'Invalid sipUser or sipDomain' });
  }

  const result = await sendDataPush(
    aorKey,
    {
      type: 'call_cancel',
      call_id: String(callId || '').slice(0, 160),
      caller_number: String(callerNumber || '').slice(0, 64),
      caller_name: String(callerName || '').slice(0, 96)
    },
    15
  );
  return res.json({ ok: result.sent > 0, ...result });
});

app.listen(PORT, HOST, () => {
  console.log(`[DialSip Push Proxy] listening on http://${HOST}:${PORT}`);
});
