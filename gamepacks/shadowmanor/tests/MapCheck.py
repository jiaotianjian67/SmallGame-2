"""Minimal block grid fixture. Excludes jumps, doors, slabs and moving platforms."""
from collections import deque


def reachable(floor, solids, fluids, forbidden, start):
    safe = {p for p in floor - forbidden
            if all((p[0], p[1]+dy, p[2]) not in solids | fluids for dy in (1,2))}
    if start not in safe:
        raise ValueError('出生点无净空')
    seen = {start}
    todo = deque([start])
    while todo:
        x, y, z = todo.popleft()
        for dx, dz in [(1,0),(-1,0),(0,1),(0,-1)]:
            for dy in [0,1,-1]:
                q = (x+dx, y+dy, z+dz)
                if q not in safe or q in seen:
                    continue
                low = q if dy < 0 else (x,y,z)
                if dy and (low[0], low[1]+3, low[2]) in solids | fluids:
                    continue
                seen.add(q)
                todo.append(q)
    return seen


def transform(point, origin, turns):
    x,y,z = point
    for _ in range(turns % 4):
        x,z = -z,x
    return (origin[0]+x, origin[1]+y, origin[2]+z)


def check():
    base = {(x,0,z) for x in range(8) for z in range(6)}
    stair = {(8,1,2),(9,2,2),(10,3,2),(11,3,2)}
    floor = base | stair | {(13,0,2)}
    solid = floor | {(2,2,1)}
    fluids = {(2,1,3)}
    banned = {(5,0,3)}
    accessible = reachable(floor,solid,fluids,banned,(0,0,0))
    assert accessible == (base | stair) - banned - {(2,0,1),(2,0,3)}
    assert (11,3,2) not in reachable(floor,solid | {(7,3,2)},fluids,banned,(0,0,0))
    for turn in range(4):
        copies = [{transform(p,(512*i,160,0),turn) for p in accessible} for i in (1,2)]
        assert copies[0].isdisjoint(copies[1])
        assert all(len(c) == len(accessible) for c in copies)
        for p in accessible:
            assert transform(transform(p,(0,0,0),turn),(0,0,0),-turn) == p
    print('MapCheck PASS 4 rotations, 2 rooms, stairs, clearance, isolation')
