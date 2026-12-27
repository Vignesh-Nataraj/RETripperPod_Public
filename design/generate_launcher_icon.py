"""Generate the launcher artwork and legacy density PNGs using only Python's stdlib."""
from pathlib import Path
import math
import struct
import zlib

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "app/src/main/res"
BG = [
    ("101A31", [(0,0),(108,0),(108,108),(0,108)]),
    ("172641", [(0,0),(87,0),(0,87)]),
    ("20395D", [(0,21),(21,0),(36,0),(0,36)]),
    ("57272F", [(75,108),(108,75),(108,91),(91,108)]),
    ("A6383D", [(90,108),(108,90),(108,96),(96,108)]),
]
FG = []
def poly(color, *points):
    FG.append((color, list(points)))
def pair(color, *points):
    poly(color, *points)
    poly(color, *((108-x,y) for x,y in reversed(points)))

# Helmet silhouette, antennae and crest.
poly("0A1121", (54,20),(64,26),(72,31),(77,43),(82,48),(81,63),(73,73),(68,82),(54,88),(40,82),(35,73),(27,63),(26,48),(31,43),(36,31),(44,26))
pair("081222", (23,24),(29,29),(34,43),(35,58),(29,65),(25,55))
pair("2C5FA8", (24,24),(28,30),(31,44),(31,55),(28,59),(26,49))
pair("78A9E3", (24,24),(26,31),(28,47),(26,44))
pair("E54A4D", (24,24),(29,30),(29,35),(26,31))
poly("234E93", (36,35),(44,28),(54,25),(64,28),(72,35),(76,46),(71,56),(62,61),(46,61),(37,56),(32,46))
pair("3975C5", (36,35),(44,29),(49,30),(47,41),(39,48),(34,46))
pair("6DA5EF", (36,35),(43,29),(47,29),(40,35),(36,43),(34,44))
pair("17396E", (34,46),(41,41),(47,42),(46,50),(38,55))
poly("101D37", (49,24),(54,19),(59,24),(62,40),(57,47),(51,47),(46,40))
poly("C43A42", (50,25),(54,21),(58,25),(60,39),(56,44),(52,44),(48,39))
poly("FF6761", (50,25),(54,21),(54,38),(49,39))
poly("842733", (54,38),(60,39),(56,44),(52,44))
# Brow, eyes and cheek guards.
pair("10192C", (32,46),(41,44),(51,48),(52,54),(45,57),(34,53))
pair("4D89DC", (32,45),(40,43),(50,47),(49,50),(40,47),(34,49))
pair("8DE7FF", (35,50),(41,49),(49,52),(46,54),(39,53))
pair("2C5FA8", (30,51),(35,54),(42,57),(41,70),(36,74),(30,66),(28,58))
pair("5792DD", (30,52),(34,55),(36,66),(32,63))
pair("112B54", (35,56),(42,58),(40,70),(36,73),(35,66))
pair("E14C4E", (29,59),(32,62),(35,70),(32,68))
# Faceted silver faceplate.
poly("111A2C", (43,56),(49,55),(54,58),(59,55),(65,56),(68,69),(64,79),(54,85),(44,79),(40,69))
poly("A9B9CD", (44,58),(49,57),(54,60),(59,57),(64,58),(66,69),(62,77),(54,82),(46,77),(42,69))
poly("E3ECF7", (44,58),(49,57),(54,60),(54,76),(46,73),(42,69))
poly("71869F", (54,60),(59,57),(64,58),(66,69),(62,77),(54,82),(54,76))
poly("C7D5E6", (49,57),(54,60),(59,57),(57,68),(54,76),(51,68))
poly("465C78", (46,73),(54,76),(62,73),(60,78),(54,81),(48,78))
pair("354962", (45,63),(48,65),(49,70),(47,69))
pair("71869F", (43,61),(45,63),(47,69),(45,68))

def xml_vector(paths):
    lines = ['<?xml version="1.0" encoding="utf-8"?>',
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
        '    android:width="108dp" android:height="108dp"',
        '    android:viewportWidth="108" android:viewportHeight="108">']
    for color, pts in paths:
        d = "M" + "L".join(f"{x:g},{y:g}" for x,y in pts) + "Z"
        lines.append(f'    <path android:fillColor="#{color}" android:pathData="{d}" />')
    return "\n".join(lines + ["</vector>", ""])

def svg(paths):
    lines = ['<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="512" height="512">']
    for color, pts in paths:
        lines.append(f'<polygon fill="#{color}" points="' + " ".join(f"{x:g},{y:g}" for x,y in pts) + '"/>')
    return "\n".join(lines + ["</svg>", ""])

def png(size, paths, rounded=True):
    # Scanline rasterization at 2x for crisp edges, with transparent legacy corners.
    n = size * 2
    pixels = bytearray(n*n*4)
    for color, points in paths:
        rgb = bytes.fromhex(color) + b"\xff"
        pts = [(x*n/108, y*n/108) for x,y in points]
        for y in range(max(0, int(min(p[1] for p in pts))), min(n, int(max(p[1] for p in pts))+1)):
            yy = y + .5
            xs = []
            for (x1,y1),(x2,y2) in zip(pts, pts[1:]+pts[:1]):
                if (y1 <= yy < y2) or (y2 <= yy < y1):
                    xs.append(x1 + (yy-y1)*(x2-x1)/(y2-y1))
            xs.sort()
            for left,right in zip(xs[::2],xs[1::2]):
                a,b = max(0,math.ceil(left-.5)), min(n,math.ceil(right-.5))
                if b > a:
                    start = (y*n+a)*4
                    pixels[start:start+(b-a)*4] = rgb*(b-a)
    if rounded:
        radius = n * .20
        for y in range(n):
            for x in range(n) if y < radius or y >= n-radius else ():
                cx = radius if x < radius else n-radius if x >= n-radius else x
                cy = radius if y < radius else n-radius
                if (x+.5-cx)**2+(y+.5-cy)**2 > radius**2:
                    pixels[(y*n+x)*4:(y*n+x)*4+4] = b"\0"*4
    rows = bytearray()
    for y in range(size):
        rows.append(0)
        for x in range(size):
            indices = [((y*2+dy)*n+x*2+dx)*4 for dy in range(2) for dx in range(2)]
            alpha = sum(pixels[i+3] for i in indices)
            if alpha:
                rows.extend(sum(pixels[i+c]*pixels[i+3] for i in indices)//alpha for c in range(3))
                rows.append(alpha//4)
            else:
                rows.extend(b"\0"*4)
    def chunk(kind, data):
        return struct.pack(">I",len(data))+kind+data+struct.pack(">I",zlib.crc32(kind+data)&0xffffffff)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR",struct.pack(">IIBBBBB",size,size,8,6,0,0,0)) + chunk(b"IDAT",zlib.compress(rows,9)) + chunk(b"IEND",b"")

(RES/"drawable/ic_launcher_background.xml").write_text(xml_vector(BG))
(RES/"drawable/ic_launcher_foreground.xml").write_text(xml_vector(FG))
(ROOT/"design/optimus-cockpit-icon.svg").write_text(svg(BG+FG))
(ROOT/"design/optimus-cockpit-icon.png").write_bytes(png(512,BG+FG,False))
for density, size in [("mdpi",48),("hdpi",72),("xhdpi",96),("xxhdpi",144),("xxxhdpi",192)]:
    directory = RES / ("mipmap-"+density)
    directory.mkdir(parents=True,exist_ok=True)
    data = png(size,BG+FG)
    for name in ("ic_launcher.png","ic_launcher_round.png"):
        (directory/name).write_bytes(data)
