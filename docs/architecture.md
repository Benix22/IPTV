# IPTV ME — Arquitectura (desde la Fase 2)

Un módulo Gradle (`:app`), vistas XML y paquetes por responsabilidad bajo `com.benix22.parrilla`.

| Paquete | Qué contiene |
|---|---|
| raíz | `MainActivity` (monta las piezas y navega entre pantallas) y `SetupActivity` |
| `data` | Modelos, `Prefs`, red (`Net`), `PlaylistRepo`, parser M3U y `Library` (favoritos, progreso, vistos, recientes) |
| `catalog` | `Catalog` (estado puro: sección, categoría, orden), `CatalogController` (cargas), `CatalogPanel` (vistas del menú), búsqueda y organizar |
| `player` | `PlayerEngine` (ExoPlayer), `PlaybackSession` (qué suena y en qué serie), `PlaybackController`, barra, pistas, guía, temporizador, marcación, ventana flotante |
| `detail` | Ficha de película y serie |
| `home` | Inicio con lo último visto |
| `input` | `RemoteControl`: teclas del mando según la pantalla |
| `ui` | Avisos y etiquetas flotantes |

## Reglas
1. `data` no depende de ningún otro paquete.
2. `Catalog` y `PlaybackSession` no usan Android: su lógica se prueba con JUnit.
3. Las pantallas no se llaman entre sí; avisan a `MainActivity` mediante su interfaz `Events`.
4. Si un archivo se acerca a 400 líneas, toca dividirlo (`PlaylistRepo` ya los pasa y queda pendiente).

## Pruebas
- `gradle testDebugUnitTest`: lógica pura.
- `android/e2e/run.py`: recorre la app con mando en un emulador contra un servidor Xtream simulado (`verificar.yml`, ramas `fase-*`).
