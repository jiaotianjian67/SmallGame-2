package io.github.jiaotianjian67.smallgame;
import java.nio.file.*;
import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.RevisionCheck.*;
public class ReliefCheck {
 static int turns(Cover c,int radius){
    int sum=0;
    for(int axis=0;axis<2;axis++)for(int i=-radius;i<=radius;i++){
        int sign=0,prev=0;
        for(int j=-radius;j<=radius;j++){
            if(i*i+j*j>radius*radius)continue;
            int h=c.layers(axis==0?new Pos(i,0,j):new Pos(j,0,i));
            int d=Integer.compare(h,prev);
            if(prev!=0 && d!=0){if(d*sign<0)sum++;sign=d;}
            prev=h;
        }
    }
    return sum;
 }
 public static void main(String[] a)throws Exception{
    var root=Files.createTempDirectory(Path.of("checks/build"),"relief-");
    var file=Files.createDirectory(root.resolve("packs")).resolve("snowfight.zip");
    try{
      var old=Files.readAllBytes(Path.of("releases/1.2.0/snowfight.zip"));
      var zip=Files.readAllBytes(Path.of("releases/1.3.0/candidate-02/snowfight.zip"));
      var loader=new Packs(root);
      var baseline=load(loader,file,old,LargeSnowCheck.OLD);
      if(a.length==1 && a[0].equals("reject")){
        load(loader,file,zip,LargeSnowCheck.OLD);
        var cold=new Packs(root);
        String reason=cold.reload();
        check(cold.all().isEmpty() && reason.contains("harvest_base"),reason);
        System.out.println("PASS "+reason);
        return;
      }
      var pack=load(loader,file,zip,"016f3e6e70a6e85548b475758589f31d0b300f7764da412115ea7aa449d1a3cc");
      int maxStep=0,maxDiagonal=0,before=0,after=0,total=0;
      for(int n=2;n<=16;n++){
        int i=n<=8?0:n<=10?1:n==11?2:n<=13?3:n<=15?4:5;
        var ids=new ArrayList<UUID>();
        for(int j=1;j<=n;j++)ids.add(new UUID(0,j));
        int r=LargeSnowCheck.RADII[i];
        for(int seed=0;seed<8;seed++){
          var g=new Game(pack,ids,0,seed);
          var c=g.cover();
          var c2=new Game(pack,ids,0,seed).cover();
          var orig=new Game(baseline,ids,0,seed);
          var b=g.board();
          check(b.radius()==r && b.outerMargin()==3 && b.layers()==1 && b.cells().size()==LargeSnowCheck.COUNTS[i],"geometry "+n);
          int x1=turns(orig.cover(),r/3),x2=turns(c,r/3);
          check(x2>x1,"not denser "+n+" "+seed);
          before+=x1;after+=x2;
          int mask=0;
          for(var p:b.cells().keySet()){
            int h=c.layers(p);
            check(p.x()*p.x()+p.z()*p.z()<=r*r && p.y()==0 && h==c2.layers(p) && h>=17 && h<=24,"surface");
            mask|=1<<(h-17);total++;
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
               int other=c.layers(new Pos(p.x()+dx,0,p.z()+dz));
               if(other==0)continue;
               int s=Math.abs(h-other);
               if(dx*dz==0)maxStep=Math.max(maxStep,s);else maxDiagonal=Math.max(maxDiagonal,s);
            }
          }
          for(var p:b.cells().keySet()){
            int initial=c.layers(p),actions=0,base=0;
            while(c.layers(p)>0){
              int h=c.layers(p);
              check(c.targetY(p)==(h>16?0:h>8?-1:-2),"target "+h);
              if(h<=8)base++;
              check(c.harvest(p,k->check(k==(h==9?8:h-2),"batch")),"harvest");
              actions++;
            }
            check(base==4 && actions==(initial+1)/2 && !c.harvest(p,k->{throw new AssertionError();}),"base actions");
          }
          check(mask==255 && maxStep<=2,"slope or range");
        }
        System.out.println(n+" R"+r+" "+LargeSnowCheck.COUNTS[i]);
      }
      load(loader,file,old,LargeSnowCheck.OLD);
      System.out.println("PASS cells="+total+" turns="+before+"->"+after+" cardinal="+maxStep+" diagonal="+maxDiagonal+" rollback");
    }finally{Files.deleteIfExists(file);Files.delete(root.resolve("packs"));Files.delete(root);}
 }
}
