#!/usr/bin/env python3
"""本地 Mock 上游，用于端到端验证 UniGate 的协议转换、调度与流式链路。

启动：python mock_upstream.py 9999
- OpenAI 兼容：POST /v1/chat/completions
- Anthropic:   POST /v1/messages
- Gemini:      任意路径含 generateContent
返回内容会回显收到的请求体片段，便于验证协议转换是否正确。
stream=true 时返回标准 SSE 流。
"""
import json
import sys
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 9999


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_POST(self):
        length = int(self.headers.get("Content-Length", 0))
        raw = self.rfile.read(length).decode("utf-8", "replace")
        path = self.path.split("?")[0]
        try:
            body = json.loads(raw) if raw else {}
        except Exception:
            body = {}

        echo = json.dumps(body, ensure_ascii=False)[:400]
        is_stream = bool(body.get("stream"))
        is_anthropic = path.endswith("/messages")
        is_gemini = "generateContent" in path

        if is_stream:
            self._send_sse(body, echo, is_anthropic, is_gemini)
            return

        if is_anthropic:
            resp = {
                "id": "msg_mock001", "type": "message", "role": "assistant",
                "model": body.get("model", "claude-mock"),
                "content": [{"type": "text", "text": "MOCK_ANTHROPIC_OK | " + echo}],
                "stop_reason": "end_turn",
                "usage": {"input_tokens": 10, "output_tokens": 8},
            }
        elif is_gemini:
            resp = {
                "candidates": [{"content": {"parts": [{"text": "MOCK_GEMINI_OK | " + echo}], "role": "model"}, "finishReason": "STOP"}],
                "usageMetadata": {"promptTokenCount": 5, "candidatesTokenCount": 3},
            }
        else:
            resp = {
                "id": "chatcmpl-mock-001", "object": "chat.completion", "created": 1700000000,
                "model": body.get("model", "mock-model"),
                "choices": [{"index": 0, "finish_reason": "stop",
                    "message": {"role": "assistant", "content": "MOCK_OK|upstream=" + body.get("model", "?") + "|echo=" + echo}}],
                "usage": {"prompt_tokens": 12, "completion_tokens": 7, "total_tokens": 19},
            }
        data = json.dumps(resp).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def _send_sse(self, body, echo, is_anthropic, is_gemini):
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream")
        self.send_header("Cache-Control", "no-cache")
        self.send_header("Connection", "close")
        self.end_headers()

        def chunk(obj):
            return ("data: " + json.dumps(obj, ensure_ascii=False) + "\n\n").encode()

        try:
            if is_anthropic:
                self.wfile.write(("event: message_start\ndata: " + json.dumps({"type": "message_start", "message": {"id": "msg_mock", "usage": {"input_tokens": 10}}}) + "\n\n").encode())
                self.wfile.flush()
                for part in ["MOCK_ANTHROPIC_STREAM|", echo[:80]]:
                    self.wfile.write(("event: content_block_delta\ndata: " + json.dumps({"type": "content_block_delta", "delta": {"type": "text_delta", "text": part}}) + "\n\n").encode())
                    self.wfile.flush()
                    time.sleep(0.05)
                self.wfile.write(("event: message_stop\ndata: " + json.dumps({"type": "message_stop"}) + "\n\n").encode())
                self.wfile.flush()
            elif is_gemini:
                self.wfile.write(chunk({"candidates": [{"content": {"parts": [{"text": "MOCK_GEMINI_STREAM"}]}}]}))
                self.wfile.flush()
            else:
                for part in ["MOCK_STREAM_OK|", " up=", body.get("model", "?"), " |", echo[:60]]:
                    self.wfile.write(chunk({"id": "chatcmpl-mock", "model": body.get("model", "?"), "choices": [{"index": 0, "delta": {"role": "assistant", "content": part}}]}))
                    self.wfile.flush()
                    time.sleep(0.05)
                self.wfile.write(chunk({"id": "chatcmpl-mock", "choices": [{"index": 0, "delta": {}, "finish_reason": "stop"}], "usage": {"prompt_tokens": 10, "completion_tokens": 5, "total_tokens": 15}}))
                self.wfile.flush()
            self.wfile.write(b"data: [DONE]\n\n")
            self.wfile.flush()
        except (BrokenPipeError, ConnectionResetError):
            pass


if __name__ == "__main__":
    print("Mock upstream listening on :%d" % PORT, flush=True)
    ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
