// Local, unencrypted Minecraft 26.1.2 (775) only. Never records packet data.
import net from 'node:net';
import {inflateSync,deflateSync} from 'node:zlib';
import assert from 'node:assert/strict';

const labels=['unknown','full','delta','clear','ack','hello','action','closed','resync'];
const channels={up:Buffer.from('smallgame:in_v1'),down:Buffer.from('smallgame:out_v1')};
const blank=()=>({tcpBytes:0,frames:0,frameBytes:0,compressed:0,sg:{}});
function vi(b,offset=0) {
    let v=0;
    for(let i=0;i<5;i++){
        if(offset>=b.length)return null;
        const x=b[offset++];
        v|=(x&127)<<(7*i);
        if(x<128)return [v,offset];
    }
    throw Error('invalid length');
}

class Meter {
    phase='handshake';
    compressed=false;
    tails={up:Buffer.alloc(0),down:Buffer.alloc(0)};
    counts={up:blank(),down:blank()};
    take(){
        const data={phase:this.phase,...this.counts};
        this.counts={up:blank(),down:blank()};
        return data;
    }
    add(dir,chunk){
        const counts=this.counts[dir];
        counts.tcpBytes+=chunk.length;
        if(this.phase==='opaque') return;
        try {
            let tail=this.tails[dir].length?Buffer.concat([this.tails[dir],chunk]):chunk;
            while(tail.length){
                const h=vi(tail);
                if(!h) break;
                const [size,offset]=h;
                if(size<=0||size>2097151)throw Error('bad frame size');
                const wireBytes=size+offset;
                if(tail.length<wireBytes)break;
                let b=tail.subarray(offset,wireBytes);
                tail=tail.subarray(wireBytes);
                counts.frames++;
                counts.frameBytes+=wireBytes;
                if(this.compressed){
                    const [n,skip]=vi(b);
                    if(n<0||n>8388608)throw Error('bad size');
                    b=b.subarray(skip);
                    if(n){
                        counts.compressed++;
                        b=inflateSync(b,{maxOutputLength:n});
                        if(b.length!==n)throw Error('bad compression');
                    }
                }
                this.frame(dir,b,wireBytes);
            }
            this.tails[dir]=Buffer.from(tail);
        } catch {
            // Forwarding remains intact even if this is not the expected offline protocol.
            this.phase='opaque';
            this.tails={};
        }
    }
    frame(dir,b,size){
        const [id,p]=vi(b);
        if(this.phase==='handshake'&&dir==='up'){
            this.phase=b.at(-1)===1?'status':'login';
        } else if(this.phase==='login'&&dir==='down'){
            if(id===3)this.compressed=true;
            if(id===2)this.phase='config';
            if(id===1)throw Error('encrypted connection unsupported');
        } else if(this.phase==='config'&&dir==='up'&&id===3){
            this.phase='play';
        } else if(this.phase==='play'&&id===(dir==='up'?22:24)){
            const [n,start]=vi(b,p);
            if(n!==channels[dir].length||!channels[dir].equals(b.subarray(start,start+n)))return;
            const [bytes,at]=vi(b,start+n);
            if(bytes<1||at+bytes!==b.length)return;
            const type=labels[b[at]]||'unknown';
            const counter=this.counts[dir].sg[type]??={frames:0,wireBytes:0,appBytes:0};
            counter.frames++;
            counter.wireBytes+=size;
            counter.appBytes+=bytes;
        }
    }
}

function selftest(){
    const m=new Meter();
    m.add('up',Buffer.from([2,0,2]));
    m.add('down',Buffer.from([2,3,64,2,0,2]));
    m.add('up',Buffer.from([2,0,3]));
    assert.equal(m.phase,'play');
    m.take();
    const ack=Buffer.concat([Buffer.from([24,channels.down.length]),channels.down,Buffer.from([4,4,1,0,3])]);
    const packed=deflateSync(ack);
    const bytes=Buffer.concat([Buffer.from([packed.length+1,ack.length]),packed]);
    for(const x of bytes)m.add('down',Buffer.from([x]));
    const hello=Buffer.concat([Buffer.from([0,22,channels.up.length]),channels.up,Buffer.from([4,5,1,0,3])]);
    const raw=Buffer.concat([Buffer.from([hello.length]),hello]);
    m.add('up',Buffer.concat([raw,raw]));
    const r=m.take();
    assert.equal(r.down.sg.ack.wireBytes,bytes.length);
    assert.equal(r.down.compressed,1);
    assert.equal(r.up.sg.hello.frames,2);
    assert.equal(r.up.sg.hello.wireBytes,2*raw.length);
    assert.equal(r.up.sg.hello.appBytes,8);
    assert.equal(m.take().down.frames,0);
    console.log('Traffic parser selftest PASS');
}

if(process.argv.includes('--selftest'))selftest();
else{
    let id=0;
    net.createServer(local=>{
        const connection=++id,m=new Meter();
        const remote=net.createConnection({host:'127.0.0.1',port:25585});
        let closed=false,since=Date.now();
        function emit(event){
            const now=Date.now();
            console.log(JSON.stringify({time:new Date(now).toISOString(),connection,event,ms:now-since,...m.take()}));
            since=now;
        }
        const timer=setInterval(()=>emit('sample'),1000);
        function close(){
            if(closed)return;
            closed=true;
            clearInterval(timer);
            emit('close');
            local.destroy();
            remote.destroy();
        }
        for(const s of [local,remote])s.setNoDelay(true).on('error',close).on('close',close);
        local.on('data',c=>m.add('up',c)).pipe(remote);
        remote.on('data',c=>m.add('down',c)).pipe(local);
    }).listen(25586,'127.0.0.1',()=>console.error('Local TCP meter 127.0.0.1:25586 -> 127.0.0.1:25585'));
}
