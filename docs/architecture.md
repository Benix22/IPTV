# IPTV ME — Arquitectura (desde la Fase 2)

Un módulo Gradle (`:app`), vistas XML y paquetes por responsabilidad bajo `com.benix22.parrilla`.

| Paquete | Qué contiene |
|---|---|
| raíz | `MainActivity` (monta las piezas y navega entre pantallas) y `SetupActivity` |
| `data` | Modelos, `Prefs`, red (`Net`), `PlaylistRepo`, parser M3U y `Library` (favoritos, progreso, vistos, recientes) |
| `catalog` | `Catalog` (estado puro: sección, categoría, orden), `CatalogController` (cargas), `CatalogPanel` (vistas del menú), búsqueda y organizar |
| `player` | `PlayerEngine` (ExoPlayer), `PlaybackSession` (qué suena y en qué serie), `PlaybackController`, barra, pistas, guía, temporizador, marcación, ventana flotante |
| `detail` | Ficha de película y serie |
| `nav` | Opciones del menú (`Destination`), barra lateral (tele y tableta), barra inferior y «Más» (móvil) |
| `home` | Inicio: a medias, canales favoritos y últimos canales |
| `history` | Historial con filtros |
| `settings` | Ajustes de reproducción y de la app |
| `input` | `RemoteControl` (teclas según la pantalla) y `AppActions` (qué hace cada una) |
| `ui` | Avisos, forma del dispositivo (`Form`: qué layouts usa) y orientación (`ScreenMode`) |

## Reglas
1. `data` no depende de ningún otro paquete.
2. `Catalog` y `PlaybackSession` no usan Android: su lógica se prueba con JUnit.
3. Las pantallas no se llaman entre sí; avisan a `MainActivity` mediante su interfaz `Events`.
4. Si un archivo se acerca a 400 líneas, toca dividirlo (`PlaylistRepo` ya los pasa y queda pendiente).

## Pruebas y publicación
Un solo flujo (`.github/workflows/android.yml`) por cada push a `android-tv`:
1. Compila y pasa los tests de lógica (`gradle testReleaseUnitTest`).
2. Sube el APK al enlace beta (`tv-beta`).
3. Recorre la app en tres emuladores a la vez (`android/e2e/run.py`, partes `tele`, `vod` y `movil`) contra un servidor Xtream simulado.
4. Si las tres pasan, publica ese mismo APK en el enlace estable (`tv-latest`).

En las ramas `fase-*` se hace todo menos el paso 4. La caché de compilación es de cada rama, así que lo más rápido es trabajar en `android-tv`.
