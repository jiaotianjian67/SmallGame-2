from dataclasses import dataclass
from random import Random
from model import vote


@dataclass(frozen=True)
class Map:
    key: str
    revision: int
    minimum: int = 4
    maximum: int = 24
    enabled: bool = True


def select(pool, n, ballots=(), locked=None, previous=None, seed=0):
    valid = {m.key: m for m in pool if m.enabled and m.minimum <= n <= m.maximum}
    return valid[vote(valid, previous, locked, Random(seed), range(n), ballots)]


def check():
    a, b = Map('a', 1), Map('b', 1, 8)
    pool = [a, b, Map('c', 1, enabled=False)]
    for maps, n, lock in [([], 4, None), ([b], 7, None), (pool, 4, 'b'), (pool, 8, 'c')]:
        try:
            select(maps, n, locked=lock)
        except ValueError:
            continue
        raise AssertionError('错误地图被选中')
    assert select(pool, 4) == a
    assert select(pool, 8, locked='b') == b
    assert select(pool, 8, [(0,'a'), (0,'b'), (99,'a')]) == b
    for ballots in [[], [(0,'b'), (1,'a')]]:
        assert {select(pool, 8, ballots, seed=i) for i in range(64)} == {a, b}
    room = select(pool, 8, locked='a')
    pool[0] = Map('a', 2)
    assert room.revision == 1 and select(pool, 8, locked='a').revision == 2
    pool.extend([Map('d', 1), Map('e', 1)])
    assert all(select(pool, 8, previous='a', seed=i).key != 'a' for i in range(64))
    print('MapVoteCheck PASS')


if __name__ == '__main__':
    check()
