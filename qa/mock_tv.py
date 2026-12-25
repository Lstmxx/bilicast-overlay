#!/usr/bin/env python3
"""Mock DLNA MediaRenderer for emulator E2E verification (AVTransport + RenderingControl)."""
import http.server, socketserver, threading, time, re, urllib.request, urllib.parse, os, sys

PORT = 8765
LOG = "/tmp/mock_tv.log"
SEG_OUT = "/tmp/dlna_seg0.ts"
M3U8_OUT = "/tmp/dlna_index.m3u8"

state = {
    "uri": "",
    "playing": False,
    "position": 0.0,   # seconds
    "duration": 0.0,
    "last_tick": time.time(),
    "volume": 50,
    "muted": False,
    "title": "",
    "fetch_status": "idle",
    "segments_fetched": 0,
    "last_error": "",
    "fail_seek": False,
}
lock = threading.Lock()

def log(msg):
    line = time.strftime("%H:%M:%S ") + msg
    print(line, flush=True)
    with open(LOG, "a") as f:
        f.write(line + "\n")

def parse_hms(s):
    try:
        p = [int(x) for x in s.strip().split(":")]
        if len(p) == 3: return p[0]*3600 + p[1]*60 + p[2]
        if len(p) == 2: return p[0]*60 + p[1]
        return p[0]
    except Exception:
        return 0

def fmt_hms(sec):
    sec = max(0, int(sec))
    return "%02d:%02d:%02d" % (sec // 3600, (sec % 3600) // 60, sec % 60)

def rewrite(url):
    # Emulator relay is 10.0.2.x:8766; host reaches it via `adb reverse tcp:8766 tcp:8766`
    m = re.match(r"https?://([^/:]+):(\d+)(/.*)$", url)
    if not m:
        return url
    host, port, path = m.group(1), m.group(2), m.group(3)
    if port == "8766":
        return "http://127.0.0.1:8766" + path
    return url

def fetch(url):
    u = rewrite(url)
    req = urllib.request.Request(u, headers={"User-Agent": "MockDLNA/1.0"})
    with urllib.request.urlopen(req, timeout=20) as r:
        return r.read(), r.status, dict(r.headers)

def player_thread(uri):
    try:
        with lock:
            state["fetch_status"] = "fetching_m3u8"
        data, status, headers = fetch(uri)
        text = data.decode("utf-8", "replace")
        with open(M3U8_OUT, "w") as f:
            f.write(text)
        log(f"PLAYER m3u8 status={status} len={len(data)} ct={headers.get('Content-Type')}")
        if not text.startswith("#EXTM3U"):
            with lock:
                state["fetch_status"] = "bad_m3u8"
                state["last_error"] = text[:200]
            log(f"PLAYER bad m3u8: {text[:120]!r}")
            return
        dur = 0.0
        segs = []
        lines = [l.strip() for l in text.splitlines() if l.strip()]
        for i, l in enumerate(lines):
            if l.startswith("#EXTINF:"):
                try:
                    dur += float(l.split(":")[1].split(",")[0])
                except Exception:
                    pass
            elif l and not l.startswith("#"):
                segs.append(l)
        with lock:
            state["duration"] = dur
            state["segments_fetched"] = len(segs)
        base = uri.rsplit("/", 1)[0] + "/"
        if segs:
            seg_url = urllib.parse.urljoin(base, segs[0])
            ts, st, hd = fetch(seg_url)
            with open(SEG_OUT, "wb") as f:
                f.write(ts)
            log(f"PLAYER seg0 status={st} len={len(ts)} ct={hd.get('Content-Type')} sync={ts[:1].hex()}")
            with lock:
                state["fetch_status"] = "ok" if ts[:1] == b"\x47" else "bad_ts"
        else:
            with lock:
                state["fetch_status"] = "no_segments"
        log(f"PLAYER done segments={len(segs)} duration={dur:.1f}s")
    except Exception as e:
        with lock:
            state["fetch_status"] = "error"
            state["last_error"] = str(e)
        log(f"PLAYER error: {e}")

def advance():
    now = time.time()
    if state["playing"]:
        state["position"] += now - state["last_tick"]
    state["last_tick"] = now

DESC = """<?xml version="1.0"?>
<root xmlns="urn:schemas-upnp-org:device-1-0">
  <specVersion><major>1</major><minor>0</minor></specVersion>
  <device>
    <deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>
    <friendlyName>模拟客厅电视</friendlyName>
    <manufacturer>BiliCast Lab</manufacturer>
    <modelName>MockDLNA Renderer</modelName>
    <UDN>uuid:mock-tv-0001</UDN>
    <serviceList>
      <service>
        <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
        <serviceId>urn:upnp-org:serviceId:AVTransport</serviceId>
        <controlURL>/avt</controlURL>
        <eventSubURL>/avt/event</eventSubURL>
        <SCPDURL>/avt/scpd.xml</SCPDURL>
      </service>
      <service>
        <serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType>
        <serviceId>urn:upnp-org:serviceId:RenderingControl</serviceId>
        <controlURL>/rc</controlURL>
        <eventSubURL>/rc/event</eventSubURL>
        <SCPDURL>/rc/scpd.xml</SCPDURL>
      </service>
    </serviceList>
  </device>
</root>
"""

def tag(body, name):
    m = re.search(r"<(?:\w+:)?%s[^>]*>([\s\S]*?)</(?:\w+:)?%s>" % (name, name), body)
    if not m:
        return ""
    v = m.group(1).strip()
    v = v.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", '"').replace("&apos;", "'").replace("&amp;", "&")
    return v

def soap_ok(action, service, inner=""):
    return ('<?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:%sResponse xmlns:u="%s">%s</u:%sResponse></s:Body></s:Envelope>'
            % (action, service, inner, action)).encode("utf-8")

class Handler(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, fmt, *args):
        pass

    def _send(self, code, body, ctype="text/xml; charset=utf-8"):
        if isinstance(body, str):
            body = body.encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        log(f"GET {self.path} from {self.client_address[0]}")
        if self.path.startswith("/description.xml"):
            self._send(200, DESC)
        elif self.path.startswith("/mode/seekfail"):
            with lock: state["fail_seek"] = True
            self._send(200, "seekfail=on", "text/plain")
        elif self.path.startswith("/mode/normal"):
            with lock: state["fail_seek"] = False
            self._send(200, "seekfail=off", "text/plain")
        elif self.path == "/status":
            with lock:
                advance()
                import json
                self._send(200, json.dumps(state), "application/json")
        else:
            self._send(404, "not found", "text/plain")

    def do_POST(self):
        length = int(self.headers.get("Content-Length", "0"))
        body = self.rfile.read(length).decode("utf-8", "replace")
        soapaction = self.headers.get("SOAPACTION", "").strip('"')
        action = soapaction.split("#")[-1] if "#" in soapaction else ""
        log(f"POST {self.path} action={action}")
        with lock:
            advance()
            if action == "SetAVTransportURI":
                uri = tag(body, "CurrentURI")
                state["uri"] = uri
                state["position"] = 0.0
                state["duration"] = 0.0
                state["playing"] = False
                state["segments_fetched"] = 0
                state["fetch_status"] = "idle"
                meta = tag(body, "CurrentURIMetaData")
                m = re.search(r"<dc:title>([^<]*)</dc:title>", meta)
                state["title"] = m.group(1) if m else ""
                log(f"SET_URI title={state['title']!r} uri={uri}")
                threading.Thread(target=player_thread, args=(uri,), daemon=True).start()
                self._send(200, soap_ok(action, "urn:schemas-upnp-org:service:AVTransport:1"))
            elif action == "Play":
                state["playing"] = True
                state["last_tick"] = time.time()
                self._send(200, soap_ok(action, "urn:schemas-upnp-org:service:AVTransport:1"))
            elif action == "Pause":
                state["playing"] = False
                self._send(200, soap_ok(action, "urn:schemas-upnp-org:service:AVTransport:1"))
            elif action == "Stop":
                state["playing"] = False
                state["position"] = 0.0
                self._send(200, soap_ok(action, "urn:schemas-upnp-org:service:AVTransport:1"))
            elif action == "Seek":
                target = tag(body, "Target")
                if state.get("fail_seek"):
                    log(f"SEEK ignored (fail_seek mode) target={target}")
                    self._send(200, soap_ok(action, "urn:schemas-upnp-org:service:AVTransport:1"))
                else:
                    state["position"] = float(parse_hms(target))
                    state["last_tick"] = time.time()
                    log(f"SEEK target={target} -> {state['position']}")
                    self._send(200, soap_ok(action, "urn:schemas-upnp-org:service:AVTransport:1"))
            elif action == "GetTransportInfo":
                if not state["uri"]:
                    ts = "NO_MEDIA_PRESENT"
                elif state["playing"]:
                    ts = "PLAYING"
                else:
                    ts = "PAUSED_PLAYBACK"
                inner = "<CurrentTransportState>%s</CurrentTransportState><CurrentTransportStatus>OK</CurrentTransportStatus><CurrentSpeed>1</CurrentSpeed>" % ts
                self._send(200, soap_ok(action, "urn:schemas-upnp-org:service:AVTransport:1", inner))
            elif action == "GetPositionInfo":
                inner = ("<Track>1</Track><TrackDuration>%s</TrackDuration><TrackMetaData></TrackMetaData><TrackURI>%s</TrackURI><RelTime>%s</RelTime><AbsTime>%s</AbsTime><RelCount>0</RelCount><AbsCount>0</AbsCount>"
                         % (fmt_hms(state["duration"]), state["uri"], fmt_hms(state["position"]), fmt_hms(state["position"])))
                self._send(200, soap_ok(action, "urn:schemas-upnp-org:service:AVTransport:1", inner))
            elif action == "GetVolume":
                self._send(200, soap_ok(action, "urn:schemas-upnp-org:service:RenderingControl:1", "<CurrentVolume>%d</CurrentVolume>" % state["volume"]))
            elif action == "SetVolume":
                try:
                    state["volume"] = int(tag(body, "DesiredVolume") or 50)
                except Exception:
                    pass
                self._send(200, soap_ok(action, "urn:schemas-upnp-org:service:RenderingControl:1"))
            elif action == "GetMute":
                self._send(200, soap_ok(action, "urn:schemas-upnp-org:service:RenderingControl:1", "<CurrentMute>%d</CurrentMute>" % (1 if state["muted"] else 0)))
            elif action == "SetMute":
                state["muted"] = tag(body, "DesiredMute") in ("1", "true", "True")
                self._send(200, soap_ok(action, "urn:schemas-upnp-org:service:RenderingControl:1"))
            else:
                log(f"UNKNOWN action {action}")
                self._send(200, soap_ok(action or "Unknown", "urn:schemas-upnp-org:service:AVTransport:1"))

class Server(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    allow_reuse_address = True

if __name__ == "__main__":
    open(LOG, "w").close()
    log(f"mock tv listening on {PORT}")
    Server(("0.0.0.0", PORT), Handler).serve_forever()
