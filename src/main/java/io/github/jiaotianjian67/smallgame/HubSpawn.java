package io.github.jiaotianjian67.smallgame;

import java.io.IOException;
import java.nio.file.*;
import java.util.Properties;

/** One server-owned destination per save. The dimension is fixed by WinterHub. */
record HubSpawn(double x,double y,double z,float yaw,float pitch) {
    HubSpawn {
        if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)
            ||!Float.isFinite(yaw)||!Float.isFinite(pitch)||Math.abs(pitch)>90
            ||Math.abs(x)>511.7||Math.abs(z)>511.7||y< -63||y>318.2)
            throw new IllegalArgumentException("主城出生点坐标或朝向越界");
    }
    static HubSpawn read(Path file) throws IOException {
        if(Files.notExists(file))return null;
        var props=new Properties();
        try(var reader=Files.newBufferedReader(file)){props.load(reader);}
        return new HubSpawn(Double.parseDouble(props.getProperty("x","")),
            Double.parseDouble(props.getProperty("y","")),Double.parseDouble(props.getProperty("z","")),
            Float.parseFloat(props.getProperty("yaw","")),Float.parseFloat(props.getProperty("pitch","")));
    }
    void write(Path file) throws IOException {
        Path tmp=Files.createTempFile(file.getParent(),"hub-",".tmp");
        try{
            Files.writeString(tmp,"x="+x+"\ny="+y+"\nz="+z+"\nyaw="+yaw+"\npitch="+pitch+"\n");
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(tmp);}
    }
    String description(){
        return String.format(java.util.Locale.ROOT,"smallgame:winter_hub · %.3f %.3f %.3f · 朝向 %.1f 俯仰 %.1f",x,y,z,yaw,pitch);
    }
}
