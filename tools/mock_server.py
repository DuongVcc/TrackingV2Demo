#!/usr/bin/env python3
"""Server giả để test Tracking SDK (chỉ dùng thư viện chuẩn của Python 3).

Chạy:   python3 tools/mock_server.py [--port 8000] [--host 0.0.0.0]
        Mặc định chỉ nghe 127.0.0.1 (emulator qua 10.0.2.2, máy thật qua `adb reverse tcp:8000 tcp:8000`).
        Máy thật gọi qua Wi-Fi/LAN thì thêm `--host 0.0.0.0`: khi đó mọi máy cùng mạng đều gọi được /_mode, /_events.
Nhận:   POST bất kỳ đường dẫn nào (ví dụ /tracking). In ra số event trong lô, Content-Type, user_id, và với 5 event
        đầu: event_id, client_time_ms, page_id, các extra khác rỗng.
Đổi cách trả lời (để test retry), gọi từ máy tính:
    curl 'http://localhost:8000/_mode?status=500'   # trả HTTP 500 (SDK tính là thất bại, retry)
    curl 'http://localhost:8000/_mode?status=204'   # 204 cũng là thất bại (chỉ 200 là thành công)
    curl 'http://localhost:8000/_mode?delay=20'     # chờ 20 giây rồi mới trả (quá timeout 15 giây)
    curl 'http://localhost:8000/_mode?drop=1'       # đóng kết nối không trả lời (lỗi I/O khi vẫn có mạng)
    curl 'http://localhost:8000/_mode?status=200'   # về bình thường (xóa delay/drop)
    curl 'http://localhost:8000/_stats'             # tổng số request / event đã nhận
    curl 'http://localhost:8000/_events'            # JSON của 200 event nhận gần nhất (kèm user_id của lô)
Payload được giải mã theo `LogBatch` của server App Tracking Bank (context = 1, events = 2,
send_time_ms = 3) mà không cần thư viện protobuf.
"""
import argparse
import datetime
import json
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

STATE = {"status": 200, "delay": 0, "drop": False}
STATS = {"requests": 0, "events": 0, "accepted_events": 0}
RECENT = []  # event nhận gần nhất, cho /_events
RECENT_MAX = 200
MAX_BODY = 16 * 1024 * 1024  # một lô tối đa 200 event × 64 KB ≈ 13 MB; lớn hơn thì trả 413, không đọc
LOCK = threading.Lock()


def read_varint(buf, i):
    shift = result = 0
    while True:
        b = buf[i]
        i += 1
        result |= (b & 0x7F) << shift
        if not b & 0x80:
            return result, i
        shift += 7


def fields(buf):
    """Duyệt các field ở mức wire format: trả về (số field, kiểu wire, giá trị)."""
    i = 0
    while i < len(buf):
        key, i = read_varint(buf, i)
        num, wt = key >> 3, key & 7
        if wt == 0:
            val, i = read_varint(buf, i)
        elif wt == 2:
            n, i = read_varint(buf, i)
            val, i = buf[i:i + n], i + n
        elif wt == 1:
            val, i = buf[i:i + 8], i + 8
        elif wt == 5:
            val, i = buf[i:i + 4], i + 4
        else:
            raise ValueError(f"wire type {wt} không hỗ trợ")
        yield num, wt, val


def text(v):
    return v.decode("utf-8", "replace")


def decode_batch(body):
    """LogBatch → (user_id của DeviceContext, danh sách event)."""
    user, events = "", []
    for num, wt, val in fields(body):
        if num == 1 and wt == 2:  # LogBatch.context
            for n, w, v in fields(val):
                if n == 4:  # DeviceContext.user_id
                    user = text(v)
        elif num == 2 and wt == 2:  # LogBatch.events
            e = {"extra": {}}
            for n, w, v in fields(val):
                if n == 1:
                    e["uuid"] = text(v)
                elif n == 2:
                    e["eventId"] = v
                elif n == 4:
                    e["time"] = v
                elif n == 10:  # ContentInfo.page_id
                    e["pageId"] = next((text(cv) for cn, cw, cv in fields(v) if cn == 1), "")
                elif n == 20:  # map<string, string> extra: mỗi cặp là message {key = 1, value = 2}
                    kv = {kn: text(kv_) for kn, kw, kv_ in fields(v)}
                    e["extra"][kv.get(1, "")] = kv.get(2, "")
            events.append(e)
    return user, events


def fmt_time(ms):
    if not ms:
        return "-"
    return datetime.datetime.fromtimestamp(ms / 1000).strftime("%H:%M:%S.%f")[:-3]


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *args):
        pass

    def reply(self, code, payload=b""):
        self.send_response(code)
        self.send_header("Content-Length", str(len(payload)))
        if payload:
            self.send_header("Content-Type", "application/json")
        self.end_headers()
        if payload:
            self.wfile.write(payload)

    def do_GET(self):
        url = urlparse(self.path)
        if url.path == "/_mode":
            q = parse_qs(url.query)
            with LOCK:
                if "status" in q:
                    STATE.update(status=int(q["status"][0]), delay=0, drop=False)
                if "delay" in q:
                    STATE["delay"] = int(q["delay"][0])
                if "drop" in q:
                    STATE["drop"] = q["drop"][0] == "1"
                body = json.dumps(STATE).encode()
            print(f"--- chế độ mới: {STATE}", flush=True)
            self.reply(200, body)
        elif url.path == "/_events":
            with LOCK:
                self.reply(200, json.dumps(RECENT, ensure_ascii=False).encode())
        elif url.path == "/_stats":
            with LOCK:
                self.reply(200, json.dumps(STATS).encode())
        else:
            self.reply(404)

    def do_POST(self):
        try:
            length = int(self.headers.get("Content-Length", ""))
        except ValueError:
            length = -1
        if length < 0 or length > MAX_BODY:
            # Không có / sai Content-Length hoặc quá lớn: trả lỗi và đóng kết nối, không đọc body vào RAM.
            print(f"    Từ chối POST {self.path}: Content-Length={self.headers.get('Content-Length')!r}", flush=True)
            self.close_connection = True
            self.reply(411 if length < 0 else 413)
            return
        body = self.rfile.read(length)
        with LOCK:
            mode = dict(STATE)
        try:
            user, events = decode_batch(body)
        except Exception as e:  # payload không phải LogBatch
            user, events = "", []
            print(f"    (không giải mã được payload: {e})")
        now = datetime.datetime.now().strftime("%H:%M:%S")
        with LOCK:
            STATS["requests"] += 1
            STATS["events"] += len(events)
            if mode["status"] == 200 and not mode["drop"] and not mode["delay"]:
                STATS["accepted_events"] += len(events)
            RECENT.extend(dict(e, userId=user) for e in events)
            del RECENT[:-RECENT_MAX]
        print(f"[{now}] POST {self.path}  {len(events)} event  user_id={user!r}  {len(body)} byte  "
              f"Content-Type={self.headers.get('Content-Type')}  -> "
              f"{'DROP' if mode['drop'] else mode['status']}{' sau %ds' % mode['delay'] if mode['delay'] else ''}",
              flush=True)
        for e in events[:5]:
            extra = {k: v for k, v in e["extra"].items() if v}
            print(f"      eventId={e.get('eventId', 0)} time={fmt_time(e.get('time'))} page={e.get('pageId', '')!r} "
                  f"extra={extra}")
        if len(events) > 5:
            print(f"      ... và {len(events) - 5} event nữa")
        if mode["delay"]:
            time.sleep(mode["delay"])
        if mode["drop"]:
            self.close_connection = True
            self.connection.close()
            return
        self.reply(mode["status"])


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--port", type=int, default=8000)
    ap.add_argument("--host", default="127.0.0.1",
                    help="địa chỉ nghe; 0.0.0.0 = mọi máy trong mạng gọi được (cần khi máy thật gửi qua LAN)")
    args = ap.parse_args()
    sys.stdout.reconfigure(line_buffering=True)
    print(f"Mock tracking server: http://{args.host}:{args.port}  (Ctrl+C để dừng)", flush=True)
    ThreadingHTTPServer((args.host, args.port), Handler).serve_forever()


if __name__ == "__main__":
    main()
