package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Ordered Java profile snapshots. Only texture identifiers from the bundled list are accepted. */
final class PlayerPresets {
    record Profile(String name,String hash,boolean slim){}
    private static final Map<String,Profile> profiles=load();
    static final List<String> names=profiles.values().stream().map(Profile::name).toList();
    static Profile find(String name){return profiles.get(name.toLowerCase(Locale.ROOT));}
    static boolean pending(String name){
        var p=find(name);return p!=null&&p.hash().isEmpty();
    }
    private static Map<String,Profile> load(){
        var out=new LinkedHashMap<String,Profile>();
        try(var stream=PlayerPresets.class.getResourceAsStream("/assets/smallgame/players.txt")){
            if(stream==null)throw new IOException("missing player presets");
            try(var reader=new BufferedReader(new InputStreamReader(stream,StandardCharsets.US_ASCII))){
                for(String line;(line=reader.readLine())!=null;){
                    var a=line.split(" ");
                    boolean pending=a.length==2&&a[1].equals("pending");
                    if(!a[0].matches("[a-zA-Z0-9_]{1,16}")||!pending&&(a.length!=3||!a[1].matches("[a-f0-9]{40,64}")||
                        !(a[2].equals("slim")||a[2].equals("wide"))))throw new IOException("invalid player preset");
                    var profile=new Profile(a[0],pending?"":a[1],!pending&&a[2].equals("slim"));
                    if(out.putIfAbsent(a[0].toLowerCase(Locale.ROOT),profile)!=null)throw new IOException("duplicate player preset");
                }
            }
        }catch(IOException ex){throw new UncheckedIOException(ex);}
        return Collections.unmodifiableMap(out);
    }
}
