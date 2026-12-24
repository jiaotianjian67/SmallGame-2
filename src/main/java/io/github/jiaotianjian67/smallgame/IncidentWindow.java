package io.github.jiaotianjian67.smallgame;

/** Independent windows. Correlated lag bursts cannot trigger multiple strikes. */
final class IncidentWindow {
    enum Kind {REACH,PLACING,FLIGHT,MOTION,PROTOCOL}
    enum Decision {IGNORE,RECORD,WARN,ALERT,DISCONNECT}
    private long start=-1,last=-1;
    private int requests,strikes;
    Decision sample(long now,boolean healthy,boolean highConfidence){
        if(!healthy||now<last||now-last>1200){start=-1;requests=strikes=0;}
        last=now;
        if(!healthy)return Decision.IGNORE;
        if(start<0||now-start>=100){start=now;requests=0;}
        if(++requests==1&&strikes==0)return Decision.RECORD;
        if(requests!=12)return Decision.IGNORE;
        strikes++;
        if(strikes==1)return Decision.WARN;
        if(strikes==2)return Decision.ALERT;
        if(strikes==4&&highConfidence)return Decision.DISCONNECT;
        return (strikes%4==0)?Decision.ALERT:Decision.IGNORE;
    }
}
