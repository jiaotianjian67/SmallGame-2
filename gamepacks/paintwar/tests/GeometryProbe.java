// Offline probe of the actual jar. Not a pack-load test or server test.
import java.lang.reflect.Method;

class GeometryProbe {
    public static void main(String[] args) throws Exception {
        Class<?> geometry = Class.forName("io.github.jiaotianjian67.smallgame.ArenaGeometry");
        Method count = geometry.getDeclaredMethod("count", int.class);
        Method validate = geometry.getDeclaredMethod("validateSpawns", int.class, int.class, int.class);
        count.setAccessible(true);
        validate.setAccessible(true);
        int checks = 0;
        for (int[] tier : new int[][]{{2,4,12,441},{5,8,17,901},{9,12,21,1373},{13,16,25,1961}}) {
            int r = tier[2];
            if ((int)count.invoke(null,r) != tier[3]) throw new AssertionError("area " + r);
            for (int n=tier[0]; n<=tier[1]; n++) {
                for (int margin=0; margin<=2; margin++) {
                    validate.invoke(null,2*r+1,n,margin);
                    checks++;
                }
            }
        }
        System.out.println("areas=4 spawnChecks="+checks+" geometry only, no schema acceptance");
    }
}
