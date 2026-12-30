"""Paints the details that set recolored armor sets 1-15 apart from each other.

gen_armor.py and gen_armor_netherite.py give five sets the same art in five
palettes. This adds what each set is made of on top: patina on copper, snow on
frost, a plume on bronze. Base shapes and shading stay. Running it twice gives
the same result, but a detail you remove here stays painted until the other two
scripts redraw the set. Run from this directory, after the other two:

    python3 gen_armor.py && python3 gen_armor_netherite.py && python3 gen_armor_details.py

A stamp is rows of characters, one per pixel: '.' keeps the pixel, '_' clears
it, a digit is a shade of the set's own ramp (0 darkest) and a letter is one of
the set's ACCENTS.
"""

from PIL import Image

import gen_armor
import gen_armor_netherite

PIECES = gen_armor.PIECES

# Where each shade of a template sits between a palette's shadow and highlight.
# The first two of the old mod's templates are the outline.
OLD_SHADES = [0.150, 0.596, 0.693, 0.810, 0.945]
NETHERITE_SHADES = [i / 8 for i in range(9)]

PALETTES = {i + 1: (s, h) for i, (_, s, h) in enumerate(gen_armor.PALETTES)}
PALETTES.update({n: (s, h) for n, _, s, h in gen_armor_netherite.PALETTES})

ACCENTS = {
    1: {"a": "44444c", "b": "74747f", "c": "a9a9b5"},                                  # iron
    2: {"r": "8a1020", "s": "d42a3a", "t": "ff8a86", "w": "f1e9d8", "x": "cdbfa2", "k": "4a3a2a"},  # ruby, ermine
    3: {"l": "44290f", "m": "6b4424", "n": "8f6038", "g": "c4ffd6"},                    # leather, cut gem
    4: {"a": "8a6424", "b": "c4963c", "c": "f0d27c", "e": "2f8aa8", "g": "7fd0e2", "h": "dcfaff"},     # brass, glass
    5: {"d": "37333f", "a": "7a35c4", "p": "c98cf5", "q": "f3dcff"},                      # rock, crystal
    6: {"e": "3f7a69", "f": "56a18a", "g": "7fc9b0", "h": "f0b078"},                    # patina, rivets
    7: {"u": "b4d8e4", "v": "d8eef6", "w": "f8fdff"},                                   # snow
    8: {"p": "45197f", "q": "7a35d4", "r": "b983ff"},                                   # crying obsidian
    9: {"g": "2c5226", "h": "4d8a3c", "m": "ff93c4", "l": "ffd0e4", "y": "ffd866"},     # blossom
    10: {"d": "452e15", "e": "644523", "v": "1f4a12", "o": "ffb43e"},    # bark, glow berries
    11: {},
    12: {"g": "8ffbe6", "w": "dcfff6"},                                                 # glow
    13: {"s": "f3e6ff", "p": "d08cff", "m": "f3dfa0", "n": "c9a860"},                   # stars, moon
    14: {"k": "5b4c55", "r": "c01f42", "s": "ff5d78", "t": "ffc2c8"},                   # setting, gem
    15: {"r": "7d1518", "s": "b52a2a", "t": "d84a40", "l": "4f2f19", "m": "77492a"},    # plume, leather
}


def rgb(code):
    return tuple(int(code[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def mix(shadow, highlight, t):
    return tuple(round(s + (h - s) * t) for s, h in zip(shadow, highlight)) + (255,)


class Set:
    """The six textures of one armor set, open for painting."""

    def __init__(self, n):
        self.n = n
        self.paths = {piece: f"textures/item/{piece}{n}.png" for piece in PIECES}
        self.paths["top"] = f"textures/entity/equipment/humanoid/set{n}.png"
        self.paths["legs"] = f"textures/entity/equipment/humanoid_leggings/set{n}.png"
        self.images = {k: Image.open(p).convert("RGBA") for k, p in self.paths.items()}
        shades = OLD_SHADES if n <= 10 else NETHERITE_SHADES
        self.colors = {str(i): mix(*PALETTES[n], t) for i, t in enumerate(shades)}
        self.colors.update({k: rgb(v) for k, v in ACCENTS[n].items()})

    def stamp(self, name, x, y, *rows):
        px = self.images[name].load()
        for dy, row in enumerate(rows):
            for dx, char in enumerate(row):
                if char == "_":
                    px[x + dx, y + dy] = (0, 0, 0, 0)
                elif char != ".":
                    px[x + dx, y + dy] = self.colors[char]

    def around(self, name, x, y, width, *rows):
        """Repeats a stamp across `width` pixels, so a band runs round a limb or body."""
        self.stamp(name, x, y, *((row * width)[:width] for row in rows))

    def ramp(self, stops, names=None, above=0, below=1.01):
        """Moves the set's own shades from `above` up to `below` onto another ramp."""
        shadow, highlight = PALETTES[self.n]
        axis = max(range(3), key=lambda i: highlight[i] - shadow[i])
        own = {}
        for step in range(1001):
            own.setdefault(mix(shadow, highlight, step / 1000), step / 1000)
        for name in names or self.images:
            image = self.images[name]
            px = image.load()
            for y in range(image.height):
                for x in range(image.width):
                    t = own.get(px[x, y])
                    if px[x, y][3] and t is not None and above <= t < below:
                        px[x, y] = blend(stops, t)

    def trim(self, code, names=None):
        """Recolors the outline of the old mod's templates, but not the darker helmet openings."""
        self.ramp([(0, code), (1, code)], names, above=0.1, below=0.3)

    def save(self):
        for name, image in self.images.items():
            image.save(self.paths[name])


def blend(stops, t):
    for (t0, c0), (t1, c1) in zip(stops, stops[1:]):
        if t <= t1:
            return mix(rgb(c0)[:3], rgb(c1)[:3], (t - t0) / (t1 - t0))
    return rgb(stops[-1][1])


# Sheet corners: head right 0,8 front 8,8 left 16,8 back 24,8 top 8,0; body right
# 16,20 front 20,20 left 28,20 back 32,20; arm top 44,16 outer 40,20 front 44,20
# inner 48,20 back 52,20; boot outer 0,26 front 4,26 inner 8,26 back 12,26.

def crimson(s):
    """Iron-bound knight: iron edges, a breath grille and a chevron."""
    s.trim("44444c")
    s.stamp("top", 8, 11, "b000000b", "ab0bb0ba", ".a0bb0a.", ".a0aa0a.")
    s.stamp("top", 11, 0, *["bb"] * 8, "cc", "bb", "bb")
    chevron = ["b......b", "ab....ba", ".ab..ba.", "..abba..", "...ab..."]
    s.stamp("top", 20, 22, *chevron)
    s.stamp("top", 32, 22, *chevron)
    s.around("top", 40, 23, 16, ".b..")
    s.stamp("top", 4, 29, ".bb.", "abba")
    s.stamp("legs", 4, 22, ".bb.", "abba", ".aa.")
    s.stamp("helmet", 5, 8, "b0000b", "b0bb0b", ".0aa0.")
    s.stamp("helmet", 7, 4, "cb", "bb", "bb")
    s.stamp("chestplate", 4, 6, "b......b", "ab....ba", ".ab..ba.", "..abba..", "...ab...")
    s.stamp("leggings", 4, 8, "bb....bb", "ab....ba")
    s.stamp("boots", 2, 10, "bb........bb", "ab........ba")


def gold(s):
    """Royal: an open crown-helm with rubies and ermine cuffs."""
    s.stamp("top", 8, 10, "33344333", "3______3", "3______3", "2______2", "0______0", "________")
    s.around("top", 0, 8, 32, "4.343.43", "........", "00000000")
    s.stamp("top", 8, 9, "...ss...", "000rr000")
    for x in (3, 19, 27):
        s.stamp("top", x, 9, "st", "rs")
    s.around("top", 40, 23, 16, "wwxw", "xkwx")
    s.around("top", 0, 26, 16, "wwxw", "xkwx")
    s.around("top", 16, 28, 24, "00000000")
    s.stamp("top", 22, 23, ".00.", "0st0", "0rs0", ".00.")
    s.stamp("top", 23, 28, "ss")
    s.stamp("legs", 23, 29, "st", "rs")
    s.stamp("helmet", 4, 7, "03344320", "02000010", "02000010", "02000010", "00____00", "________")
    s.stamp("helmet", 7, 6, "st", "rs")
    s.stamp("chestplate", 2, 7, "ww........ww")
    s.stamp("chestplate", 6, 7, "0st0", "0rs0", ".00.")
    s.stamp("chestplate", 4, 11, "00000000")
    s.stamp("leggings", 7, 3, "ss")
    s.stamp("boots", 4, 4, "ww....ww", "xk....kx")


def emerald(s):
    """Ranger: leather edges, a baldric and a belt with a cut-gem buckle."""
    s.trim("44290f")
    s.stamp("top", 5, 9, "000")
    s.stamp("top", 16, 9, "000")
    s.stamp("top", 8, 10, "0......0", ".000000.", "..0000..", "...00...", "...00...")
    s.stamp("top", 11, 8, "gg", "3g")
    s.stamp("top", 20, 21, "nm......", "mnm.....", ".mnm....", "..mnm...", "...mnm..", "....mnm.", ".....mnm")
    s.stamp("top", 32, 21, "......mn", ".....mnm", "....mnm.", "...mnm..", "..mnm...", ".mnm....", "mnm.....")
    s.around("top", 16, 28, 24, "mmnm")
    s.stamp("top", 22, 27, ".gg.", "ngg2")
    s.around("top", 40, 22, 16, "mmnm")
    s.around("top", 0, 28, 16, "mnmm")
    s.around("legs", 0, 23, 16, "mmnm")
    s.stamp("helmet", 5, 8, "000000", "..00..", "..00..")
    s.stamp("helmet", 7, 5, "gg", "3g")
    s.stamp("chestplate", 4, 4, "nm", "mnm", ".mnm", "..mnm", "...mnm", "....mnm", ".....mnm")
    s.stamp("chestplate", 4, 11, "mmnggnmm")
    s.stamp("leggings", 4, 8, "mn....nm")
    s.stamp("boots", 4, 7, "mn....nm")


def azure(s):
    """Deep diver: a brass helmet window, a bolted collar and weighted toes."""
    s.trim("8a6424")
    plain = ["33443443", "33344333", "23333332", "22333322", "22233222", "12222221"]
    s.stamp("top", 8, 0, *["33344333"] * 3, "333cb333", "333ba333", *["33344333"] * 3)
    for x in (0, 8, 16, 24):
        s.stamp("top", x, 8, *plain)
    s.stamp("top", 8, 9, "..bccb..", ".bhhggb.", ".chggga.", ".bgggea.", ".bggeea.", "..aaaa..")
    s.stamp("top", 2, 10, ".bb.", "bhgb", "bgea", ".aa.")
    s.stamp("top", 18, 10, ".bb.", "bhgb", "bgea", ".aa.")
    s.around("top", 16, 21, 24, "bbbb")
    for x in (20, 32):
        s.stamp("top", x, 21, "bcbbbbcb", ".abbbba.")
    s.around("top", 16, 28, 24, "0000")
    s.stamp("top", 23, 27, "bc", "ab", "aa")
    s.stamp("top", 4, 29, "bccb", "abba")
    s.stamp("legs", 1, 20, *["ba"] * 7)
    s.stamp("legs", 23, 28, "bc", "ab")
    s.stamp("helmet", 5, 5, ".bccb.", "bhhggb", "bhggeb", "bggeea", ".aaaa.")
    s.stamp("chestplate", 4, 5, "bcb..bcb", "abbbbbba")
    s.stamp("chestplate", 4, 11, "000bc000")
    s.stamp("leggings", 7, 3, "bc")
    s.stamp("leggings", 4, 5, *["b......b"] * 8)
    s.stamp("boots", 2, 10, "bc........cb", "ab........ba")


def amethyst(s):
    """Cut crystal: one big amethyst set in dark rock on smooth plates."""
    s.trim("37333f")
    s.stamp("top", 8, 0, "33333333", *["34444443"] * 6, "33333333")
    s.stamp("top", 0, 8, "44443333", "44433333", "44333332", "43333322", "33333222", "33332222", "33322222")
    s.stamp("top", 16, 8, "33334444", "33333444", "23333344", "22333334", "22233333", "22223333", "22222333")
    s.stamp("top", 24, 8, "44433444", "43333334", "33333333", "33333333", "23333332", "22333322", "12222221")
    s.stamp("top", 8, 8, "33dqpd33", "33dpad33", "333dd333", "20000002", "23333332", "22333322", "12222221")
    for x in (0, 16, 24):
        s.stamp("top", x, 14, "dddddddd")
    plate = ["33dddd33", "33444433", "33344333", "33333333", "23333332", "23333332", "22333322", "22222222"]
    s.stamp("top", 20, 21, *plate)
    s.stamp("top", 32, 21, *plate)
    for x in (16, 28):
        s.stamp("top", x, 21, *["3333"] * 3, *["2332"] * 3, *["2222"] * 2)
    s.stamp("top", 20, 22, "...dd...", "..dqpd..", ".dqppad.", ".dqppad.", ".dppaad.", "..dpad..", "...dd...")
    gem = ["qp", "pa"]
    s.stamp("top", 41, 21, *gem)
    s.stamp("top", 5, 28, *gem)
    s.stamp("legs", 5, 22, *gem)
    s.stamp("helmet", 6, 4, "dqpd", "dpad", ".dd.")
    s.stamp("chestplate", 5, 5, "..dd..", ".dqpd.", "dqppad", "dqppad", ".dpad.", "..dd..")
    s.stamp("leggings", 4, 8, "qp....qp", "pa....pa")
    s.stamp("boots", 3, 9, "qp......qp", "pa......pa")


def copper(s):
    """Weathered copper: patina gathers at the edges, bright rivets hold plates."""
    s.stamp("top", 8, 0, "ff.....e", "gfe.....", "e.......", "......e.", ".....efe", "......gf", "........", "fe......")
    s.stamp("top", 0, 8, "e....eff", ".......e", "........", "fe......", "gfe.....", "fe......")
    s.stamp("top", 8, 8, "fge...e.", "e.......", "h......h")
    s.stamp("top", 16, 8, ".....efe", "......e.", "........", "...efe..", "....e...")
    s.stamp("top", 24, 8, "ef......", "gfe.....", ".e......", "......ef", ".....fgf", "....effe")
    s.stamp("top", 20, 21, "h......h", "......ef", ".....efg", "......ef", "........", "e.......", "fe......", "gfe...h.", "ffe.....")
    s.stamp("top", 16, 25, "....", "...e", "..ef", ".efg", ".eff")
    s.stamp("top", 28, 21, "e...", "ffe.", "ge..", "e...")
    s.stamp("top", 32, 21, "h.fe...h", "..gfe...", "...e....", "........", ".....ef.", "....efgf", ".....eff", "h......h")
    s.stamp("top", 44, 16, "efe.", "gf..", "fe.e", "...f")
    s.stamp("top", 40, 20, "...e", "h..h", ".e..", "efe.")
    s.stamp("top", 44, 20, "f..e", "ge..", "e...")
    s.stamp("top", 52, 20, ".efe", "..f.", "..e.")
    s.around("top", 0, 27, 16, ".h..")
    s.stamp("top", 0, 29, "e...", "fe..")
    s.stamp("top", 4, 28, "...e", "..ef", "...f")
    s.stamp("top", 12, 28, ".e..", "efe.", "gfe.")
    s.stamp("legs", 4, 20, "e...", "fe..", "e...")
    s.stamp("legs", 0, 23, "..e.", ".efe", "..f.")
    s.stamp("legs", 12, 21, "..e.", ".fge", "..e.")
    s.stamp("helmet", 4, 4, ".fe", ".gfe", "..e", "......ef", ".......f")
    s.stamp("chestplate", 2, 4, "h.........eh", ".........eg", "..........e")
    s.stamp("chestplate", 4, 9, "e......h", "fe", "gfe", "fe")
    s.stamp("leggings", 4, 3, "h......h", "e", "fe", "", "", ".......e", "......ef", ".......e")
    s.stamp("boots", 3, 8, ".h......h", "e", "gf.......e", "f.......ef")


def frost(s):
    """Snowed in: drifts on every upward face, icicles under the hems."""
    s.stamp("top", 8, 0, *["wwwvwwww", "wwwwwwvw", "vwwwwwww", "wwwwvwww"] * 2)
    s.around("top", 0, 8, 32, "wwvwwwvwwvwwwwvw", "v.uwv..u.uvwu..v", "...u.......v....")
    s.stamp("top", 44, 16, "wwvw", "vwww", "wwwv", "wvww")
    s.around("top", 40, 20, 16, "wwvw", "vw.u", ".u..")
    s.around("top", 40, 25, 16, "v.u.", "u...")
    s.stamp("top", 16, 21, "wvww", "vu.v")
    s.stamp("top", 20, 21, "wv....vw", "vu....uw", "u......u")
    s.stamp("top", 28, 21, "wwvw", "u.vu")
    s.stamp("top", 32, 21, "wwvwwvww", "vu.vw.uv", "....u...")
    s.stamp("top", 20, 30, "uv", "u.")
    s.stamp("top", 26, 30, "vu", ".u")
    s.around("top", 0, 26, 16, "wwvw", "wv.w", "u..v")
    s.around("legs", 0, 25, 16, "u.v.")
    s.stamp("helmet", 4, 3, ".wwwvww.", "wwvwwwvw", "v.uwv.uw", "...u...v")
    s.stamp("chestplate", 2, 3, "..ww....ww..", ".wvw....wwv.", ".u.v....v.u.")
    s.stamp("chestplate", 4, 12, ".v.u..v.", ".u....u.")
    s.stamp("leggings", 4, 3, "wwvwwvww", "v..u..vu")
    s.stamp("boots", 4, 3, "www..www", "wv....vw", "u......u")


def obsidian(s):
    """Crying obsidian: glowing cracks that drip."""
    s.stamp("top", 8, 8, "..q.....", "..rq....", "...q....")
    s.stamp("top", 8, 0, "......q.", ".....qr.", "....pq..", "...qp...", "..pr....", "..q.....", ".pq.....", "..q.....")
    s.stamp("top", 0, 9, "..q.....", ".qrp....", "...q....", "...r....", "...p....")
    s.stamp("top", 16, 9, "....pq..", ".....rq.", ".....q..", ".....p..")
    s.stamp("top", 24, 8, "......q.", ".....pr.", ".p..rq..", ".qrqp...", "..q.....", "..p.....")
    s.stamp("top", 20, 21, ".q......", ".rq.....", "..pq....", "...rq...", "...qrq..", "...p.pr.", "...q..q.", "......p.", "...p....")
    s.stamp("top", 28, 24, "..q.", ".qr.", "pq..", ".p..")
    s.stamp("top", 32, 21, "......q.", ".....qr.", ".q..pq..", ".rqqr...", "..p.q...", "....r...", "....p...", "........", "....q...")
    s.stamp("top", 44, 16, "..q.", ".qr.", ".p..", "....")
    s.stamp("top", 40, 20, "..q.", ".qr.", ".rp.", ".p..", ".q..")
    s.stamp("top", 52, 21, ".q..", ".rq.", "..p.")
    s.stamp("top", 0, 27, "..q.", ".rq.", ".p..", ".q..")
    s.stamp("top", 4, 27, "q...", "rq..", ".rp.", "..q.")
    s.stamp("legs", 4, 20, ".q..", ".rq.", "..r.", "..q.", "..p.")
    s.stamp("legs", 0, 21, "..q.", ".pr.", ".q..")
    s.stamp("legs", 12, 21, ".q..", ".rq.", "..p.")
    s.stamp("helmet", 7, 4, "q", "rq", ".p")
    s.stamp("chestplate", 4, 5, "q", "rq", ".pq", "..rq", "..q.qr", "..p..q", ".....p")
    s.stamp("leggings", 4, 4, "q", "r", "q", "p......q", ".......r", ".......q", "q......p")
    s.stamp("boots", 4, 6, "q......q", "r......r", "p......q")


def rose(s):
    """Garland: green stems for edges, a flower crown and one big bloom."""
    s.trim("2c5226")
    flower = [".m.", "myl", ".m."]
    s.around("top", 0, 8, 32, "........", "hgghhggh", "g..hg..h")
    for x in (2, 14, 21, 27):
        s.stamp("top", x, 8, *flower)
    s.stamp("top", 8, 8, *flower)
    s.stamp("top", 23, 22, ".ml.", "mlyl", "lymm", ".mm.")
    s.stamp("top", 20, 24, "..h.", ".hg.", ".h..", "gm..", "h...")
    s.stamp("top", 27, 25, "h", "g")
    s.stamp("top", 32, 22, "h.......", "gh......", ".gm.....", "..hg....", "...gh...", "....gml.", ".....hg.")
    s.stamp("top", 45, 17, "lm", "my")
    s.around("top", 40, 23, 16, "hgmg")
    s.around("top", 0, 27, 16, "ghg.hgmg")
    s.stamp("top", 4, 29, "..l.", ".mym")
    s.around("legs", 0, 22, 16, "g.......", "hm......", ".gh.....")
    s.stamp("helmet", 4, 5, "hgghhggh")
    s.stamp("helmet", 6, 4, *flower)
    s.stamp("chestplate", 7, 5, ".ml", "mlyl", "lymm", ".mm")
    s.stamp("chestplate", 4, 7, "..h", ".hg", ".h", "gm")
    s.stamp("leggings", 4, 7, "g......g", "hm....mh", ".g....g.")
    s.stamp("boots", 4, 4, "gh....hg", "m......m")


def verdant(s):
    """Overgrown: bark edges, vines from the shoulders and glow berries."""
    s.trim("452e15")
    s.around("top", 0, 8, 32, "v..v.v..", "v....v..", ".....o..")
    s.stamp("top", 8, 10, "eeddeeed")
    s.stamp("top", 8, 0, "v...v...", "vv..v..v", ".v.....v", ".vv...vv", "..v.v.v.", "v...v...", "v..vv..v", "v..v.v..")
    s.stamp("top", 20, 21, "v.....v.", "vv....v.", ".v...vv.", ".v...v..", ".....v..", ".....vv.", "......o.")
    s.stamp("top", 16, 21, ".v..", ".vv.", "..v.", "..v.")
    s.stamp("top", 28, 21, "..v.", ".vv.", ".v..", ".v..", ".o..")
    s.stamp("top", 32, 21, ".v...v..", ".vv..vv.", "..v...v.", "..v...v.", ".vv.....", ".o......")
    s.around("top", 40, 20, 16, "v.v.v..v", "v.vvv...", "...v....", "...o....", "edededed")
    s.around("top", 40, 25, 16, "v..v")
    s.around("top", 0, 26, 16, "edededed", ".v...v..", ".vv..v..", "..o.....")
    s.stamp("top", 20, 30, "vd", "v.")
    s.stamp("top", 27, 30, "v")
    s.around("legs", 0, 20, 16, "v....v..", "vv...v..", ".v......", ".o......")
    s.stamp("helmet", 5, 4, "v..v.v", "vv.v.vv", ".o...o")
    s.stamp("chestplate", 4, 4, "v......v", "vv....vv", ".v....v.", ".o...vv.", ".....v..", ".....o..")
    s.stamp("leggings", 4, 3, "v......v", "vv....vv", ".v....v.", "", "o......o")
    s.stamp("boots", 4, 5, "v......v", "vv....vv", ".o....o.")


def ember(s):
    """Cooling magma: charred at the edges, molten at the raised plates."""
    s.ramp([(0, "17110f"), (0.3, "35241f"), (0.45, "6e2a17"), (0.75, "e0561f"), (1, "ffc64a")])


def abyss(s):
    """Deep sea: fades to midnight blue, with rows of lit spots."""
    s.ramp([(0, "070d24"), (0.4, "123f57"), (0.7, "239087"), (1, "52dcc6")])
    s.stamp("top", 11, 9, "gg", "ww")
    s.stamp("top", 0, 10, ".g.g.g..")
    s.stamp("top", 16, 10, "..g.g.g.")
    s.stamp("top", 24, 11, "g..gg..g")
    for y in (23, 25, 27):
        s.stamp("top", 21, y, "g....g")
        s.stamp("top", 33, y, "g....g")
    s.around("top", 40, 22, 8, ".g.g")
    s.stamp("top", 52, 22, "g.g.")
    s.around("top", 0, 29, 16, "g..g")
    s.stamp("legs", 0, 21, ".g..", "....", ".g..", "....", ".g..")
    s.stamp("helmet", 7, 5, "gg")
    s.stamp("chestplate", 5, 7, "g....g", "", "g....g", "", "g....g")
    s.stamp("leggings", 4, 6, "g......g", "", "g......g", "", "g......g")
    s.stamp("boots", 4, 6, "g......g", "", "g......g")


def violet(s):
    """Night sky: a crescent moon on the chest among scattered stars."""
    s.ramp([(0, "0e0a26"), (0.45, "2f2064"), (1, "a269ff")])
    s.stamp("top", 20, 22, ".......s", "..nmm...", ".nm.....", ".mm..s..", ".nm...n.", "..nmmn..", "s.......", ".....p..")
    s.stamp("top", 32, 21, "........", ".s......", "......p.", "........", "........", ".....s..", ".p......")
    s.stamp("top", 16, 23, "..p.", "....", "s...", "....", "..s.")
    s.stamp("top", 28, 22, ".s..", "....", "...p", "....", ".s..")
    s.stamp("top", 11, 8, "mm", "nn")
    s.stamp("top", 8, 1, ".s......", "......p.", "........", "..p.....", "......s.")
    s.stamp("top", 0, 9, "..s.....", "........", "s.......")
    s.stamp("top", 16, 9, ".....s..", "..p.....", ".......s")
    s.stamp("top", 24, 9, "......s.", "........", ".p......")
    s.stamp("top", 40, 21, ".s..", "....", "...p")
    s.stamp("top", 52, 21, "..s.")
    s.stamp("top", 0, 27, ".s..", "....", "...p")
    s.stamp("top", 4, 28, "..s.", "p...")
    s.stamp("top", 12, 28, ".p..", "...s")
    s.stamp("legs", 0, 21, "s...", "....", "..p.")
    s.stamp("legs", 4, 22, "...s")
    s.stamp("legs", 12, 23, ".s..")
    s.stamp("helmet", 7, 5, "mm", "nn")
    s.stamp("helmet", 5, 6, "s....p")
    s.stamp("chestplate", 6, 6, ".nmm", "nm..", "mm..", "nm..", ".nmm")
    s.stamp("chestplate", 3, 4, "s........p", "........s.")
    s.stamp("chestplate", 4, 11, "s.....p")
    s.stamp("leggings", 4, 4, "..s..p.", "", "p......s", "", "s.....", "", ".......p")
    s.stamp("boots", 4, 6, "s......", ".......p", "", ".p....s.")


def garnet(s):
    """Set stones: blackened plates hold faceted gems at chest, brow and knee."""
    s.ramp([(0, "120d12"), (0.4, "33202b"), (0.6, "6e1a30"), (1, "d8385a")])
    gem = [".kk.", "ktsk", "ksrk", ".kk."]
    s.stamp("top", 22, 23, ".kkk.", "ktssk", "ksrrk", ".krk.", "..k..")
    s.stamp("top", 34, 23, *gem)
    s.stamp("top", 10, 8, *gem[:3])
    s.stamp("top", 41, 21, "ts", "sr")
    s.stamp("top", 4, 27, *gem)
    s.stamp("legs", 4, 22, "kts.", "ksrk")
    s.stamp("legs", 22, 28, "ktsk")
    s.stamp("helmet", 6, 5, "ktsk", "ksrk")
    s.stamp("chestplate", 6, 6, ".kk.", "ktsk", "ksrk", "ksrk", ".kk.")
    s.stamp("chestplate", 2, 4, "ts........ts")
    s.stamp("leggings", 7, 3, "ts")
    s.stamp("leggings", 4, 8, "ts....ts", "sr....sr")
    s.stamp("boots", 3, 9, "ts......ts", "sr......sr")


def bronze(s):
    """Hoplite: a red crest over the helmet and leather strips at the hems."""
    s.stamp("top", 10, 0, *["rstr"] * 8)
    s.stamp("top", 10, 8, "rstr", ".rs.")
    s.stamp("top", 26, 8, "rstr", "rstr", "rstr", "rstr", ".rs.", ".rr.")
    s.around("top", 40, 24, 16, "ml")
    s.stamp("top", 40, 25, "mlmlml..mlmlm", "m.m.m......l")
    s.around("top", 16, 28, 24, "0000", "mlml")
    s.stamp("top", 20, 30, ".lmlmlm.", "..mlml..")
    s.stamp("top", 32, 30, ".lmlmlm.", "..mlml..")
    s.stamp("top", 21, 22, "3....3", ".5..5.")
    s.stamp("top", 23, 23, "ss", "rs")
    s.around("legs", 0, 20, 16, "lmlm", "lmlm", "l0l0")
    s.around("top", 0, 28, 16, "lmml")
    s.stamp("helmet", 7, 2, "ss", "tr", "sr", "sr")
    s.stamp("chestplate", 7, 6, "ts", "sr")
    s.stamp("chestplate", 4, 11, "00000000", "lmlmlmlm", ".lmlmlm.")
    s.stamp("leggings", 4, 4, "lmlmlmlm", "lmlmlmlm")
    s.stamp("boots", 4, 7, "ml....lm")


DETAILS = [crimson, gold, emerald, azure, amethyst, copper, frost, obsidian, rose, verdant,
           ember, abyss, violet, garnet, bronze]


def main():
    for n, detail in enumerate(DETAILS, 1):
        armor = Set(n)
        detail(armor)
        armor.save()
    print(f"Detailed sets 1-{len(DETAILS)}.")


if __name__ == "__main__":
    main()
