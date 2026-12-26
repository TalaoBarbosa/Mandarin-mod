#!/usr/bin/env python3
"""
Mede como muita gente diz cada tom e escreve src/main/resources/mandarimcraft/tons.txt, os números do juiz de tons
(ToneModel.java). Só precisa do numpy.

    python3 treina.py fala1.tsv fala2.tsv … --saida ../../src/main/resources/mandarimcraft/tons.txt

As falas saem de ExportaTons (nos testes do projeto): uma por linha, já cortada em sílabas pelo próprio mod, com a altura
da voz a cada 10 ms. As do arquivo que está no mod são de AISHELL-3 (216 pessoas; Apache 2.0) e audio-cmn (uma voz, que
fala devagar e com cuidado; CC BY-SA).

O MODELO. A curva de uma sílaba (9 pontos, em semitons) é a soma de: a do tom dela, conforme o lugar na palavra; o
empurrão do tom anterior e do seguinte, conforme a pausa entre os dois; a queda natural da frase; e o efeito de ela ser
comprida ou curta e de começar com som vozeado. Tudo em volta da altura da fala, que não se conhece: para cada resposta
possível, vale a altura em que ela encaixa melhor. O que sobra é o jeito de cada pessoa, e cada tom tem o seu tanto. No
fim da palavra o 3º tom pode sair só baixo, como na fala corrida, ou descer e subir inteiro, como quando é dito sozinho.

O TAMANHO. Uns falam quase reto, outros exageram: os tons são os mesmos, menores ou maiores. A fala é comparada com as
curvas, e com o quanto se foge delas, em três tamanhos (SIZES), e vale o que explicar melhor. Encolhendo de propósito a
melodia pela metade, em gente que não entrou no treino, isto aceita 87 em vez de 79 de cada 100 palavras certas de duas
sílabas, e pega 75 em vez de 68 das trocas. Numa palavra de uma sílaba só há os dois primeiros: sozinha, não dá para saber
se é exagero ou outro tom.

AS FOLGAS. O juiz só diz que a sílaba saiu noutro tom se ele explica a voz melhor que o pedido por mais que a folga. Cada
par (pedido, ouvido) tem a sua: a que deixa passar 98 em cada 100 sílabas certas (veja PASSES), medida em pessoas que não
entraram no treino. "Ouvido 0" é a voz reta, sem tom nenhum: em qualquer altura para quem devia subir ou cair; do meio
para cima para quem devia fazer o 3º tom, que no meio da palavra é mesmo baixo e quase reto. Quem fala reto quase não foge
da reta (STEADY).
"""
import argparse, collections, copy, random
from multiprocessing import Pool
import numpy as np

P = 9                    # pontos de cada curva
MIN_POINTS = 8           # os mesmos números de ToneCheck.java
TRIM_IN, TRIM_OUT = .12, .05
SIZES = (1, .6, 1.6)     # quanto a pessoa varia a voz
STEADY = .7              # e quanto da variação comum tem a voz reta
SONORANT = tuple("mnlrwyaeo")
GAPS = (3, 12)           # pausa até a sílaba do lado: emendada, curta, comprida (quadros de 10 ms)
FLAT = -np.linspace(0, .6, P)   # a voz reta, que sempre desce um tiquinho
ANY_HEIGHT, HIGH = 9.0, (1.5, 2.25)   # em que altura ela está: a variância; e, para o 3º tom, a altura e a variância
LIGHT_LOW, LIGHT_HIGH = 4.0, 400.0   # a sílaba leve prova pouco pela altura; e nada, se ficou acima da de trás, que é como erra quem está aprendendo
PASSES = {(2, 0): .97, (3, 0): .975, (4, 0): .985}   # as outras, .982
CMN_WEIGHT = .35         # audio-cmn é uma voz só: cada palavra dela pesa menos
ROWS = 136


# ------------------------------------------------------------ as falas

def smooth(c):
    if len(c) < 5: return c
    e = np.concatenate([[c[0]] * 2, c, [c[-1]] * 2])
    return np.median(np.lib.stride_tricks.sliding_window_view(e, 5), axis=1)

def longest(c):
    cut = np.flatnonzero(np.abs(np.diff(c)) > 4) + 1
    b = np.concatenate([[0], cut, [len(c)]])
    k = int(np.argmax(np.diff(b)))
    return c[b[k]:b[k + 1]]

class Fala:
    """group, speaker, zh, file; e por sílaba: tone, sono (começo vozeado), c (a curva, ou None), len, gap"""
    def __init__(s, line):
        f = line.rstrip('\n').split('\t')
        s.group, s.speaker, s.zh, s.file = f[:4]
        creaky, ref = f[4] == '1', float(f[5])
        syl = []
        for x in f[6:]:
            py, a, b, hz = x.split('|')
            syl.append((py[:-1], int(py[-1]), int(a), int(b), np.array([float(z) for z in hz.split(',')] if hz else [])))
        s.n = n = len(syl)
        s.tone = [x[1] for x in syl]
        s.sono = [x[0][0] in SONORANT for x in syl]
        s.gap = [syl[k + 1][2] - syl[k][3] for k in range(n - 1)]
        s.c, s.len = [], []
        for k, (_, _, a, b, hz) in enumerate(syl):
            i = int((b - a) * TRIM_IN) if k > 0 and s.gap[k - 1] <= 1 else 0
            j = int((b - a) * TRIM_OUT) if k < n - 1 and s.gap[k] <= 1 else 0
            v = hz[i:b - a - j]; v = v[v > 0]
            c = longest(12 * np.log2(v / ref)) if len(v) >= MIN_POINTS else v[:0]
            ok = len(c) >= 5 and not (creaky and k == n - 1)
            s.len.append(len(c)); s.c.append(np.interp(np.linspace(0, len(c) - 1, P), np.arange(len(c)), smooth(c)) if ok else None)

    def sized(s, size):
        """a mesma fala como se a pessoa variasse a voz de um tamanho normal"""
        r = copy.copy(s); r.c = [None if c is None else c / size for c in s.c]
        return r

    def expected(s):
        """o 3º antes de 3º não é conferido"""
        return [0 if t == 3 and k + 1 < s.n and s.tone[k + 1] == 3 else t for k, t in enumerate(s.tone)]


# ------------------------------------------------------------ o modelo

def gap_class(g): return 0 if g <= GAPS[0] else 1 if g <= GAPS[1] else 2
def place(k, n): return 0 if n == 1 else 1 if k == n - 1 else 2 if k == 0 else 3

def rows(t, p, q, g1, g2, k, n, length, sono):
    """as linhas da tabela que somadas dão a curva, e o peso de cada uma. p, q = os tons vizinhos (0 = não há)"""
    out = [((t - 1) * 4 + place(k, n), 1.0)]
    if p: out.append((20 + (p - 1) * 3 + gap_class(g1), 1.0))
    if q: out.append((35 + (q - 1) * 3 + gap_class(g2), 1.0))
    if q and gap_class(g2) < 2: out.append((50 + (t - 1) * 5 + q - 1, 1.0))
    if p and gap_class(g1) < 2: out.append((75 + (t - 1) * 5 + p - 1, 1.0))
    out.append((100, (n - 1) / 2 - k))
    out.append((100 + t, float(np.clip(np.log(max(length, 5) / 20), -1.2, 1.2))))
    if sono: out.append((106 + (t - 1) * 6 + p, 1.0))
    return out

class Modelo:
    def __init__(s, falas, ridge=2.0, own=.7, rounds=8):
        idx, Y, phrase, W, tone = [], [], [], [], []
        for i, r in enumerate(falas):
            for k in range(r.n):
                if r.c[k] is None: continue
                idx.append(rows(*s.around(r, k, r.tone[k], *s.near(r, k)))); Y.append(r.c[k]); phrase.append(i)
                W.append(CMN_WEIGHT if r.group == 'hsk' else 1.0); tone.append(r.tone[k])
        X = np.zeros((len(Y), ROWS))
        for i, l in enumerate(idx):
            for c, v in l: X[i, c] = v
        Y, phrase, W, tone = np.array(Y), np.array(phrase), np.array(W), np.array(tone)
        m = len(falas); cnt = np.bincount(phrase, minlength=m); multi = cnt[phrase] > 1
        XW = X * W[:, None]; inv = np.linalg.inv(XW.T @ X + ridge * np.eye(ROWS)); reg = np.zeros(m); w = np.ones(P) / P
        for q in range(rounds):   # ora as curvas, ora a altura de cada fala
            s.B = inv @ (XW.T @ (Y - reg[phrase][:, None])); R = Y - X @ s.B
            reg = np.bincount(phrase, weights=R @ w, minlength=m) / np.maximum(cnt, 1); E = R - reg[phrase][:, None]
            if q >= 2:
                S = (E[multi] * W[multi, None]).T @ E[multi] / W[multi].sum() + .05 * np.eye(P)
                V = np.linalg.inv(S); w = V.sum(0) / V.sum()
        cov = [STEADY ** 2 * S + ANY_HEIGHT]
        for t in range(1, 6):
            z = (tone == t) & multi
            cov.append(own * (E[z] * W[z, None]).T @ E[z] / W[z].sum() + (1 - own) * S + (.05 * own) * np.eye(P))
        cov += [STEADY ** 2 * S + HIGH[1], cov[5] + LIGHT_HIGH]; cov[5] = cov[5] + LIGHT_LOW   # e mais dois jeitos: 6 = reta do meio para cima, 7 = leve alta
        s.V = [np.linalg.inv(c) for c in cov]; s.logdet = [np.linalg.slogdet(c)[1] for c in cov]

    @staticmethod
    def near(r, k): return r.tone[k - 1] if k else 0, r.tone[k + 1] if k < r.n - 1 else 0
    @staticmethod
    def around(r, k, t, p, q): return t, p, q, r.gap[k - 1] if k else 0, r.gap[k] if k < r.n - 1 else 0, k, r.n, r.len[k], r.sono[k]

    @staticmethod
    def high(r, k): return k > 0 and r.c[k - 1] is not None and r.c[k].mean() > r.c[k - 1].mean()

    def term(s, r, k, asked, t, p, q):
        """quanto a sílaba k foge do tom t entre p e q, em função da altura h da fala: a − 2bh + wh²"""
        i = 6 if t == 0 and asked == 3 else 7 if t == 5 and s.high(r, k) else t
        m = FLAT + (HIGH[0] if i == 6 else 0) if t == 0 else s.curve(s.around(r, k, t, p, q))
        d, w = r.c[k] - m, s.V[i].sum(); x = d @ s.V[i]
        if t == 3 and 0 < k == r.n - 1:   # no fim da palavra o 3º tem dois jeitos: vale o que tiver mais a forma da voz
            m2 = s.curve((3, 0, 0, 0, 0, 0, 1, r.len[k], r.sono[k])); d2 = r.c[k] - (m2 - m2.mean() + m.mean()); x2 = d2 @ s.V[i]
            if x2 @ d2 - x2.sum() ** 2 / w < x @ d - x.sum() ** 2 / w: d, x = d2, x2
        return x @ d + s.logdet[i], x.sum(), w

    def curve(s, case): return sum(v * s.B[c] for c, v in rows(*case))

    def scores(s, r, e):
        """a nota de cada sequência de tons, no tamanho de voz em que ela encaixa melhor: um eixo de 5 (0 = reta) por sílaba que não é leve"""
        k = sum(c is not None for c in r.c); sizes = SIZES if r.n > 1 else SIZES[:-1]; all = [s.at_size(r.sized(z), e) for z in sizes]
        return np.max([a[0] - k * P * np.log(z) for a, z in zip(all, sizes)], axis=0), all[0][1]

    def at_size(s, r, e):
        """e na altura de fala em que ela encaixa melhor"""
        n = r.n; ax = [k for k in range(n) if r.tone[k] != 5]; m = len(ax); T = np.zeros((3,) + (5,) * m)
        def ctx(j, t): return 0 if j < 0 or j >= n else 5 if r.tone[j] == 5 else t or e[j] or r.tone[j]
        for k in range(n):
            if r.c[k] is None: continue
            use = [j for j in (k - 1, k, k + 1) if 0 <= j < n and r.tone[j] != 5]; part = np.zeros([3] + [5] * len(use)); memo = {}
            for ix in np.ndindex(*part.shape[1:]):
                g = dict(zip(use, ix)); key = g.get(k, 5), ctx(k - 1, g.get(k - 1, 0)), ctx(k + 1, g.get(k + 1, 0))
                if key not in memo: memo[key] = s.term(r, k, e[k], *key)
                part[(slice(None),) + ix] = memo[key]
            shape = [3] + [1] * m
            for j in use: shape[1 + ax.index(j)] = 5
            T += part.reshape(shape)
        return -.5 * (T[0] - T[1] ** 2 / np.maximum(T[2], 1e-9)), ax


# ------------------------------------------------------------ julgar

ALONE = .5
def loose(n): return ALONE if n == 1 else 1 + .15 * max(0, n - 3)   # como em ToneModel.loose

def judge(S, ax, e, slack, r):
    """as sílabas que saíram erradas: {sílaba: o tom ouvido}"""
    Z = S
    for i, k in enumerate(ax):
        c = np.array([1e6, 0, 0, 0, 0]) if not 1 <= e[k] <= 4 else slack[e[k]] * loose(r.n)
        if r.c[k] is None and 1 <= e[k] <= 4: c = np.where(np.arange(5) == e[k], 0, 1e6)   # sem medida, não se acusa
        Z = Z - c.reshape([5 if j == i else 1 for j in range(len(ax))])
    b = np.unravel_index(np.argmax(Z), Z.shape)
    return {k: int(b[i]) for i, k in enumerate(ax) if 1 <= e[k] <= 4 and b[i] != e[k]}

def swaps(S, ax, e):
    """quanto trocar um tom só explica melhor a voz que o pedido: {(sílaba, tom): valor}"""
    base = [e[k] if 1 <= e[k] <= 4 else slice(1, 5) for k in ax]; s0 = np.max(S[tuple(base)]); out = {}
    for i, k in enumerate(ax):
        if 1 <= e[k] <= 4:
            for t in range(5):
                if t != e[k]: j = list(base); j[i] = t; out[k, t] = float(np.max(S[tuple(j)]) - s0)
    return out

def slacks(seen):
    d = collections.defaultdict(list)
    for e, sw in seen:
        for (k, t), v in sw.items(): d[e[k], t].append(v)
    c = np.zeros((5, 5))
    for e in range(1, 5):
        for t in range(5):
            if t != e: c[e, t] = 1e6 if e == 1 and t == 0 else max(.5, np.quantile(d[e, t], PASSES.get((e, t), .982)))
    return c

def measured(r): return any(c is not None for c in r.c) and any(1 <= t <= 4 for t in r.expected())

G = None
def job(r):
    model, slack = G; e = r.expected(); S, ax = model.scores(r, e)
    if slack is None: return e, swaps(S, ax, e)
    n = c = 0
    for k in ax:
        if 1 <= e[k] <= 4:
            for t in range(1, 5):
                if t != e[k]: x = list(e); x[k] = t; n += 1; c += bool(judge(*model.scores(r, x), x, slack, r))
    return r, judge(S, ax, e, slack, r), n, c

def run(model, slack, falas):
    global G; G = model, slack
    with Pool() as p: return p.map(job, [r for r in falas if measured(r)], chunksize=30)

def halves(falas):
    """duas metades sem ninguém em comum (na voz única, sem palavra em comum)"""
    key = lambda r: r.zh if r.group == 'hsk' else r.speaker
    names = sorted({key(r) for r in falas}); random.Random(7).shuffle(names); side = {x: i % 2 for i, x in enumerate(names)}
    return [[r for r in falas if side[key(r)] == h] for h in (0, 1)]

def write(path, model, slack):
    line = lambda v: ' '.join(f'{x:.4g}' for x in v) + '\n'
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        f.write('# Os números do juiz de tons (ToneModel.java). Feito por ferramentas/tons/treina.py: não mexer à mão.\n')
        f.write('# Medidos em gravações de AISHELL-3 (Apache 2.0) e audio-cmn (CC BY-SA).\n')
        f.write(f'curvas {ROWS}\n'); [f.write(line(b)) for b in model.B]
        f.write('jeito 8\n')
        for t in range(8): f.write(line([model.logdet[t]])); [f.write(line(v)) for v in model.V[t]]
        f.write('folgas 5\n'); [f.write(line(np.minimum(c, 999))) for c in slack]

if __name__ == '__main__':
    a = argparse.ArgumentParser(); a.add_argument('falas', nargs='+'); a.add_argument('--saida'); a = a.parse_args()
    falas = [Fala(l) for f in a.falas for l in open(f, encoding='utf-8')]
    # audio-cmn anota 一 e 不 com o tom do dicionário, e não com o que se diz (yí yàng, bú duì)
    falas = [r for r in falas if r.group != 'hsk' or not set(r.zh) & set('一不')]
    h = halves(falas); rnd = random.Random(3)
    models = [Modelo(h[1]), Modelo(h[0])]   # cada um é provado em quem ele não ouviu
    seen = []
    for m, x in zip(models, h):
        cmn = [r for r in x if r.group == 'hsk' and r.n <= 3]; rnd.shuffle(cmn)
        seen += run(m, None, cmn[:1500] + [r for r in x if r.group != 'hsk' and 2 <= r.n <= 3])
    slack = slacks(seen)
    print('folgas (pedido 1 a 4 × ouvido 0 a 4):'); print(np.round(np.minimum(slack[1:], 999), 2))
    if a.saida: write(a.saida, Modelo(falas), slack)
    table = collections.defaultdict(lambda: np.zeros(4)); wrong = collections.Counter(); total = collections.Counter()
    for m, x in zip(models, h):
        cmn = [r for r in x if r.group == 'hsk']; rnd.shuffle(cmn)
        for r, bad, n, c in run(m, slack, cmn[:2500] + [r for r in x if r.group != 'hsk']):
            table['audio-cmn' if r.group == 'hsk' else 'gente', r.n] += [1, not bad, n, c]
            for k, t in enumerate(r.expected()): total[t] += 1; wrong[t] += k in bad
    for (g, n), v in sorted(table.items()): print(f'{g:9s} {n} sílabas, {int(v[0]):5d} falas: aceita {100 * v[1] / v[0]:.1f}%, pega {100 * v[3] / max(1, v[2]):.1f}% das trocas')
    print('sílabas certas recusadas:', ', '.join(f'{t}º {100 * wrong[t] / total[t]:.1f}%' for t in range(1, 5)))
