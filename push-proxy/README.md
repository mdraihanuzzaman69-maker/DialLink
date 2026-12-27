# Dial Sip — Firebase FCM & SIP Push Proxy Setup (amarip.net)

This folder lets you receive incoming SIP calls reliably like Brilliant Connect—even when Android background usage is OFF or the phone is in deep Doze.

> Because `amarip.net` does not send Firebase pushes directly, a tiny **Kamailio SIP Push Proxy + FCM HTTP v1 Bridge** sits on your VPS in front of `amarip.net`.

## 1. Firebase Console Setup (Manual — Required)
1. Go to [Firebase Console](https://console.firebase.google.com/) and create/select a project.
2. Add an Android app with package name **`com.aistudio.diallink.sipvqx`**.
3. Download **`google-services.json`** and place it at:
   ```
   app/google-services.json
   ```
4. Rebuild the Dial Sip APK so Firebase initializes automatically.
5. In Firebase Console → **Project Settings → Service accounts → Generate new private key**, download the Service Account JSON and copy it securely to your VPS at:
   ```
   push-proxy/secrets/firebase-service-account.json
   ```
   *(Never commit this JSON file to Git!)*

## 2. VPS Deployment (in front of `amarip.net`)
1. Copy `push-proxy/` to a small Linux VPS (e.g., 1 vCPU / 512MB RAM) with a public IP.
2. Create `.env` from `.env.example` and set strong random values for `PUSH_API_SECRET` and `INTERNAL_WAKE_SECRET` (`openssl rand -hex 32`).
3. Edit `kamailio.cfg`:
   - Replace `YOUR_PUBLIC_IP` with your VPS public IP.
   - Replace `INTERNAL_WAKE_SECRET` with the same value from `.env`.
4. Put **HTTPS** (e.g. Caddy or Nginx with Let's Encrypt) in front of `http://127.0.0.1:8088` so Dial Sip posts tokens over `https://push.yourdomain.com/register-push`.
5. Open firewall ports `5060/udp`, `5060/tcp`, and `443/tcp` (keep `8088` bound to `127.0.0.1`).
6. Start the stack:
   ```bash
   docker compose up -d
   ```
7. Check health:
   ```bash
   curl http://127.0.0.1:8088/health
   ```

## 3. Configure Dial Sip App
1. Open **Dial Sip → Settings → VoIP & Codec**.
2. Under **FCM Push Notifications**:
   - Turn on **Wake calls via FCM**.
   - Enter your HTTPS **Push Proxy URL** (e.g., `https://push.yourdomain.com`).
   - Enter the **Proxy Auth Secret** (`PUSH_API_SECRET` from `.env`).
   - Tap **Save & Sync**.
3. For SIP registration through your VPS proxy, set your SIP account domain/proxy to your VPS hostname/IP (while forwarding auth to `amarip.net`), or enable **RFC 8599 REGISTER params** if your proxy reads `pn-prid` directly from `Contact:`.

## How Incoming Call Wake Works
1. Caller dials your `amarip.net` number → `amarip.net` sends `INVITE` to your VPS Kamailio proxy.
2. Kamailio sends `POST /wake-call` to the local FCM bridge, which fires a **`priority: "high"` data-only FCM message** (`type: "incoming_call"`).
3. Android wakes Dial Sip immediately, shows the high-priority `CallStyle` incoming call notification (with `fullScreenIntent` when locked), and forces a fresh SIP `REGISTER`.
4. Kamailio detects the re-`REGISTER` via `ts_append("location", "$tu")` and forwards the queued `INVITE` directly to the woken phone so audio/ringing connects immediately.
5. If the caller hangs up first, Kamailio triggers `POST /cancel-call` (`type: "call_cancel"`) so the phone stops ringing instantaneously.
