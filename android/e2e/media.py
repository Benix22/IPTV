"""Crea los vídeos e imágenes de prueba. Se lanza en segundo plano mientras arranca el emulador.
Uso: python3 media.py carpeta"""
import os, subprocess, sys

OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)


def ff(*a): subprocess.run(["ffmpeg", "-y", "-loglevel", "error", *a], check=True)
def clip(secs, out, *extra):
    ff("-f", "lavfi", "-i", "testsrc=size=320x180:rate=15", "-f", "lavfi", "-i", "sine=frequency=440", "-t", str(secs),
       "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", "-g", "15", "-c:a", "aac", *extra, os.path.join(OUT, out))


clip(300, "live.ts")
clip(600, "movie.mp4", "-movflags", "+faststart")
clip(150, "episode.mp4", "-movflags", "+faststart")
ff("-f", "lavfi", "-i", "gradients=s=1280x720:c0=0x9fd8ff:c1=0xffffff:x0=0:y0=0:x1=1280:y1=720", "-vf",
   "drawbox=x=760:y=120:w=160:h=600:color=0xd06030:t=fill,drawbox=x=980:y=220:w=200:h=500:color=0x305090:t=fill",
   "-frames:v", "1", os.path.join(OUT, "backdrop.jpg"))
ff("-f", "lavfi", "-i", "gradients=s=400x600:c0=0xffa040:c1=0x803010", "-frames:v", "1", os.path.join(OUT, "poster.jpg"))

open(os.path.join(OUT, "listo"), "w").close()
