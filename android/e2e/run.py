"""Prueba de extremo a extremo con mando: instala el APK en el emulador y recorre las funciones principales.
Uso: python3 run.py app.apk carpeta_de_salida carpeta_de_medios [tele|vod|movil]
Sin la última opción se pasan las tres partes seguidas. Cada una prepara sus datos y no depende de las demás."""
import base64, html, json, os, re, subprocess, sys, time

APK, OUT, MEDIA = sys.argv[1:4]
PART = sys.argv[4] if len(sys.argv) > 4 else None
PKG = "com.slrsoluciones.iptvme"
ACT = PKG + "/com.benix22.parrilla.MainActivity"
HERE = os.path.dirname(os.path.abspath(__file__))
os.makedirs(OUT, exist_ok=True)
LOG = os.path.join(OUT, "servidor.log")
fails, total, shots = [], 0, 0


def sh(*a, timeout=60):
    return subprocess.run(a, capture_output=True, text=True, timeout=timeout, errors="replace").stdout


def adb(*a): return sh("adb", *a)
def shell(c): return adb("shell", c)


def key(*codes, wait=0.7):
    for c in codes:
        shell("input keyevent " + c)
        time.sleep(wait)


NODE = re.compile(r"^(\s*)[\w.$]+\{[0-9a-f]+ ([A-Z.]{9,10}) ([A-Z.]{8}) (-?\d+),(-?\d+)-(-?\d+),(-?\d+)(?: #[0-9a-f]+ \S+?:id/(\w+))?")


def views():
    """Árbol de vistas de la actividad: id, visible (con sus padres), foco, seleccionado y posición."""
    txt = shell("dumpsys activity " + PKG)
    out, stack, on = [], [], False
    for line in txt.splitlines():
        if "View Hierarchy:" in line:
            if out: break
            on = True
            continue
        if not on: continue
        m = NODE.match(line)
        if not m:
            if out and line.strip().startswith("Looper"): break
            continue
        ind = len(m[1])
        while stack and stack[-1]["ind"] >= ind: stack.pop()
        par = stack[-1] if stack else None
        x, y = int(m[4]) + (par["x"] if par else 0), int(m[5]) + (par["y"] if par else 0)
        n = dict(ind=ind, id=m[8] or "", vis=m[2][0] == "V" and (par["vis"] if par else True),
                 focus=m[3][1] == "F", sel=m[3][2] == "S", x=x, y=y,
                 w=int(m[6]) - int(m[4]), h=int(m[7]) - int(m[5]),
                 path=(par["path"] if par else []) + [m[8] or "-"])
        stack.append(n)
        out.append(n)
    return out


def find(i): return next((v for v in views() if v["id"] == i), None)
def visible(i):
    v = find(i)
    return bool(v and v["vis"])


def focus_in(i): return any(v["focus"] and i in v["path"] for v in views())


def tap(i):
    v = find(i)
    if not v or not v["vis"]: return False
    shell("input tap %d %d" % (v["x"] + v["w"] // 2, v["y"] + v["h"] // 2))
    time.sleep(1)
    return True


def tap_child(i, n):
    c = [v for v in views() if len(v["path"]) > 1 and v["path"][-2] == i and v["vis"]]
    c.sort(key=lambda v: (v["y"], v["x"]))
    if len(c) <= n: return False
    shell("input tap %d %d" % (c[n]["x"] + c[n]["w"] // 2, c[n]["y"] + c[n]["h"] // 2))
    time.sleep(1)
    return True


def texts():
    """Textos en pantalla: {id: texto} y lista de todos (con uiautomator)."""
    for _ in range(4):
        shell("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml")
        x = shell("cat /sdcard/ui.xml")
        if "<hierarchy" in x: break
        time.sleep(1)
    ids, allt = {}, []
    for m in re.finditer(r"<node [^>]*>", x):
        t = html.unescape(re.search(r' text="([^"]*)"', m[0])[1])
        r = re.search(r'resource-id="([^"]*)"', m[0])[1].split("/")[-1]
        b = [int(z) for z in re.findall(r"\d+", re.search(r'bounds="([^"]*)"', m[0])[1])]
        if t:
            allt.append((t, b))
            ids.setdefault(r, t)
    return ids, allt


def tap_text(s):
    for t, b in texts()[1]:
        if s in t:
            shell("input tap %d %d" % ((b[0] + b[2]) // 2, (b[1] + b[3]) // 2))
            time.sleep(1)
            return True
    return False


def prefs():
    x = shell("cat /data/data/%s/shared_prefs/parrilla.xml" % PKG)
    p = {m[1]: html.unescape(m[2]) for m in re.finditer(r'<string name="([^"]+)">(.*?)</string>', x, re.S)}
    p.update({m[1]: m[2] for m in re.finditer(r'<int name="([^"]+)" value="([^"]+)"', x)})
    return p


def requests(): return open(LOG).read().splitlines() if os.path.exists(LOG) else []


def wait(cond, secs=12):
    end = time.time() + secs
    while time.time() < end:
        try:
            if cond(): return True
        except Exception: pass
        time.sleep(0.5)
    return False


def check(name, ok):
    global total
    total += 1
    ok = bool(ok)
    print(("PASS  " if ok else "FAIL  ") + name, flush=True)
    if not ok:
        fails.append(name)
        try:
            vs = views()
            print("      foco: " + str([v["path"][-4:] for v in vs if v["focus"]]))
            big = {"home", "catalog", "history", "settings", "detail", "playBar", "panel", "homeHero", "homeCont", "homeFavs", "homeLast"}
            print("      visibles: " + ",".join(v["id"] for v in vs if v["vis"] and v["id"] in big))
            print("      textos: " + " | ".join(t for t, _ in texts()[1])[:300])
            print("      peticiones: " + str(requests()[-4:]))
        except Exception as e: print("      " + repr(e))
    shot(name)


def shot(name):
    global shots
    shots += 1
    f = "%02d_%s.png" % (shots, re.sub(r"\W+", "_", name)[:50])
    with open(os.path.join(OUT, f), "wb") as h:
        h.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)


def picture(name):
    """Captura reducida dentro del propio registro, para revisarla sin descargar los artefactos."""
    raw = os.path.join(OUT, "vista_%s.png" % name)
    with open(raw, "wb") as h:
        h.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
    jpg = raw[:-4] + ".jpg"
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", raw, "-vf", "scale=960:-1", "-q:v", "5", jpg])
    if os.path.exists(jpg):
        b = base64.b64encode(open(jpg, "rb").read()).decode()
        for i in range(0, len(b), 4000): print("IMG %s %s" % (name, b[i:i + 4000]))


def seed(**kv):
    shell("am force-stop " + PKG)
    body = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n" + "".join(
        '<int name="%s" value="%d" />\n' % (k, v) if isinstance(v, int)
        else '<string name="%s">%s</string>\n' % (k, html.escape(v)) for k, v in kv.items()) + "</map>\n"
    f = os.path.join(OUT, "seed.xml")
    open(f, "w").write(body)
    adb("push", f, "/data/local/tmp/seed.xml")
    d = "/data/data/" + PKG
    shell("mkdir -p %s/shared_prefs && cp /data/local/tmp/seed.xml %s/shared_prefs/parrilla.xml && "
          "chown -R $(stat -c %%u:%%g %s) %s/shared_prefs && chmod 771 %s/shared_prefs && "
          "chmod 660 %s/shared_prefs/parrilla.xml && restorecon -R %s" % (d, d, d, d, d, d, d))


def leave_touch():
    """Un toque deja Android en modo táctil, sin foco. TAB sale de él y la app no lo usa para nada."""
    key("KEYCODE_TAB", wait=0.5)


def launch():
    shell("am force-stop " + PKG)
    leave_touch()
    shell("am start -n " + ACT)
    time.sleep(6)


def played(path, since=0): return any(path in r for r in requests()[since:])


# ------------------------------------------------------------------ preparación
if not wait(lambda: os.path.exists(os.path.join(MEDIA, "listo")), 180): sys.exit("faltan los vídeos de prueba")
srv = subprocess.Popen([sys.executable, os.path.join(HERE, "mock_xtream.py"), MEDIA, LOG])
adb("root"); time.sleep(3); adb("wait-for-device")
# Con 280 el lado corto mide 617 dp: la app usa el diseño de tele y tableta
shell("wm size 1920x1080; wm density 280")
print("pantalla: " + " ".join(shell("wm size; wm density").split()))
for s in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
    shell("settings put global %s 0" % s)
shell("settings put secure show_ime_with_hard_keyboard 0")
shell("settings put global hide_error_dialogs 1")
# Aviso de Android la primera vez que una app se pone a pantalla completa
shell("settings put secure immersive_mode_confirmations confirmed")
shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
print(adb("install", "-r", APK).strip())
shell("pm clear " + PKG)
adb("logcat", "-c")

HOST = "http://10.0.2.2:8090"
ACCOUNT = dict(xtreamServer=HOST, xtreamUser="u", xtreamPass="p")
FAVS = json.dumps([HOST + "/live/u/p/5.ts"])


def part_tele():
    # 1. Sin lista configurada
    launch()
    check("sin lista abre la configuración", "SetupActivity" in shell("dumpsys activity activities | grep -i resumed"))

    # 2. Directo
    seed(xtreamServer="http://10.0.2.2:8090", xtreamUser="u", xtreamPass="p")
    launch()
    check("primer arranque abre el panel con foco en los canales", wait(lambda: visible("panel") and focus_in("channelList")))
    ids, al = texts()
    check("carga los 6 canales", "6" in ids.get("info", "") and any("Canal Uno" in t for t, _ in al))
    check("muestra las categorías", any(t == "Noticias" for t, _ in al) and any(t == "Deportes" for t, _ in al))
    check("la guía aparece al enfocar", wait(lambda: "Programa actual" in texts()[0].get("epgLine", ""), 8))
    picture("directo")
    key("KEYCODE_DPAD_CENTER")
    check("OK reproduce el canal y cierra el panel", wait(lambda: played("/live/u/p/1.ts")) and not visible("panel"))
    check("guarda el último canal", wait(lambda: prefs().get("lastUrl", "").endswith("/1.ts")))
    key("KEYCODE_DPAD_DOWN")
    check("abajo pasa al canal siguiente", wait(lambda: played("/live/u/p/2.ts")))
    n = len(requests())
    key("KEYCODE_LAST_CHANNEL")
    check("canal anterior vuelve al uno", wait(lambda: played("/live/u/p/1.ts", n)))
    key("KEYCODE_5", wait=0.2)
    check("marcar 5 sintoniza el canal 5", wait(lambda: played("/live/u/p/5.ts")))
    key("KEYCODE_DPAD_CENTER")
    check("OK muestra la barra con foco en audio", wait(lambda: visible("playBar") and focus_in("barAudio"), 6))
    check("en directo no hay barra de tiempo", not visible("seekRow"))
    key("KEYCODE_DPAD_RIGHT" if visible("playBar") else "KEYCODE_DPAD_CENTER")
    tap("barFormat")
    check("formato cambia y se guarda", wait(lambda: prefs().get("resizeMode") == "1", 5))
    if not visible("playBar"): key("KEYCODE_DPAD_CENTER")
    tap("barSleep")
    check("abre el temporizador", any("30 minutos" in t for t, _ in texts()[1]))
    key("KEYCODE_BACK")
    leave_touch()
    if visible("playBar"): key("KEYCODE_BACK")
    key("KEYCODE_MENU")
    check("menú abre el panel sobre el directo", wait(lambda: visible("panel") and visible("btnClose"), 6))
    key("KEYCODE_MENU")
    check("menú sobre un canal lo marca favorito", wait(lambda: "/5.ts" in prefs().get("favs", ""), 5))
    key("KEYCODE_BACK")
    check("atrás cierra el panel y sigue el canal", wait(lambda: not visible("panel"), 4))
    key("KEYCODE_4", wait=0.2)
    check("canal caído: avisa con el código HTTP tras reintentar", wait(lambda: "HTTP 404" in texts()[0].get("status", ""), 30))

    # 3. Categorías, orden y búsqueda
    key("KEYCODE_MENU")
    tap_text("Noticias")
    check("filtrar por categoría", wait(lambda: "Noticias" in texts()[0].get("info", "") and "3" in texts()[0].get("info", ""), 6))
    tap("btnMovies")
    check("películas carga la lista", wait(lambda: "Películas" in texts()[0].get("info", "") and "5" in texts()[0].get("info", ""), 15))
    check("películas marcada en el menú lateral", find("btnMovies")["sel"] and not find("btnLive")["sel"])
    tap("btnOrganize"); tap_text("Ordenar por"); tap_text("Nombre A")
    time.sleep(1)
    order = [t for t, _ in texts()[1] if "Película" in t and "Películas" not in t]
    check("ordenar por nombre", prefs().get("sort_movies") == "1" and order[:1] == ["Alfa Película"])
    tap("searchBox"); shell("input text cancion"); time.sleep(2)
    ids, al = texts()
    check("buscar sin tildes encuentra Canción Única", "1" in ids.get("info", "") and any("Canción Única" in t for t, _ in al))
    searching = lambda q: q in texts()[0].get("info", "")
    tap_child("channelList", 0)
    wait(lambda: visible("detail"), 6); tap("dPlay")
    check("reproducir desde una búsqueda", wait(lambda: played("/movie/u/p/104.mp4")) and not visible("panel"))
    leave_touch(); time.sleep(3)
    key("KEYCODE_BACK")
    check("al volver sigue la búsqueda, con el foco en lo visto", wait(lambda: visible("catalog") and searching("cancion") and focus_in("channelList"), 8))
    key("KEYCODE_BACK")
    check("atrás quita la búsqueda sin salir de la lista", wait(lambda: visible("catalog") and not searching("cancion") and "5" in texts()[0].get("info", ""), 6))
    tap("btnLive"); tap("searchBox"); shell("input text tres"); time.sleep(2)
    n = len(requests())
    tap_child("channelList", 0)
    check("sintonizar desde una búsqueda", wait(lambda: played("/live/u/p/3.ts", n)) and not visible("panel"))
    leave_touch()
    key("KEYCODE_MENU")
    check("la lista conserva la búsqueda del canal", wait(lambda: visible("catalog") and searching("tres"), 6))
    key("KEYCODE_BACK")
    n = len(requests())
    key("KEYCODE_DPAD_DOWN")
    check("cambiar de canal no se limita a los resultados", wait(lambda: any(r.startswith("/live/") and not r.endswith("/3.ts") for r in requests()[n:])))
    key("KEYCODE_MENU"); tap("btnMovies"); wait(lambda: "Películas" in texts()[0].get("info", ""), 8)
    tap("searchBox"); shell("input text cancion"); time.sleep(2)
    tap("btnMovies")
    check("cambiar de sección limpia la búsqueda", wait(lambda: "Resultados" not in texts()[0].get("info", "Resultados"), 6))


def part_vod():
    seed(**ACCOUNT, favs=FAVS, sort_movies=1)
    launch()
    tap("btnMovies")
    wait(lambda: "5" in texts()[0].get("info", ""), 15)

    # 4. Ficha y reproducción de película
    picture("peliculas")
    tap_child("channelList", 0)
    check("la ficha se abre con la sinopsis", wait(lambda: visible("detail") and "Sinopsis de prueba" in texts()[0].get("dPlot", ""), 10))
    time.sleep(2); picture("ficha")
    b = find("dPlay")
    check("botones finos y alargados", b["w"] > b["h"] * 2 and b["h"] <= 36 * 1.75 + 2)
    tap("dInfo")
    check("Info enseña la sinopsis completa", any("Reparto" in t for t, _ in texts()[1]) and tap_text("Cerrar") or tap_text("CERRAR"))
    tap("dFav")
    check("favorito desde la ficha", wait(lambda: "/102.mp4" in prefs().get("favs", ""), 5))
    tap("dPlay")
    check("reproducir película", wait(lambda: played("/movie/u/p/102.mp4")) and not visible("panel"))
    leave_touch()
    time.sleep(6)
    key("KEYCODE_DPAD_RIGHT", "KEYCODE_DPAD_RIGHT")
    key("KEYCODE_DPAD_DOWN")
    check("la barra de película tiene tiempo y velocidad", wait(lambda: visible("playBar") and visible("seekRow") and visible("barSpeed") and focus_in("barPlay"), 6))
    key("KEYCODE_BACK"); time.sleep(3)
    key("KEYCODE_BACK")
    check("atrás para y vuelve al panel", wait(lambda: visible("panel"), 6))
    pr = json.loads(prefs().get("progress", "[]"))
    check("guarda el progreso tras avanzar", any(x["u"].endswith("/102.mp4") and x["p"] >= 60000 for x in pr))
    tap_child("channelList", 0)
    check("la ficha ofrece reanudar", wait(lambda: "Reanudar" in texts()[0].get("dPlay", ""), 8))
    key("KEYCODE_BACK")
    tap_text("Continuar viendo")
    check("continuar viendo la lista", wait(lambda: "1" in texts()[0].get("info", "") and "Continuar" in texts()[0].get("info", ""), 6))

    # 5. Series
    tap("btnSeries")
    check("series carga la lista", wait(lambda: "Series" in texts()[0].get("info", "") and "2" in texts()[0].get("info", ""), 15))
    tap_child("channelList", 0)
    check("la ficha de serie trae las dos temporadas", wait(lambda: len([v for v in views() if len(v["path"]) > 1 and v["path"][-2] == "dTabs" and v["vis"]]) == 2, 10))
    time.sleep(2); picture("serie")
    check("ofrece el primer capítulo", "T1 · E1" in texts()[0].get("dPlay", ""))
    tap("dPlay")
    check("reproduce el capítulo", wait(lambda: played("/series/u/p/3011.mp4")))
    leave_touch()
    time.sleep(5)
    key("KEYCODE_DPAD_DOWN")
    check("la barra ofrece capítulo siguiente", wait(lambda: visible("barNext") and not visible("barPrev"), 6))
    tap("barNext")
    check("siguiente pasa al capítulo 2", wait(lambda: played("/series/u/p/3012.mp4")))
    leave_touch()
    time.sleep(4)
    key(*["KEYCODE_DPAD_RIGHT"] * 5, wait=0.4)
    check("al acabar pasa solo a la temporada 2", wait(lambda: played("/series/u/p/3021.mp4"), 30))
    time.sleep(5)
    key("KEYCODE_DPAD_RIGHT")
    time.sleep(2)
    key("KEYCODE_BACK")
    check("atrás desde un capítulo vuelve a la ficha de la serie", wait(lambda: visible("detail") and visible("dTabs"), 10))
    key("KEYCODE_BACK")
    check("atrás cierra la ficha", wait(lambda: not visible("detail") and visible("panel"), 5))

    # 6. Favoritos y menú lateral
    tap("btnFavs")
    check("la vista de favoritos se abre", wait(lambda: "Mi lista" in texts()[0].get("info", ""), 8) and find("btnFavs")["sel"])
    tap_text("Directo")
    check("favoritos de directo tiene 1 canal", wait(lambda: "Directo" in texts()[0].get("info", "") and "1" in texts()[0].get("info", ""), 6))

    # 7. Inicio
    launch()
    check("al reabrir aparece el inicio con lo que quedó a medias", wait(lambda: visible("home") and focus_in("homeHero"), 10))
    check("el menú está recogido", find("sidebar")["w"] < 200)
    ids, al = texts()
    check("el inicio destaca lo último y ofrece seguir", "Reanudar" in ids.get("heroPlay", "") and any("Continuar viendo" in t for t, _ in al))
    check("el inicio tiene los canales favoritos", visible("homeFavs"))
    r_, im = find("homeRows"), find("heroBackdrop")
    check("la imagen del inicio llega por detrás de las filas", im["y"] + im["h"] > r_["y"] + 40)
    time.sleep(2)
    picture("inicio")
    n = len(requests())
    key("KEYCODE_DPAD_LEFT")
    check("izquierda abre el menú lateral en Inicio", wait(lambda: any(v["id"] == "btnHome" and v["focus"] for v in views()) and find("sidebar")["w"] > 300, 5))
    ids, al = texts()
    check("el menú abierto muestra los nombres", all(any(t == x for t, _ in al) for x in ("Inicio", "Directo", "Mi lista", "Historial", "Listas", "Ajustes")))
    picture("menu")
    key("KEYCODE_DPAD_UP")
    check("arriba del todo no se sale del menú", any(v["id"] == "btnHome" and v["focus"] for v in views()))
    key(*["KEYCODE_DPAD_DOWN"] * 5, wait=0.4)
    check("bajando se llega a Historial", any(v["id"] == "btnHistory" and v["focus"] for v in views()))
    key("KEYCODE_DPAD_CENTER")
    check("el historial se abre con el foco en la lista", wait(lambda: visible("history") and focus_in("historyList"), 6))
    ids, al = texts()
    check("el historial tiene película, serie y fecha", any("Alfa Película" in t for t, _ in al) and any("Serie Prueba" in t for t, _ in al) and any(t == "Hoy" for t, _ in al))
    picture("historial")
    tap_text("Películas")
    check("el historial se filtra por tipo", wait(lambda: not any("Serie Prueba" in t for t, _ in texts()[1]) and any("Alfa Película" in t for t, _ in texts()[1]), 6))
    tap_child("historyList", 0)
    check("desde el historial se reproduce", wait(lambda: any(r.startswith("/movie/") for r in requests()[n:])) and not visible("panel"))
    leave_touch(); time.sleep(3)
    key("KEYCODE_BACK")
    check("atrás vuelve al historial", wait(lambda: visible("history"), 6))
    key("KEYCODE_BACK")
    check("atrás desde el historial va al inicio", wait(lambda: visible("home"), 6))

    # 8. Un capítulo desde el inicio recupera su serie
    n = len(requests())
    if not tap_text("Serie Prueba"): tap("heroPlay")
    check("continuar un capítulo desde el inicio", wait(lambda: any(r.startswith("/series/") for r in requests()[n:])))
    leave_touch(); time.sleep(5)
    key("KEYCODE_DPAD_DOWN")
    check("conoce el capítulo anterior o el siguiente", wait(lambda: visible("barNext") or visible("barPrev"), 6))
    key("KEYCODE_BACK"); key("KEYCODE_BACK")
    check("atrás muestra la ficha de la serie", wait(lambda: visible("detail") and visible("dTabs"), 10))
    key("KEYCODE_BACK")
    check("y después el inicio", wait(lambda: visible("home") and not visible("detail"), 6))


def part_movil():
    alfa = {"u": HOST + "/movie/u/p/102.mp4", "n": "Alfa Película", "l": "", "s": "movies", "t": 1}
    seed(**ACCOUNT, favs=FAVS, history=json.dumps([alfa]), progress=json.dumps([dict(alfa, p=60000, d=600000)]))
    launch()

    # 9. Ajustes y Listas
    tap("btnSettings")
    before = prefs().get("resizeMode")
    tap_text("Formato de imagen")
    check("ajustes cambia el formato", wait(lambda: prefs().get("resizeMode") != before, 5))
    picture("ajustes")
    check("ajustes muestra la versión", any(re.fullmatch(r"\d+\.\d+\.\d+", t) for t, _ in texts()[1]))
    tap("btnLists")
    check("listas abre la configuración", wait(lambda: "SetupActivity" in shell("dumpsys activity activities | grep -i resumed"), 6))
    key("KEYCODE_BACK")
    check("al cancelar se vuelve al menú", wait(lambda: visible("settings"), 6))
    tap("btnHistory"); tap("historyClear"); tap_text("Borrar")
    if any("Borrar el historial" in t for t, _ in texts()[1]):
        ok = [b for t, b in texts()[1] if t.lower() == "borrar"]
        shell("input tap %d %d" % ((ok[0][0] + ok[0][2]) // 2, (ok[0][1] + ok[0][3]) // 2)); time.sleep(1)
    check("borrar el historial lo vacía", wait(lambda: visible("historyEmpty") and prefs().get("progress") == "[]", 6))
    check("borrar el historial conserva los favoritos", "/5.ts" in prefs().get("favs", ""))

    # 10. Actualización desde una versión anterior
    old = lambda u, n, g="": json.dumps([{"u": "http://10.0.2.2:8090" + u, "n": n, "l": "", "g": g}])
    seed(xtreamServer="http://10.0.2.2:8090", xtreamUser="u", xtreamPass="p",
         recent_live=old("/live/u/p/2.ts", "Canal Dos"), recent_movies=old("/movie/u/p/103.mp4", "Beta Película"))
    launch()
    check("conserva lo visto con la versión anterior", wait(lambda: visible("homeLast"), 10))
    # Viniendo de tocar la pantalla no hay foco; el mando tiene que poder recuperarlo
    for _ in range(3):
        if not focus_in("homeLast"): key("KEYCODE_DPAD_RIGHT")
    check("el mando recupera el foco tras tocar la pantalla", focus_in("homeLast"))
    n = len(requests())
    key("KEYCODE_DPAD_CENTER")
    check("OK en el inicio reproduce", wait(lambda: any(r.startswith("/live/") for r in requests()[n:])) and not visible("home"))
    shell("input keyevent KEYCODE_HOME"); time.sleep(3)
    n = len(requests())
    shell("am start -n " + ACT); time.sleep(3)
    check("al volver a la app sigue viva", shell("pidof " + PKG).strip() != "")

    # 11. Móvil: vertical con barra inferior. La cuenta se pone con un enlace get.php
    shell("am force-stop " + PKG); shell("wm size 1080x1920; wm density 440"); time.sleep(3)
    seed(listUrl="http://10.0.2.2:8090/get.php?username=u&password=p&type=m3u")
    shell("rm -rf /data/data/%s/files/*" % PKG)
    portrait = lambda: find("root")["h"] > find("root")["w"]
    launch()
    tap("root")
    check("móvil: la configuración se abre", wait(lambda: "SetupActivity" in shell("dumpsys activity activities | grep -i resumed"), 8))
    picture("movil_config")
    for _ in range(4):
        if tap_text("Guardar"): break
        shell("input swipe 500 1500 500 400 300"); time.sleep(1)
    check("móvil: un enlace get.php da películas y series", wait(lambda: visible("btnMovies") and prefs().get("xtreamUser") == "u", 12))
    check("móvil: menú en vertical con barra inferior", portrait() and not find("sidebar") and find("btnHome")["y"] > find("root")["h"] * 0.8)
    picture("movil_directo")
    tap_child("channelList", 0)
    check("móvil: un canal se ve apaisado", wait(lambda: played("/live/u/p/1.ts") and not visible("panel") and not portrait(), 8))
    time.sleep(2)
    tap("root")
    check("móvil: tocar el vídeo enseña los controles", wait(lambda: visible("playBar"), 4))
    picture("movil_video")
    tap("barList")
    check("móvil: Lista vuelve a vertical sin parar el vídeo", wait(lambda: visible("panel") and visible("btnClose") and portrait(), 8))
    tap("btnClose")
    check("móvil: volver al vídeo", wait(lambda: not visible("panel") and not portrait(), 8))
    key("KEYCODE_BACK")
    if not visible("panel"): key("KEYCODE_BACK")
    check("móvil: atrás para el canal y vuelve a la lista", wait(lambda: visible("catalog") and not visible("btnClose") and portrait(), 8))
    tap("btnMovies")
    wait(lambda: "5" in texts()[0].get("info", ""), 15)
    picture("movil_peliculas")
    tap_child("channelList", 0)
    check("móvil: ficha de película", wait(lambda: visible("detail") and "Sinopsis de prueba" in texts()[0].get("dPlot", ""), 10))
    picture("movil_ficha")
    tap("dPlay"); wait(lambda: not visible("panel")); time.sleep(6)
    leave_touch(); key("KEYCODE_DPAD_RIGHT", "KEYCODE_DPAD_RIGHT"); time.sleep(3)
    key("KEYCODE_BACK")
    if not visible("panel"): key("KEYCODE_BACK")
    tap("btnSeries"); wait(lambda: "2" in texts()[0].get("info", ""), 15)
    tap_child("channelList", 0)
    check("móvil: ficha de serie con temporadas", wait(lambda: visible("detail") and visible("dTabs") and visible("dEps"), 10))
    picture("movil_serie")
    tap("dClose")
    tap("btnHome")
    check("móvil: inicio con lo que quedó a medias", wait(lambda: visible("home") and visible("homeHero"), 6))
    picture("movil_inicio")
    tap("btnMore")
    check("móvil: Más tiene las cuatro opciones", wait(lambda: visible("more") and all(visible(x) for x in ("btnFavs", "btnHistory", "btnLists", "btnSettings")), 6))
    picture("movil_mas")
    tap("btnHistory")
    check("móvil: historial", wait(lambda: visible("history") and find("btnMore")["sel"], 6))
    picture("movil_historial")
    key("KEYCODE_BACK")
    check("móvil: atrás desde el historial vuelve a Más", wait(lambda: visible("more"), 5))
    key("KEYCODE_BACK")
    check("móvil: y después al inicio", wait(lambda: visible("home"), 5))


PARTS = {"tele": part_tele, "vod": part_vod, "movil": part_movil}
try:
    for name, part in PARTS.items():
        if PART in (None, name): part()
finally:
    crash = adb("logcat", "-d", "-s", "AndroidRuntime:E")
    open(os.path.join(OUT, "logcat.txt"), "w").write(adb("logcat", "-d"))
    srv.terminate()

check("sin cierres inesperados", "FATAL EXCEPTION" not in crash)
if "FATAL" in crash: print(crash[-4000:])
print("\n%d de %d correctas" % (total - len(fails), total))
for f in fails: print("  falla: " + f)
sys.exit(1 if fails else 0)
