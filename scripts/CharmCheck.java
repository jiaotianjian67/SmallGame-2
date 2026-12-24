package io.github.jiaotianjian67.smallgame;

/** Offline client geometry test. Compile against the client runtime classpath, run with -ea. */
public final class CharmCheck {
    public static void main(String[] args)throws Exception{
        var expected=new java.util.TreeSet<String>();
        for(var field:net.minecraft.world.entity.EntityType.class.getFields()){
            if(field.getType()==net.minecraft.world.entity.EntityType.class
                &&field.getGenericType() instanceof java.lang.reflect.ParameterizedType p
                &&p.getActualTypeArguments()[0] instanceof Class<?> entity
                &&net.minecraft.world.entity.Mob.class.isAssignableFrom(entity))expected.add(field.getName());
        }
        assert expected.size()==89:expected;
        assert expected.equals(MobCharm.types()):expected.stream().filter(id->!MobCharm.types().contains(id)).toList();
        assert new java.util.HashSet<>(MobCharm.names()).size()==90;
        preferences();
        configuration();
        CharmMotion.advance(CharmMotion.chain(0),.1);
        int cases=0;
        for(int width:new int[]{427,444,512,598,853,1440})
            for(int height:new int[]{320,336,480})
                for(int h:new int[]{237,286})
                    for(int fps:new int[]{15,30,60,144,360})
                        for(int size=1;size<=5;size++)for(int i=0;i<size;i++){
                            check(width,height,h,fps,i,size);
                            cases++;
                        }
        System.out.println("CharmCheck PASS "+cases+" combinations");
    }

    private static void preferences()throws Exception{
        var dir=java.nio.file.Files.createTempDirectory("smallgame-prefs");
        var path=dir.resolve("smallgame-controls.properties");
        try{
            PanelPrefs.load(dir);
            assert !PanelPrefs.reduce;
            for(var target:UiLayout.Part.values()){
                var box=new UiLayout.Box(40,30,140,72);
                for(int width:new int[]{380,486,853})for(int dx:new int[]{-1000,0,1000})for(int size:new int[]{65,100,150}){
                    UiLayout.values.put(target,new UiLayout.Setting(dx,-dx,size));
                    var tf=UiLayout.fit(target,box,new UiLayout.Box(0,0,width,286));
                    assert tf.sx(40)>=-.001&&tf.sy(30)>=-.001&&tf.sx(180)<=width+.001&&tf.sy(102)<=286.001;
                    assert Math.abs(tf.localX(tf.sx(55))-55)<.001&&Math.abs(tf.localY(tf.sy(81))-81)<.001;
                }
            }
            var canvas=new UiLayout.Box(0,0,486,286);
            var target=UiLayout.Part.NAV;
            var rect=new UiLayout.Box(40,30,140,72);
            for(int i=0;i<9;i++){
                var original=new UiLayout.Setting(0,0,100,100,i);
                UiLayout.values.put(target,original);
                var bounds=UiLayout.fit(target,rect,canvas).bounds(rect);
                assert bounds.x()==i%3*173&&bounds.y()==i/3*107;
                for(int edge:new int[]{1,2,4,8,5,6,9,10}){
                    var v=UiLayout.adjust(original,rect,canvas,bounds,edge,(edge&1)!=0?14:-14,(edge&4)!=0?18:-18);
                    assert v.size()==((edge&3)==0?100:90)&&v.height()==((edge&12)==0?100:75);
                    UiLayout.values.put(target,v);
                    var tf=UiLayout.fit(target,rect,canvas);
                    var after=tf.bounds(rect);
                    assert Math.abs(after.x()-bounds.x()-((edge&1)!=0?14:0))<=1;
                    assert Math.abs(after.y()-bounds.y()-((edge&4)!=0?18:0))<=1;
                    assert Math.abs(tf.localY(tf.sy(81))-81)<.001;
                }
            }
            assert UiLayout.edge(rect,40,30)==5&&UiLayout.edge(rect,110,66)==0;
            var expected=UiLayout.get(target);
            PanelPrefs.save();PanelPrefs.load(dir);
            assert UiLayout.get(target).equals(expected);
            assert UiLayout.values.size()==UiLayout.Part.values().length;
            java.nio.file.Files.writeString(path,"layout.NAV=100,200,85\n");
            PanelPrefs.load(dir);
            assert UiLayout.get(target).equals(new UiLayout.Setting(100,200,85,85,-1));
            java.nio.file.Files.writeString(path,"GAME=off\nreduce=false\n");
            PanelPrefs.load(dir);
            assert PanelPrefs.Part.values().length==15;
            for(var part:PanelPrefs.Part.values()){
                var before=part.skin();
                part.toggle();PanelPrefs.load(dir);
                assert part.skin()!=before;
                assert !PanelPrefs.enabled(PanelPrefs.Channel.GAME)&&!PanelPrefs.reduce;
            }
            var music=PanelPrefs.Channel.MUSIC;
            var effects=PanelPrefs.Channel.GAME;
            PanelPrefs.mix.toggle("play.test_a",0);PanelPrefs.cycle(effects,"test_b");PanelPrefs.mix.pin("ready.test_a",3);PanelPrefs.save();
            PanelPrefs.load(dir);
            assert !PanelPrefs.mix.allowed("play.test_a")&&PanelPrefs.mix.allowed("play.test_b")&&PanelPrefs.mix.pinned("ready.test_a")==3;
            assert PanelPrefs.enabled(effects,"test_b")&&!PanelPrefs.enabled(effects,"test_a");
            PanelPrefs.mix.toggle("play.test_a",0);PanelPrefs.save();PanelPrefs.load(dir);
            assert PanelPrefs.mix.allowed("play.test_a")&&PanelPrefs.enabled(music);
            PanelPrefs.reduce=true;PanelPrefs.save();PanelPrefs.load(dir);
            assert PanelPrefs.reduce;
            java.nio.file.Files.delete(path);PanelPrefs.load(dir);
            assert !PanelPrefs.reduce;
        }finally{java.nio.file.Files.deleteIfExists(path);java.nio.file.Files.deleteIfExists(dir);}
    }
    private static void configuration()throws Exception{
        var dir=java.nio.file.Files.createTempDirectory("smallgame-charms");
        var path=dir.resolve("smallgame-charms.txt");
        try{
            CharmSet.load(dir);
            assert CharmSet.items().size()==3;
            var original=java.util.List.copyOf(CharmSet.items());
            CharmSet.move(0,2);CharmSet.load(dir);
            assert CharmSet.items().equals(java.util.List.of(original.get(1),original.get(2),original.get(0)));
            CharmSet.move(2,0);
            CharmSet.insert(1,new CharmSet.Entry("猪",false));
            assert CharmSet.items().get(1).name().equals("猪");
            CharmSet.change(1,-1);assert CharmSet.items().equals(original);
            assert CharmSet.valid("Test_123")&&!CharmSet.valid("../bad")&&!CharmSet.valid("12345678901234567");
            for(var id:CharmSet.choices){
                assert CharmSet.choice(id).player()==CharmSet.valid(id);
                CharmSet.add(new CharmSet.Entry(id,true));
            }
            assert CharmSet.items().size()==5;
            CharmSet.change(0,1);CharmSet.change(1,1);
            CharmSet.load(dir);
            assert CharmSet.items().getFirst().name().equals("NCHacKer");
            assert CharmSet.items().get(1).equals(new CharmSet.Entry("小雪人",false));
            var beforeSwap=java.util.List.copyOf(CharmSet.items());
            CharmSet.replace(2,"Test_123");CharmSet.load(dir);
            assert CharmSet.items().size()==5;
            for(int i=0;i<5;i++)assert CharmSet.items().get(i).equals(i==2?
                new CharmSet.Entry("Test_123",beforeSwap.get(i).body()):beforeSwap.get(i));
            while(!CharmSet.items().isEmpty())CharmSet.change(0,-1);
            CharmSet.load(dir);assert CharmSet.items().isEmpty();
            CharmSet.add(new CharmSet.Entry("Test_123",true));CharmSet.load(dir);
            assert CharmSet.items().getFirst().body();
            java.nio.file.Files.writeString(path,"head ../test");
            CharmSet.load(dir);assert CharmSet.items().size()==3;
        }finally{java.nio.file.Files.deleteIfExists(path);java.nio.file.Files.deleteIfExists(dir);}
    }
    private static void check(int width,int height,int h,int fps,int i,int size){
        int w=Math.min(486,width-60),x=Math.min((width-w)/2,width-w-52),y=(height-h)/2;
        var chain=CharmMotion.chain(size);
        var c=chain[i];
        for(var part:chain)part.layout(x+w,y,h,width,height);
        assert !c.press(x+w-1,c.y());
        if(i>0){
            assert c.y()-chain[i-1].y()>=40&&c.y()-chain[i-1].y()<=48;
            assert c.hit(c.x()+10,c.y()-10)&&!c.hit(c.x(),c.y()+18);
        }
        assert c.x()-16>x+w&&c.x()+16<width&&c.y()-24>0&&c.y()+24<height;
        assert c.press(c.x()+1,c.y()+2);
        double rest=c.anchorX;
        c.drag(-10000,9999);
        assert c.x()<rest-30&&c.x()>16&&c.y()<height-19;
        for(int k=0;k<fps/2;k++)CharmMotion.advance(chain,1.0/fps);
        for(var part:chain)assert part==c||part.x()<rest-3:"no coupling "+i+" "+part.index;
        c.release();
        for(int k=0;k<fps*5;k++){
            CharmMotion.advance(chain,1.0/fps);
            for(var part:chain)assert part.x()>=16&&part.x()<=width-16&&part.y()>0&&part.y()<=height-18;
            for(int j=1;j<size;j++)assert chain[j].y()-chain[j-1].y()>Math.min(44,chain[j].restY-chain[j-1].restY)-.01;
        }
        for(var part:chain)assert Math.abs(part.x()-rest)<.25&&Math.abs(part.y()-part.restY)<.25:"unstable";
        assert c.press(c.x(),c.y());
        c.drag(width*5,-300);
        c.layout(x+w-5,y,h,width,height);
        assert !c.held&&Math.abs(c.x()-c.anchorX)<.1;
    }
}
