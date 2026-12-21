package io.github.jiaotianjian67.smallgame;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** Room-local polar crane shots. Each pair is (radius, height) in board widths.
 * The middle point shapes the curve, it is not a stop or a cut. */
enum CameraPath {
    // Straight and twisting reveals from directly over the board.
    PULLBACK(0,0, 0,.44, .30,1.05, 1.18,.86),
    TOP_DIVE(90,0, .12,1.42, .16,.62, .82,.36),
    UNFOLD(-55,78, 0,.91, .79,1.21, 1.04,.45),
    SPIRAL_IN(28,-104, 1.08,.54, .68,.94, 0,.70),
    LIFT_OFF(-90,0, .64,.34, .28,1.12, 0,1.48),
    MAP_REVEAL(160,-54, .06,.48, .08,1.06, .61,1.34),
    // Low tracking arcs and broad high pans.
    LOW_ARC(-66,128, .92,.39, 1.03,.34, .89,.50),
    BANK(68,-121, 1.10,.55, .72,.38, 1.10,.45),
    OVERLOOK(-124,112, .75,1.12, .92,1.14, .78,1.06),
    DESCENDING_ARC(140,-90, .73,1.22, .98,.63, 1.02,.37),
    ASCENDING_ARC(-150,96, 1.02,.34, .95,.61, .53,1.17),
    BOWL(8,106, .92,.94, .87,.18, .80,.87),
    // Dolly moves and nearly straight diagonal approaches.
    GATE(45,0, 1.42,.48, .97,.41, .52,.48),
    CRANE(-135,0, .94,.32, .95,.98, .95,1.48),
    DROP(135,0, .60,1.46, .76,.80, .72,.34),
    PIER(-45,0, .54,.34, 1.11,.32, 1.32,1.02),
    SKIM(-18,36, 1.36,.36, .76,.39, .45,.69),
    CORNER(105,47, 1.29,1.12, .88,.62, .55,.38),
    // Curved crane paths with a changing pitch.
    CREST(-75,92, 1.06,.42, .39,1.51, .98,.55),
    SWOOP(0,-88, .53,1.24, 1.29,.28, .65,.45),
    FOLD(48,-61, 1.19,.74, .22,.44, .16,1.05),
    GLIDE(-119,63, .41,.53, .94,1.19, 1.24,.46),
    RISE(12,70, 1.32,.35, .56,.43, .68,1.31),
    APPROACH(-15,-94, .97,1.26, .38,1.06, .58,.38);

    private final int heading, sweep;
    private final double r0,h0,r1,h1,r2,h2;
    CameraPath(int heading,int sweep,double r0,double h0,double r1,double h1,double r2,double h2){
        this.heading=heading; this.sweep=sweep;
        this.r0=r0; this.h0=h0; this.r1=r1; this.h1=h1; this.r2=r2; this.h2=h2;
    }

    // Only on the server thread. Independent of gameplay seeds.
    private static final List<CameraPath> deck=new ArrayList<>();
    private static CameraPath previous;
    static CameraPath next(){
        if(deck.isEmpty()){
            Collections.addAll(deck,values());
            Collections.shuffle(deck);
            if(deck.getLast()==previous)Collections.swap(deck,0,deck.size()-1);
        }
        previous=deck.removeLast();
        return previous;
    }

    SpectatorView.Shot sample(Api.Board board,int slot,double fraction){
        double t=Math.clamp(fraction,0,1);
        double u=t*t*(3-2*t), v=1-u;
        double size=Math.max(18,board.size());
        double radius=size*(v*v*r0+2*u*v*r1+u*u*r2);
        double rise=size*(v*v*h0+2*u*v*h1+u*u*h2);
        double aim=Math.min((board.layers()-1)*board.spacing()*.3,size*.27);
        double yaw=heading+sweep*u, angle=Math.toRadians(yaw);
        var eye=new Vec3(512*slot+.5+radius*Math.sin(angle),161+rise,.5-radius*Math.cos(angle));
        return new SpectatorView.Shot(eye,(float)yaw,(float)Math.toDegrees(Math.atan2(rise+aim,radius)));
    }
}
