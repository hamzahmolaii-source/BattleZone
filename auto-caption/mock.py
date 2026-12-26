# Stands in for the online speech service during the emulator test.
import json
from email.parser import BytesParser
from email.policy import default
from http.server import BaseHTTPRequestHandler, HTTPServer

class H(BaseHTTPRequestHandler):
    def do_POST(self):
        body = self.rfile.read(int(self.headers['Content-Length']))
        msg = BytesParser(policy=default).parsebytes(b'Content-Type: ' + self.headers['Content-Type'].encode() + b'\r\n\r\n' + body)
        parts = {p.get_param('name', header='content-disposition'): p.get_payload(decode=True) for p in msg.iter_parts()}
        wav = parts.get('file', b'')
        print(self.path, parts.get('model'), parts.get('language'), wav[:4], wav[8:12], len(wav), flush=True)
        out = json.dumps({'text': 'سلام دوستان. این متن از سرویس آزمایشی آمده است.'}).encode()
        self.send_response(200); self.send_header('Content-Type', 'application/json')
        self.send_header('Content-Length', str(len(out))); self.end_headers(); self.wfile.write(out)

HTTPServer(('127.0.0.1', 8808), H).serve_forever()
