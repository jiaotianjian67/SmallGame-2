package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.util.*;
import io.github.jiaotianjian67.smallgame.Api.*;

/** Pure codec. One immutable baseline per connection. A sequence gap always needs a full frame. */
final class Frames {
    static final int FULL=1, DELTA=2, CLEAR=3, ACK=4;
    static final int HELLO=5, ACTION=6, CLOSED=7, RESYNC=8;
    static final int MAX=60_000, MAX_UP=1024, LIMIT=134;
    static final int ROOM_PVP=4, INTEGRATED=8, AUDIO=16;
    static final int AUDIO_CONTEXT=9;
    static final byte[] OFFER={HELLO,1,0,3|ROOM_PVP|INTEGRATED|AUDIO}; // optional sixth room setting
    static final byte[] ACCEPT={ACK,1,0,3};
    static final byte[] ERASE={CLEAR};
    static final byte[] RESET={RESYNC};

    static boolean hello(byte[] data){
        return data.length==4&&data[0]==HELLO&&data[1]==1&&(data[3]&3)==3;
    }
    static List<Field> compatibleFields(View v,boolean roomPvp){
        // Old panels count members by subtracting exactly five fields. Keep the sword
        // action and sidebar while leaving their room roster and limits intact.
        if(roomPvp||!v.page().equals("room"))return v.fields();
        return v.fields().stream().filter(f->!f.id().equals("pvp")).toList();
    }
    static int retryDelay(int attempts){return attempts<10?10:100;}

    record State(int seq, View view) {}
    // The leader gets one current pair. Permit one edit at a time against that exact view.
    static boolean permits(View v,String action){
        if(v.buttons().stream().anyMatch(b->b.action().equals(action)))return true;
        if(v.page().equals("lobby")&&action.startsWith("star ")){
            String id=action.substring(5);
            return v.fields().stream().anyMatch(f->f.id().equals("game_"+id))
                &&v.buttons().stream().anyMatch(b->b.action().equals("detail "+id));
        }
        if(v.page().equals("room")&&action.matches("host interval ([1-9]|[1-5][0-9]|60)"))
            return v.buttons().stream().anyMatch(b->b.action().startsWith("host interval "));
        if(!v.page().equals("room")||!action.matches("limits [0-9]{1,3} [0-9]{1,3}"))return false;
        String[] next=action.split(" ");
        int min=Integer.parseInt(next[1]),max=Integer.parseInt(next[2]);
        long seats=v.fields().stream().filter(f->f.id().matches("p[0-9]+")).count();
        if(min<1||max>128||min>max||max<seats)return false;
        for(var b:v.buttons())if(b.action().matches("limits [0-9]{1,3} [0-9]{1,3}")){
            var current=b.action().split(" ");
            return next[1].equals(current[1])||next[2].equals(current[2]);
        }
        return false;
    }
    record Request(int op, int seq, String key, String action) {}

    private static String s(String v) {return v==null?"":v;}
    private static String read(DataInputStream in,int max) throws IOException {
        String value=in.readUTF();
        if(value.length()>max) throw new IOException("text limit");
        return value;
    }
    private static int count(DataInputStream in) throws IOException {
        int n=in.readUnsignedByte();
        if(n>LIMIT) throw new IOException("component count");
        return n;
    }
    private static int bits(Field a,Field b) {
        if(a==null) return 15;
        return (Objects.equals(a.id(),b.id())?0:1)|(Objects.equals(a.label(),b.label())?0:2)
            | (Objects.equals(a.value(),b.value())?0:4)|(Objects.equals(a.icon(),b.icon())?0:8);
    }

    static byte[] encode(State base,View v,boolean force) throws IOException {
        if(v.fields().size()>LIMIT || v.buttons().size()>LIMIT) throw new IOException("component count");
        View prev=base==null?null:base.view();
        boolean full=prev==null || !v.page().equals(prev.page());
        int flags=full?31:(!v.key().equals(prev.key())?1:0) |
            (!v.title().equals(prev.title())?2:0) |
            (!v.fields().equals(prev.fields())?4:0) |
            (!v.buttons().equals(prev.buttons())?8:0) |
            (v.deadline()!=prev.deadline() || v.started()!=prev.started()?16:0);
        if(flags==0 && !force) return null;
        var bytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(bytes)) {
            out.writeByte(full?FULL:DELTA);
            out.writeInt(base==null?1:base.seq()+1);
            out.writeLong(v.now());
            out.writeByte(flags);
            if(full) out.writeUTF(v.page());
            if((flags&1)!=0) out.writeUTF(v.key());
            if((flags&2)!=0) out.writeUTF(v.title());
            if((flags&4)!=0) {
                out.writeByte(v.fields().size());
                int i=0;
                for(var f:v.fields()) {
                    int mask=bits(full || i>=prev.fields().size()?null:prev.fields().get(i),f);
                    // Absolute side, even when the text and icon are unchanged.
                    if("left".equals(f.region())) mask|=16;
                    out.writeByte(mask);
                    if((mask&1)!=0) out.writeUTF(s(f.id()));
                    if((mask&2)!=0) out.writeUTF(s(f.label()));
                    if((mask&4)!=0) out.writeUTF(s(f.value()));
                    if((mask&8)!=0) out.writeUTF(s(f.icon()));
                    i++;
                }
            }
            if((flags&8)!=0) {
                out.writeByte(v.buttons().size());
                for(var b:v.buttons()) {
                    out.writeUTF(b.label());
                    out.writeUTF(b.action());
                    out.writeUTF(s(b.icon()));
                }
            }
            if((flags&16)!=0) {
                out.writeLong(v.deadline());
                out.writeLong(v.started());
            }
        }
        if(bytes.size()>MAX) throw new IOException("frame limit");
        return bytes.toByteArray();
    }

    static State decode(State base,byte[] bytes) throws IOException {
        if(bytes.length>MAX) throw new IOException("frame limit");
        try(var in=new DataInputStream(new ByteArrayInputStream(bytes))) {
            int op=in.readUnsignedByte(), seq=in.readInt();
            boolean full=op==FULL;
            if(!full && (op!=DELTA || base==null || seq!=base.seq()+1)) throw new IOException("missing baseline");
            View p=full?null:base.view();
            long now=in.readLong();
            int flags=in.readUnsignedByte();
            if(flags>31 || (full && flags!=31)) throw new IOException("invalid mask");
            String page=full?read(in,32):p.page();
            String key=(flags&1)!=0?read(in,256):p.key();
            String title=(flags&2)!=0?read(in,2048):p.title();
            List<Field> fields;
            if((flags&4)!=0) {
                var next=new ArrayList<Field>();
                for(int i=0,n=count(in);i<n;i++) {
                    Field old=full || i>=p.fields().size()?null:p.fields().get(i);
                    int m=in.readUnsignedByte();
                    if(m>31 || old==null && (m&15)!=15) throw new IOException("invalid field mask");
                    next.add(new Field((m&1)!=0?read(in,256):old.id(),
                        (m&2)!=0?read(in,2048):old.label(),(m&4)!=0?read(in,8192):old.value(),
                        (m&8)!=0?read(in,256):old.icon(), (m&16)!=0?"left":"right"));
                }
                fields=List.copyOf(next);
            } else fields=p.fields();
            List<Button> buttons;
            if((flags&8)!=0) {
                var next=new ArrayList<Button>();
                for(int i=0,n=count(in);i<n;i++) next.add(new Button(read(in,2048),read(in,256),read(in,256)));
                buttons=List.copyOf(next);
            } else buttons=p.buttons();
            long deadline=(flags&16)!=0?in.readLong():p.deadline();
            long started=(flags&16)!=0?in.readLong():p.started();
            if(in.available()!=0) throw new IOException("trailing frame bytes");
            return new State(seq,new View(key,page,title,fields,buttons,now,deadline,started));
        }
    }

    static byte[] request(int op,int seq,String key,String action) throws IOException {
        var bytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(bytes)) {
            out.writeByte(op); out.writeInt(seq); out.writeUTF(key); out.writeUTF(action);
        }
        if(bytes.size()>MAX_UP) throw new IOException("request limit");
        return bytes.toByteArray();
    }

    static Request readRequest(byte[] bytes) throws IOException {
        if(bytes.length>MAX_UP) throw new IOException("request limit");
        try(var in=new DataInputStream(new ByteArrayInputStream(bytes))) {
            int op=in.readUnsignedByte();
            if(op!=CLOSED && op!=ACTION) throw new IOException("request kind");
            var request=new Request(op,in.readInt(),read(in,256),read(in,256));
            if(in.available()!=0) throw new IOException("trailing request bytes");
            return request;
        }
    }
}
