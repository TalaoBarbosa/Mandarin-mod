#!/usr/bin/env python3
"""
Desenha as figuras da folha da pergunta (Folha.java): o papel, os carimbos, o lugar que o tempo esvazia, o microfone com
as gotas do volume e o pincel. Um pixel daqui é um pixel da interface do jogo. Só precisa do Pillow.

    python3 figuras.py        escreve os .png e os .mcmeta em src/main/resources/…/textures/gui/sprites/caderno

Os .png também podem ser editados à mão, ou trocados por um pacote de texturas. O papel e os carimbos são esticados em nove
fatias: os cantos ficam como estão e o meio se repete.
"""
import json, random, sys
from pathlib import Path
from PIL import Image

OUT = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).resolve().parents[2] / 'src/main/resources/assets/mandarimcraft/textures/gui/sprites/caderno'
INK, THIN, WHITE = (34, 27, 22, 255), (107, 86, 58, 255), (255, 255, 255, 255)


def save(im, name, border=None):
    im.save(OUT / f'{name}.png')
    if border:
        scaling = {'type': 'nine_slice', 'width': im.width, 'height': im.height, 'border': border}
        (OUT / f'{name}.png.mcmeta').write_text(json.dumps({'gui': {'scaling': scaling}}, indent=2) + '\n')


def art(name, rows, colors):
    im = Image.new('RGBA', (len(rows[0]), len(rows)))
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c in colors: im.putpixel((x, y), colors[c])
    save(im, name)


def paper(name, n, fill, edge, inner, seed, grain):
    """a beira gasta, como a do mapa do jogo, e o papel com uns fiapos quase da mesma cor"""
    rnd = random.Random(seed)
    worn = {}   # quanto a beira entra em cada pixel, nos quatro lados; os cantos ficam redondos
    for side in 'udlr':
        v = []
        while len(v) < n: v += [rnd.choice((0, 0, 1))] * rnd.choice((3, 4, 6, 9))
        v = v[:n]
        v[:9] = [1, 1, 1, 0, 0, 0, 0, 0, 0]; v[-9:] = [0, 0, 0, 0, 0, 0, 1, 1, 1]
        worn[side] = v
    inside = lambda x, y: 0 <= x < n and 0 <= y < n and worn['u'][x] <= y < n - worn['d'][x] and worn['l'][y] <= x < n - worn['r'][y]
    depth = lambda x, y, d: all(inside(x + a, y + b) for a, b in ((d, 0), (-d, 0), (0, d), (0, -d)))
    fiber = {}
    for _ in range(grain):
        x, y, long, tone = rnd.randrange(n), rnd.randrange(n), rnd.choice((1, 1, 2, 3, 4)), rnd.choice((-7, -5, -4, 5, 6))
        for i in range(long): fiber[(x + i) % n, y] = tone
    im = Image.new('RGBA', (n, n))
    for y in range(n):
        for x in range(n):
            if not inside(x, y): continue
            tone = fiber.get((x, y), 0)
            im.putpixel((x, y), edge if not depth(x, y, 1) else inner if not depth(x, y, 2) else tuple(max(0, min(255, c + tone)) for c in fill[:3]) + (255,))
    save(im, name, 8)


def seal(name, full):
    """um carimbo de 32 × 32, com a borda falhada de tinta: cheio (o 汉字 fica da cor do papel) ou só o contorno. Branco: o jogo pinta com a tinta do resultado"""
    n, rnd = 32, random.Random(11)
    im = Image.new('RGBA', (n, n))
    for y in range(n):
        for x in range(n):
            d = min(x, y, n - 1 - x, n - 1 - y)
            if d < 1 and rnd.random() < .28 or min(x, n - 1 - x) + min(y, n - 1 - y) < 2: continue
            if d != 2 if full else d < 3: im.putpixel((x, y), WHITE)
    for x, y in ((7, 1), (24, 30), (30, 9), (1, 21), (14, 30), (30, 23)): im.putpixel((x, y), (0, 0, 0, 0))
    save(im, name, 11)


def clock(name, fill):
    """o lugar do carimbo: um quadrado de caligrafia, com a cruz tracejada"""
    im = Image.new('RGBA', (32, 32))
    for y in range(1, 31):
        for x in range(1, 31):
            border = min(x, y, 31 - x, 31 - y) == 1
            cross = x == 15 and y % 4 < 2 or y == 15 and x % 4 < 2
            im.putpixel((x, y), (190, 62, 46, 255) if border else (222, 146, 122, 255) if cross else fill)
    save(im, name, 11)


OUT.mkdir(parents=True, exist_ok=True)
paper('papel', 64, (236, 222, 184, 255), (120, 94, 56, 255), (207, 184, 136, 255), 5, 150)
paper('tapa', 32, (201, 172, 118, 255), (120, 94, 56, 255), (176, 146, 94, 255), 9, 40)
seal('carimbo', True); seal('carimbo_vazado', False)
clock('tempo', (236, 176, 152, 255)); clock('tempo_gasto', (246, 236, 208, 255))
art('microfone', ['..###..', '..###..', '..###..', '#.###.#', '#.....#', '.#####.', '...#...'], {'#': THIN})
art('gota', ['..#..', '.###.', '.###.', '#####', '#o###', '#####', '.###.'], {'#': INK, 'o': (120, 104, 92, 255)})
art('gota_vazia', ['..#..', '.#.#.', '.#.#.', '#...#', '#...#', '#...#', '.###.'], {'#': (168, 90, 68, 255)})
art('pincel', [
    '..........bb.', '.........bwwb', '........bwwb.', '.......bwwb..', '......bwwb...', '.....bwwb....',
    '....gyyb.....', '..kkggy......', '.kkkkg.......', '.kkkk........', 'kkkk.........', 'kk...........'],
    {'b': (74, 44, 20, 255), 'w': (190, 136, 74, 255), 'g': (120, 24, 20, 255), 'y': (222, 180, 90, 255), 'k': INK})
