"""Offline acceptance oracle only. No Minecraft world or player IO."""
import json
from pathlib import Path
from math import dist

SPEC = json.loads(Path(__file__).with_name('contract.json').read_text(encoding='utf8'))
G = SPEC['gold']
T = SPEC['ticks']


def vote(eligible, previous, locked, rng, voters, ballots):
    pool = sorted(set(eligible))
    if not pool or locked is not None and locked not in pool:
        raise ValueError('无可用地图')
    if locked is not None or len(pool) == 1:
        return locked if locked is not None else pool[0]
    if previous in pool and len(pool) > 1:
        pool.remove(previous)
    options = rng.sample(pool, min(3, len(pool)))
    final = {seat: pick for seat, pick in ballots if seat in voters and pick in options}
    counts = {k: list(final.values()).count(k) for k in options}
    return rng.choice([k for k in options if counts[k] == max(counts.values())])


def assign(mode, n, rng, weights):
    low, high, count = SPEC[mode]
    if mode == 'party' and n >= 12:
        count = 2
    if not low <= n <= high:
        raise ValueError('人数不符')
    roles = ['civil'] * n
    seats = list(range(n))
    for role in ('killer', 'detective'):
        for _ in range(count):
            seat = rng.choices(seats, [weights.get((i, role), 1) for i in seats])[0]
            seats.remove(seat)
            roles[seat] = role
    return roles


class Gold:
    def __init__(self):
        self.live, self.ready = {}, {}

    def step(self, tick, n, valid_points, feet):
        self.live = {p: end for p, end in self.live.items() if end > tick}
        if not n or tick % G['interval']:
            return
        _, start, batch, cap = next(b for b in G['bands'] if n <= b[0])
        budget = min(batch if tick else start, cap - len(self.live))
        for p in valid_points:
            if budget <= 0:
                break
            if p in self.live or self.ready.get(p, 0) > tick or p in feet:
                continue
            if all(dist(p, q) >= G['spacing'] for q in self.live):
                self.live[p] = tick + G['life']
                budget -= 1

    def claim(self, tick, point, nearby, rng):
        if self.live.get(point, 0) <= tick or not nearby:
            return None
        best = min(nearby.values())
        winner = rng.choice(sorted(i for i, d in nearby.items() if d == best))
        del self.live[point]
        self.ready[point] = tick + G['cooldown']
        return winner


class Round:
    def __init__(self, roles):
        self.roles = list(roles)
        self.live = set(range(len(roles)))
        self.money = [0] * len(roles)
        self.arrows = [SPEC['bow']['initialArrows'] if r == 'detective' else 0 for r in roles]
        self.bows, self.quit = set(), set()
        self.offline = {}
        self.result = None

    def active(self, i):
        return self.result is None and i in self.live and i not in self.offline

    def credit(self, i, amount):
        if not self.active(i) or amount < 0:
            return
        self.money[i] += amount
        if self.roles[i] != 'killer':
            extra, self.money[i] = divmod(self.money[i], G['cost'])
            self.arrows[i] += extra

    def shoot(self, i):
        if not self.active(i) or not self.arrows[i]:
            return False
        self.arrows[i] -= 1
        return True

    def compass(self, i, origin, drops):
        # drops contains only visible entities in this room, keyed by the fallen detective.
        if not self.active(i) or self.roles[i] != 'civil':
            return None
        return min(self.bows.intersection(drops), default=None,
                   key=lambda token: (dist(origin, drops[token]), token))

    def inherit(self, i, token):
        if not self.active(i) or self.roles[i] != 'civil' or token not in self.bows:
            return False
        self.bows.remove(token)
        self.roles[i] = 'detective'
        self.arrows[i] += self.arrows[token]
        self.arrows[token] = 0
        return True

    def disconnect(self, i, tick, position, skin):
        if self.active(i) and 0 <= tick < T['play']:
            self.offline[i] = (tick, position, skin)

    def reconnect(self, i, tick):
        if i not in self.live or i not in self.offline or self.result is not None:
            return None
        since, position, _ = self.offline[i]
        if since <= tick < T['play']:
            del self.offline[i]
            return position
        return None

    def resolve(self, tick, hits=(), traps=(), quits=()):
        # Inputs are prevalidated collisions and seat IDs at a single tick.
        if self.result is not None:
            return self.result
        if not 0 <= tick <= T['play']:
            raise ValueError('超出正式比赛')
        self.quit.update(self.live.intersection(quits))
        dead = self.live.intersection(traps) | self.quit
        for a, b in hits:
            if a == b or not self.active(a) or b not in self.live:
                continue
            if self.roles[a] == self.roles[b] == 'killer':
                continue
            dead.add(b)
            if 'killer' not in (self.roles[a], self.roles[b]):
                dead.add(a)
        for i in dead & self.live:
            self.offline.pop(i, None)
            if self.roles[i] == 'detective':
                self.bows.add(i)
        self.live -= dead
        killers = {i for i in self.live if self.roles[i] == 'killer'}
        if not self.live:
            self.result = 'draw'
        elif killers == self.live:
            self.result = 'killer'
        elif not killers or tick == T['play']:
            self.result = 'civil'
        if self.result is not None:
            self.offline.clear()
        return self.result

    def rewarded(self, i):
        side = 'killer' if self.roles[i] == 'killer' else 'civil'
        return i not in self.quit and self.result == side
