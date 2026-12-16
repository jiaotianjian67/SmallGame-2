// Offline geometry only. Never included in the L1 archive.
import test from 'node:test'
import assert from 'node:assert/strict'

const tiers = [[4,12,21,441],[8,17,31,901],[12,21,37,1373],[16,25,45,1961]]
test('2–16 players, both shapes, unique inner spawns and geometric edge coverage', () => {
  for (let n=2;n<=16;n++) {
    const [,r,side,area] = tiers.find(([max]) => max>=n)
    for (const circle of [true,false]) {
      const limit = circle ? r : (side-1)/2
      const cells = new Set(), seats = new Set()
      for (let x=-limit;x<=limit;x++) for (let z=-limit;z<=limit;z++) {
        if (circle && x*x+z*z>r*r) continue
        cells.add([x,z].join())
        // Existence of a nearby standing point, not line of sight or actual packet reach.
        const inset = circle ? Math.max(0,Math.hypot(x,z)-(r-2)) : 0
        assert.ok(inset<=2)
      }
      assert.equal(cells.size,circle ? area : side*side)
      for (let i=0;i<n;i++) {
        const angle=2*Math.PI*i/n, dx=Math.cos(angle), dz=Math.sin(angle)
        const d=circle ? r-3 : (limit-1)/Math.max(Math.abs(dx),Math.abs(dz))
        const x=Math.round(dx*d),z=Math.round(dz*d),key=[x,z].join()
        assert.ok(cells.has(key))
        if (circle) assert.ok(Math.hypot(x,z)<=r-2)
        seats.add(key)
      }
      assert.equal(seats.size,n)
    }
  }
})

test('optimistic full-board times and proposed 128-write setup budget', () => {
  for (const [n,r,side,count] of [...tiers,[16,17,25,901]]) {
    const area=Math.max(count,side*side)
    assert.ok(area<=2025)
    console.log({n,r,count, idealSecondsAt5:Math.ceil(count/n)/5,
      minSetupTicks:Math.ceil(area/128),minTwoRoomResetTicks:Math.max(Math.ceil(area/128),Math.ceil(2*area/512))})
  }
})
