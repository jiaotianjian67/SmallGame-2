import unittest
from collections import Counter
from random import Random
from model import Round, ROAD, adjacent, label, WEIGHTS, ITEMS


def click(key, p=0, button="L", empty=True, visible=True):
    return p, key, button, empty, visible


class Rules(unittest.TestCase):
    def test_names(self):
        self.assertEqual(label(0), "NChacker")
        self.assertEqual(label(0, "自定义"), "自定义")
        for kind in range(1,9):
            self.assertTrue(label(kind).endswith(" NChacker"))

    def test_map(self):
        seen, pending = {(0,0)}, [(0,0)]
        while pending:
            new = adjacent(pending.pop()) - seen
            pending.extend(new)
            seen.update(new)
        self.assertEqual(seen, ROAD)
        for n in range(1,17):
            r = Round(n, seed=n)
            for _ in range(240):
                r.advance()
                pos = [t[1] for t in r.targets.values()]
                self.assertEqual(len(pos), len(set(pos)))
                self.assertLessEqual(len(pos), 4*n)
                self.assertTrue(set(pos) <= ROAD)
            self.assertEqual(len(r.targets), 4*n)
            with self.assertRaises(ValueError):
                r.spawn(0, (12,0))

    def test_claims(self):
        r, other = Round(3), Round(1)
        r.players = {0:(2,0), 1:(1,0), 2:(-2.01,0)}
        key = r.spawn(3,(0,0))
        other.resolve([click(key)])
        r.resolve([click(key,2), click(key,empty=False), click(key,visible=False)])
        self.assertIn(key, r.targets)
        r.resolve([click(key),click(key,1,"R"),click(key,1)])
        self.assertEqual(r.score,{1:10})
        again = r.spawn(0,(0,0))
        r.tick = 5
        r.resolve([click(again,1)])
        self.assertIn(again,r.targets)
        r.leave(1)
        r.tick = 6
        r.resolve([click(again,1),click(again),click(key)])
        self.assertEqual(r.score,{1:10,0:1})
        self.assertEqual(r.winners(),{0})
        r.stop()
        self.assertFalse(r.targets or r.ready or other.score)

    def test_effects(self):
        r = Round(4,"团队")
        r.players = {0:(2,0),1:(1,0),2:(-1,0),3:(6,0)}
        for t,k in [(1,6),(8,7),(15,4),(21,2),(135,1)]:
            r.tick = t
            r.resolve([click(r.spawn(k,(0,0)))])
        self.assertEqual(r.score[0],12)
        self.assertEqual(r.slow,{1:21})
        self.assertEqual(r.push,{1:8})
        self.assertEqual(r.score[1],0)
        g = r.spawn(8,(0,0))
        for tick in range(145,175,6):
            r.tick = tick
            r.resolve([click(g),click(g,2)])
        self.assertNotIn(g,r.targets)
        self.assertEqual(r.score[0],22)

    def test_end(self):
        r = Round(2)
        r.players = {0:(2,0),1:(1,0)}
        for t,p in [(2,1),(4,0)]:
            r.tick=t
            r.resolve([click(r.spawn(1,(0,0)),p)])
        self.assertEqual(r.winners(),{1})
        g=r.spawn(3,(0,0))
        r.tick=204
        r.resolve([click(g)])
        self.assertEqual(r.score[0],2)
        r.tick=1799
        r.advance()
        r.resolve([click(g)])
        self.assertFalse(r.targets)
        self.assertEqual(r.score[0],2)

    def test_items(self):
        for i,item in enumerate(ITEMS):
            r=Round(2,"派对")
            r.players={0:(0,0),1:(8,0)}
            keys=[r.spawn(0,(x,z)) for x in (-1,1) for z in (-1,0,1)]
            r.items[0]=item
            self.assertTrue(r.use(0,keys))
            self.assertFalse(r.use(0,keys))
            if i==3:
                self.assertEqual((r.score[0],len(r.targets)),(5,1))
            elif i==5:
                self.assertEqual(r.double[0],120)
            elif i==6:
                self.assertEqual(len(r.frozen),6)
            else:
                self.assertTrue(r.active(0,i))
            r.stop()
            self.assertFalse(r.items or r.buffs or r.frozen or r.targets)

    def test_frenzy(self):
        for mode in WEIGHTS:
            r=Round(1 if mode=="单人挑战" else 2,mode)
            for _ in range(1800):
                r.advance()
                if 1500<=r.tick<1800:
                    self.assertEqual(r.event,"狂欢")
                if mode=="黄金追逐":
                    self.assertTrue(all(t[0]==3 for t in r.targets.values()))
            self.assertTrue(r.closed and not r.targets)

    def test_rotation_and_solo(self):
        for n in range(1,17):
            r=Round(n)
            r.players=dict.fromkeys(range(n),(1,0))
            for tick in range(0,n*12,6):
                r.tick=tick
                key=r.spawn(0,(0,0))
                r.resolve([click(key,i) for i in reversed(range(n))])
                self.assertEqual(r.ready[(tick//6)%n],tick+6)
                self.assertEqual(sum(r.score.values()),tick//6+1)
            if n==1:
                self.assertFalse(r.winners())

    def test_pool(self):
        rng=Random(113)
        for weights in WEIGHTS.values():
            counts=Counter(rng.choices(range(len(weights)),weights,k=100000))
            for k,w in enumerate(weights):
                self.assertAlmostEqual(counts[k]/100000,w/sum(weights),delta=.005)
        for seed in range(32):
            r=Round(1,"派对",seed)
            r.players[0]=(0,1)
            r.resolve([click(r.spawn(5,(0,0)))])
            self.assertTrue(r.items or 2 <= r.score[0] <= 5)


if __name__ == "__main__":
    unittest.main()
