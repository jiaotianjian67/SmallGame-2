// Isolated 26.1.2 offline server protocol probe. No physics or rendering.
// node scripts/Probe.mjs Alpha +Bravo . Prefix '+' opts into enhanced frames.
// Stdin: * /sg, Alpha click 28, Bravo intent detail foo, Bravo repeat,
// Bravo stale, Bravo close, Bravo hello, Bravo reconnect, Alpha quit, stop
import net from 'node:net';
import {createHash} from 'node:crypto';
import {inflateSync,deflateSync} from 'node:zlib';
import readline from 'node:readline';
import fs from 'node:fs';

const args=process.argv.slice(2);
const names=args.map(n=>n.replace(/^\+/,''));
const enhanced=new Set(args.filter(n=>n.startsWith('+')).map(n=>n.slice(1)));
if(new Set(names).size!==names.length) throw Error('Duplicate name');
if (!names.length || names.length>12 || !names.every(n=>/^[A-Za-z0-9_]{1,16}$/.test(n))) throw Error("Expected 1-12 player names");
const port=Number(process.env.PROBE_PORT || 25585);
const cat=(...a)=>Buffer.concat(a);
function vi(n) {
    const bytes=[];
    do {const part=n&127;n>>>=7;bytes.push(n?part|128:part)} while(n);
    return Buffer.from(bytes);
}
function read(b,i=0){
    let value=0;
    for(let k=0;k<5;k++){
        if(i>=b.length) return null;
        const x=b[i++];
        value|=(x&127)<<(k*7);
        if(x<128)return [value,i];
    }
    throw Error('bad varint');
}
function utf(s){const b=Buffer.from(s);return cat(vi(b.length),b)}
// DataOutputStream.writeUTF uses Java modified UTF-8 for individual UTF-16 units.
function javaUtf(s){
    const out=[0,0];
    for(let i=0;i<s.length;i++){
        const c=s.charCodeAt(i);
        if(c>0&&c<128)out.push(c);
        else if(c<2048)out.push(192|(c>>6),128|(c&63));
        else out.push(224|(c>>12),128|((c>>6)&63),128|(c&63));
    }
    const b=Buffer.from(out);b.writeUInt16BE(b.length-2);return b;
}
function decode(b,prev){
    let i=1;
    const byte=()=>b.readUInt8(i++);
    const time=()=>{const n=b.readBigInt64BE(i);i+=8;return Number(n)};
    function str(){
        const end=i+2+b.readUInt16BE(i);i+=2;
        let s='';
        while(i<end){
            const c=byte();
            s+=String.fromCharCode(c<128?c:c<224?(c&31)<<6|byte()&63:(c&15)<<12|(byte()&63)<<6|byte()&63);
        }
        return s;
    }
    const seq=b.readInt32BE(i);i+=4;
    const full=b[0]===1;
    if(!full&&(!prev||prev.seq+1!==seq))return null;
    const v={...(full?{}:prev),seq,now:time()}, flags=byte();
    if(full)v.page=str();
    if(flags&1)v.key=str();
    if(flags&2)v.title=str();
    if(flags&4)v.fields=Array.from({length:byte()},(_,j)=>{
        const f={...v.fields?.[j]}, mask=byte();
        for(const [bit,key] of ['id','label','value','icon'].entries())if(mask&(1<<bit))f[key]=str();
        return f;
    });
    if(flags&8)v.buttons=Array.from({length:byte()},()=>({label:str(),action:str(),icon:str()}));
    if(flags&16){v.deadline=time();v.started=time()}
    if(i!==b.length) throw Error('bad frame length');
    return v;
}
function uuid(n){
    const b=createHash('md5').update('OfflinePlayer:'+n).digest();
    b[6]=(b[6]&15)|48;b[8]=(b[8]&63)|128;
    return b;
}
const labels={17:'close',18:'content',20:'slot',32:'disconnect',59:'menu',79:'resetScore',87:'actionBar',98:'display',106:'objective',110:'score',112:'subtitle',114:'title',121:'message'};
const peers=new Map();
const pending=new Set();
function join(name) {
    const log=(...items)=>{
        if(process.env.SG_SCENE){
            if(['PLAY','ACK','FULL','DELTA'].includes(items[0]))console.log(names.indexOf(name),items[0]);
        }else console.log(new Date().toISOString(),name,...items);
    };
    let mode='login', threshold=-1, tail=Buffer.alloc(0),window=0,loaded=false;
    let state=0,view=null,seq=0,last=null,acked=false,reconnect=false;
    let up=0,down=0,tx=0,rx=0;
    const s=net.createConnection({host:'127.0.0.1',port});
    function send(id,...parts){
        let b=cat(vi(id),...parts);
        if(threshold>=0)b=b.length>=threshold?cat(vi(b.length),deflateSync(b)):cat(vi(0),b);
        s.write(cat(vi(b.length),b));
    }
    function upload(b){
        up++;tx+=b.length;
        send(22,utf('smallgame:in_v1'),vi(b.length),b);
        log('UP',b[0],b.length);
    }
    function hello(){
        enhanced.add(name);
        send(22,utf('minecraft:register'),Buffer.from('smallgame:out_v1'));
        upload(Buffer.from([5,1,0,7]));
    }
    function request(op,key,action){
        const h=Buffer.alloc(5);h[0]=op;h.writeInt32BE(++seq,1);
        const b=cat(h,javaUtf(key),javaUtf(action));
        if(b.length>1024)throw Error('request too long');
        if(op===6)last={b,key,action};
        log('request',seq,key,action||'closed');
        upload(b);
    }
    function custom(b){
        const [n,off]=read(b), channel=b.toString('utf8',off,off+n);
        if(channel!=='smallgame:out_v1')return;
        const [len,start]=read(b,off+n);
        if(len>60000||len!==b.length-start)throw Error('bad payload');
        const frame=b.subarray(start);
        down++;rx+=len;
        if(frame[0]===4){acked=true;log('ACK',frame.toString('hex'));return}
        if(frame[0]===3){view=null;log('CLEAR');return}
        view=decode(frame,view);
        if(!view){log('baseline missing');upload(Buffer.from([8]));return}
        log(frame[0]===1?'FULL':'DELTA',len,JSON.stringify(view));
    }
    s.on('connect',()=>{
        const short=Buffer.alloc(2);short.writeUInt16BE(port);
        send(0,vi(775),utf('localhost'),short,vi(2));
        send(0,utf(name),uuid(name));
    });
    s.on('error',e=>log(e.message));
    const tick=setInterval(()=>{if(loaded&&!s.destroyed&&!s.writableEnded) send(13)},50);
    s.on('close',()=>{
        clearInterval(tick);
        log("closed TCP bytes",s.bytesRead,s.bytesWritten);
        peers.delete(name);
        if(reconnect){
            pending.add(name);
            setTimeout(()=>{pending.delete(name);join(name)},1000);
        } else if(!peers.size&&!pending.size)process.exit(0);
    });
    s.on('data',chunk=>{
        if(process.env.SG_SCENE==='Network'&&enhanced.has(name))setTimeout(()=>consume(chunk),250);
        else consume(chunk);
    });
    function consume(chunk){
        if(s.destroyed)return;
        tail=cat(tail,chunk);
        try {
            while(tail.length){
                const h=read(tail);
                if(!h||tail.length<h[0]+h[1])return;
                let b=tail.subarray(h[1],h[1]+h[0]);
                tail=tail.subarray(h[1]+h[0]);
                if(threshold>=0){
                    const [plain,off]=read(b);
                    b=b.subarray(off);
                    if(plain)b=inflateSync(b,{maxOutputLength:8388608});
                }
                const [id,start]=read(b);
                packet(id,b.subarray(start));
            }
        } catch(e){log(e.stack);s.destroy()}
    }
    function packet(id,b){
        if(mode==='login'){
            if(id===3)threshold=read(b)[0];
            else if(id===2){send(3);mode='config'}
            else if(id===4)send(2,vi(read(b)[0]),vi(0));
            else log("login",id,b.toString('utf8').slice(0,200));
            return;
        }
        if(mode==='config'){
            if(id===14)send(7,vi(0));
            if(id===3){send(3);mode='play';log('PLAY')}
            if(id===4||id===5)send(id,b);
            if(id===2)log("config disconnect",b.toString());
            return;
        }
        if(id===49&&enhanced.has(name))hello();
        if(id===24)custom(b);
        if(id===44)send(28,b);
        if(id===61)send(45,b);
        if(id===11)send(11,Buffer.from([0x41,0x20,0,0]));
        if(id===82)loaded=false;
        if(id===72){
            const [tele,off]=read(b);
            send(0,vi(tele));
            if(!loaded){send(44);loaded=true}
            send(30,b.subarray(off,off+24),vi(1));
            log('position',...[0,8,16].map(i=>b.readDoubleBE(off+i)));
        }
        if(id===59){window=read(b)[0];state=0}
        if(id===18||id===20){
            const [w,off]=read(b);
            if(w===window)state=read(b,off)[0];
        }
        if(id===17)window=0;
        if(id===9)log('boss',b[16],b.toString('utf8',17).replace(/[\x00-\x1f�]+/g,' ').trim());
        if(id===108)log('inventory',b[0],b[1]?read(b,2)[0]:'empty',b.toString('utf8',3).includes('控制中心')?'compass':'');
        if(id===47)log('particles');
        if(id===117)log('sound',read(b)[0],b.toString('hex'));
        if(labels[id]) {
            const text=b.toString('utf8').replace(/[\x00-\x1f�]+/g,' ').trim().slice(0,1024);
            if(id!==18&&id!==20||text.length>3)log(labels[id],text);
        }
    }
    peers.set(name,cmd=>{
        if(cmd==='quit'||cmd==='reconnect'){reconnect=cmd==='reconnect';return s.destroy()}
        if(cmd==='stats')return log(mode,'TCP received',s.bytesRead,'sent',s.bytesWritten,
            'frames received',down,rx,'sent',up,tx,'window',window,state);
        if(mode!=='play')return log('waiting',mode);
        if(cmd==='hello')return hello();
        if(/^use [1-9](?: [0-9]{1,6})?$/.test(cmd)){
            const [,slot,sequence='1']=cmd.split(' ');
            send(53,Buffer.from([0,Number(slot)-1]));
            return send(67,vi(0),vi(Number(sequence)),Buffer.alloc(8));
        }
        if(cmd==='drop')return send(41,vi(4),Buffer.alloc(9),vi(2));
        if(cmd==='swap')return send(41,vi(6),Buffer.alloc(9),vi(3));
        if(cmd==='resync'&&acked)return upload(Buffer.from([8]));
        if(cmd==='repeat'&&last){
            if(last.b)return upload(last.b);
            return send(18,last.click);
        }
        if(cmd==='stale'&&last?.b)return request(6,last.key,last.action);
        if(cmd==='view')return log(JSON.stringify(view));
        if(cmd.startsWith('intent ')){
            if(!acked||!view)return log('no active enhanced view');
            const action=cmd.slice(7);
            if(!view.buttons.some(b=>b.action===action))return log('no such button',action);
            return request(6,view.key,action);
        }
        if(/^click \d+$/.test(cmd)){
            const slot=Number(cmd.slice(6));
            if(!window||slot>53)return log('missing menu or invalid slot');
            // short slot, left mouse, PICKUP, no changed slots, empty cursor.
            last={click:cat(vi(window),vi(state),Buffer.from([0,slot,0,0,0,0]))};
            log('click',window,state,slot);
            return send(18,last.click);
        }
        if((cmd==='close'||cmd==='closed')&&acked&&view)return request(7,view.key,'');
        if(cmd==='close'&&window){send(19,vi(window));window=0}
        if(/^\/sg(?: |$)/.test(cmd)){log('>',cmd);send(7,utf(cmd.slice(1)))}
    });
}
for(const n of names)join(n);
function input(line){
    const [who,...rest]=line.trim().split(' ');
    if(who==='stop')process.exit(0);
    for(const [name,run] of peers) if(who==='*'||name===who)run(rest.join(' '));
}
readline.createInterface({input:process.stdin}).on('line',input);
if(process.env.PROBE_INPUT){
    const path=process.env.PROBE_INPUT;
    let lines=0;
    setInterval(()=>{
        if(!fs.existsSync(path))return;
        const list=fs.readFileSync(path,'utf8').split(/\r?\n/);
        while(lines<list.length-1)input(list[lines++]);
    },100);
}
