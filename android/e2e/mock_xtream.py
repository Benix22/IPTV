"""Servidor Xtream de mentira para las pruebas: 6 canales, 5 películas y 2 series. Sin contenido real."""
import base64, http.server, json, os, sys, time, urllib.parse

MEDIA = sys.argv[1]
LOG = sys.argv[2]
PORT = int(sys.argv[3]) if len(sys.argv) > 3 else 8090

LIVE_CATS = [("1", "Noticias"), ("2", "Deportes")]
LIVE = [(1, "Canal Uno", "1"), (2, "Canal Dos", "1"), (3, "Canal Tres", "1"),
        (4, "Canal Roto", "2"), (5, "Canal Cinco", "2"), (6, "Canal Seis", "2")]
VOD_CATS = [("10", "Acción"), ("11", "Drama")]
VOD = [(101, "Zeta Película", "10", 100), (102, "Alfa Película", "10", 300), (103, "Beta Película", "11", 200),
       (104, "Canción Única", "11", 50), (105, "Delta Película", "11", 400)]
SER_CATS = [("20", "Series A")]
SERIES = [(201, "Serie Prueba", "20"), (202, "Otra Serie", "20")]


IMG = "http://10.0.2.2:%d/img/" % PORT
PLOT = ("Sinopsis de prueba bastante larga para comprobar cómo se recorta en la tele. " * 5).strip()


def cats(c):
    return [{"category_id": i, "category_name": n} for i, n in c]


def api(q):
    a = q.get("action", [""])[0]
    if a == "get_live_categories": return cats(LIVE_CATS)
    if a == "get_live_streams":
        return [{"stream_id": i, "name": n, "category_id": c, "stream_icon": "", "epg_channel_id": None} for i, n, c in LIVE]
    if a == "get_vod_categories": return cats(VOD_CATS)
    if a == "get_vod_streams":
        return [{"stream_id": i, "name": n, "category_id": c, "container_extension": "mp4", "added": str(t),
                 "stream_icon": IMG + "poster.jpg"} for i, n, c, t in VOD]
    if a == "get_series_categories": return cats(SER_CATS)
    if a == "get_series": return [{"series_id": i, "name": n, "category_id": c, "cover": IMG + "poster.jpg"} for i, n, c in SERIES]
    if a == "get_vod_info":
        return {"info": {"plot": PLOT, "releasedate": "2024-01-01", "genre": "Drama", "duration": "01:52:10",
                         "cast": "Actriz Uno, Actor Dos, Actriz Tres", "backdrop_path": [IMG + "backdrop.jpg"]}}
    if a == "get_series_info":
        def ep(s, n):
            return {"id": str(3000 + s * 10 + n), "title": "Capítulo %d" % n, "episode_num": n, "season": s,
                    "container_extension": "mp4", "info": {"duration_secs": 60}}
        return {"info": {"plot": PLOT.replace("prueba", "serie"), "cast": "Actriz Uno, Actor Dos", "backdrop_path": [IMG + "backdrop.jpg"]}, "episodes": {"1": [ep(1, 1), ep(1, 2)], "2": [ep(2, 1)]}}
    if a == "get_short_epg":
        now = int(time.time())
        t = lambda s: base64.b64encode(s.encode()).decode()
        return {"epg_listings": [
            {"title": t("Programa actual"), "description": "", "start_timestamp": str(now - 600), "stop_timestamp": str(now + 3000)},
            {"title": t("Programa siguiente"), "description": "", "start_timestamp": str(now + 3000), "stop_timestamp": str(now + 6000)}]}
    return []


class H(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *a): pass

    def do_GET(self):
        u = urllib.parse.urlparse(self.path)
        q = urllib.parse.parse_qs(u.query)
        with open(LOG, "a") as f:
            f.write(u.path + ("?" + q.get("action", [""])[0] if u.query else "") + "\n")
        if u.path == "/player_api.php":
            return self.send(200, json.dumps(api(q)).encode(), "application/json")
        name = u.path.rsplit("/", 1)[-1]
        if u.path.startswith("/live/") and name != "4.ts": return self.media("live.ts", "video/mp2t")
        if u.path.startswith("/movie/"): return self.media("movie.mp4", "video/mp4")
        if u.path.startswith("/series/"): return self.media("episode.mp4", "video/mp4")
        if u.path.startswith("/img/"): return self.media(name, "image/jpeg")
        self.send(404, b"no", "text/plain")

    def send(self, code, body, ctype):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def media(self, fn, ctype):
        p = os.path.join(MEDIA, fn)
        size = os.path.getsize(p)
        start, end = 0, size - 1
        r = self.headers.get("Range")
        if r:
            a, b = r.split("=")[1].split("-")
            start = int(a or 0)
            if b: end = min(int(b), size - 1)
        self.send_response(206 if r else 200)
        self.send_header("Content-Type", ctype)
        self.send_header("Accept-Ranges", "bytes")
        if r: self.send_header("Content-Range", "bytes %d-%d/%d" % (start, end, size))
        self.send_header("Content-Length", str(end - start + 1))
        self.end_headers()
        try:
            with open(p, "rb") as f:
                f.seek(start)
                self.wfile.write(f.read(end - start + 1))
        except (BrokenPipeError, ConnectionResetError):
            pass


http.server.ThreadingHTTPServer(("0.0.0.0", PORT), H).serve_forever()
