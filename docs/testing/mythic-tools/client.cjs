// Run from the repository root after installing test-bot dependencies.
const b = require(process.cwd() + '/test-bot/node_modules/mineflayer').createBot({
  username: process.env.PROBE_PLAYER || 'ToolProbe', host: '127.0.0.1', port: 25898, version: '1.21.11', auth: 'offline'
})
const { Vec3 } = require(process.cwd() + '/test-bot/node_modules/vec3')
const v = (...a) => new Vec3(...a)
const wait = ms => new Promise(r => setTimeout(r, ms))
const at = (x,y,z) => b.blockAt(v(Math.floor(b.entity.position.x)+x,80+y,Math.floor(b.entity.position.z)+z))
const inv = () => b.inventory.items().map(i => [i.slot, i.name, i.count])
b.on('messagestr', s => console.log(s))
b.on('error', console.error)
b.on('kicked', console.log)
b.once('spawn', () => { b.digTime = () => 500; console.log('CONNECTED', b.entity.position) })
b.on('end', () => process.exit())
// Fixed delay avoids the installed client's enchantment parser bug. Server validation still applies.
b.digTime = () => 500
require('readline').createInterface({input:process.stdin}).on('line', s => eval('(async()=>{'+s+'})()').catch(console.error))

if (process.argv.includes('--auto')) {
  const assert = require('node:assert/strict')
  function message(text, send) {
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => { b.off('messagestr', listener); reject(Error('Timed out waiting for '+text)) }, 15000)
      function listener(s) { if (s === text) { clearTimeout(timer); b.off('messagestr', listener); resolve() } }
      b.on('messagestr', listener)
      send()
    })
  }
  const fixture = name => message('READY '+name, () => b.chat('/mtprobe '+name))
  const fields = item => item.components.find(c => c.type === 'custom_data').data.value.PublicBukkitValues.value
  const uuid = item => fields(item)['sealcore:mythic_tool_instance_id'].value
  const damage = item => item.components.find(c => c.type === 'damage')?.data || 0
  const pass = s => console.log('PASS '+s)
  const dig = async () => { await b.dig(at(0,1,2),true,v(0,0,-1)); await wait(250) }
  b.once('spawn', async () => {
    try {
      await message('READY location', () => b.chat('/mtprobe '+(process.argv.includes('--remote')?'remote':'home')))
      await wait(500)
      await b.waitForChunksToLoad()
      for (const kind of ['pickaxe','shovel']) {
        await fixture(kind); await wait(200); await dig()
        assert.equal(at(1,2,2).name,'air');assert.equal(at(-1,0,2).name,'air');pass(kind+' plane')
      }
      await fixture('axe');await wait(200);await dig()
      assert.equal(at(0,3,2).name,'air');assert.equal(at(1,2,2).name,'birch_log');pass('timber family')
      await fixture('sale');await wait(200)
      await message('Đã bán 12 vật phẩm và nhận $12.', dig)
      await wait(250)
      assert.equal(fields(b.heldItem)['sealcore:remaining_uses'].value,1);pass('chest sale')
      for(const hand of ['bucket','offhand']) {
        await fixture(hand);await wait(150)
        const slot=hand==='offhand'?45:36
        const original=uuid(b.inventory.slots[slot])
        await b.lookAt(at(0,1,2).position.offset(.5,.5,.5),true)
        b.activateItem(hand==='offhand');await wait(250);b.deactivateItem()
        assert.equal(uuid(b.inventory.slots[slot]),original)
        assert.equal(fields(b.inventory.slots[slot])['sealcore:remaining_uses'].value,1)
        assert.equal(at(0,1,1).name,'air');pass(hand+' water and use')
      }
      await fixture('hopper');await wait(2500);await fixture('hopper-check');pass('hopper live and expired')
      await fixture('durability');await wait(200);await dig()
      assert.equal(damage(b.heldItem),2030)
      assert.equal(at(1,2,2).name,'stone');pass('durability stops area operation')
      await fixture('anvil');await wait(200)
      const original=uuid(b.heldItem)
      const a=await b.openAnvil(at(0,0,2))
      await b.moveSlotItem(a.inventoryStart+27,0);await b.moveSlotItem(a.inventoryStart+28,1)
      await wait(300);assert.ok(a.slots[2]);await b.clickWindow(2,0,1);await wait(200);a.close();await wait(200)
      const repaired=b.inventory.items().find(i=>i.name==='netherite_pickaxe')
      assert.equal(uuid(repaired),original);assert.ok(damage(repaired)<2030)
      await b.equip(repaired,'hand');await fixture('repair-check');await fixture('repair-mine');await wait(200);await dig()
      assert.equal(at(1,2,2).name,'air');pass('anvil metadata and restored ability')
      await fixture('mending');await wait(200)
      await message('READY xp',()=>b.chat('/mtprobe xp'))
      assert.ok(damage(b.heldItem)<2030)
      await fixture('repair-mine');await wait(200);await dig();assert.equal(at(1,2,2).name,'air');pass('Mending and restored ability')
      console.log('ALL CHECKS PASSED');b.quit()
    } catch(ex) { console.error('FAIL',ex);process.exitCode=1;b.end() }
  })
}
