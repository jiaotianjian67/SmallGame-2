import json
from itertools import permutations
from random import Random
from pathlib import Path
from model import Round, assign, Gold, G, SPEC, T
import MapVoteCheck, MapCheck

assert __debug__, '请启用断言'
src = Path(__file__).resolve().parents[1] / 'src'
rules = json.loads((src / 'rules.json').read_text(encoding='utf8'))
drops = rules['groundDrops']
assert [(s['min'], s['initial'], s['batch'], s['cap']) for s in drops['steps']] == [
    (1 if not i else G['bands'][i-1][0]+1, *b[1:]) for i, b in enumerate(G['bands'])]
assert [drops[k] for k in ('interval','pointCooldown','lifetime','spacing')] == [40,240,1200,3]
assert rules['roundTicks'] == dict(prepare=200,reveal=100,protect=100,play=8200,result=200)
assert rules['field'] == dict(interval=600,chance=50,swordSpeed=True)
assert rules['pursuit'] == dict(swordDelay=200,compassTicks=1200,bladeCost=10)
assert T['identity'] + T['protection'] + T['play'] == 8400
MapVoteCheck.check()
MapCheck.check()
count = 0
assert [m['id'] for m in rules['modes']] == ['classic','double','party']
for mode in rules['modes']:
    key = mode['id']
    lo, hi, special = SPEC[key]
    expected = dict(attackers=special, investigators=special)
    if key == 'party':
        expected['steps'] = [{'from':12,'attackers':2,'investigators':2}]
        assert mode['shop'] == dict(min=6,max=10,prices=dict(speed=2,invisible=4,smoke=3,flash=4,pearl=5,radar=6,charm=8,box=2))
    else:
        assert 'shop' not in mode
    assert mode['roles'] == expected
    for n in range(3, 26):
        if not lo <= n <= hi:
            try:
                assign(key, n, Random(0), {})
            except ValueError:
                continue
            raise AssertionError(n)
        count_per_role = 2 if key == 'party' and n >= 12 else special
        for seed in range(64):
            roles = assign(key, n, Random(seed), {(0, 'killer'): 10})
            assert roles.count('killer') == roles.count('detective') == count_per_role
            assert roles.count('civil') == n - 2 * count_per_role
            count += 1

# The following Gold model covers the retained legacy groundDrops fields.
points = [(x, 0, 0) for x in range(200)]
for n in range(1, 25):
    g = Gold()
    _, start, batch, cap = next(b for b in G['bands'] if n <= b[0])
    for t in range(0, 2401, 40):
        g.step(t, n, points, {points[0]})
        assert points[0] not in g.live and len(g.live) <= cap
        if t <= 40:
            assert len(g.live) == start + (t//40)*batch
        assert all(b[0]-a[0] >= 3 for a,b in zip(sorted(g.live), sorted(g.live)[1:]))
    g.step(3601,n,[],set())
    assert not g.live
g = Gold()
g.step(0, 4, points[:1], set())
assert g.claim(0,points[0],{1:2,2:1},Random(1)) == 2
assert g.claim(0,points[0],{1:2},Random(1)) is None
g.step(200,4,points[:1],set())
assert points[0] not in g.live
g.step(240,4,points[:1],set())
assert points[0] in g.live

def game():
    return Round(['killer','detective','civil','civil'])

r = game()
r.credit(2, 21)
assert r.money[2] == 11 and r.shoot(2, 1) and r.money[2] == 1
assert r.shoot(1, 1) and not r.shoot(1, 100) and r.shoot(1, 101)
r.resolve(105, [(0,1)])
assert r.inherit(2,1) and not r.inherit(3,1) and r.money[2] == 11 and not r.single
r.disconnect(2,110)
r.disconnect(2,111)
assert not r.shoot(2,115) and not r.reconnect(2,410)
r.resolve(410)
assert r.bows == {2}
r.disconnect(3,420)
assert r.reconnect(3,719)
assert r.resolve(800, quits=[0]) == 'civil' and r.rewarded(1) and not r.rewarded(0)
r = game()
r.disconnect(1,20)
r.resolve(21, [(0,1)])
assert not r.reconnect(1,22) and r.bows == {1}
r = game()
r.resolve(1, [(1,2)])
assert r.live == {0,3}
assert r.resolve(T['play']) == 'civil'
for hits in permutations([(0,1),(1,0)]):
    r = game()
    assert r.resolve(T['play'], hits, traps=[2,3]) == 'draw'
    assert not any(r.rewarded(i) for i in range(4))
r = Round(['killer','killer','civil'])
r.resolve(1, [(0,1)])
assert len(r.live)==3 and r.resolve(T['play'], [(1,2)]) == 'killer'
print('OFFLINE PASS', count, 'assignments, 24 population bands, exchange, succession, reconnect and outcomes')
