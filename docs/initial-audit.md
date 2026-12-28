# IPTV ME — Auditoría inicial (Fase 0)

Rama auditada: `android-tv`, versión 1.15.1 (versionCode 33). Fecha: 2026-12-28.
Todo lo que sigue sale de leer el código real; donde no he podido comprobar algo, se indica.
En esta fase no se ha modificado ninguna funcionalidad.

## 1. Arquitectura actual

- **Un solo módulo Gradle** (`:app`), un solo paquete (`com.benix22.parrilla`, aunque el `applicationId` es `com.slrsoluciones.iptvme`).
- **UI con vistas XML clásicas** (AppCompat + RecyclerView). No hay Compose, ni Fragments, ni Navigation, ni ViewModels, ni inyección de dependencias.
- **`MainActivity.kt` tiene 2.016 líneas y unas 120 funciones.** Contiene la UI, el estado, la lógica de navegación, el reproductor, el D-pad, la búsqueda, favoritos, progreso y casi todas las reglas de negocio.
- Capa de datos mínima: `PlaylistRepo` (descarga y caché), `Prefs` (SharedPreferences), `M3uParser`.
- Asincronía con `Executors.newSingleThreadExecutor()` (4 hilos: io, búsqueda, precarga, EPG) y `Handler.post` para volver a la UI. No hay Coroutines ni Flow.
- Dos pantallas: `MainActivity` (todo) y `SetupActivity` (configurar origen).

## 2. Estructura de paquetes y ficheros

| Fichero | Líneas | Responsabilidad |
|---|---|---|
| `MainActivity.kt` | 2016 | Todo: panel, listas, reproductor, barra, ficha, inicio, favoritos, teclas |
| `PlaylistRepo.kt` | 556 | Descarga M3U/Xtream/Parrilla, caché en archivos, episodios, ficha, EPG, envío de favoritos |
| `Prefs.kt` | 186 | SharedPreferences: configuración, favoritos, progreso, recientes, orden, ocultas, vistos |
| `CardAdapter.kt` | 113 | Tarjetas de la rejilla (póster o ancho) |
| `EpAdapter.kt` | 67 | Capítulos de la ficha de serie |
| `RowAdapter.kt` | 44 | Filas de categorías |
| `M3uParser.kt` | 60 | Parser M3U |
| `SetupActivity.kt` | 87 | Pantalla de configuración |
| `Channel.kt`, `Section.kt` | 12 / 7 | Modelo único de contenido y enum LIVE/MOVIES/SERIES |

Recursos: 1 layout principal de 796 líneas (`activity_main.xml`), más `activity_setup`, `item_card`, `item_row`, `item_home`, `item_ep`, `item_tab`. Drawables vectoriales propios.

## 3. Tecnologías y dependencias

- Kotlin 1.9.24, AGP 8.5.2, Gradle 8.7, JVM 17.
- `compileSdk` 34, `targetSdk` 34, `minSdk` 22.
- Dependencias (solo 7): core-ktx 1.13.1, appcompat 1.7.0, recyclerview 1.3.2, media3-exoplayer / -hls / -ui 1.4.1, Coil 2.7.0.
- Red: `HttpURLConnection` propio (`Net`), con redirecciones, User-Agent configurable y token Bearer opcional. JSON con `org.json` y `JsonReader`.
- Sin Room, DataStore, Billing, Hilt, Retrofit, Navigation, Leanback ni librerías de test.
- `minify` desactivado. Sin ProGuard efectivo.
- **Sin tests**: no existen `src/test` ni `src/androidTest`.
- **Sin logging**: no hay ni una llamada a `Log`, `Timber` o `println` en el código. Por tanto, hoy las credenciales no pueden salir en logs.

## 4. Flujo de datos

1. Al arrancar, `Prefs` decide el origen con prioridad: servidor Parrilla → Xtream → URL M3U. (`xtreamMode()` solo es true sin servidor Parrilla y con servidor, usuario y contraseña Xtream.)
2. **Directo:** se descarga a `filesDir/playlist.m3u` (en Xtream se construye desde `get_live_streams`), se parsea a `List<Channel>` y se guarda en memoria (`liveList`).
3. **Películas y series (solo Xtream):** se descargan bajo demanda a `movies.m3u` y `series.m3u` (formato M3U propio con `tvg-added`) y se cachean. El archivo marcador `vod.v2` invalida cachés antiguas. Las series se codifican como `series://ID`; los episodios se piden a `get_series_info` al abrir la ficha.
4. **Estado de pantalla:** `all` (lista de la sección), `shown` (filtrada por categoría, búsqueda, orden y ocultas), `groups`, `groupIndex`.
5. La conversión de enlaces `get.php?username=&password=` en acceso Xtream (`adoptXtreamFromList`) **solo está en la rama `android-phone`**; en `android-tv` ese enlace se trata como una lista M3U normal, sin películas ni series.

## 5. Flujo de reproducción

- **Motor:** ExoPlayer (Media3 1.4.1) con `DefaultMediaSourceFactory`, `DefaultHttpDataSource` con User-Agent propio y `DefaultLoadControl` acotado (15–30 s, 40 MB) para evitar bloqueos por memoria en Fire Stick 4K.
- Un único `ExoPlayer` creado en `startPlayer()` y liberado en `releasePlayer()` (`onStop`).
- **Errores:** `handlePlayerError` reintenta 3 veces con 2 s de espera y después muestra el código de error y el HTTP.
- **Pistas:** el audio recuerda el idioma elegido; los subtítulos empiezan siempre desactivados (decisión de v1.14).
- **VOD:** barra con seek, ±saltos, anterior/siguiente episodio, velocidad y formato de pantalla. El progreso se guarda al salir y al pausar y se borra al terminar (≥95 % o <90 s restantes), marcando el capítulo como visto.
- **Extras:** PiP en móvil, temporizador de apagado, canal anterior, zapping numérico.
- **Pendiente de comprobar:** no he encontrado configuración de `AudioAttributes`/`handleAudioFocus`, por lo que el comportamiento con otras apps de audio no está definido explícitamente.

## 6. Persistencia

Todo en `SharedPreferences("parrilla")`, más archivos en `filesDir`. **No hay base de datos.**

| Clave | Contenido |
|---|---|
| `listUrl`, `serverUrl`, `token`, `xtreamServer`, `xtreamUser`, `xtreamPass`, `userAgent` | Origen y credenciales, **en texto plano** |
| `lastUrl`, `lastGroup` | Último canal y categoría |
| `favs` | JSON: conjunto de **URLs** favoritas (canales, películas y `series://ID`) |
| `progress` | JSON: hasta 60 elementos `{url, nombre, logo, sección, pos, dur, ts}` |
| `recent_<sección>` | Últimos vistos (máx. 12), con `grp` para no repetir series |
| `seen` | Capítulos terminados (máx. 3.000 URLs) |
| `prefAudio`, `resizeMode`, `sort_<sección>`, `hidden_<sección>` | Preferencias |

- **Identificadores:** la URL completa del contenido es la identidad de favoritos, progreso y recientes. Salvo `series://ID`, esas URLs incluyen servidor, usuario y contraseña de Xtream.
  - **Consecuencia:** si el usuario cambia de servidor, de usuario o de contraseña, pierde favoritos, progreso e historial.
- **Una sola lista y un solo usuario.** No hay perfiles, ni varias listas, ni "lista" como entidad. El documento de especificación da por hecha una gestión multi-lista que hoy no existe.
- **Eliminar o cambiar el origen:** no hay borrado selectivo; `clearVodCache` limpia cachés, pero favoritos y progreso quedan huérfanos.
- **Backups:** `allowBackup=false`, así que las credenciales no se exportan por copia de seguridad.
- **Sincronización:** solo los favoritos, y únicamente si hay servidor Parrilla (`/api/state` y `/api/kv/parrilla.fav`).

## 7. Funcionalidades existentes (inventario)

Directo con categorías, búsqueda, EPG corta, favoritos, zapping y canal anterior; películas y series con fichas y pósters; series con pestañas por temporada y capítulos con imagen, progreso y vistos; continuar viendo; inicio con últimos vistos; menú de favoritos por tipo; ocultar categorías y ordenar (nombre, novedades); audio y subtítulos; formato y velocidad; PiP; temporizador; pantalla de bienvenida (splash). Búsqueda sin debounce explícito (se ejecuta en un hilo aparte con token de cancelación).
**No existen:** gestión de varias listas, perfiles, pantalla de historial independiente, onboarding, Premium ni facturación.

## 8. TV y móvil

- **Un único layout**, orientación forzada a horizontal, pensado para D-pad.
- `isTv()` (UiModeManager) solo decide si se activa el PiP. Hay detección de `touchscreen` como no requerida.
- En móvil funciona con toques, y en la rama `android-phone` se ensanchan las categorías y se oculta la barra de navegación. No hay barra inferior, ni gestos, ni layout vertical.
- **Rama `android-phone`:** divergió de `android-tv` en v1.14.2 (1.14.3-phone) y no incluye las versiones 1.15.x.

## 9. Riesgos de regresión

1. **`MainActivity` monolítica y sin ninguna prueba automática.** Cualquier reestructuración tiene un riesgo alto. La única red de seguridad hoy es un smoke test en emulador (la app arranca) y mis pruebas manuales.
2. **Identidad por URL con credenciales dentro** (ver sección 6). Cualquier migración a IDs estables debe convertir favoritos, progreso, recientes y vistos.
3. **Credenciales en texto plano.** Moverlas a Android Keystore exige migrar sin que el usuario pierda su configuración.
4. **Firma:** el `.keystore` y su contraseña están en el repositorio. Para Play hay que crear una clave nueva, y el cambio de firma impide actualizar sobre las instalaciones actuales.
5. **Memoria en Fire Stick 4K:** ya hubo un cuelgue. Cualquier pantalla nueva con muchas imágenes debe cuidar caché y tamaño.
6. **Foco de D-pad:** gran parte del comportamiento depende de `dispatchKeyEvent` con orden fijo (reproducción, ficha, panel, inicio). Un cambio de navegación puede romper combinaciones sin que el compilador lo detecte.
7. **Suscripción:** quitar de la versión actual funciones que hoy son gratuitas (favoritos, historial, continuar viendo) y reservarlas a Premium puede contradecir "no eliminar funcionalidades" y provocar reseñas negativas de los usuarios actuales.

## 10. Diferencias con la arquitectura objetivo del documento

| Documento | Realidad |
|---|---|
| Módulos `core/*` y `feature/*` | Un módulo y un paquete |
| MVVM + StateFlow + Coroutines | Actividad con estado propio, hilos con Executors |
| Room / DataStore | SharedPreferences + archivos |
| Android Keystore | Texto plano |
| Navegación con sidebar (TV) y barra inferior (móvil) | Panel único |
| Pantallas Inicio, Directo, Películas, Series, Mi lista, Historial, Ajustes | Ya hay equivalentes de las cuatro primeras y de favoritos; falta Historial y una pantalla de Ajustes propia |
| Varias listas, perfiles | Una lista, sin perfiles |
| Billing + verificación en servidor | No existe nada; no hay backend de identidad |
| Tests unitarios y de UI | Ninguno |

## 11. Componentes reutilizables

`PlaylistRepo` y `Net` (descarga y parseo), `M3uParser`, `Prefs`, `CardAdapter` / `EpAdapter` / `RowAdapter`, el reproductor y su control de pistas, el mecanismo de etiqueta de foco, la pantalla de inicio y la ficha de serie. Los colores y estilos viven ya en `colors.xml` y `themes.xml` (tokens parciales: faltan espaciados, radios y duraciones).

## 12. Decisiones que necesito antes de empezar la Fase 1

1. **Modelo comercial.** El documento propone suscripción (3,99 €/mes, 29,99 €/año). Antes se había hablado de cobrar 1 € por descarga. Son modelos distintos y excluyentes en Play: hay que elegir uno. Cuenta de organización, país y pagos ya están listos.
2. **Servidor para validar compras.** El documento exige verificación en servidor. Haría falta una función pequeña (por ejemplo en Vercel) con una cuenta de servicio de Google. Hasta que exista, el estado Premium solo será provisional.
3. **Qué entra en Premium.** El documento incluye favoritos, historial y continuar viendo. Hoy son gratuitos para los usuarios actuales. Hay que decidir si se mantienen gratis o se reservan.
4. **XML o Compose.** Mi recomendación es **seguir con XML** y rediseñar con tokens (colores, dimens, estilos) y componentes de vista reutilizables. Reescribir 2.000 líneas de lógica de pantalla a Compose a la vez que se cambia el diseño multiplica el riesgo.
5. **Capturas de referencia.** El documento las menciona, pero no las he recibido. Trabajaré con las pantallas actuales de la app.

## 13. Plan incremental propuesto (por fichero)

- **Fase 1 — Design System (sin cambiar comportamiento).** Ampliar `colors.xml` a la paleta del documento, crear `dimens.xml` (espaciados, radios, tamaños) y `styles` para botones, tarjetas y estados de foco. Sustituir los drawables sueltos por estilos reutilizables. Archivos: `values/colors.xml`, `values/dimens.xml` (nuevo), `values/themes.xml`, drawables de fondo. Añadir los primeros tests unitarios (`M3uParser`, `Prefs`) para tener red de seguridad.
- **Fase 2 — Extraer lógica de `MainActivity`.** Sacar a clases propias (sin cambiar la UI): reproductor (`PlayerController`), historial y favoritos (`LibraryStore` sobre `Prefs`), estado de listas (`CatalogState`). Es un paso previo imprescindible antes de navegación adaptativa y no se ve en pantalla.
- **Fase 3 — Navegación adaptativa.** Barra lateral en TV y barra inferior en móvil, con layouts por `layout-sw600dp` o por recurso cualificado. Incluye layout vertical en móvil.
- **Fase 4 — Inicio, directo, películas y series.** Rediseño de tarjetas y detalle; secciones de inicio solo con datos reales.
- **Fase 5 — Historial y reproductor.** Pantalla de historial con borrado; controles táctiles del reproductor en móvil.
- **Fase 6 — Suscripción.** Play Billing, `SubscriptionRepository`, pantalla Premium y verificación en servidor (depende de las decisiones 1–3).
- **Fase 7 — Calidad y publicación.** Clave nueva, AAB, nivel de Android objetivo actualizado, política de privacidad, pruebas en TV y móvil.
- **Transversal (necesario para Play, no depende del diseño):** clave de firma nueva fuera del repositorio, AAB, `targetSdk`, mover credenciales a Keystore con migración, pantalla de bienvenida que aclare que la app no incluye canales.

No se ha creado ni modificado ningún archivo de la app en esta fase. Este documento es lo único que se añade.
