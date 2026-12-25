import http.server,os
os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)),'site'))
class H(http.server.SimpleHTTPRequestHandler):
    def do_GET(s):
        if s.path.startswith('/api/source/77'):
            b=open('film.m3u8','rb').read(); s.send_response(200); s.send_header('Content-Type','text/plain'); s.send_header('Content-Length',str(len(b))); s.end_headers(); s.wfile.write(b)
        elif s.path.endswith('.ts') and 'player.html' not in (s.headers.get('Referer') or ''):
            s.send_error(403)   # Referer korumalı sunucu benzetimi
        else: super().do_GET()
    def log_message(s,*a): pass
http.server.ThreadingHTTPServer(('0.0.0.0',8000),H).serve_forever()
