"""Offline oracle only. Never include in the L1 archive."""
from collections import Counter
from math import dist
from random import Random

TYPES = ("普通", "幼年", "极速", "黄金", "彩虹", "幸运", "冰冻", "炸弹", "巨型")
POINTS = (1, 2, 3, 10, 2, 0, 2, 0, 2)
WEIGHTS = {
    "经典": (70, 18, 10, 2),
    "派对": (55, 15, 10, 3, 1, 6, 5, 5),
    "黄金追逐": (0, 0, 0, 1),
}
WEIGHTS["团队"] = WEIGHTS["单人挑战"] = WEIGHTS["经典"]
ITEMS = ("狗粮", "大骨头", "极速靴", "捕捉网", "幸运铃铛", "双倍积分", "定身骨头")
# Four blocks of houses with continuous outer lanes and a central plaza.
ROAD = {(x, z) for x in range(-11, 12) for z in range(-11, 12)
        if not (3 <= abs(x) <= 7 and 3 <= abs(z) <= 7)}


def starts(n):
    for i in range(n):
        side, offset = divmod((10 + 5*(16*i//n)) % 80, 20)
        u = offset - 10
        yield ((u,-10),(10,u),(-u,10),(-10,-u))[side]


def adjacent(p):
    x, z = p
    return {(x+1,z), (x-1,z), (x,z+1), (x,z-1)} & ROAD


def label(kind, base="NChacker"):
    return base if kind == 0 else TYPES[kind] + " " + base


class Round:
    def __init__(self, n, mode="经典", seed=0):
        if not 1 <= n <= 16 or (mode == "团队" and n < 2) or (mode == "单人挑战" and n != 1):
            raise ValueError("人数")
        self.rng = Random(seed)
        self.mode = mode
        self.limit = min(64, n * 4)
        self.players = dict(enumerate(starts(n)))
        self.team = {i: i % 2 if mode == "团队" else i for i in self.players}
        self.score = Counter()
        self.first = {(k, 0): 0 for k in self.team.values()}
        self.targets = {}
        self.ready, self.double, self.slow, self.push, self.items = {}, {}, {}, {}, {}
        self.tick = 0
        self.serial = 0
        self.priority = 0
        self.closed = False
        self.buffs = {}
        self.frozen = {}
        self.event = None
        self.until = 0

    def spawn(self, kind, pos):
        if not 0 <= kind < len(TYPES):
            raise ValueError("未知类型")
        if self.closed or len(self.targets) >= self.limit or pos not in ROAD:
            raise ValueError("生成范围")
        if pos in self.players.values() or any(t[1] == pos for t in self.targets.values()):
            raise ValueError("占位")
        self.serial += 1
        key = (self, self.serial)
        self.targets[key] = [kind, pos, self.tick+200 if kind == 3 else 1800, set()]
        return key

    def use(self, p, visible=()):
        if self.closed or self.tick >= 1800 or p not in self.items or p not in self.players or self.tick < self.ready.get(p,0):
            return False
        item = self.items[p]
        nearby = [k for k in self.targets if k in visible and
                  dist(self.targets[k][1],self.players[p]) <= 3 and self.tick < self.targets[k][2]]
        if item in (ITEMS[3], ITEMS[6]) and not nearby:
            return False
        del self.items[p]
        if item == ITEMS[3]:
            keys = sorted(nearby, key=lambda k: dist(self.targets[k][1], self.players[p]))[:5]
            self.resolve([(p,k,"R",True,True) for k in keys], net=True)
        elif item == ITEMS[5]:
            self.double[p] = self.tick + 120
        elif item == ITEMS[6]:
            self.frozen.update({k:self.tick+30 for k in nearby})
        else:
            self.buffs[p,item] = self.tick + 100
        return True

    def active(self, p, index):
        return self.buffs.get((p,ITEMS[index]),0) > self.tick

    def advance(self):
        self.tick += 1
        if self.tick >= 1800 or self.closed:
            self.stop()
            return
        if self.tick == 1500:
            self.event, self.until = "狂欢", 1800
        elif self.mode == "派对" and self.tick in (400,800,1200):
            self.event = self.rng.choice(["暴走","黄金","幼年","双倍","集中","加速","巨型"])
            self.until = self.tick + 120
        elif self.tick >= self.until:
            self.event = None
        self.frozen = {k:v for k,v in self.frozen.items() if v > self.tick and k in self.targets}
        occupied = set(self.players.values()) | {t[1] for t in self.targets.values()}
        for key, target in list(self.targets.items()):
            kind, pos, expiry, _ = target
            if self.tick >= expiry:
                del self.targets[key]
                continue
            period = 4 if kind == 2 or self.event in ("暴走","加速") else 8
            if self.tick < self.frozen.get(key,0) or self.tick % period != key[1] % period:
                continue
            choices = sorted(adjacent(pos) - occupied)
            if choices:
                self.rng.shuffle(choices)
                bait = [q for p,q in self.players.items() if self.active(p,0) and dist(q,pos)<=6]
                if bait:
                    choices.sort(key=lambda p: min(dist(p,q) for q in bait))
                elif self.players and self.rng.random() < .8:
                    choices.sort(key=lambda p: min(dist(p,q) for q in self.players.values()), reverse=True)
                occupied.remove(pos)
                target[1] = choices[0]
                occupied.add(target[1])
        if self.tick % (10 if self.event in ("集中","狂欢") else 20) == 0 or self.tick <= 16:
            weights = WEIGHTS[self.mode]
            for pos in self.rng.sample(sorted(ROAD - occupied), min(4, self.limit-len(self.targets))):
                kind = self.rng.choices(range(len(weights)), weights)[0]
                if self.event == "巨型" and not any(t[0] == 8 for t in self.targets.values()):
                    kind = 8
                elif self.event in ("黄金","幼年"):
                    kind = 3 if self.event == "黄金" else 1
                self.spawn(kind, pos)

    def resolve(self, requests, net=False):
        """One call per tick. Ray hit, hand, LOS and actual position are core inputs."""
        candidates = []
        for p, key, button, empty, visible in requests:
            if self.closed or self.tick >= 1800 or key not in self.targets or p not in self.players:
                continue
            target = self.targets[key]
            d = dist(self.players[p], target[1])
            if self.tick >= self.ready.get(p,0) and button in ("L","R") and empty and visible and d <= (3 if net or self.active(p,1) else 2) and self.tick < target[2]:
                candidates.append((d, (p-self.priority) % len(self.team), key[1], p, key))
        delta = Counter()
        accepted = set()
        for distance, _, _, p, key in sorted(candidates):
            if key not in self.targets or (self.tick < self.ready.get(p, 0) and not (net and p in accepted)):
                continue
            kind, pos, _, hits = self.targets[key]
            if self.tick in hits:
                continue
            if any(q != p and q not in accepted and k == key and d == distance
                   for d, _, _, q, k in candidates):
                self.priority = (p+1) % len(self.team)
            accepted.add(p)
            hits.add(self.tick)
            if kind != 8 or len(hits) == 5:
                del self.targets[key]
            self.ready[p] = self.tick + 6
            points = POINTS[kind]
            if kind == 5:
                if p in self.items or self.rng.randrange(2):
                    points = self.rng.randint(2, 5)
                else:
                    self.items[p] = self.rng.choice(ITEMS)
            delta[self.team[p]] += points * (2 if self.event == "双倍" or self.tick < self.double.get(p, 0) else 1)
            if kind == 4:
                self.double[p] = self.tick + 120
            if kind in (6, 7):
                for q, location in self.players.items():
                    if self.team[q] == self.team[p] or dist(pos, location) > 3:
                        continue
                    if kind == 6:
                        self.slow[q] = self.tick + 20
                    else:
                        self.push[q] = self.tick
                        delta[self.team[q]] -= 1
        for k, value in delta.items():
            self.score[k] = max(0, self.score[k] + value)
            self.first.setdefault((k, self.score[k]), self.tick)

    def winners(self):
        if len(self.team) == 1:
            return set()
        active = {self.team[p] for p in self.players}
        def order(k):
            return -self.score[k], self.first[k, self.score[k]]
        return {k for k in active if order(k) == min(map(order, active))}

    def leave(self, p):
        for state in (self.players, self.ready, self.double, self.slow, self.push, self.items):
            state.pop(p, None)
        self.buffs = {k:v for k,v in self.buffs.items() if k[0] != p}
        if not self.players:
            self.stop()

    def stop(self):
        self.closed = True
        self.targets.clear()
        self.buffs.clear()
        self.frozen.clear()
        self.event = None
        for state in (self.ready, self.double, self.slow, self.push, self.items):
            state.clear()
